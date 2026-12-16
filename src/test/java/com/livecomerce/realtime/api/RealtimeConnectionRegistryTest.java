package com.livecomerce.realtime.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.livecomerce.realtime.FeedFrame;
import com.livecomerce.realtime.FeedSnapshotFrame;
import com.livecomerce.realtime.FeedSnapshotSource;
import com.livecomerce.realtime.NotificationCursorSource;
import com.livecomerce.realtime.NotificationCursorSource.ReplayPage;
import com.livecomerce.realtime.PersonalNotice;
import com.livecomerce.realtime.api.RealtimeConnectionRegistry.StreamRole;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Handshake rules of contract 3.5 (which feed frames and which {@code n} a connection starts
 * with, and the notification replay), the composite cursor in {@code id:} and feed routing to
 * BUYER connections only.
 */
@ExtendWith(MockitoExtension.class)
class RealtimeConnectionRegistryTest {

    private static final int  MAX_PER_USER = 2;
    private static final long VERSION      = 1765L;
    private static final int  REPLAY_LIMIT = 100;
    private static final String SNAPSHOT_JSON = "{\"version\":1765,\"cards\":[],\"counts\":[]}";

    @Mock FeedSnapshotSource       feed;
    @Mock NotificationCursorSource notices;

    final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json().build();
    final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();

    RealtimeConnectionRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new RealtimeConnectionRegistry(feed, notices, objectMapper,
                meterRegistry, executor, RecordingEmitter::new, 20_000L, MAX_PER_USER, 15_000L, () -> 2_000L,
                REPLAY_LIMIT);
        lenient().when(feed.currentVersion()).thenReturn(VERSION);
        lenient().when(notices.loadForReplay(any(), anyLong(), anyInt())).thenReturn(new ReplayPage(List.of(), false));
        lenient().when(feed.snapshot()).thenReturn(new FeedSnapshotFrame(VERSION, SNAPSHOT_JSON));
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    /** Waits until every fan-out task queued so far has run (the executor is single-threaded). */
    private void drain() throws Exception {
        executor.submit(() -> { }).get();
    }

    private RecordingEmitter connect(StreamRole role, String lastEventId) {
        return (RecordingEmitter) registry.connect(UUID.randomUUID(), role, lastEventId).orElseThrow();
    }

    private RecordingEmitter buyer(String lastEventId) {
        return connect(StreamRole.BUYER, lastEventId);
    }

    private static String snapshot(String id) {
        return "id:" + id + "\nevent:snapshot\ndata:" + SNAPSHOT_JSON + "\n\n";
    }

    private static String ready(String id, String feedVersion, long cursor, boolean truncated) {
        return ready(id, feedVersion, cursor, 0, truncated);
    }

    private static String ready(String id, String feedVersion, long cursor, int replayed, boolean truncated) {
        return "id:" + id + "\nevent:ready\ndata:{\"feedVersion\":" + feedVersion + ",\"notificationCursor\":"
                + cursor + ",\"replayed\":" + replayed + ",\"truncated\":" + truncated + "}\n\n";
    }

    private static FeedFrame added(long seq) {
        return new FeedFrame(seq, "live-added", "{\"type\":\"live-added\",\"seq\":" + seq + "}", false);
    }

    // --- BUYER handshake: contract 3.5 table ---

    @ParameterizedTest
    @ValueSource(strings = {"", "garbage", "f1765", "f1765.n", "1765.n4"})
    void buyer_absentOrMalformedCursor_getsSnapshotAndStartsAtTheUsersMaxSeq(String lastEventId) {
        when(notices.maxSeq(any())).thenReturn(42L);

        var emitter = buyer(lastEventId.isEmpty() ? null : lastEventId);

        assertThat(emitter.frames).containsExactly(
                ":connected\n\n",
                snapshot("f1765.n42"),
                ready("f1765.n42", "1765", 42, false));
    }

    @Test
    void buyer_cursorAtCurrentVersion_getsNoSnapshot_andKeepsItsNoticeCursor() {
        var emitter = buyer("f1765.n7");

        assertThat(emitter.frames).containsExactly(":connected\n\n", ready("f1765.n7", "1765", 7, false));
        verify(feed, never()).snapshot();
        verify(notices, never()).maxSeq(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"f1764.n7", "f1766.n7", "f0.n7"})
    void buyer_cursorAtAnotherVersionOrF0_getsSnapshot_andKeepsItsNoticeCursor(String lastEventId) {
        var emitter = buyer(lastEventId);

        assertThat(emitter.frames).containsExactly(
                ":connected\n\n", snapshot("f1765.n7"), ready("f1765.n7", "1765", 7, false));
        verify(notices, never()).maxSeq(any());
    }

