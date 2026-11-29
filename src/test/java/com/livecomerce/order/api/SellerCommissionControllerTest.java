package com.livecomerce.order.api;

import com.livecomerce.order.application.port.in.GetSellerCommissionUseCase;
import com.livecomerce.order.application.port.in.GetSellerCommissionUseCase.ChannelCommission;
import com.livecomerce.order.application.port.in.GetSellerCommissionUseCase.SellerCommission;
import com.livecomerce.order.domain.SalesChannel;
import com.livecomerce.shared.UserPrincipal;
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
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/seller/commission. Method security is enabled so @PreAuthorize is enforced. */
@SuppressWarnings("null")
@WebMvcTest(
        controllers = SellerCommissionController.class,
        excludeAutoConfiguration = {SecurityAutoConfiguration.class, SecurityFilterAutoConfiguration.class, OAuth2ClientAutoConfiguration.class, OAuth2ClientWebSecurityAutoConfiguration.class}
)
@Import(SellerCommissionControllerTest.SecurityResolverConfig.class)
class SellerCommissionControllerTest {

    @TestConfiguration
    @EnableMethodSecurity
    static class SecurityResolverConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }

    @Autowired MockMvc mvc;

    @MockitoBean GetSellerCommissionUseCase getSellerCommissionUseCase;

    private static final UUID USER_ID = UUID.randomUUID();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String role) {
        var principal = new UserPrincipal(
                USER_ID, "user@test.com", "hash",
                List.of(new SimpleGrantedAuthority(role)), true
        );
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @Test
    void seller_getsTheirOwnCommissionPerChannel() throws Exception {
        authenticateAs("ROLE_SELLER");
        when(getSellerCommissionUseCase.getCommission(USER_ID)).thenReturn(new SellerCommission(
                "MXN", 90,
                new ChannelCommission(SalesChannel.LIVE, new BigDecimal("0.05"), new BigDecimal("45000.00"),
                        new BigDecimal("15000.00"), new BigDecimal("50000"), new BigDecimal("0.03")),
                new ChannelCommission(SalesChannel.STORE, new BigDecimal("0.055"), new BigDecimal("150000.00"),
                        new BigDecimal("50000.00"), null, null)));

        mvc.perform(get("/api/seller/commission"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("MXN"))
                .andExpect(jsonPath("$.windowDays").value(90))
                .andExpect(jsonPath("$.live.channel").value("LIVE"))
                .andExpect(jsonPath("$.live.rate").value(0.05))
                .andExpect(jsonPath("$.live.gmv90d").value(45000.00))
                .andExpect(jsonPath("$.live.monthlyAverageGmv").value(15000.00))
                .andExpect(jsonPath("$.live.nextTierThreshold").value(50000))
                .andExpect(jsonPath("$.live.nextTierRate").value(0.03))
                .andExpect(jsonPath("$.store.channel").value("STORE"))
                .andExpect(jsonPath("$.store.rate").value(0.055))
                .andExpect(jsonPath("$.store.nextTierThreshold").isEmpty())
                .andExpect(jsonPath("$.store.nextTierRate").isEmpty());

        // Always the caller's own data: the seller id comes from the principal, never the request.
        verify(getSellerCommissionUseCase).getCommission(USER_ID);
    }

    @Test
    void buyer_isForbidden() throws Exception {
        authenticateAs("ROLE_BUYER");

        mvc.perform(get("/api/seller/commission"))
                .andExpect(status().isForbidden());

        verify(getSellerCommissionUseCase, never()).getCommission(any());
    }

    @Test
    void admin_isForbidden() throws Exception {
        authenticateAs("ROLE_ADMIN");

        mvc.perform(get("/api/seller/commission"))
                .andExpect(status().isForbidden());

        verify(getSellerCommissionUseCase, never()).getCommission(any());
    }
}
