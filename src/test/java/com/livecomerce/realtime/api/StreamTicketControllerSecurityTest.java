package com.livecomerce.realtime.api;

import com.livecomerce.auth.infrastructure.security.ProductionSecurityTestConfig;
import com.livecomerce.realtime.StreamTicketStoreUnavailableException;
import com.livecomerce.realtime.application.port.in.IssueStreamTicketUseCase;
import com.livecomerce.shared.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Arrays;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code POST /api/stream/ticket} against the production security filter chain and method
 * security: BUYER and SELLER get a ticket, any other principal 403, no credentials 401, and a
 * ticket-store outage is a 503 with {@code Retry-After}, never a credential error.
 */
@SuppressWarnings("null")
@WebMvcTest(
        controllers = StreamTicketController.class,
        excludeAutoConfiguration = {
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class
        }
)
@Import(ProductionSecurityTestConfig.class)
@TestPropertySource(properties = "app.frontend-url=http://localhost:3000")
class StreamTicketControllerSecurityTest {

    private static final String TICKET = "/api/stream/ticket";

    @Autowired MockMvc mvc;

    @MockitoBean IssueStreamTicketUseCase issueStreamTicketUseCase;

    private static UserPrincipal principal(UUID userId, String... authorities) {
        return new UserPrincipal(userId, "user@test.com", "hash",
                Arrays.stream(authorities).<GrantedAuthority>map(SimpleGrantedAuthority::new).toList(), true);
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor as(UserPrincipal principal) {
        return authentication(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ROLE_BUYER", "ROLE_SELLER"})
    void buyerOrSeller_getsATicketForThemselves_notCacheable(String role) throws Exception {
        var userId = UUID.randomUUID();
        when(issueStreamTicketUseCase.issue(userId))
                .thenReturn(new IssueStreamTicketUseCase.IssuedStreamTicket("opaque-ticket", 30_000L));

        mvc.perform(post(TICKET).with(as(principal(userId, role))))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.ticket").value("opaque-ticket"))
                .andExpect(jsonPath("$.expiresInMs").value(30_000));

        verify(issueStreamTicketUseCase).issue(userId);
    }

    @Test
    void principalWithoutBuyerOrSellerRole_returns403ProblemWithoutIssuing() throws Exception {
        mvc.perform(post(TICKET).with(as(principal(UUID.randomUUID()))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        verifyNoInteractions(issueStreamTicketUseCase);
    }

    @Test
    void unauthenticated_returns401WithoutIssuing() throws Exception {
        mvc.perform(post(TICKET))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(issueStreamTicketUseCase);
    }

    /** The X-Stream-Ticket header is not a credential for the ticket endpoint itself. */
    @Test
    void ticketHeaderOnTheTicketEndpoint_isNotACredential() throws Exception {
        mvc.perform(post(TICKET).header("X-Stream-Ticket", "some-ticket"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(issueStreamTicketUseCase);
    }

    @Test
    void onlyPostIsMapped() throws Exception {
        mvc.perform(get(TICKET).with(as(principal(UUID.randomUUID(), "ROLE_BUYER"))))
                .andExpect(status().isMethodNotAllowed());

        verifyNoInteractions(issueStreamTicketUseCase);
    }

    @Test
    void ticketStoreUnavailable_returns503TicketStoreUnavailableWithRetryAfter() throws Exception {
        when(issueStreamTicketUseCase.issue(any()))
                .thenThrow(new StreamTicketStoreUnavailableException("down", new RuntimeException("redis")));

        mvc.perform(post(TICKET).with(as(principal(UUID.randomUUID(), "ROLE_SELLER"))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "5"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.code").value("TICKET_STORE_UNAVAILABLE"))
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/ticket-store-unavailable"))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }
}
