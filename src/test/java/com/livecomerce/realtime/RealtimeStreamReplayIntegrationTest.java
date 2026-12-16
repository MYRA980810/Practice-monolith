package com.livecomerce.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.livecomerce.notification.application.NotificationCreator;
import com.livecomerce.testsupport.PostgresTestcontainer;
import com.livecomerce.testsupport.RedisTestcontainer;
import com.livecomerce.testsupport.SqsListenersNotStarted;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * The unified stream end to end (contract WU4, 3.4–3.6; plan section 4 verification scenarios):
 * real HTTP server, Bearer authentication, Flyway-migrated PostgreSQL and Redis Pub/Sub. Live notices
 * travel the production path (save → after-commit publish → Redis → registry → SSE); reconnects
 * send the last {@code id:} seen as {@code Last-Event-ID}. The SSE body is read as it streams.
 *
 * <p>The replay limit is lowered to {@value #REPLAY_LIMIT} so truncation needs few rows. Nothing runs
 * in a test transaction: users (and their notifications, by cascade) are deleted after each test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, RedisTestcontainer.class, SqsListenersNotStarted.class})
@TestPropertySource(properties = {
        "realtime.stream.replay-limit=" + RealtimeStreamReplayIntegrationTest.REPLAY_LIMIT,
        // Graceful shutdown would wait its whole timeout for the streams still open on the server.
        "server.shutdown=immediate"
})
class RealtimeStreamReplayIntegrationTest {

    static final int REPLAY_LIMIT = 3;
    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    @LocalServerPort int port;
    @Value("${jwt.secret}") String jwtSecret;

    @Autowired NotificationCreator notificationCreator;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired JdbcTemplate        jdbc;
    @Autowired DataSource          dataSource;
    @Autowired ObjectMapper        objectMapper;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<UUID> users = new ArrayList<>();
    private final List<SseClient> clients = new ArrayList<>();

    @AfterEach
    void closeStreamsAndDeleteUsers() {
        clients.forEach(SseClient::close);
        users.forEach(user -> jdbc.update("DELETE FROM users WHERE id = ?", user));
    }

    /** First connection of each role: BUYER gets the feed and its own notice, SELLER only its own notice. */
    @Test
    void buyerGetsTheFeedAndItsOwnNotice_sellerGetsOnlyItsOwnNotice() throws Exception {
        var buyer  = seedUser("BUYER");
        var seller = seedUser("SELLER");
        var buyerStream  = open(buyer, null);
        var sellerStream = open(seller, null);

        var snapshot = buyerStream.next();
        assertThat(snapshot.event()).isEqualTo("snapshot");
        var buyerReady = buyerStream.next();
        assertThat(buyerReady.event()).isEqualTo("ready");
        assertThat(buyerReady.data().get("feedVersion").isNumber()).isTrue();
        assertThat(buyerReady.data().get("notificationCursor").asLong()).isZero();
        assertThat(buyerReady.data().get("replayed").asInt()).isZero();
        assertThat(buyerReady.data().get("truncated").asBoolean()).isFalse();
        var sellerReady = sellerStream.next();
        assertThat(sellerReady.event()).isEqualTo("ready");
        assertThat(sellerReady.id()).isEqualTo("f0.n0");
        assertThat(sellerReady.data().get("feedVersion").isNull()).isTrue();

        var forBuyer  = createNotice(buyer, "live-started");
        var forSeller = createNotice(seller, "order-confirmed");

        var onBuyer = buyerStream.next();
        assertThat(onBuyer.event()).isEqualTo("notification");
        assertThat(onBuyer.data().get("id").asText()).isEqualTo(forBuyer.toString());
        assertThat(onBuyer.data().has("userId")).isFalse();
        long buyerSeq = onBuyer.data().get("seq").asLong();
        assertThat(onBuyer.id()).isEqualTo(feedPart(buyerReady.id()) + ".n" + buyerSeq);
        var onSeller = sellerStream.next();
        assertThat(onSeller.event()).isEqualTo("notification");
        assertThat(onSeller.data().get("id").asText()).isEqualTo(forSeller.toString());
        assertThat(onSeller.id()).isEqualTo("f0.n" + onSeller.data().get("seq").asLong());

        buyerStream.assertNothingMoreWithin(Duration.ofMillis(500));
        sellerStream.assertNothingMoreWithin(Duration.ofMillis(500));
    }

