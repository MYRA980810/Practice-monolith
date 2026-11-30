package com.livecomerce.seller.api;

import com.livecomerce.seller.SellerFollowApi;
import com.livecomerce.seller.application.SellerNotFoundException;
import com.livecomerce.seller.application.port.in.ListSellerFollowsUseCase;
import com.livecomerce.seller.application.query.FollowedSellerView;
import com.livecomerce.seller.application.query.FollowerView;
import com.livecomerce.seller.domain.CannotFollowSelfException;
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
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SuppressWarnings("null")
@WebMvcTest(
        controllers = SellerFollowController.class,
        excludeAutoConfiguration = {SecurityAutoConfiguration.class, SecurityFilterAutoConfiguration.class,
                OAuth2ClientAutoConfiguration.class, OAuth2ClientWebSecurityAutoConfiguration.class}
)
@Import({GlobalExceptionHandler.class, SellerFollowControllerTest.SecurityResolverConfig.class})
class SellerFollowControllerTest {

    @TestConfiguration
    static class SecurityResolverConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }

    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID BUYER_ID  = UUID.randomUUID();
    private static final OffsetDateTime AT = OffsetDateTime.parse("2026-11-28T10:00:00Z");

    @Autowired MockMvc mvc;

    @MockitoBean SellerFollowApi          sellerFollowApi;
    @MockitoBean ListSellerFollowsUseCase listSellerFollowsUseCase;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void loginAsBuyer() {
        login(BUYER_ID, "ROLE_BUYER");
    }

    private void loginAsSellerOwner() {
        login(SELLER_ID, "ROLE_SELLER");
    }

    private void login(UUID userId, String role) {
        var principal = new UserPrincipal(userId, "user@test.com", "hash",
                List.of(new SimpleGrantedAuthority(role)), true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    // ── POST/DELETE /follow ─────────────────────────────────────────────────

    @Test
    void follow_returns204() throws Exception {
        loginAsBuyer();

        mvc.perform(post("/api/sellers/{sellerId}/follow", SELLER_ID))
                .andExpect(status().isNoContent());

        verify(sellerFollowApi).follow(BUYER_ID, SELLER_ID);
    }

    @Test
    void follow_unknownSeller_is404WithCode() throws Exception {
        loginAsBuyer();
        doThrow(new SellerNotFoundException(SELLER_ID)).when(sellerFollowApi).follow(BUYER_ID, SELLER_ID);

        mvc.perform(post("/api/sellers/{sellerId}/follow", SELLER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SELLER_NOT_FOUND"));
    }

    @Test
    void follow_self_is422WithCode() throws Exception {
        loginAsBuyer();
        doThrow(new CannotFollowSelfException()).when(sellerFollowApi).follow(BUYER_ID, SELLER_ID);

        mvc.perform(post("/api/sellers/{sellerId}/follow", SELLER_ID))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CANNOT_FOLLOW_SELF"))
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/cannot-follow-self"));
    }

    @Test
    void unfollow_returns204() throws Exception {
        loginAsBuyer();

        mvc.perform(delete("/api/sellers/{sellerId}/follow", SELLER_ID))
                .andExpect(status().isNoContent());

        verify(sellerFollowApi).unfollow(BUYER_ID, SELLER_ID);
    }

    // ── GET /followers/count, /following ────────────────────────────────────

    @Test
    void followerCount_returnsCount() throws Exception {
        when(sellerFollowApi.countFollowers(SELLER_ID)).thenReturn(42L);

        mvc.perform(get("/api/sellers/{sellerId}/followers/count", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.followerCount").value(42))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void following_whenFollowing_returnsTrue() throws Exception {
        loginAsBuyer();
        when(sellerFollowApi.isFollowing(BUYER_ID, SELLER_ID)).thenReturn(true);

        mvc.perform(get("/api/sellers/{sellerId}/following", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.following").value(true));
    }

    @Test
    void following_anonymous_returnsFalseWithoutLookup() throws Exception {
        mvc.perform(get("/api/sellers/{sellerId}/following", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.following").value(false));

        verify(sellerFollowApi, never()).isFollowing(any(), any());
    }

    // ── GET /followers (paginated) ──────────────────────────────────────────

    @Test
    void followers_owner_returnsPageOfFollowerCards() throws Exception {
        loginAsSellerOwner();
        var pageable = PageRequest.of(0, 20);
        when(listSellerFollowsUseCase.listFollowers(eq(SELLER_ID), any(Pageable.class))).thenReturn(new PageImpl<>(
                List.of(new FollowerView(BUYER_ID, "Bob", null, AT)), pageable, 1));

        mvc.perform(get("/api/sellers/{sellerId}/followers", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].userId").value(BUYER_ID.toString()))
                .andExpect(jsonPath("$.content[0].displayName").value("Bob"))
                .andExpect(jsonPath("$.content[0].avatarUrl").value(nullValue()))
                .andExpect(jsonPath("$.content[0].followedAt").exists())
                .andExpect(jsonPath("$.content[0].length()").value(4))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void followers_anotherSeller_is403WithCode() throws Exception {
        login(UUID.randomUUID(), "ROLE_SELLER");

        mvc.perform(get("/api/sellers/{sellerId}/followers", SELLER_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FOLLOWERS_LIST_FORBIDDEN"));

        verify(listSellerFollowsUseCase, never()).listFollowers(any(), any());
    }

    @Test
    void followers_buyer_is403WithCode() throws Exception {
        loginAsBuyer();

        mvc.perform(get("/api/sellers/{sellerId}/followers", SELLER_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FOLLOWERS_LIST_FORBIDDEN"));

        verify(listSellerFollowsUseCase, never()).listFollowers(any(), any());
    }

    /** Same id as the seller but without the SELLER role (e.g. a stale token): still forbidden. */
    @Test
    void followers_sameIdWithoutSellerRole_is403() throws Exception {
        login(SELLER_ID, "ROLE_BUYER");

        mvc.perform(get("/api/sellers/{sellerId}/followers", SELLER_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FOLLOWERS_LIST_FORBIDDEN"));
    }

    /** SecurityConfig already answers 401 first (see SellerFollowPermitAllTest); this is the fallback. */
    @Test
    void followers_anonymous_is403WithoutLookup() throws Exception {
        mvc.perform(get("/api/sellers/{sellerId}/followers", SELLER_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FOLLOWERS_LIST_FORBIDDEN"));

        verify(listSellerFollowsUseCase, never()).listFollowers(any(), any());
    }

    @Test
    void followers_ownerNoLongerActive_is404() throws Exception {
        loginAsSellerOwner();
        when(listSellerFollowsUseCase.listFollowers(eq(SELLER_ID), any(Pageable.class)))
                .thenThrow(new SellerNotFoundException(SELLER_ID));

        mvc.perform(get("/api/sellers/{sellerId}/followers", SELLER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SELLER_NOT_FOUND"));
    }

    @Test
    void followers_pageSizeIsCapped() throws Exception {
        loginAsSellerOwner();
        when(listSellerFollowsUseCase.listFollowers(eq(SELLER_ID), any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(List.of(), inv.getArgument(1), 0));

        mvc.perform(get("/api/sellers/{sellerId}/followers", SELLER_ID).param("size", "1000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));
    }

    // ── GET /api/buyer/followed-sellers ─────────────────────────────────────

    @Test
    void followedSellers_returnsThePrincipalsSellers() throws Exception {
        loginAsBuyer();
        var pageable = PageRequest.of(0, 20);
        when(listSellerFollowsUseCase.listFollowedSellers(eq(BUYER_ID), any(Pageable.class))).thenReturn(new PageImpl<>(
                List.of(new FollowedSellerView(SELLER_ID, "Jane", "https://a/j.png", AT)), pageable, 1));

        mvc.perform(get("/api/buyer/followed-sellers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sellerId").value(SELLER_ID.toString()))
                .andExpect(jsonPath("$.content[0].displayName").value("Jane"))
                .andExpect(jsonPath("$.content[0].avatarUrl").value("https://a/j.png"))
                .andExpect(jsonPath("$.content[0].followedAt").exists())
                .andExpect(jsonPath("$.content[0].length()").value(4));
    }
}