    /** f0 forces a snapshot even when the feed was never built (current version 0). */
    @Test
    void buyer_f0_getsSnapshotEvenWhenTheFeedVersionIsZero() {
        when(feed.currentVersion()).thenReturn(0L);
        when(feed.snapshot()).thenReturn(new FeedSnapshotFrame(0L, SNAPSHOT_JSON));

        var emitter = buyer("f0.n3");

        assertThat(emitter.frames).contains(snapshot("f0.n3"));
    }

    @Test
    void buyer_legacyNumericCursorAtCurrentVersion_getsNoSnapshot_andStartsAtTheUsersMaxSeq() {
        when(notices.maxSeq(any())).thenReturn(9L);

        var emitter = buyer("1765");

        assertThat(emitter.frames).containsExactly(":connected\n\n", ready("f1765.n9", "1765", 9, false));
    }

    @Test
    void buyer_legacyNumericCursorBehind_getsSnapshot() {
        when(notices.maxSeq(any())).thenReturn(9L);

        var emitter = buyer("1700");

        assertThat(emitter.frames).containsExactly(
                ":connected\n\n", snapshot("f1765.n9"), ready("f1765.n9", "1765", 9, false));
    }

    /** Contract 3.6: the notice cursor is unreadable, so ready says truncated and the stream stays open. */
    @Test
    void buyer_maxSeqFails_sendsReadyTruncatedWithCursorZero_andStaysOpen() throws Exception {
        when(notices.maxSeq(any())).thenThrow(new DataAccessResourceFailureException("db down"));

        var emitter = buyer(null);
        registry.deliver(added(1766L));
        drain();

        assertThat(emitter.frames).containsSubsequence(
                snapshot("f1765.n0"), ready("f1765.n0", "1765", 0, true));
        assertThat(emitter.frames).last().asString().startsWith("id:f1766.n0\nevent:live-added\n");
        assertThat(emitter.completed).isFalse();
    }

    /** D6: an unreadable feed ends the handshake with a backed-off resync, as on the legacy stream. */
    @Test
    void buyer_feedUnreadable_sendsResyncWithJitteredRetryAndCloses() {
        when(feed.currentVersion()).thenThrow(new QueryTimeoutException("redis down"));

        var emitter = buyer("f1765.n7");

        assertThat(emitter.frames).containsExactly(
                ":connected\n\n", "retry:17000\nevent:resync\ndata:{\"type\":\"resync\",\"seq\":0}\n\n");
        assertThat(emitter.completed).isTrue();
        assertThat(connections()).isZero();
        assertThat(meterRegistry.get("realtime.stream.handshake.failures").counter().count()).isEqualTo(1.0);
    }

    // --- SELLER handshake ---

    @Test
    void seller_neverReadsTheFeed_andGetsReadyWithF0AndNullFeedVersion() {
        var emitter = connect(StreamRole.SELLER, "f1765.n2");

        assertThat(emitter.frames).containsExactly(":connected\n\n", ready("f0.n2", "null", 2, false));
        verifyNoInteractions(feed);
        verify(notices, never()).maxSeq(any());
    }

    @Test
    void seller_withoutCursor_startsAtTheUsersMaxSeq() {
        when(notices.maxSeq(any())).thenReturn(5L);

        var emitter = connect(StreamRole.SELLER, null);

        assertThat(emitter.frames).containsExactly(":connected\n\n", ready("f0.n5", "null", 5, false));
    }

    @Test
    void seller_getsNoFeedFrames_andIsNotClosedByAResync() throws Exception {
        var emitter = connect(StreamRole.SELLER, "f0.n2");

        registry.deliver(added(1766L));
        registry.deliver(new FeedFrame(1767L, "resync", "{\"type\":\"resync\",\"seq\":1767}", true));
        drain();

        assertThat(emitter.frames).containsExactly(":connected\n\n", ready("f0.n2", "null", 2, false));
        assertThat(emitter.completed).isFalse();
        assertThat(connections()).isEqualTo(1.0);
    }

    // --- feed fan-out: the f of each frame is what THAT connection sent ---

