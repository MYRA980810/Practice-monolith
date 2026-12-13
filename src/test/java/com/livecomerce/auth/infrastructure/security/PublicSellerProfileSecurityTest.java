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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The seller public profile is a public read against the real security filter chain; only GET on
 * that exact path is opened, not other methods nor sibling paths under the seller.
 */
@WebMvcTest(
        controllers = PublicSellerProfileSecurityTest.StandInControllers.class,
        excludeAutoConfiguration = {
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class
        }
)
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, PublicSellerProfileSecurityTest.StandInControllers.class})
@TestPropertySource(properties = {
        "app.frontend-url=http://localhost:3000",
        "jwt.secret=livecomerce-secret-key-change-this-in-production-min-32chars",
        "jwt.expiration-ms=900000",
        "jwt.refresh-expiration-ms=2592000000"
})
class PublicSellerProfileSecurityTest {

    /** Stand-ins, so only the security behaviour is under test. */
    @RestController
    static class StandInControllers {
        @GetMapping("/api/sellers/{sellerId}/profile")
        String profile(@PathVariable UUID sellerId) {
            return "ok";
        }

        @PutMapping("/api/sellers/{sellerId}/profile")
        String putProfile(@PathVariable UUID sellerId) {
            return "ok";
        }

        @GetMapping("/api/sellers/{sellerId}/profile/private")
        String nested(@PathVariable UUID sellerId) {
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
    void sellerProfile_isPublic() throws Exception {
        mvc.perform(get("/api/sellers/{sellerId}/profile", UUID.randomUUID()))
                .andExpect(status().isOk());
    }

    @Test
    void nonGetOnSellerProfile_requiresAuthentication() throws Exception {
        mvc.perform(put("/api/sellers/{sellerId}/profile", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void pathsBelowSellerProfile_requireAuthentication() throws Exception {
        mvc.perform(get("/api/sellers/{sellerId}/profile/private", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }
}