    /** Reconnecting with the last id seen recovers what was missed, ascending, each notification once. */
    @Test
    void reconnectWithTheLastIdSeen_replaysTheMissedNotices_beforeReady() throws Exception {
        var buyer = seedUser("BUYER");
        var first = open(buyer, null);
        first.next(); // snapshot
        first.next(); // ready
        var seen = createNotice(buyer, "live-started");
        var live = first.next();
        assertThat(live.data().get("id").asText()).isEqualTo(seen.toString());
        first.close();

        var missedOne = createNotice(buyer, "live-cancelled");
        var missedTwo = createNotice(buyer, "cart-item-depleted");
        var second = open(buyer, live.id());

        var frames = second.nextUntilReady();
        var replayed = frames.subList(0, frames.size() - 1);
        assertThat(replayed).allSatisfy(frame -> assertThat(frame.event()).isEqualTo("notification"));
        assertThat(ids(replayed)).containsExactly(seen, missedOne, missedTwo).doesNotHaveDuplicates();
        assertThat(seqs(replayed)).isSorted();
        var ready = frames.getLast();
        long highest = seqs(replayed).getLast();
        assertThat(ready.data().get("replayed").asInt()).isEqualTo(3);
        assertThat(ready.data().get("truncated").asBoolean()).isFalse();
        assertThat(ready.data().get("notificationCursor").asLong()).isEqualTo(highest);
        assertThat(ready.id()).isEqualTo("f" + ready.data().get("feedVersion").asLong() + ".n" + highest);

        // Reconnecting at that cursor replays nothing new: only the overlap window comes back.
        second.close();
        var third = open(buyer, ready.id());
        var again = third.nextUntilReady();
        assertThat(again.getLast().data().get("notificationCursor").asLong()).isEqualTo(highest);
        assertThat(ids(again.subList(0, again.size() - 1))).doesNotHaveDuplicates()
                .allMatch(id -> List.of(seen, missedOne, missedTwo).contains(id));
    }

    /**
     * R6 end to end: a notification with a lower seq commits after a higher one the client already
     * received live; the replay on reconnect (cursor = the higher seq) still delivers it.
     */
    @Test
    void notificationCommittedAfterAHigherSeqTheClientSaw_isRecoveredOnReconnect() throws Exception {
        var seller = seedUser("SELLER");
        var stream = open(seller, null);
        stream.next(); // ready

        try (var slow = dataSource.getConnection()) {
            slow.setAutoCommit(false);
            var lower = insertUncommitted(slow, seller);
            var higher = createNotice(seller, "order-confirmed");
            var live = stream.next();
            assertThat(live.data().get("id").asText()).isEqualTo(higher.toString());
            stream.close();
            slow.commit();

            var frames = open(seller, live.id()).nextUntilReady();

            assertThat(ids(frames.subList(0, frames.size() - 1))).containsExactly(lower, higher);
            assertThat(frames.getLast().data().get("notificationCursor").asLong())
                    .isEqualTo(live.data().get("seq").asLong());
        }
    }

    /** D2: more missed notifications than the limit; the oldest are replayed and ready says truncated. */
    @Test
    void moreMissedNoticesThanTheLimit_replaysTheOldest_andReadyIsTruncated() throws Exception {
        var seller = seedUser("SELLER");
        var first = open(seller, null);
        var ready = first.next();
        first.close();
        var missed = new ArrayList<UUID>();
        for (int i = 0; i < REPLAY_LIMIT + 1; i++) {
            missed.add(createNotice(seller, "live-no-show"));
        }

        var frames = open(seller, ready.id()).nextUntilReady();

        assertThat(ids(frames.subList(0, frames.size() - 1))).containsExactlyElementsOf(missed.subList(0, REPLAY_LIMIT));
        var last = frames.getLast();
        assertThat(last.data().get("replayed").asInt()).isEqualTo(REPLAY_LIMIT);
        assertThat(last.data().get("truncated").asBoolean()).isTrue();
        assertThat(last.data().get("notificationCursor").asLong()).isEqualTo(seqs(frames.subList(0, REPLAY_LIMIT)).getLast());
    }

    // --- helpers ---