    @Test
    void deliver_feedFrame_carriesTheConnectionsOwnFeedVersionAndNoticeCursor() throws Exception {
        var upToDate = buyer("f1765.n7");
        var other    = buyer("f1765.n3");

        registry.deliver(added(1766L));
        drain();

        assertThat(upToDate.frames).last().isEqualTo(
                "id:f1766.n7\nevent:live-added\ndata:{\"type\":\"live-added\",\"seq\":1766}\n\n");
        assertThat(other.frames).last().asString().startsWith("id:f1766.n3\n");
        assertThat(meterRegistry.get("realtime.stream.events.sent").counter().count()).isEqualTo(2.0);
    }

    @Test
    void deliver_frameAlreadyCoveredByTheConnection_isSkipped() throws Exception {
        var emitter = buyer("f1765.n7");

        registry.deliver(added(1765L));
        drain();

        assertThat(emitter.frames).hasSize(2);
    }

    @Test
    void deliver_resync_isSentWithoutIdThenCloses_droppingLaterFrames() throws Exception {
        var emitter = buyer("f1765.n7");

        registry.deliver(new FeedFrame(1770L, "resync", "{\"type\":\"resync\",\"seq\":1770}", true));
        registry.deliver(added(1771L));
        drain();

        assertThat(emitter.frames).last().isEqualTo("event:resync\ndata:{\"type\":\"resync\",\"seq\":1770}\n\n");
        assertThat(emitter.completed).isTrue();
        assertThat(connections()).isZero();
    }

    /** Frames delivered during the handshake follow ready, without the ones the snapshot covers. */
    @Test
    void framesDeliveredDuringHandshake_areSentAfterReady_skippingThoseTheSnapshotCovers() throws Exception {
        when(notices.maxSeq(any())).thenReturn(4L);
        when(feed.currentVersion()).thenReturn(1700L);
        when(feed.snapshot()).thenAnswer(invocation -> {
            registry.deliver(added(1765L));
            registry.deliver(added(1766L));
            drain();
            return new FeedSnapshotFrame(VERSION, SNAPSHOT_JSON);
        });

        var emitter = buyer(null);
        drain();

        assertThat(emitter.frames).containsExactly(
                ":connected\n\n",
                snapshot("f1765.n4"),
                ready("f1765.n4", "1765", 4, false),
                "id:f1766.n4\nevent:live-added\ndata:{\"type\":\"live-added\",\"seq\":1766}\n\n");
    }

    // --- personal notices (PR D) ---

    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-12-13T18:00:00.123-07:00");

    private static PersonalNotice notice(UUID userId, long seq) {
        return new PersonalNotice(userId, UUID.randomUUID(), seq, "live-started", UUID.randomUUID(), CREATED_AT, false,
                Map.of("type", "live-started", "title", "Shoes"));
    }

    private RecordingEmitter connectAs(UUID userId, StreamRole role, String lastEventId) {
        return (RecordingEmitter) registry.connect(userId, role, lastEventId).orElseThrow();
    }

    /** The one {@code event: notification} frame of the emitter, split into its id and parsed data. */
    private record NoticeFrame(String id, JsonNode data) {}

    private NoticeFrame noticeFrame(String frame) throws Exception {
        var lines = frame.split("\n");
        assertThat(lines[1]).isEqualTo("event:notification");
        return new NoticeFrame(lines[0].substring("id:".length()),
                objectMapper.readTree(lines[2].substring("data:".length())));
    }

    private RealtimeConnectionRegistry.Connection connectionOf(UUID userId) {
        return registry.connections.stream().filter(c -> c.userId.equals(userId)).findFirst().orElseThrow();
    }

    @Test
    void deliverNotice_forAnotherUser_isNotSent_andDoesNotMoveTheCursor() throws Exception {
        var owner = UUID.randomUUID();
        var bystander = connectAs(UUID.randomUUID(), StreamRole.BUYER, "f1765.n7");

        registry.deliverNotice(notice(owner, 50L));
        registry.deliver(added(1766L));
        drain();

        assertThat(bystander.frames).hasSize(3);
        assertThat(bystander.frames.get(2)).startsWith("id:f1766.n7\nevent:live-added");
    }

