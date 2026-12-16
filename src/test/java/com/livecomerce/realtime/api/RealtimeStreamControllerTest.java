package com.livecomerce.realtime.api;

import com.livecomerce.auth.infrastructure.security.ProductionSecurityTestConfig;
import com.livecomerce.realtime.FeedSnapshotFrame;
import com.livecomerce.realtime.FeedSnapshotSource;
import com.livecomerce.realtime.NotificationCursorSource;
import com.livecomerce.realtime.StreamTicketPort;
import com.livecomerce.shared.UserPrincipal;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /api/stream} against the production security filter chain and method security.
 * Ticket and Bearer authentication of this path (incl. expired Bearer and reused ticket) are also
 * covered with a stand-in controller in {@code StreamTicketSecurityTest}.
 */
@SuppressWarnings("null")
@WebMvcTest(
        controllers = RealtimeStreamController.class,
        excludeAutoConfiguration = {
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class
        }
)
@Import({ProductionSecurityTestConfig.class, RealtimeConnectionRegistry.class,
        RealtimeStreamControllerTest.MetricsConfig.class})
@TestPropertySource(properties = {
        "app.frontend-url=http://localhost:3000",
        "realtime.stream.max-connections-per-user=1"
})
class RealtimeStreamControllerTest {

    @TestConfiguration
    static class MetricsConfig {
        @Bean
        MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }

    private static final String STREAM = "/api/stream";
    private static final String SNAPSHOT_JSON = "{\"version\":7,\"cards\":[],\"counts\":[]}";

    @Autowired MockMvc          mvc;
    @Autowired StreamTicketPort streamTicketPort;

    @MockitoBean FeedSnapshotSource       feed;
    @MockitoBean NotificationCursorSource notices;

    /** A fresh user per call: connections stay open across tests (the context is shared). */
    private static RequestPostProcessor as(String... authorities) {
        var principal = new UserPrincipal(UUID.randomUUID(), "user@test.com", "hash",
                Arrays.stream(authorities).<GrantedAuthority>map(SimpleGrantedAuthority::new).toList(), true);
        return authentication(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    @Test
    void buyer_getsAnEventStreamWithAntiBufferingHeaders_snapshotAndReady() throws Exception {
        when(feed.currentVersion()).thenReturn(7L);
        when(feed.snapshot()).thenReturn(new FeedSnapshotFrame(7L, SNAPSHOT_JSON));
        when(notices.loadForReplay(any(), eq(3L), anyInt()))
                .thenReturn(new NotificationCursorSource.ReplayPage(List.of(), false));

        var result = mvc.perform(get(STREAM).accept(MediaType.TEXT_EVENT_STREAM)
                        .header("Last-Event-ID", "f6.n3")
                        .with(as("ROLE_BUYER")))
                .andExpect(request().asyncStarted())
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(header().string("Cache-Control", "no-cache, no-transform"))
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).isEqualTo(
                ":connected\n\n"
                        + "id:f7.n3\nevent:snapshot\ndata:" + SNAPSHOT_JSON + "\n\n"
                        + "id:f7.n3\nevent:ready\ndata:{\"feedVersion\":7,\"notificationCursor\":3,"
                        + "\"replayed\":0,\"truncated\":false}\n\n");
    }

    @Test
    void seller_getsAnEventStreamWithoutTheFeed() throws Exception {
        when(notices.maxSeq(org.mockito.ArgumentMatchers.any())).thenReturn(12L);

        var result = mvc.perform(get(STREAM).accept(MediaType.TEXT_EVENT_STREAM).with(as("ROLE_SELLER")))
                .andExpect(request().asyncStarted())
                .andExpect(status().isOk())
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).isEqualTo(
                ":connected\n\nid:f0.n12\nevent:ready\ndata:{\"feedVersion\":null,\"notificationCursor\":12,"
                        + "\"replayed\":0,\"truncated\":false}\n\n");
        verifyNoInteractions(feed);
    }

    /** The SSE client sends Accept: text/event-stream; the 403 is still a ProblemDetail, raised before any emitter. */
    @Test
    void principalWithoutBuyerOrSellerRole_isRejectedWith403BeforeTheStreamStarts() throws Exception {
        mvc.perform(get(STREAM).accept(MediaType.TEXT_EVENT_STREAM).with(as("ROLE_ADMIN")))
                .andExpect(request().asyncNotStarted())
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        verifyNoInteractions(feed, notices);
    }

    @Test
    void unauthenticated_isRejectedWith401() throws Exception {
        mvc.perform(get(STREAM).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncNotStarted())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(feed, notices);
    }

    @Test
    void reusedTicket_isRejectedWith401TicketInvalid() throws Exception {
        when(streamTicketPort.consume("used")).thenReturn(Optional.empty());

        mvc.perform(get(STREAM).accept(MediaType.TEXT_EVENT_STREAM).header("X-Stream-Ticket", "used"))
                .andExpect(request().asyncNotStarted())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TICKET_INVALID"));
    }

    @Test
    void overPerUserConnectionCap_isRejectedWith429() throws Exception {
        var seller = as("ROLE_SELLER");
        mvc.perform(get(STREAM).header("Last-Event-ID", "f0.n0").with(seller))
                .andExpect(request().asyncStarted());

        mvc.perform(get(STREAM).header("Last-Event-ID", "f0.n0").with(seller))
                .andExpect(request().asyncNotStarted())
                .andExpect(status().isTooManyRequests());
    }
}
