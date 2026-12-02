package com.livecomerce.seller.api;

import com.livecomerce.seller.application.SellerNotFoundException;
import com.livecomerce.seller.application.port.in.GetSellerProfileUseCase;
import com.livecomerce.seller.application.query.SellerProfileView;
import com.livecomerce.shared.UserPrincipal;
import com.livecomerce.shared.api.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SuppressWarnings("null")
@WebMvcTest(
        controllers = SellerProfileController.class,
        excludeAutoConfiguration = {SecurityAutoConfiguration.class, SecurityFilterAutoConfiguration.class,
                OAuth2ClientAutoConfiguration.class, OAuth2ClientWebSecurityAutoConfiguration.class}
)
@Import({GlobalExceptionHandler.class, SellerProfileControllerTest.SecurityResolverConfig.class})
class SellerProfileControllerTest {

    @TestConfiguration
    static class SecurityResolverConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }

    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID VIEWER_ID = UUID.randomUUID();
    private static final int FIELD_COUNT = 11;

    @Autowired MockMvc mvc;

    @MockitoBean GetSellerProfileUseCase getSellerProfileUseCase;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getProfile_returnsTheFullContract() throws Exception {
        when(getSellerProfileUseCase.getProfile(SELLER_ID, null)).thenReturn(new SellerProfileView(
                SELLER_ID, "jane-doe", "https://cdn/avatar.png", "Guadalajara", 12L, 4.6, 37L,
                new SellerProfileView.StoreRef("jane-shop", "Jane Shop", false), 120L, false,
                Map.of(1, 0L, 2, 1L, 3, 2L, 4, 9L, 5, 25L)));

        mvc.perform(get("/api/sellers/{sellerId}/profile", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sellerId").value(SELLER_ID.toString()))
                .andExpect(jsonPath("$.displayName").value("jane-doe"))
                .andExpect(jsonPath("$.avatarUrl").value("https://cdn/avatar.png"))
                .andExpect(jsonPath("$.city").value("Guadalajara"))
                .andExpect(jsonPath("$.livesCount").value(12))
                .andExpect(jsonPath("$.averageRating").value(4.6))
                .andExpect(jsonPath("$.reviewCount").value(37))
                .andExpect(jsonPath("$.store.slug").value("jane-shop"))
                .andExpect(jsonPath("$.store.name").value("Jane Shop"))
                .andExpect(jsonPath("$.store.openForSales").value(false))
                .andExpect(jsonPath("$.store.length()").value(3))
                .andExpect(jsonPath("$.followersCount").value(120))
                .andExpect(jsonPath("$.isFollowing").value(false))
                .andExpect(jsonPath("$.ratingBreakdown['1']").value(0))
                .andExpect(jsonPath("$.ratingBreakdown['2']").value(1))
                .andExpect(jsonPath("$.ratingBreakdown['3']").value(2))
                .andExpect(jsonPath("$.ratingBreakdown['4']").value(9))
                .andExpect(jsonPath("$.ratingBreakdown['5']").value(25))
                .andExpect(jsonPath("$.ratingBreakdown.length()").value(5))
                .andExpect(jsonPath("$.length()").value(FIELD_COUNT));
    }

    @Test
    void getProfile_authenticatedViewer_isPassedToTheUseCase() throws Exception {
        var principal = new UserPrincipal(VIEWER_ID, "buyer@test.com", "hash",
                List.of(new SimpleGrantedAuthority("ROLE_BUYER")), true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        when(getSellerProfileUseCase.getProfile(SELLER_ID, VIEWER_ID)).thenReturn(new SellerProfileView(
                SELLER_ID, "jane-doe", null, null, 0L, null, 0L, null, 1L, true,
                Map.of(1, 0L, 2, 0L, 3, 0L, 4, 0L, 5, 0L)));

        mvc.perform(get("/api/sellers/{sellerId}/profile", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isFollowing").value(true))
                .andExpect(jsonPath("$.followersCount").value(1));
    }

    @Test
    void getProfile_unknownFields_areExplicitNulls() throws Exception {
        when(getSellerProfileUseCase.getProfile(SELLER_ID, null)).thenReturn(new SellerProfileView(
                SELLER_ID, "jane-doe", null, null, null, null, 0L, null, null, null, null));

        mvc.perform(get("/api/sellers/{sellerId}/profile", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.store").value(nullValue()))
                .andExpect(jsonPath("$.city").value(nullValue()))
                .andExpect(jsonPath("$.livesCount").value(nullValue()))
                .andExpect(jsonPath("$.averageRating").value(nullValue()))
                .andExpect(jsonPath("$.reviewCount").value(0))
                .andExpect(jsonPath("$.followersCount").value(nullValue()))
                .andExpect(jsonPath("$.isFollowing").value(nullValue()))
                .andExpect(jsonPath("$.ratingBreakdown").value(nullValue()))
                .andExpect(jsonPath("$.length()").value(FIELD_COUNT));
    }

    @Test
    void getProfile_unknownSeller_is404ProblemDetail() throws Exception {
        when(getSellerProfileUseCase.getProfile(SELLER_ID, null)).thenThrow(new SellerNotFoundException(SELLER_ID));

        mvc.perform(get("/api/sellers/{sellerId}/profile", SELLER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/seller-not-found"))
                .andExpect(jsonPath("$.status").value(404));
    }
}