    @Test
    void deliverNotice_reachesEveryConnectionOfTheUser_buyerAndSeller_withTheirOwnFeedVersion() throws Exception {
        var user = UUID.randomUUID();
        var buyer = connectAs(user, StreamRole.BUYER, "f1765.n7");
        var seller = connectAs(user, StreamRole.SELLER, "f0.n7");
        var notice = notice(user, 10L);

        registry.deliverNotice(notice);
        drain();

        var onBuyer = noticeFrame(buyer.frames.getLast());
        var onSeller = noticeFrame(seller.frames.getLast());
        assertThat(onBuyer.id()).isEqualTo("f1765.n10");
        assertThat(onSeller.id()).isEqualTo("f0.n10");
        assertThat(onBuyer.data()).isEqualTo(onSeller.data());
    }

    /** Contract 3.4: the envelope is NotificationResponse + seq, without userId. */
    @Test
    void deliverNotice_dataIsTheEnvelopeWithoutUserId() throws Exception {
        var user = UUID.randomUUID();
        var emitter = connectAs(user, StreamRole.SELLER, "f0.n1");
        var notice = notice(user, 10L);

        registry.deliverNotice(notice);
        drain();

        var data = noticeFrame(emitter.frames.getLast()).data();
        assertThat(data.fieldNames()).toIterable()
                .containsExactly("id", "seq", "type", "liveId", "createdAt", "isRead", "payload");
        assertThat(data.get("id").asText()).isEqualTo(notice.id().toString());
        assertThat(data.get("seq").asLong()).isEqualTo(10L);
        assertThat(data.get("type").asText()).isEqualTo("live-started");
        assertThat(data.get("liveId").asText()).isEqualTo(notice.liveId().toString());
        assertThat(OffsetDateTime.parse(data.get("createdAt").asText()).toInstant()).isEqualTo(CREATED_AT.toInstant());
        assertThat(data.get("isRead").asBoolean()).isFalse();
        assertThat(data.get("payload").get("title").asText()).isEqualTo("Shoes");
    }

    @Test
    void deliverNotice_withoutLive_writesNullLiveId() throws Exception {
        var user = UUID.randomUUID();
        var emitter = connectAs(user, StreamRole.BUYER, "f1765.n1");

        registry.deliverNotice(new PersonalNotice(user, UUID.randomUUID(), 2L, "cart-item-depleted", null, CREATED_AT,
                false, Map.of("type", "cart-item-depleted")));
        drain();

        assertThat(noticeFrame(emitter.frames.getLast()).data().get("liveId").isNull()).isTrue();
    }

    @Test
    void deliverNotice_cursorOnlyMovesForward_soALateLowerSeqKeepsTheHighestN() throws Exception {
        var user = UUID.randomUUID();
        var emitter = connectAs(user, StreamRole.BUYER, "f1765.n7");

        registry.deliverNotice(notice(user, 11L));
        registry.deliverNotice(notice(user, 10L)); // committed out of order: still delivered
        drain();

        assertThat(emitter.frames).hasSize(4);
        assertThat(noticeFrame(emitter.frames.get(2)).id()).isEqualTo("f1765.n11");
        assertThat(noticeFrame(emitter.frames.get(3)).id()).isEqualTo("f1765.n11");
        assertThat(connectionOf(user).noticeCursor()).isEqualTo(11L);
    }

    @Test
    void deliverNotice_arrivalOrderIsDeliveryOrder_alsoAgainstFeedFrames() throws Exception {
        var user = UUID.randomUUID();
        var emitter = connectAs(user, StreamRole.BUYER, "f1765.n0");
        var first = notice(user, 5L);
        var second = notice(user, 9L);

        registry.deliverNotice(first);
        registry.deliver(added(1766L));
        registry.deliverNotice(second);
        drain();

        assertThat(emitter.frames.subList(2, 5)).satisfiesExactly(
                a -> assertThat(a).startsWith("id:f1765.n5\nevent:notification").contains(first.id().toString()),
                b -> assertThat(b).startsWith("id:f1766.n5\nevent:live-added"),
                c -> assertThat(c).startsWith("id:f1766.n9\nevent:notification").contains(second.id().toString()));
    }

