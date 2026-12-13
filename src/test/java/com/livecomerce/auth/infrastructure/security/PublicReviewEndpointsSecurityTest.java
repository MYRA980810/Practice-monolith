package com.livecomerce.auth.infrastructure.security;

import com.livecomerce.realtime.StreamTicketPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The seller and store review listings are public reads against the real security filter
 * chain; only GET is opened, not other methods on the same paths.
 */
@WebMvcTest(
        controllers = PublicReviewEndpointsSecurityTest.StandInControllers.class,
        excludeAutoConfiguration = {
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class
        }
)
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, PublicReviewEndpointsSecurityTest.StandInControllers.class})
@TestPropertySource(properties = {
        "app.frontend-url=http://localhost:3000",
        "jwt.secret=livecomerce-secret-key-change-this-in-production-min-32chars",
        "jwt.expiration-ms=900000",
        "jwt.refresh-expiration-ms=2592000000"
})
class PublicReviewEndpointsSecurityTest {

    /** Stand-ins for the review endpoints, so only the security behaviour is under test. */
    @RestController
    static class StandInControllers {
        @GetMapping("/api/sellers/{sellerId}/reviews")
        String sellerReviews(@PathVariable UUID sellerId) {
            return "ok";
        }

        @PostMapping("/api/sellers/{sellerId}/reviews")
        String postSellerReviews(@PathVariable UUID sellerId) {
            return "ok";
        }

        @GetMapping("/api/stores/{storeId}/reviews")
        String storeReviews(@PathVariable UUID storeId) {
            return "ok";
        }
    }

    @Autowired MockMvc mvc;

    @MockitoBean StreamTicketPort                           streamTicketPort;
    @MockitoBean JwtService                                 jwtService;
    @MockitoBean UserDetailsAdapter                         userDetailsAdapter;
    @MockitoBean GoogleOAuth2SuccessHandler                 googleOAuth2SuccessHandler;
    @MockitoBean CookieOAuth2AuthorizationRequestRepository authorizationRequestRepository;
    @MockitoBean ClientRegistrationRepository               clientRegistrationRepository;

    @Test
    void sellerReviews_arePublic() throws Exception {
        mvc.perform(get("/api/sellers/{sellerId}/reviews", UUID.randomUUID()))
                .andExpect(status().isOk());
    }

    @Test
    void storeReviews_arePublic() throws Exception {
        mvc.perform(get("/api/stores/{storeId}/reviews", UUID.randomUUID()))
                .andExpect(status().isOk());
    }

    @Test
    void nonGetOnSellerReviews_requiresAuthentication() throws Exception {
        mvc.perform(post("/api/sellers/{sellerId}/reviews", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }
}
