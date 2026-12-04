package com.livecomerce.store.api;

import com.livecomerce.shared.UserPrincipal;
import com.livecomerce.store.LoadStoreRatingPort;
import com.livecomerce.store.StoreCategoryPort;
import com.livecomerce.store.application.SlugAlreadyTakenException;
import com.livecomerce.store.application.StoreAlreadyExistsException;
import com.livecomerce.store.application.StoreNotFoundException;
import com.livecomerce.store.application.StoreCannotBeReopenedException;
import com.livecomerce.store.application.port.in.CloseStoreTemporarilyUseCase;
import com.livecomerce.store.application.port.in.CreateStoreUseCase;
import com.livecomerce.store.application.port.in.DeactivateStoreUseCase;
import com.livecomerce.store.application.port.in.GetStoreUseCase;
import com.livecomerce.store.application.port.in.ListStoresUseCase;
import com.livecomerce.store.application.port.in.ReactivateStoreUseCase;
import com.livecomerce.store.application.port.in.ReopenStoreUseCase;
import com.livecomerce.store.application.port.in.SetStoreCategoryUseCase;
import com.livecomerce.store.application.port.in.UnfollowStoreUseCase;
import com.livecomerce.store.application.port.in.UpdateStoreUseCase;
import com.livecomerce.store.application.port.in.FollowStoreUseCase;
import com.livecomerce.store.application.port.in.GetStoreFollowersUseCase;
import com.livecomerce.store.application.port.out.LoadStoreLiveStatusPort;
import com.livecomerce.store.application.port.out.LoadStoreRankPort;
import com.livecomerce.store.domain.Store;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SuppressWarnings("null")
@WebMvcTest(
        controllers = StoreController.class,
        excludeAutoConfiguration = {SecurityAutoConfiguration.class, SecurityFilterAutoConfiguration.class, OAuth2ClientAutoConfiguration.class, OAuth2ClientWebSecurityAutoConfiguration.class}
)
@Import(StoreControllerTest.SecurityResolverConfig.class)
class StoreControllerTest {