    /** The ready reflects the cursor of the handshake; a notice that arrived meanwhile advances n after it. */
    @Test
    void deliverNotice_arrivingDuringHandshake_isSentAfterReady() throws Exception {
        var user = UUID.randomUUID();
        when(notices.maxSeq(user)).thenReturn(4L);
        when(feed.currentVersion()).thenReturn(1700L);
        var during = notice(user, 12L);
        when(feed.snapshot()).thenAnswer(invocation -> {
            registry.deliverNotice(during);
            drain();
            return new FeedSnapshotFrame(VERSION, SNAPSHOT_JSON);
        });

        var emitter = connectAs(user, StreamRole.BUYER, null);
        drain();

        assertThat(emitter.frames).hasSize(4);
        assertThat(emitter.frames.subList(0, 3)).containsExactly(
                ":connected\n\n", snapshot("f1765.n4"), ready("f1765.n4", "1765", 4, false));
        assertThat(noticeFrame(emitter.frames.get(3)).id()).isEqualTo("f1765.n12");
    }

    /** R6: the cursor of a connection moves only with notices actually written to THAT connection. */
    @Test
    void deliverNotice_failedSend_doesNotAdvanceThatConnectionsCursor_norTheOthers() throws Exception {
        var user = UUID.randomUUID();
        var healthy = connectAs(user, StreamRole.BUYER, "f1765.n7");
        var dying = connectAs(user, StreamRole.SELLER, "f0.n7");
        var dyingConnection = registry.connections.stream()
                .filter(c -> c.role == StreamRole.SELLER).findFirst().orElseThrow();
        dying.failing = true;

        registry.deliverNotice(notice(user, 20L));
        drain();

        assertThat(dyingConnection.noticeCursor()).isEqualTo(7L);
        assertThat(registry.connections).doesNotContain(dyingConnection);
        assertThat(noticeFrame(healthy.frames.getLast()).id()).isEqualTo("f1765.n20");
        assertThat(meterRegistry.get("realtime.stream.send.failures").counter().count()).isEqualTo(1.0);
    }

    @Test
    void deliverNotice_afterTheExecutorIsShutDown_isDroppedQuietly() {
        executor.shutdownNow();

        registry.deliverNotice(notice(UUID.randomUUID(), 1L));
    }

    // --- per-user cap, heartbeat, failures ---

    // --- notification replay on reconnect (PR E, contract 3.5, D2/D3) ---

    private static PersonalNotice notice(UUID userId, long seq, UUID id) {
        return new PersonalNotice(userId, id, seq, "live-started", UUID.randomUUID(), CREATED_AT, false,
                Map.of("type", "live-started", "title", "Shoes"));
    }

    private void replay(UUID user, long afterSeq, boolean truncated, PersonalNotice... page) {
        when(notices.loadForReplay(user, afterSeq, REPLAY_LIMIT)).thenReturn(new ReplayPage(List.of(page), truncated));
    }

    /** After the snapshot and before ready, ascending; n is the highest seq sent, never below the cursor. */
    @Test
    void replay_isSentAfterTheSnapshotAndBeforeReady_andReadyCountsIt() throws Exception {
        var user = UUID.randomUUID();
        var overlap = notice(user, 8L);
        var first   = notice(user, 11L);
        var second  = notice(user, 12L);
        replay(user, 10L, false, overlap, first, second);

        var emitter = connectAs(user, StreamRole.BUYER, "f1700.n10");

        assertThat(emitter.frames).hasSize(6);
        assertThat(emitter.frames.get(1)).isEqualTo(snapshot("f1765.n10"));
        assertThat(noticeFrame(emitter.frames.get(2)).id()).isEqualTo("f1765.n10");
        assertThat(noticeFrame(emitter.frames.get(2)).data().get("id").asText()).isEqualTo(overlap.id().toString());
        assertThat(noticeFrame(emitter.frames.get(3)).id()).isEqualTo("f1765.n11");
        assertThat(noticeFrame(emitter.frames.get(4)).id()).isEqualTo("f1765.n12");
        assertThat(noticeFrame(emitter.frames.get(4)).data().get("id").asText()).isEqualTo(second.id().toString());
        assertThat(emitter.frames.get(5)).isEqualTo(ready("f1765.n12", "1765", 12, 3, false));
        assertThat(connectionOf(user).noticeCursor()).isEqualTo(12L);
        verify(notices).loadForReplay(user, 10L, REPLAY_LIMIT);
        verify(notices, never()).maxSeq(any());
    }