    private UUID seedUser(String role) {
        var id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, role, first_name, last_name)
                VALUES (?, ?, 'hash', ?, 'Test', 'User')
                """, id, "realtime-replay-" + id + "@test.com", role);
        users.add(id);
        return id;
    }

    /** Through the production path: committed, then published live after the commit. */
    private UUID createNotice(UUID userId, String type) {
        return transactionTemplate.execute(status ->
                notificationCreator.create(userId, type, null, Map.of("type", type)).getId());
    }

    private static UUID insertUncommitted(java.sql.Connection connection, UUID userId) throws SQLException {
        var id = UUID.randomUUID();
        try (var statement = connection.prepareStatement("""
                INSERT INTO notifications (id, user_id, type, payload, created_at)
                VALUES (?, ?, 'live-no-show', '{"type":"live-no-show"}'::jsonb, now())
                """)) {
            statement.setObject(1, id);
            statement.setObject(2, userId);
            statement.executeUpdate();
        }
        return id;
    }

    private String bearer(UUID userId) {
        var role = jdbc.queryForObject("SELECT role FROM users WHERE id = ?", String.class, userId);
        var now = new Date();
        return Jwts.builder()
                .subject(userId.toString())
                .claims(Map.of("contact", "realtime-replay-" + userId + "@test.com", "role", role))
                .issuedAt(now)
                .expiration(new Date(now.getTime() + 600_000))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    private SseClient open(UUID userId, String lastEventId) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/stream"))
                .header("Accept", "text/event-stream")
                .header("Authorization", "Bearer " + bearer(userId));
        if (lastEventId != null) request.header("Last-Event-ID", lastEventId);
        var response = http.send(request.GET().build(), HttpResponse.BodyHandlers.ofInputStream());
        assertThat(response.statusCode()).isEqualTo(200);
        var client = new SseClient(response.body(), objectMapper);
        clients.add(client);
        return client;
    }

    private static String feedPart(String cursor) {
        return cursor.substring(0, cursor.indexOf(".n"));
    }

    private static List<UUID> ids(List<Frame> frames) {
        return frames.stream().map(frame -> UUID.fromString(frame.data().get("id").asText())).toList();
    }

    private static List<Long> seqs(List<Frame> frames) {
        return frames.stream().map(frame -> frame.data().get("seq").asLong()).toList();
    }

    record Frame(String id, String event, JsonNode data) {}

    /** Reads SSE frames on its own thread; comments ({@code :connected}, {@code : ping}) are skipped. */
    static final class SseClient {

        private final InputStream body;
        private final BlockingQueue<Frame> frames = new LinkedBlockingQueue<>();

        SseClient(InputStream body, ObjectMapper objectMapper) {
            this.body = body;
            Thread.ofVirtual().start(() -> {
                try (var reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8))) {
                    String id = null, event = null;
                    var data = new StringBuilder();
                    for (String line; (line = reader.readLine()) != null; ) {
                        if (line.isEmpty()) {
                            if (event != null) frames.add(new Frame(id, event, objectMapper.readTree(data.toString())));
                            id = null;
                            event = null;
                            data.setLength(0);
                        } else if (line.startsWith("id:")) {
                            id = line.substring(3);
                        } else if (line.startsWith("event:")) {
                            event = line.substring(6);
                        } else if (line.startsWith("data:")) {
                            data.append(line.substring(5));
                        }
                    }
                } catch (IOException ignored) {
                    // Closed by the test.
                }
            });
        }

        Frame next() throws InterruptedException {
            var frame = frames.poll(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (frame == null) fail("No SSE frame within " + TIMEOUT);
            return frame;
        }

        /** Every frame up to and including {@code ready}. */
        List<Frame> nextUntilReady() throws InterruptedException {
            var read = new ArrayList<Frame>();
            Frame frame;
            do {
                frame = next();
                if (!"snapshot".equals(frame.event())) read.add(frame);
            } while (!"ready".equals(frame.event()));
            return read;
        }

        void assertNothingMoreWithin(Duration wait) throws InterruptedException {
            assertThat(frames.poll(wait.toMillis(), TimeUnit.MILLISECONDS)).isNull();
        }

        void close() {
            try {
                body.close();
            } catch (IOException ignored) {
                // Already closed.
            }
        }
    }
}
