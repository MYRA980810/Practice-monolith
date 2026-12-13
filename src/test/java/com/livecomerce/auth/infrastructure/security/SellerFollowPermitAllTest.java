package com.livecomerce.auth.infrastructure.security;

import com.livecomerce.seller.SellerFollowApi;
import com.livecomerce.seller.api.SellerFollowController;
import com.livecomerce.seller.application.port.in.ListSellerFollowsUseCase;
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

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /api/sellers/{id}/followers/count and GET /api/sellers/{id}/following must be reachable
 * without a JWT (the seller profile is public), like their store counterparts in
 * {@link StoreFollowerPermitAllTest}. Everything else in the follow API still requires a login.
 */
@SuppressWarnings("null")
@WebMvcTest(
        controllers = SellerFollowController.class,
        excludeAutoConfiguration = {
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class
        }
)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "app.frontend-url=http://localhost:3000",
        "jwt.secret=livecomerce-secret-key-change-this-in-production-min-32chars",
        "jwt.expiration-ms=900000",
        "jwt.refresh-expiration-ms=2592000000"
})
class SellerFollowPermitAllTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean JwtService                                 jwtService;
    @MockitoBean UserDetailsAdapter                         userDetailsAdapter;
    @MockitoBean GoogleOAuth2SuccessHandler                 googleOAuth2SuccessHandler;
    @MockitoBean CookieOAuth2AuthorizationRequestRepository authorizationRequestRepository;
    @MockitoBean RestAuthenticationEntryPoint               restAuthenticationEntryPoint;
    @MockitoBean ClientRegistrationRepository               clientRegistrationRepository;
    @MockitoBean com.livecomerce.realtime.StreamTicketPort      streamTicketPort;

    @MockitoBean SellerFollowApi          sellerFollowApi;
    @MockitoBean ListSellerFollowsUseCase listSellerFollowsUseCase;

    private static final UUID SELLER_ID = UUID.randomUUID();

    @Test
    void followerCount_withNoJwt_isNotRejectedWith401() throws Exception {
        when(sellerFollowApi.countFollowers(SELLER_ID)).thenReturn(3L);

        mvc.perform(get("/api/sellers/{sellerId}/followers/count", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.followerCount").value(3));
    }

    @Test
    void isFollowing_withNoJwt_isNotRejectedWith401_andReturnsFalse() throws Exception {
        mvc.perform(get("/api/sellers/{sellerId}/following", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.following").value(false));

        verify(sellerFollowApi, never()).isFollowing(any(), any());
    }

    @Test
    void followersList_withNoJwt_isNotPermitted() throws Exception {
        mvc.perform(get("/api/sellers/{sellerId}/followers", SELLER_ID));

        verify(listSellerFollowsUseCase, never()).listFollowers(any(), any());
    }

    @Test
    void follow_withNoJwt_isNotPermitted() throws Exception {
        mvc.perform(post("/api/sellers/{sellerId}/follow", SELLER_ID));

        verify(sellerFollowApi, never()).follow(any(), any());
    }
}