    @Test
    void replay_onlyOverlapRows_keepsTheCursorItReconnectedWith() throws Exception {
        var user = UUID.randomUUID();
        replay(user, 10L, false, notice(user, 9L), notice(user, 10L));

        var emitter = connectAs(user, StreamRole.BUYER, "f1765.n10");

        assertThat(emitter.frames).hasSize(4);
        assertThat(noticeFrame(emitter.frames.get(1)).id()).isEqualTo("f1765.n10");
        assertThat(emitter.frames.get(3)).isEqualTo(ready("f1765.n10", "1765", 10, 2, false));
    }

    /** D2: more than the limit after the cursor; the client reloads through REST. */
    @Test
    void replay_truncatedPage_isReportedInReady() {
        var user = UUID.randomUUID();
        replay(user, 3L, true, notice(user, 4L), notice(user, 5L));

        var emitter = connectAs(user, StreamRole.SELLER, "f0.n3");

        assertThat(emitter.frames).last().isEqualTo(ready("f0.n5", "null", 5, 2, true));
    }

    @Test
    void replay_reachesASellerToo_withF0() throws Exception {
        var user = UUID.randomUUID();
        replay(user, 3L, false, notice(user, 4L));

        var emitter = connectAs(user, StreamRole.SELLER, "f0.n3");

        assertThat(noticeFrame(emitter.frames.get(1)).id()).isEqualTo("f0.n4");
        assertThat(emitter.frames.get(2)).isEqualTo(ready("f0.n4", "null", 4, 1, false));
    }

    /** No n in the cursor: the history comes from REST, the cursor starts at the user's max seq. */
    @ParameterizedTest
    @ValueSource(strings = {"", "garbage", "1765"})
    void replay_isNotAttempted_withoutANoticeCursor(String lastEventId) {
        when(notices.maxSeq(any())).thenReturn(4L);

        buyer(lastEventId.isEmpty() ? null : lastEventId);

        verify(notices, never()).loadForReplay(any(), anyLong(), anyInt());
    }

    /** A live notice queued during the handshake that the replay already sent is not sent twice. */
    @Test
    void liveNoticeQueuedDuringTheHandshake_alsoInTheReplay_isSentOnce() throws Exception {
        var user = UUID.randomUUID();
        var both = notice(user, 11L);
        var liveOnly = notice(user, 12L);
        when(notices.loadForReplay(user, 10L, REPLAY_LIMIT)).thenAnswer(invocation -> {
            registry.deliverNotice(notice(user, 11L, both.id()));
            registry.deliverNotice(liveOnly);
            drain();
            return new ReplayPage(List.of(both), false);
        });

        var emitter = connectAs(user, StreamRole.BUYER, "f1765.n10");
        drain();

        assertThat(emitter.frames).hasSize(4);
        assertThat(noticeFrame(emitter.frames.get(1)).data().get("id").asText()).isEqualTo(both.id().toString());
        assertThat(emitter.frames.get(2)).isEqualTo(ready("f1765.n11", "1765", 11, 1, false));
        var last = noticeFrame(emitter.frames.get(3));
        assertThat(last.data().get("id").asText()).isEqualTo(liveOnly.id().toString());
        assertThat(last.id()).isEqualTo("f1765.n12");
    }

    /** The live publication of a replayed notice can also arrive after ready: still sent once. */
    @Test
    void liveNoticeArrivingAfterReady_alreadyReplayed_isNotSentAgain() throws Exception {
        var user = UUID.randomUUID();
        var replayed = notice(user, 11L);
        replay(user, 10L, false, replayed);
        var emitter = connectAs(user, StreamRole.BUYER, "f1765.n10");

        registry.deliverNotice(replayed);
        drain();

        assertThat(emitter.frames).hasSize(3);
        assertThat(emitter.frames).last().isEqualTo(ready("f1765.n11", "1765", 11, 1, false));
    }

    /** Contract 3.6: the replay is unreadable, so ready says truncated, keeps n and the stream stays open. */
    @Test
    void replayFails_sendsReadyTruncatedWithTheCursor_andTheConnectionKeepsFeedAndNotices() throws Exception {
        var user = UUID.randomUUID();
        when(notices.loadForReplay(user, 10L, REPLAY_LIMIT)).thenThrow(new DataAccessResourceFailureException("db down"));
        var emitter = connectAs(user, StreamRole.BUYER, "f1700.n10");

        registry.deliver(added(1766L));
        registry.deliverNotice(notice(user, 13L));
        drain();

        assertThat(emitter.frames).hasSize(5);
        assertThat(emitter.frames.get(1)).isEqualTo(snapshot("f1765.n10"));
        assertThat(emitter.frames.get(2)).isEqualTo(ready("f1765.n10", "1765", 10, 0, true));
        assertThat(emitter.frames.get(3)).startsWith("id:f1766.n10\nevent:live-added");
        assertThat(noticeFrame(emitter.frames.get(4)).id()).isEqualTo("f1766.n13");
        assertThat(emitter.completed).isFalse();
    }

