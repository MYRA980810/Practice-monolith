package com.livecomerce.auth.infrastructure.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Browsers hide response headers from cross-origin JS unless they're listed in
 * Access-Control-Expose-Headers: the frontend reads {@code X-Feed-Version} from
 * GET /api/lives/active to know which live-feed events to apply.
 * The SSE stream has its own, narrower configuration: the browser opens it directly with a
 * single-use {@code X-Stream-Ticket} instead of a Bearer token.
 */
class SecurityConfigCorsTest {

    private static final String STREAM = "/api/lives/feed/stream";
    private static final String UNIFIED_STREAM = "/api/stream";

    private static CorsConfiguration configFor(String path, String feedStreamOrigins) {
        var securityConfig = new SecurityConfig(null, null, null, null, null, null);
        ReflectionTestUtils.setField(securityConfig, "frontendUrl", "http://localhost:3000");
        ReflectionTestUtils.setField(securityConfig, "feedStreamAllowedOriginPatterns", feedStreamOrigins);
        return securityConfig.corsConfigurationSource()
                .getCorsConfiguration(new MockHttpServletRequest("GET", path));
    }

    @Test
    void corsConfiguration_exposesAuthorizationAndFeedVersionHeaders() {
        var config = configFor("/api/lives/active", "https://livecomerce.app");

        assertThat(config).isNotNull();
        assertThat(config.getExposedHeaders()).contains("Authorization", "X-Feed-Version");
        assertThat(config.getAllowedOrigins()).containsExactly("http://localhost:3000");
        assertThat(config.getAllowCredentials()).isTrue();
    }

    /** Not CORS-safelisted: without it browser code can't read the back-off of a 503 AUTH_STORE_UNAVAILABLE. */
    @Test
    void globalConfiguration_exposesRetryAfter() {
        var config = configFor("/api/lives/active", "https://livecomerce.app");

        assertThat(config).isNotNull();
        assertThat(config.getExposedHeaders()).contains("Retry-After");
    }

    /** The deprecated store-follow endpoints announce their seller successor in these headers. */
    @Test
    void globalConfiguration_exposesDeprecationAndLink() {
        var config = configFor("/api/stores/" + java.util.UUID.randomUUID() + "/follow", "https://livecomerce.app");

        assertThat(config).isNotNull();
        assertThat(config.getExposedHeaders()).contains("Deprecation", "Link");
    }

    @Test
    void globalConfiguration_doesNotAllowTheStreamTicketHeader() {
        var config = configFor("/api/lives/active", "https://livecomerce.app");

        assertThat(config).isNotNull();
        assertThat(config.getAllowedHeaders()).doesNotContain("X-Stream-Ticket");
    }

    /** The SSE client sends the ticket and, on reconnect, its last seq in Last-Event-ID (CORS-preflighted). */
    @ParameterizedTest
    @ValueSource(strings = {STREAM, UNIFIED_STREAM})
    void streamConfiguration_allowsTicketAndLastEventIdOnGet_cachedFor600s_withoutCredentials(String path) {
        var config = configFor(path, "https://livecomerce.app");

        assertThat(config).isNotNull();
        assertThat(config.checkHeaders(List.of("X-Stream-Ticket", "Last-Event-ID")))
                .containsExactlyInAnyOrder("X-Stream-Ticket", "Last-Event-ID");
        assertThat(config.getAllowedMethods()).containsExactly("GET");
        assertThat(config.getMaxAge()).isEqualTo(600L);
        assertThat(config.getAllowCredentials()).isNotEqualTo(Boolean.TRUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {STREAM, UNIFIED_STREAM})
    void streamConfiguration_matchesConfiguredOriginsAndVercelPreviewPatterns(String path) {
        var config = configFor(path, " https://livecomerce.app , https://livecomerce-web-*-acme.vercel.app ");

        assertThat(config).isNotNull();
        assertThat(config.checkOrigin("https://livecomerce.app")).isEqualTo("https://livecomerce.app");
        assertThat(config.checkOrigin("https://livecomerce-web-abc123-acme.vercel.app"))
                .isEqualTo("https://livecomerce-web-abc123-acme.vercel.app");
        assertThat(config.checkOrigin("https://livecomerce-web-abc123-other.vercel.app")).isNull();
        assertThat(config.checkOrigin("http://localhost:3000")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {STREAM, UNIFIED_STREAM})
    void streamConfiguration_withNoConfiguredOrigins_allowsNoCrossOriginRequest(String path) {
        var config = configFor(path, "");

        assertThat(config).isNotNull();
        assertThat(config.checkOrigin("http://localhost:3000")).isNull();
        assertThat(config.checkOrigin("https://livecomerce.app")).isNull();
    }

    /** The ticket endpoint is called server-to-server with the Bearer: the global configuration. */
    @Test
    void ticketEndpoint_usesTheGlobalConfiguration() {
        var config = configFor("/api/stream/ticket", "https://livecomerce.app");

        assertThat(config).isNotNull();
        assertThat(config.getAllowedOrigins()).containsExactly("http://localhost:3000");
        assertThat(config.getAllowedHeaders()).doesNotContain("X-Stream-Ticket");
    }
}
