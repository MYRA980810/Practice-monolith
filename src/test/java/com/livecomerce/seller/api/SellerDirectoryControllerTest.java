package com.livecomerce.seller.api;

import com.livecomerce.auth.infrastructure.security.ProductionSecurityTestConfig;
import com.livecomerce.seller.application.port.in.GetSellerProfileUseCase;
import com.livecomerce.seller.application.port.in.SearchSellersUseCase;
import com.livecomerce.seller.application.query.SellerDirectoryCardView;
import com.livecomerce.seller.application.query.SellerDirectoryCardView.StoreRef;
import com.livecomerce.seller.application.query.SellerProfileView;
import com.livecomerce.shared.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /api/sellers} against the production security filter chain and method security:
 * BUYER only (SELLER 403, anonymous 401), while the public seller profile under the same prefix
 * stays permitAll.
 */
@SuppressWarnings("null")
@WebMvcTest(
        controllers = {SellerDirectoryController.class, SellerProfileController.class},
        excludeAutoConfiguration = {
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class
        }
)
@Import(ProductionSecurityTestConfig.class)
@TestPropertySource(properties = "app.frontend-url=http://localhost:3000")
class SellerDirectoryControllerTest {

    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID LIVE_ID   = UUID.randomUUID();

    @Autowired MockMvc mvc;

    @MockitoBean SearchSellersUseCase    searchSellersUseCase;
    @MockitoBean GetSellerProfileUseCase getSellerProfileUseCase;

    @BeforeEach
    void stubEmptyDirectory() {
        when(searchSellersUseCase.search(any(), any()))
                .thenAnswer(inv -> Page.empty(inv.getArgument(1, Pageable.class)));
    }

    private static RequestPostProcessor as(String... authorities) {
        var principal = new UserPrincipal(UUID.randomUUID(), "user@test.com", "hash",
                Arrays.stream(authorities).<GrantedAuthority>map(SimpleGrantedAuthority::new).toList(), true);
        return authentication(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    // --- security ---

    @Test
    void buyer_gets200() throws Exception {
        mvc.perform(get("/api/sellers").with(as("ROLE_BUYER"))).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ROLE_SELLER", "ROLE_ADMIN"})
    void otherRoles_get403_withoutSearching(String role) throws Exception {
        mvc.perform(get("/api/sellers").with(as(role))).andExpect(status().isForbidden());

        verifyNoInteractions(searchSellersUseCase);
    }

    @Test
    void anonymous_gets401_withoutSearching() throws Exception {
        mvc.perform(get("/api/sellers")).andExpect(status().isUnauthorized());

        verifyNoInteractions(searchSellersUseCase);
    }

    @Test
    void thePublicSellerProfile_isStillPermitAll() throws Exception {
        when(getSellerProfileUseCase.getProfile(eq(SELLER_ID), isNull())).thenReturn(new SellerProfileView(
                SELLER_ID, "Jane", null, null, 0L, null, 0L, null, 0L, false, Map.of()));

        mvc.perform(get("/api/sellers/{sellerId}/profile", SELLER_ID)).andExpect(status().isOk());
    }

    // --- contract ---

    @Test
    void returnsTheStandardPage_withEveryCardField() throws Exception {
        doReturn(new PageImpl<>(List.of(
                new SellerDirectoryCardView(SELLER_ID, "Jane", "https://cdn/jane.png", 4.67, 3, 120L, LIVE_ID,
                        new StoreRef("jane-shop", "Jane Shop")),
                new SellerDirectoryCardView(UUID.randomUUID(), "Bob", null, null, 0, null, null, null)),
                PageRequest.of(0, 20), 2)).when(searchSellersUseCase).search(any(), any());

        mvc.perform(get("/api/sellers").with(as("ROLE_BUYER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].sellerId").value(SELLER_ID.toString()))
                .andExpect(jsonPath("$.content[0].displayName").value("Jane"))
                .andExpect(jsonPath("$.content[0].avatarUrl").value("https://cdn/jane.png"))
                .andExpect(jsonPath("$.content[0].averageRating").value(4.67))
                .andExpect(jsonPath("$.content[0].reviewCount").value(3))
                .andExpect(jsonPath("$.content[0].followersCount").value(120))
                .andExpect(jsonPath("$.content[0].live.isLive").value(true))
                .andExpect(jsonPath("$.content[0].live.liveId").value(LIVE_ID.toString()))
                .andExpect(jsonPath("$.content[0].store.slug").value("jane-shop"))
                .andExpect(jsonPath("$.content[0].store.name").value("Jane Shop"))
                // absent values are explicit nulls, and "live" is always an object
                .andExpect(jsonPath("$.content[1].averageRating").value(nullValue()))
                .andExpect(jsonPath("$.content[1].followersCount").value(nullValue()))
                .andExpect(jsonPath("$.content[1].store").value(nullValue()))
                .andExpect(jsonPath("$.content[1].live.isLive").value(false))
                .andExpect(jsonPath("$.content[1].live.liveId").value(nullValue()));
    }

    @Test
    void passesTheRawQuery_forTheServiceToNormalize() throws Exception {
        mvc.perform(get("/api/sellers").param("q", " José ").with(as("ROLE_BUYER"))).andExpect(status().isOk());

        verify(searchSellersUseCase).search(eq(" José "), any());
    }

    @Test
    void withoutQuery_searchesWithNoFilter() throws Exception {
        mvc.perform(get("/api/sellers").with(as("ROLE_BUYER"))).andExpect(status().isOk());

        verify(searchSellersUseCase).search(isNull(), any());
    }

    @Test
    void queryLongerThan100Characters_is400() throws Exception {
        mvc.perform(get("/api/sellers").param("q", "a".repeat(101)).with(as("ROLE_BUYER")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(searchSellersUseCase);
    }

    @Test
    void query100CharactersLong_isAccepted() throws Exception {
        mvc.perform(get("/api/sellers").param("q", "a".repeat(100)).with(as("ROLE_BUYER")))
                .andExpect(status().isOk());
    }

    @Test
    void defaultsToPage0OfSize20() throws Exception {
        mvc.perform(get("/api/sellers").with(as("ROLE_BUYER"))).andExpect(status().isOk());

        assertThat(searchedPage()).isEqualTo(PageRequest.of(0, 20));
    }

    @Test
    void sizeAbove100_isClampedTo100_andTheClientSortIsDropped() throws Exception {
        mvc.perform(get("/api/sellers").param("page", "2").param("size", "500").param("sort", "displayName,asc")
                        .with(as("ROLE_BUYER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));

        assertThat(searchedPage()).isEqualTo(PageRequest.of(2, 100));
    }

    private Pageable searchedPage() {
        var captor = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(searchSellersUseCase).search(any(), captor.capture());
        return captor.getValue();
    }
}
