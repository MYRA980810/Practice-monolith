package com.livecomerce.realtime.api;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.livecomerce.realtime.FeedFrame;
import com.livecomerce.realtime.FeedFrameSink;
import com.livecomerce.realtime.FeedSnapshotFrame;
import com.livecomerce.realtime.FeedSnapshotSource;
import com.livecomerce.realtime.NotificationCursorSource;
import com.livecomerce.realtime.NotificationCursorSource.ReplayPage;
import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.application.port.in.DeliverPersonalNoticeUseCase;
import com.livecomerce.realtime.domain.StreamCursor;
import com.livecomerce.realtime.infrastructure.RealtimeStreamProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.Nullable;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.SseEventBuilder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Open connections of the unified {@code GET /api/stream} on this instance (contract WU4, 3.4–3.6).
 * Evolves the legacy feed registry ({@code live.api.LiveFeedEmitterRegistry}), which keeps serving
 * the old endpoint unchanged until it is removed.
 *
 * <p>Every frame with data carries {@code id: f<V>.n<S>} built from <em>that connection's</em>
 * state: {@code V} is the feed version it last sent (or the version the client proved it holds),
 * never the global one, and {@code 0} before any snapshot or for a SELLER; {@code S} is its
 * notification cursor. Feed frames reach BUYER connections only. Each handshake ends with a
 * {@code ready} event; frames delivered meanwhile are queued and follow it, skipping those the
 * snapshot already covers.
 *
 * <p>Same operational behaviour as the legacy registry: {@code :connected} right away; fan-out and
 * the {@code : ping} heartbeat on one dedicated single-thread executor (so {@link #deliver} never
 * blocks the Pub/Sub thread and frames keep {@code seq} order); any failed write drops only that
 * connection; a feed {@code resync} is sent without {@code id:} and closes the connection; a BUYER
 * handshake that can't read the feed ends with a {@code resync} carrying a jittered {@code retry:}
 * (D6); at most {@code realtime.stream.max-connections-per-user} connections per user here.
 *
 * <p>Personal notices ({@link #deliverNotice}) go through the same executor, so they keep arrival
 * order and interleave with feed frames in the order they were handed over. They reach every
 * connection of the owner, BUYER or SELLER. A connection's notice cursor {@code n} is
 * {@code max(n, seq)} and moves <em>only</em> when the notice was actually written to that
 * connection (R6): a failed send, another user's notice or a closed connection leave it alone.
 * Notices are never skipped for having {@code seq <= n}: {@code seq} is assigned at insert, not at
 * commit, so a lower {@code seq} can legitimately commit (and arrive) after a higher one; the
 * client deduplicates by the envelope's {@code id}.
 *
 * <p>A reconnect whose cursor carries {@code n<S>} replays the user's notifications after the feed
 * part of the handshake and before {@code ready} (contract 3.5, D2/D3): ascending by {@code seq}, at
 * most {@code realtime.stream.replay-limit} after {@code S} plus the overlap window below it. A live
 * notice whose {@code id} the replay already sent on a connection is not sent there again.
 */
@Component
@EnableConfigurationProperties(RealtimeStreamProperties.class)
class RealtimeConnectionRegistry implements FeedFrameSink, DeliverPersonalNoticeUseCase {

    enum StreamRole { BUYER, SELLER }

    static final String SNAPSHOT_EVENT = "snapshot";
    static final String READY_EVENT    = "ready";
    static final String RESYNC_EVENT   = "resync";
    static final String NOTIFICATION_EVENT = "notification";
    /** Same payload the legacy stream sends when its handshake can't read the feed. */
    static final String HANDSHAKE_RESYNC_JSON = "{\"type\":\"resync\",\"seq\":0}";

    private static final Logger log = LoggerFactory.getLogger(RealtimeConnectionRegistry.class);

    private final FeedSnapshotSource       feed;
    private final NotificationCursorSource notices;
    private final ObjectMapper             objectMapper;
    private final ScheduledExecutorService executor;
    private final Supplier<SseEmitter>     emitterFactory;
    private final long                     pingMs;
    private final int                      maxConnectionsPerUser;
    private final long                     handshakeRetryMs;
    private final LongSupplier             handshakeRetryJitter;
    private final int                      replayLimit;
    final Set<Connection>                   connections        = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Integer>       connectionsPerUser = new ConcurrentHashMap<>();
    private final AtomicInteger            queuedBroadcasts   = new AtomicInteger();
    private final Counter                  eventsSent;
    private final Counter                  noticesSent;
    private final Counter                  sendFailures;
    private final Counter                  handshakeFailures;
    private final Counter                  replayFailures;
    private final Timer                    broadcastTimer;

    @Autowired
    RealtimeConnectionRegistry(FeedSnapshotSource feed,
                               NotificationCursorSource notices,
                               ObjectMapper objectMapper,
                               MeterRegistry meterRegistry,
                               RealtimeStreamProperties properties) {
        this(feed, notices, objectMapper, meterRegistry, newExecutor(properties.virtualThreads()),
                () -> new SseEmitter(properties.timeoutMs()), properties.pingMs(),
                properties.maxConnectionsPerUser(), properties.handshakeRetryMs(),
                () -> ThreadLocalRandom.current().nextLong(Math.max(properties.handshakeRetryJitterMs(), 0L) + 1),
                properties.replayLimit());
    }

    RealtimeConnectionRegistry(FeedSnapshotSource feed,
                               NotificationCursorSource notices,
                               ObjectMapper objectMapper,
                               MeterRegistry meterRegistry,
                               ScheduledExecutorService executor,
                               Supplier<SseEmitter> emitterFactory,
                               long pingMs,
                               int maxConnectionsPerUser,
                               long handshakeRetryMs,
                               LongSupplier handshakeRetryJitter,
                               int replayLimit) {
        this.feed                  = feed;
        this.notices               = notices;
        this.objectMapper          = objectMapper;
        this.executor              = executor;
        this.emitterFactory        = emitterFactory;
        this.pingMs                = pingMs;
        this.maxConnectionsPerUser = maxConnectionsPerUser;
        this.handshakeRetryMs      = handshakeRetryMs;
        this.handshakeRetryJitter  = handshakeRetryJitter;
        this.replayLimit           = replayLimit;
        Gauge.builder("realtime.stream.connections", connections, Set::size)
                .description("Open unified stream connections on this instance")
                .register(meterRegistry);
        Gauge.builder("realtime.stream.executor.queue", queuedBroadcasts, AtomicInteger::get)
                .description("Unified stream fan-out tasks waiting for the SSE executor")
                .register(meterRegistry);
        this.eventsSent = Counter.builder("realtime.stream.events.sent")
                .description("Feed frames written to unified stream connections")
                .register(meterRegistry);
        this.noticesSent = Counter.builder("realtime.stream.notices.sent")
                .description("Personal notices written to unified stream connections")
                .register(meterRegistry);
        this.sendFailures = Counter.builder("realtime.stream.send.failures")
                .description("Unified stream connections dropped after a failed send or ping")
                .register(meterRegistry);
        this.handshakeFailures = Counter.builder("realtime.stream.handshake.failures")
                .description("Unified stream connections closed with a resync because the feed was unreadable")
                .register(meterRegistry);
        this.replayFailures = Counter.builder("realtime.stream.replay.failures")
                .description("Unified stream handshakes whose notification replay could not be read")
                .register(meterRegistry);
        this.broadcastTimer = Timer.builder("realtime.stream.broadcast")
                .description("Time to fan one feed frame out to every unified stream connection")
                .register(meterRegistry);
    }

    private static ScheduledExecutorService newExecutor(boolean virtualThreads) {
        var threads = virtualThreads
                ? Thread.ofVirtual().name("realtime-stream").factory()
                : Thread.ofPlatform().name("realtime-stream").daemon(true).factory();
        return Executors.newSingleThreadScheduledExecutor(threads);
    }

    @PostConstruct
    void startHeartbeat() {
        // A periodic task that throws is never run again: ping() must not, but guard anyway.
        executor.scheduleAtFixedRate(() -> {
            try {
                ping();
            } catch (RuntimeException e) {
                log.warn("Unified stream ping round failed: {}", e.getMessage());
            }
        }, pingMs, pingMs, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
        connections.forEach(connection -> {
            remove(connection);
            connection.emitter.complete();
        });
    }

    /**
     * Opens a connection; empty when the user is already at the per-instance cap. It is registered
     * <em>before</em> the feed version is read, so frames published during the handshake are queued
     * on it instead of lost. Handshake (contract 3.5): a BUYER gets a {@code snapshot} unless the
     * cursor's {@code f} is exactly the current version ({@code f0} always gets one); the notification
     * cursor starts at the cursor's {@code n}, or at the user's highest {@code seq} when it carries
     * none (absent, malformed or legacy numeric). If that read fails, {@code ready} reports
     * {@code truncated: true} with cursor 0 and the stream stays open (3.6). With an {@code n} the
     * notifications after it (plus the overlap window) are replayed before {@code ready}; if they
     * can't be read, {@code ready} reports {@code truncated: true} with the cursor's {@code n} and the
     * stream stays open too.
     */
    Optional<SseEmitter> connect(UUID userId, StreamRole role, @Nullable String lastEventId) {
        if (!reserveSlot(userId)) return Optional.empty();
        var connection = new Connection(userId, role, emitterFactory.get());
        var emitter = connection.emitter;
        emitter.onCompletion(() -> remove(connection));
        emitter.onTimeout(() -> {
            remove(connection);
            emitter.complete();
        });
        emitter.onError(error -> remove(connection));
        connections.add(connection);
        try {
            // First bytes right away: Railway's edge drops a request that sends nothing for 60 s.
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException e) {
            remove(connection);
            throw new UncheckedIOException(e);
        }
        var cursor = StreamCursor.parse(lastEventId);
        Long feedVersion = null;
        FeedSnapshotFrame snapshot = null;
        if (role == StreamRole.BUYER) {
            try {
                long current = feed.currentVersion();
                var claimed = cursor.feedVersion();
                if (claimed.isPresent() && claimed.getAsLong() > 0 && claimed.getAsLong() == current) {
                    feedVersion = current;
                } else {
                    snapshot = feed.snapshot();
                    feedVersion = snapshot.version();
                }
            } catch (RuntimeException e) {
                handshakeFailures.increment();
                log.warn("Live feed unavailable on unified stream connect, sending resync: {}", e.getMessage());
                connection.resyncAndClose(SseEmitter.event()
                        .reconnectTime(handshakeRetryMs + handshakeRetryJitter.getAsLong())
                        .name(RESYNC_EVENT).data(HANDSHAKE_RESYNC_JSON));
                return Optional.of(emitter);
            }
        }
        long noticeCursor;
        boolean truncated = false;
        List<PersonalNotice> replay = List.of();
        if (cursor.noticeSeq().isPresent()) {
            noticeCursor = cursor.noticeSeq().getAsLong();
            try {
                ReplayPage page = notices.loadForReplay(userId, noticeCursor, replayLimit);
                replay = page.notices();
                truncated = page.truncated();
            } catch (RuntimeException e) {
                replayFailures.increment();
                log.warn("Notification replay unavailable on unified stream connect, ready is truncated: {}",
                        e.getMessage());
                truncated = true;
            }
        } else {
            try {
                noticeCursor = notices.maxSeq(userId);
            } catch (RuntimeException e) {
                log.warn("Notification cursor unavailable on unified stream connect, ready is truncated: {}",
                        e.getMessage());
                noticeCursor = 0L;
                truncated = true;
            }
        }
        connection.open(feedVersion, snapshot, noticeCursor, replay, truncated);
        return Optional.of(emitter);
    }

    @Override
    public void deliver(FeedFrame frame) {
        queuedBroadcasts.incrementAndGet();
        try {
            executor.execute(() -> {
                queuedBroadcasts.decrementAndGet();
                broadcastTimer.record(() -> broadcast(frame));
            });
        } catch (RejectedExecutionException e) {
            queuedBroadcasts.decrementAndGet();
            log.debug("Feed frame seq {} not sent: unified stream executor is shut down", frame.seq());
        }
    }

    @Override
    public void deliverNotice(PersonalNotice notice) {
        queuedBroadcasts.incrementAndGet();
        try {
            executor.execute(() -> {
                queuedBroadcasts.decrementAndGet();
                broadcastNotice(notice);
            });
        } catch (RejectedExecutionException e) {
            queuedBroadcasts.decrementAndGet();
            log.debug("Notice seq {} not sent: unified stream executor is shut down", notice.seq());
        }
    }

    /** Heartbeat to every connection, BUYER or SELLER: keeps proxies from idling it out and drops the dead ones. */
    void ping() {
        connections.forEach(connection -> {
            try {
                connection.trySend(SseEmitter.event().comment("ping"));
            } catch (RuntimeException e) {
                drop(connection, e);
            }
        });
    }

    private void broadcast(FeedFrame frame) {
        connections.forEach(connection -> {
            if (connection.role != StreamRole.BUYER) return;
            try {
                connection.deliver(frame);
            } catch (RuntimeException e) {
                drop(connection, e);
            }
        });
    }

    /** Filters by owner locally: every instance receives every notice, only the owner's connections get it. */
    private void broadcastNotice(PersonalNotice notice) {
        var targets = connections.stream().filter(connection -> connection.userId.equals(notice.userId())).toList();
        if (targets.isEmpty()) return;
        String json;
        try {
            json = envelopeJson(notice);
        } catch (RuntimeException e) {
            log.warn("Notice {} (seq {}) not sent: {}", notice.id(), notice.seq(), e.getMessage());
            return;
        }
        for (var connection : targets) {
            try {
                connection.deliverNotice(notice.id(), notice.seq(), json);
            } catch (RuntimeException e) {
                drop(connection, e);
            }
        }
    }

    private boolean reserveSlot(UUID userId) {
        var reserved = new boolean[1];
        connectionsPerUser.compute(userId, (id, open) -> {
            int count = open == null ? 0 : open;
            if (count >= maxConnectionsPerUser) return open;
            reserved[0] = true;
            return count + 1;
        });
        return reserved[0];
    }

    /** Unregisters the connection and frees its user's slot; idempotent. */
    private boolean remove(Connection connection) {
        if (!connections.remove(connection)) return false;
        connectionsPerUser.computeIfPresent(connection.userId, (id, open) -> open > 1 ? open - 1 : null);
        return true;
    }

    private void drop(Connection connection, Exception cause) {
        if (remove(connection)) {
            sendFailures.increment();
            log.debug("Dropping unified stream connection: {}", cause.getMessage());
        }
    }

    private String envelopeJson(PersonalNotice notice) {
        return toJson(new NoticeEnvelope(notice.id(), notice.seq(), notice.type(), notice.liveId(),
                notice.createdAt(), notice.read(), notice.payload()));
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize unified stream payload", e);
        }
    }

    /** {@code data:} of the {@code ready} event; {@code feedVersion} is {@code null} for a SELLER. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    @JsonPropertyOrder({"feedVersion", "notificationCursor", "replayed", "truncated"})
    record Ready(@Nullable Long feedVersion, long notificationCursor, int replayed, boolean truncated) {}

    /** {@code data:} of the {@code notification} event: the notification response plus {@code seq}, without the owner (contract 3.4). */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    @JsonPropertyOrder({"id", "seq", "type", "liveId", "createdAt", "isRead", "payload"})
    record NoticeEnvelope(UUID id, long seq, String type, @Nullable UUID liveId,
                          @JsonFormat(shape = JsonFormat.Shape.STRING) OffsetDateTime createdAt,
                          @JsonProperty("isRead") boolean isRead, Map<String, Object> payload) {}

    /** One client. Every write holds {@link #lock}, so frames never interleave. */
    final class Connection {

        final UUID userId;
        final StreamRole role;
        final SseEmitter emitter;
        private final ReentrantLock lock = new ReentrantLock();
        /** Writes delivered before the handshake settled the client's state, in arrival order; {@code null} once open. */
        private List<BooleanSupplier> pending = new ArrayList<>();
        /** The {@code f} of the cursor: feed frames with {@code seq} at or below it are duplicates. */
        private long feedVersionSent;
        /** The {@code n} of the cursor. */
        private long noticeCursor;
        /** Set once a resync closed the connection: nothing else is written to it. */
        private boolean closed;
        /** Ids of the notices the handshake replayed: their live publication is not written again. */
        private final Set<UUID> replayedIds = new HashSet<>();

        Connection(UUID userId, StreamRole role, SseEmitter emitter) {
            this.userId  = userId;
            this.role    = role;
            this.emitter = emitter;
        }

        /**
         * Ends the handshake: snapshot (if any), the replay in the given (ascending {@code seq})
         * order, {@code ready} with the resulting cursor, then whatever was queued meanwhile.
         */
        void open(@Nullable Long feedVersion, @Nullable FeedSnapshotFrame snapshot, long noticeCursor,
                  List<PersonalNotice> replay, boolean truncated) {
            lock.lock();
            try {
                this.feedVersionSent = feedVersion == null ? 0L : feedVersion;
                this.noticeCursor    = noticeCursor;
                var queued = pending;
                pending = null;
                if (snapshot != null
                        && !trySend(SseEmitter.event().id(cursor()).name(SNAPSHOT_EVENT).data(snapshot.json()))) {
                    return;
                }
                for (var notice : replay) {
                    if (!forwardNotice(notice.seq(), envelopeJson(notice))) return;
                    replayedIds.add(notice.id());
                }
                var ready = new Ready(feedVersion, this.noticeCursor, replay.size(), truncated);
                if (!trySend(SseEmitter.event().id(cursor()).name(READY_EVENT).data(toJson(ready)))) return;
                for (var write : queued) {
                    if (!write.getAsBoolean()) return;
                }
            } finally {
                lock.unlock();
            }
        }

        void deliver(FeedFrame frame) {
            lock.lock();
            try {
                if (pending != null) {
                    pending.add(() -> forward(frame));
                } else {
                    forward(frame);
                }
            } finally {
                lock.unlock();
            }
        }

        void deliverNotice(UUID id, long seq, String json) {
            lock.lock();
            try {
                if (pending != null) {
                    pending.add(() -> forwardLiveNotice(id, seq, json));
                } else {
                    forwardLiveNotice(id, seq, json);
                }
            } finally {
                lock.unlock();
            }
        }

        /** The {@code n} of this connection's cursor. */
        long noticeCursor() {
            lock.lock();
            try {
                return noticeCursor;
            } finally {
                lock.unlock();
            }
        }

        /** Sends a resync without {@code id:}, then closes so the client reconnects for a snapshot. */
        void resyncAndClose(SseEventBuilder resync) {
            lock.lock();
            try {
                pending = null;
                if (!closed && trySend(resync)) eventsSent.increment();
                closed = true;
            } finally {
                lock.unlock();
            }
            remove(this);
            emitter.complete();
        }

        /** False when nothing more may be written (dropped, or closed after a resync). */
        private boolean forward(FeedFrame frame) {
            if (closed) return false;
            if (frame.resync()) {
                resyncAndClose(SseEmitter.event().name(frame.type()).data(frame.json()));
                return false;
            }
            if (frame.seq() <= feedVersionSent) return true;
            feedVersionSent = frame.seq();
            if (!trySend(SseEmitter.event().id(cursor()).name(frame.type()).data(frame.json()))) return false;
            eventsSent.increment();
            return true;
        }

        /** Skips a notice the replay already wrote to this connection. */
        private boolean forwardLiveNotice(UUID id, long seq, String json) {
            if (replayedIds.contains(id)) return !closed;
            return forwardNotice(seq, json);
        }

        /** False when nothing more may be written. {@code n} advances only after the write succeeded (R6). */
        private boolean forwardNotice(long seq, String json) {
            if (closed) return false;
            long next = Math.max(noticeCursor, seq);
            var id = StreamCursor.format(feedVersionSent, next);
            if (!trySend(SseEmitter.event().id(id).name(NOTIFICATION_EVENT).data(json))) return false;
            noticeCursor = next;
            noticesSent.increment();
            return true;
        }

        private String cursor() {
            return StreamCursor.format(feedVersionSent, noticeCursor);
        }

        /** False when the send failed and the connection was dropped. */
        boolean trySend(SseEventBuilder frame) {
            lock.lock();
            try {
                if (closed) return false;
                emitter.send(frame);
                return true;
            } catch (IOException | RuntimeException e) {
                // No completeWithError: after a failed send the container reports the error itself.
                drop(this, e);
                return false;
            } finally {
                lock.unlock();
            }
        }
    }
}