    /** A replay write that fails drops the connection: nothing else, not even ready, is written. */
    @Test
    void replayWriteFails_dropsTheConnectionWithoutReady() {
        var user = UUID.randomUUID();
        when(notices.loadForReplay(user, 10L, REPLAY_LIMIT)).thenAnswer(invocation -> {
            registry.connections.forEach(c -> ((RecordingEmitter) c.emitter).failing = true);
            return new ReplayPage(List.of(notice(user, 11L)), false);
        });

        var emitter = connectAs(user, StreamRole.SELLER, "f0.n10");

        assertThat(emitter.frames).containsExactly(":connected\n\n");
        assertThat(registry.connections).isEmpty();
    }

    @Test
    void connect_overPerUserCap_isRejected_untilASlotIsReleased() {
        var user = UUID.randomUUID();
        var first = (RecordingEmitter) registry.connect(user, StreamRole.BUYER, "f1765.n0").orElseThrow();
        registry.connect(user, StreamRole.SELLER, "f0.n0").orElseThrow();

        assertThat(registry.connect(user, StreamRole.BUYER, "f1765.n0")).isEmpty();
        assertThat(registry.connect(UUID.randomUUID(), StreamRole.BUYER, "f1765.n0")).isPresent();

        first.completionCallbacks.forEach(Runnable::run);

        assertThat(registry.connect(user, StreamRole.BUYER, "f1765.n0")).isPresent();
    }

    @Test
    void ping_reachesBuyersAndSellers_andDropsDeadConnections() {
        var buyer  = buyer("f1765.n0");
        var seller = connect(StreamRole.SELLER, "f0.n0");
        var dead   = buyer("f1765.n0");
        dead.failing = true;

        registry.ping();

        assertThat(buyer.frames).last().isEqualTo(":ping\n\n");
        assertThat(seller.frames).last().isEqualTo(":ping\n\n");
        assertThat(connections()).isEqualTo(2.0);
        assertThat(meterRegistry.get("realtime.stream.send.failures").counter().count()).isEqualTo(1.0);
    }

    @Test
    void timeoutAndError_removeTheConnection() {
        var timedOut = buyer("f1765.n0");
        var errored  = connect(StreamRole.SELLER, "f0.n0");

        timedOut.timeoutCallbacks.forEach(Runnable::run);
        errored.errorCallbacks.forEach(callback -> callback.accept(new IOException("reset")));

        assertThat(connections()).isZero();
        assertThat(timedOut.completed).isTrue();
    }

    @Test
    void shutdown_completesEveryConnection() {
        var emitter = buyer("f1765.n0");

        registry.shutdown();

        assertThat(emitter.completed).isTrue();
        assertThat(connections()).isZero();
    }

    private double connections() {
        return meterRegistry.get("realtime.stream.connections").gauge().value();
    }

    /** Records every frame as SSE text instead of writing it; can be switched to fail like a dead socket. */
    static class RecordingEmitter extends SseEmitter {

        final List<String> frames = new ArrayList<>();
        final List<Runnable> completionCallbacks = new ArrayList<>();
        final List<Runnable> timeoutCallbacks    = new ArrayList<>();
        final List<Consumer<Throwable>> errorCallbacks = new ArrayList<>();
        volatile boolean failing;
        volatile boolean completed;

        @Override
        public synchronized void send(SseEventBuilder builder) throws IOException {
            if (failing) throw new IOException("Broken pipe");
            frames.add(builder.build().stream().map(part -> part.getData().toString()).collect(Collectors.joining()));
        }

        @Override
        public synchronized void onCompletion(Runnable callback) {
            completionCallbacks.add(callback);
        }

        @Override
        public synchronized void onTimeout(Runnable callback) {
            timeoutCallbacks.add(callback);
        }

        @Override
        public synchronized void onError(Consumer<Throwable> callback) {
            errorCallbacks.add(callback);
        }

        @Override
        public synchronized void complete() {
            completed = true;
        }
    }
}