    @TestConfiguration
    static class SecurityResolverConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }

    @Autowired MockMvc mvc;

    @MockitoBean CreateStoreUseCase createStoreUseCase;
    @MockitoBean GetStoreUseCase getStoreUseCase;
    @MockitoBean UpdateStoreUseCase updateStoreUseCase;
    @MockitoBean DeactivateStoreUseCase deactivateStoreUseCase;
    @MockitoBean ReactivateStoreUseCase reactivateStoreUseCase;
    @MockitoBean CloseStoreTemporarilyUseCase closeStoreTemporarilyUseCase;
    @MockitoBean ReopenStoreUseCase reopenStoreUseCase;
    @MockitoBean ListStoresUseCase listStoresUseCase;
    @MockitoBean FollowStoreUseCase followStoreUseCase;
    @MockitoBean UnfollowStoreUseCase unfollowStoreUseCase;
    @MockitoBean GetStoreFollowersUseCase getStoreFollowersUseCase;
    @MockitoBean LoadStoreRatingPort loadStoreRatingPort;
    @MockitoBean LoadStoreRankPort loadStoreRankPort;
    @MockitoBean LoadStoreLiveStatusPort loadStoreLiveStatusPort;
    @MockitoBean StoreCategoryPort storeCategoryPort;
    @MockitoBean SetStoreCategoryUseCase setStoreCategoryUseCase;

    private static final UUID USER_ID = UUID.randomUUID();

    @BeforeEach
    void setUpPrincipal() {
        var principal = new UserPrincipal(
                USER_ID, "seller@test.com", "hash",
                List.of(new SimpleGrantedAuthority("ROLE_SELLER")), true
        );
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        lenient().when(loadStoreRatingPort.loadSummaries(any())).thenReturn(Map.of());
        lenient().when(loadStoreRankPort.loadRanks(any())).thenReturn(Map.of());
        lenient().when(getStoreFollowersUseCase.getFollowerCounts(any())).thenReturn(Map.of());
        lenient().when(loadStoreLiveStatusPort.loadActiveLiveIds(any())).thenReturn(Map.of());
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private static Store buildStore() {
        return Store.create(USER_ID, "Mi Tienda", "mi-tienda", "Descripción", null);
    }

    // --- POST /api/stores ---

    @Test
    void create_withValidRequest_returns201WithStore() throws Exception {
        when(createStoreUseCase.create(any())).thenReturn(buildStore());

        mvc.perform(post("/api/stores")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Mi Tienda","slug":"mi-tienda","description":"Descripción"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Mi Tienda"))
                .andExpect(jsonPath("$.slug").value("mi-tienda"));
    }

    @Test
    void create_whenUserAlreadyHasStore_returns409() throws Exception {
        when(createStoreUseCase.create(any())).thenThrow(new StoreAlreadyExistsException(USER_ID));

        mvc.perform(post("/api/stores")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Mi Tienda","slug":"mi-tienda"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/store-already-exists"));
    }

    @Test
    void create_whenSlugTaken_returns409() throws Exception {
        when(createStoreUseCase.create(any())).thenThrow(new SlugAlreadyTakenException("mi-tienda"));

        mvc.perform(post("/api/stores")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Mi Tienda","slug":"mi-tienda"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/slug-already-taken"));
    }

    @Test
    void create_withInvalidSlug_returns400() throws Exception {
        mvc.perform(post("/api/stores")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Mi Tienda","slug":"MI TIENDA con espacios"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void create_withMissingRequiredFields_returns400() throws Exception {
        mvc.perform(post("/api/stores")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").isArray());
    }

    // --- GET /api/stores/me ---

    @Test
    void getMyStore_whenStoreExists_returns200() throws Exception {
        when(getStoreUseCase.getByUserId(USER_ID)).thenReturn(buildStore());

        mvc.perform(get("/api/stores/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("mi-tienda"));
    }

    @Test
    void getMyStore_hasNoPlan_subscriptionsWereRemoved() throws Exception {
        when(getStoreUseCase.getByUserId(USER_ID)).thenReturn(buildStore());

        mvc.perform(get("/api/stores/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").doesNotExist());
    }

    // --- removed subscription endpoints ---

    @Test
    void changeMyPlan_endpointWasRemoved_returns404() throws Exception {
        mvc.perform(put("/api/stores/me/plan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plan\":\"PRO\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void listPlans_endpointWasRemoved_isJustAnUnknownStoreSlug() throws Exception {
        when(getStoreUseCase.getBySlug("plans")).thenThrow(new StoreNotFoundException("plans"));

        mvc.perform(get("/api/stores/plans"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/store-not-found"));
    }

    @Test
    void getMyStore_whenNotFound_returns404() throws Exception {
        when(getStoreUseCase.getByUserId(USER_ID)).thenThrow(new StoreNotFoundException(USER_ID.toString()));

        mvc.perform(get("/api/stores/me"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/store-not-found"));
    }

    // --- GET /api/stores/{slug} ---

    @Test
    void getBySlug_whenStoreExists_returns200() throws Exception {
        when(getStoreUseCase.getBySlug("mi-tienda")).thenReturn(buildStore());

        mvc.perform(get("/api/stores/mi-tienda"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mi Tienda"));
    }

    @Test
    void getBySlug_exposesTheStoreOwnersUserIdAsOwnerId() throws Exception {
        when(getStoreUseCase.getBySlug("mi-tienda")).thenReturn(buildStore());

        mvc.perform(get("/api/stores/mi-tienda"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerId").value(USER_ID.toString()));
    }

    @Test
    void listStores_eachCardExposesItsOwnerId() throws Exception {
        var otherOwner = UUID.randomUUID();
        var first = buildStore();
        var second = Store.create(otherOwner, "Otra", "otra", null, null);
        when(listStoresUseCase.listActive(any()))
                .thenReturn(new PageImpl<>(List.of(first, second), PageRequest.of(0, 20), 2));

        mvc.perform(get("/api/stores"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].ownerId").value(USER_ID.toString()))
                .andExpect(jsonPath("$.content[1].ownerId").value(otherOwner.toString()));
    }

    @Test
    void getBySlug_includesRankingPositionAndFollowerCount() throws Exception {
        var store = buildStore();
        when(getStoreUseCase.getBySlug("mi-tienda")).thenReturn(store);
        when(loadStoreRankPort.loadRanks(any())).thenReturn(Map.of(store.getId(), 5));
        when(getStoreFollowersUseCase.getFollowerCounts(any())).thenReturn(Map.of(store.getId(), 12L));

        mvc.perform(get("/api/stores/mi-tienda"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rankingPosition").value(5))
                .andExpect(jsonPath("$.followerCount").value(12));
    }

    @Test
    void getBySlug_whenStoreHasActiveLive_liveNowIsTrue() throws Exception {
        var store = buildStore();
        when(getStoreUseCase.getBySlug("mi-tienda")).thenReturn(store);
        when(loadStoreLiveStatusPort.loadActiveLiveIds(any())).thenReturn(Map.of(store.getId(), UUID.randomUUID()));

        mvc.perform(get("/api/stores/mi-tienda"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liveNow").value(true));
    }

    @Test
    void getBySlug_whenStoreHasNoActiveLive_liveNowIsFalse() throws Exception {
        var store = buildStore();
        when(getStoreUseCase.getBySlug("mi-tienda")).thenReturn(store);

        mvc.perform(get("/api/stores/mi-tienda"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liveNow").value(false));
    }

    @Test
    void getBySlug_whenLiveStatusPortThrows_liveNowDefaultsFalseInsteadOfPropagating() throws Exception {
        var store = buildStore();
        when(getStoreUseCase.getBySlug("mi-tienda")).thenReturn(store);
        when(loadStoreLiveStatusPort.loadActiveLiveIds(any())).thenThrow(new RuntimeException("store_live_status read failed"));

        mvc.perform(get("/api/stores/mi-tienda"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liveNow").value(false));
    }

    @Test
    void getBySlug_openStore_isOpenForSales() throws Exception {
        when(getStoreUseCase.getBySlug("mi-tienda")).thenReturn(buildStore());

        mvc.perform(get("/api/stores/mi-tienda"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openForSales").value(true))
                .andExpect(jsonPath("$.temporarilyClosed").value(false));
    }

    @Test
    void getBySlug_temporarilyClosedStore_returns200WithItsClosedState() throws Exception {
        var store = buildStore();
        store.closeTemporarily();
        when(getStoreUseCase.getBySlug("mi-tienda")).thenReturn(store);

        mvc.perform(get("/api/stores/mi-tienda"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mi Tienda"))
                .andExpect(jsonPath("$.openForSales").value(false))
                .andExpect(jsonPath("$.temporarilyClosed").value(true));
    }

    @Test
    void getBySlug_suspendedStore_is404StoreSuspended() throws Exception {
        when(getStoreUseCase.getBySlug("mi-tienda")).thenThrow(new com.livecomerce.store.application.StoreSuspendedException("mi-tienda"));

        mvc.perform(get("/api/stores/mi-tienda"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/store-suspended"))
                .andExpect(jsonPath("$.code").value("STORE_SUSPENDED"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void getBySlug_deactivatedStore_is404StoreDeactivated() throws Exception {
        when(getStoreUseCase.getBySlug("mi-tienda")).thenThrow(new com.livecomerce.store.application.StoreDeactivatedException("mi-tienda"));

        mvc.perform(get("/api/stores/mi-tienda"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/store-deactivated"))
                .andExpect(jsonPath("$.code").value("STORE_DEACTIVATED"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void getBySlug_unknownSlug_is404StoreNotFound() throws Exception {
        when(getStoreUseCase.getBySlug("no-existe")).thenThrow(new StoreNotFoundException("no-existe"));

        mvc.perform(get("/api/stores/no-existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/store-not-found"));
    }

    @Test
    void getBySlug_whenNotFound_returns404() throws Exception {
        when(getStoreUseCase.getBySlug("no-existe")).thenThrow(new StoreNotFoundException("no-existe"));

        mvc.perform(get("/api/stores/no-existe"))
                .andExpect(status().isNotFound());
    }

    // --- PATCH /api/stores/me/close ---

    @Test
    void close_whenSeller_returns204() throws Exception {
        doNothing().when(closeStoreTemporarilyUseCase).close(USER_ID);

        mvc.perform(patch("/api/stores/me/close"))
                .andExpect(status().isNoContent());
    }

    @Test
    void close_whenStoreNotFound_returns404() throws Exception {
        doThrow(new StoreNotFoundException(USER_ID.toString())).when(closeStoreTemporarilyUseCase).close(USER_ID);

        mvc.perform(patch("/api/stores/me/close"))
                .andExpect(status().isNotFound());
    }

    // --- PATCH /api/stores/me/reopen ---

    @Test
    void reopen_whenClosed_returns204() throws Exception {
        doNothing().when(reopenStoreUseCase).reopen(USER_ID);

        mvc.perform(patch("/api/stores/me/reopen"))
                .andExpect(status().isNoContent());
    }

    @Test
    void reopen_whenSuspended_returns409() throws Exception {
        doThrow(new StoreCannotBeReopenedException()).when(reopenStoreUseCase).reopen(USER_ID);

        mvc.perform(patch("/api/stores/me/reopen"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/store-cannot-be-reopened"));
    }
}
