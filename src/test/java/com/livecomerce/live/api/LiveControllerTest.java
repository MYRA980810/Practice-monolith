package com.livecomerce.live.api;

import com.livecomerce.live.LoadSellerCardsPort;
import com.livecomerce.live.LoadSellerCardsPort.SellerCard;
import com.livecomerce.live.LoadSellerNamesPort;
import com.livecomerce.live.LoadStoreOwnerPort;
import com.livecomerce.live.application.LiveFeedCardAssembler;
import com.livecomerce.live.application.port.in.*;
import com.livecomerce.live.application.port.out.LiveFeedPort;
import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.live.application.port.out.ViewerCountPort;
import com.livecomerce.live.domain.CategoryNotAvailableException;
import com.livecomerce.live.domain.Live;
import com.livecomerce.live.domain.LiveStatus;
import com.livecomerce.shared.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SuppressWarnings("null")
@WebMvcTest(
        controllers = LiveController.class,
        excludeAutoConfiguration = {
                SecurityAutoConfiguration.class,
                SecurityFilterAutoConfiguration.class,
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class
        }
)
@Import({LiveControllerTest.SecurityResolverConfig.class, LiveFeedCardAssembler.class})
class LiveControllerTest {

    @TestConfiguration
    @EnableMethodSecurity
    static class SecurityResolverConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }

    @Autowired MockMvc mvc;

    @MockitoBean CreateLiveUseCase createLiveUseCase;
    @MockitoBean StartLiveUseCase startLiveUseCase;
    @MockitoBean EndLiveUseCase endLiveUseCase;
    @MockitoBean CancelLiveUseCase cancelLiveUseCase;
    @MockitoBean ChangeLiveCategoryUseCase changeLiveCategoryUseCase;
    @MockitoBean RecordViewerHeartbeatUseCase recordViewerHeartbeatUseCase;
    @MockitoBean ListUpcomingLivesUseCase listUpcomingLivesUseCase;
    @MockitoBean LoadLivePort loadLivePort;
    @MockitoBean LiveFeedPort liveFeedPort;
    @MockitoBean ViewerCountPort viewerCountPort;
    @MockitoBean LoadStoreOwnerPort loadStoreOwnerPort;
    @MockitoBean LoadSellerNamesPort loadSellerNamesPort;
    @MockitoBean LoadSellerCardsPort loadSellerCardsPort;

    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID LIVE_ID   = UUID.randomUUID();
    private static final UUID STORE_ID  = UUID.randomUUID();
    private static final UUID CATEGORY_ID = UUID.randomUUID();

    @BeforeEach
    void setUpPrincipal() {
        setPrincipal(SELLER_ID, "ROLE_SELLER");
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    /** The lives feed (listings and chips-bar counts) is BUYER-only. */
    private void asBuyer() {
        setPrincipal(UUID.randomUUID(), "ROLE_BUYER");
    }

    private void setPrincipal(UUID userId, String role) {
        var principal = new UserPrincipal(
                userId, "seller@test.com", "hash",
                List.of(new SimpleGrantedAuthority(role)), true
        );
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private static Live buildLive() {
        return Live.create(SELLER_ID, "Test Live", null, null, 60);
    }

    private static Live buildLiveWithCategory(UUID categoryId, java.time.Instant scheduledAt) {
        return Live.create(SELLER_ID, "Category Live", null, scheduledAt, 60, categoryId);
    }

    private static Live buildScheduledLive(java.time.Instant scheduledAt) {
        return Live.create(SELLER_ID, "Upcoming Live", null, scheduledAt, 60);
    }

    // --- POST /api/lives ---

    @Test
    void createLive_withValidRequest_returns201() throws Exception {
        when(createLiveUseCase.createLive(any())).thenReturn(buildLive());

        mvc.perform(post("/api/lives")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "My Test Live",
                                  "thumbnailUrl": "https://cdn.example.com/thumb.jpg",
                                  "categoryId": "%s"
                                }
                                """.formatted(CATEGORY_ID)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Test Live"))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.sellerId").value(SELLER_ID.toString()))
                .andExpect(jsonPath("$.storeId").doesNotExist())
                .andExpect(jsonPath("$.liveContext").doesNotExist());

        var captor = org.mockito.ArgumentCaptor.forClass(CreateLiveUseCase.CreateLiveCommand.class);
        verify(createLiveUseCase).createLive(captor.capture());
        org.assertj.core.api.Assertions.assertThat(captor.getValue().sellerId()).isEqualTo(SELLER_ID);
    }

    @Test
    void createLive_withLegacyContextAndStoreIdFields_ignoresThemAndReturns201() throws Exception {
        // Old clients may still send context/storeId: every live now belongs to the seller,
        // so those fields are ignored instead of rejected.
        when(createLiveUseCase.createLive(any())).thenReturn(buildLive());

        mvc.perform(post("/api/lives")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "context": "STORE",
                                  "storeId": "%s",
                                  "title": "My Test Live",
                                  "thumbnailUrl": "https://cdn.example.com/thumb.jpg",
                                  "categoryId": "%s"
                                }
                                """.formatted(STORE_ID, CATEGORY_ID)))
                .andExpect(status().isCreated());
    }

    @Test
    void createLive_withMissingTitle_returns400() throws Exception {
        mvc.perform(post("/api/lives")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"thumbnailUrl": "https://cdn.example.com/thumb.jpg", "categoryId": "%s"}
                                """.formatted(CATEGORY_ID)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createLive_withMissingThumbnailUrl_returns400() throws Exception {
        mvc.perform(post("/api/lives")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "My Test Live", "categoryId": "%s"}
                                """.formatted(CATEGORY_ID)))
                .andExpect(status().isBadRequest());
    }

    // --- POST /api/lives/{id}/start ---

    @Test
    void startLive_withoutBody_returns200() throws Exception {
        when(startLiveUseCase.startLive(any())).thenReturn(buildLive());

        mvc.perform(post("/api/lives/{id}/start", LIVE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.live.sellerId").value(SELLER_ID.toString()));

        var captor = ArgumentCaptor.forClass(StartLiveUseCase.StartLiveCommand.class);
        verify(startLiveUseCase).startLive(captor.capture());
        assertThat(captor.getValue().liveId()).isEqualTo(LIVE_ID);
        assertThat(captor.getValue().sellerId()).isEqualTo(SELLER_ID);
    }

    @Test
    void startLive_withLegacyRtcUidBody_isIgnoredAndReturns200() throws Exception {
        when(startLiveUseCase.startLive(any())).thenReturn(buildLive());

        mvc.perform(post("/api/lives/{id}/start", LIVE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rtcUid": "user-123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.live.sellerId").value(SELLER_ID.toString()));
    }

    @Test
    void startLive_returnsIvsBroadcastCredentialsWithoutAgoraToken() throws Exception {
        var live = buildLive();
        live.setIvsChannel("channel-arn", "rtmps://ingest.example", "key-arn", "sk_secret_value", "https://playback.example");
        when(startLiveUseCase.startLive(any())).thenReturn(live);

        mvc.perform(post("/api/lives/{id}/start", LIVE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", not(hasKey("streamToken"))))
                .andExpect(jsonPath("$.ivsIngestEndpoint").value("rtmps://ingest.example"))
                .andExpect(jsonPath("$.ivsStreamKeyValue").value("sk_secret_value"));
    }

    // --- POST /api/lives/{id}/end ---

    @Test
    void endLive_asSeller_returns200() throws Exception {
        when(endLiveUseCase.endLive(any())).thenReturn(buildLive());

        mvc.perform(post("/api/lives/{id}/end", LIVE_ID))
                .andExpect(status().isOk());
    }

    // --- POST /api/lives/{id}/cancel ---

    @Test
    void cancelLive_asSeller_returns200() throws Exception {
        when(cancelLiveUseCase.cancelLive(any())).thenReturn(buildLive());

        mvc.perform(post("/api/lives/{id}/cancel", LIVE_ID))
                .andExpect(status().isOk());
    }

    // --- POST /api/lives/{id}/heartbeat ---

    @Test
    void heartbeat_withValidRequest_returns200WithCount() throws Exception {
        when(recordViewerHeartbeatUseCase.recordHeartbeat(any())).thenReturn(7L);

        mvc.perform(post("/api/lives/{id}/heartbeat", LIVE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"viewerId": "viewer-abc"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewerCount").value(7));
    }

    @Test
    void heartbeat_withMissingViewerId_returns400() throws Exception {
        mvc.perform(post("/api/lives/{id}/heartbeat", LIVE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    // --- GET /api/lives/{id} ---

    @Test
    void getLive_whenExists_returns200() throws Exception {
        when(loadLivePort.loadById(any())).thenReturn(Optional.of(buildLive()));

        mvc.perform(get("/api/lives/{id}", LIVE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sellerId").value(SELLER_ID.toString()))
                .andExpect(jsonPath("$.status").value("SCHEDULED"));
    }

    @Test
    void getLive_neverExposesBroadcastCredentials() throws Exception {
        var live = buildLive();
        live.setIvsChannel("channel-arn", "rtmps://ingest.example", "key-arn", "sk_secret_value", "https://playback.example");
        when(loadLivePort.loadById(any())).thenReturn(Optional.of(live));

        mvc.perform(get("/api/lives/{id}", LIVE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.streamToken").doesNotExist())
                .andExpect(jsonPath("$.ivsIngestEndpoint").doesNotExist())
                .andExpect(jsonPath("$.ivsStreamKeyValue").doesNotExist())
                .andExpect(jsonPath("$.ivsPlaybackUrl").value("https://playback.example"));
    }

    @Test
    void getLive_withIvsChatRoom_exposesNeitherChatProviderNorRoomArn() throws Exception {
        var live = buildLive();
        live.setChatRoom("arn:aws:ivschat:us-east-1:123456789012:room/abc");
        when(loadLivePort.loadById(any())).thenReturn(Optional.of(live));

        mvc.perform(get("/api/lives/{id}", LIVE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chatProvider").doesNotExist())
                .andExpect(jsonPath("$.chatRoomArn").doesNotExist());
    }

    @Test
    void getLive_withoutIvsChatRoom_exposesNoChatProvider() throws Exception {
        when(loadLivePort.loadById(any())).thenReturn(Optional.of(buildLive()));

        mvc.perform(get("/api/lives/{id}", LIVE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chatProvider").doesNotExist());
    }

    @Test
    void getLive_whenNotFound_returns404() throws Exception {
        when(loadLivePort.loadById(any())).thenReturn(Optional.empty());

        mvc.perform(get("/api/lives/{id}", LIVE_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/live-not-found"));
    }

    // --- GET /api/lives/active ---

    @Test
    void listActiveLives_exposesFeedVersionHeader_readBeforeTheQuery() throws Exception {
        asBuyer();
        when(liveFeedPort.currentVersion()).thenReturn(42L);
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Feed-Version", "42"))
                .andExpect(jsonPath("$.content").isArray());

        // Version first: an event landing between the two reads is re-applied (idempotent), never skipped.
        var inOrder = inOrder(liveFeedPort, loadLivePort);
        inOrder.verify(liveFeedPort).currentVersion();
        inOrder.verify(loadLivePort).loadByStatus(eq(LiveStatus.LIVE), any());
    }

    @Test
    void listActiveLives_feedVersionUnavailable_servesBodyWithoutVersionHeader() throws Exception {
        asBuyer();
        when(liveFeedPort.currentVersion()).thenThrow(new RedisConnectionFailureException("redis down"));
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Feed-Version"))
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void listActiveLives_whenEmpty_returns200EmptyPage() throws Exception {
        asBuyer();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void listActiveLives_onlyQueriesLiveStatus_notSellerOrStoreScoped() throws Exception {
        asBuyer();
        var live = buildLive();
        live.start();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of(live)));
        when(viewerCountPort.get(any())).thenReturn(0L);

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Test Live"));

        verify(loadLivePort, never()).loadBySellerId(any());
    }

    @Test
    void listActiveLives_respectsPaginationDefaults() throws Exception {
        asBuyer();
        when(loadLivePort.loadByStatus(
                eq(LiveStatus.LIVE),
                eq(PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "startedAt")))))
                .thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk());
    }

    @Test
    void listActiveLives_withNullThumbnail_doesNotThrow() throws Exception {
        asBuyer();
        var live = buildLive();
        live.start();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of(live)));
        when(viewerCountPort.get(any())).thenReturn(3L);

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].thumbnailUrl").doesNotExist())
                .andExpect(jsonPath("$.content[0].currentViewers").value(3));
    }

    @Test
    void listActiveLives_withNoRedisEntryYet_defaultsViewerCountToZero() throws Exception {
        asBuyer();
        var live = buildLive();
        live.start();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of(live)));
        when(viewerCountPort.get(any())).thenReturn(0L);

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].currentViewers").value(0));
    }

    @Test
    void listActiveLives_neverExposesPlaybackOrBroadcastCredentials() throws Exception {
        asBuyer();
        var live = buildLive();
        live.start();
        live.setIvsChannel("channel-arn", "rtmps://ingest.example", "key-arn", "sk_secret_value", "https://playback.example");
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of(live)));
        when(viewerCountPort.get(any())).thenReturn(1L);

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].ivsPlaybackUrl").doesNotExist())
                .andExpect(jsonPath("$.content[0].streamToken").doesNotExist())
                .andExpect(jsonPath("$.content[0].ivsStreamKeyValue").doesNotExist())
                .andExpect(jsonPath("$.content[0].agoraChannelId").doesNotExist());
    }

    // --- GET /api/lives/upcoming ---

    @Test
    void listUpcomingLives_whenEmpty_returns200EmptyPage() throws Exception {
        asBuyer();
        when(listUpcomingLivesUseCase.listUpcoming(any()))
                .thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get("/api/lives/upcoming"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void listUpcomingLives_onlyQueriesUpcoming_notSellerOrStoreScoped() throws Exception {
        asBuyer();
        var live = buildScheduledLive(java.time.Instant.now().plusSeconds(3600));
        when(listUpcomingLivesUseCase.listUpcoming(any()))
                .thenReturn(new PageImpl<>(List.of(live)));

        mvc.perform(get("/api/lives/upcoming"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Upcoming Live"));

        verify(loadLivePort, never()).loadBySellerId(any());
        verify(viewerCountPort, never()).get(any());
    }

    @Test
    void listUpcomingLives_respectsPaginationDefaults() throws Exception {
        asBuyer();
        when(listUpcomingLivesUseCase.listUpcoming(
                eq(PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "scheduledAt")))))
                .thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get("/api/lives/upcoming"))
                .andExpect(status().isOk());
    }

    @Test
    void listUpcomingLives_withNullThumbnail_doesNotThrow() throws Exception {
        asBuyer();
        var live = buildScheduledLive(java.time.Instant.now().plusSeconds(3600));
        when(listUpcomingLivesUseCase.listUpcoming(any()))
                .thenReturn(new PageImpl<>(List.of(live)));

        mvc.perform(get("/api/lives/upcoming"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].thumbnailUrl").doesNotExist())
                .andExpect(jsonPath("$.content[0].scheduledAt").exists());
    }

    @Test
    void listUpcomingLives_neverExposesCurrentViewersOrBroadcastCredentials() throws Exception {
        asBuyer();
        var live = buildScheduledLive(java.time.Instant.now().plusSeconds(3600));
        when(listUpcomingLivesUseCase.listUpcoming(any()))
                .thenReturn(new PageImpl<>(List.of(live)));

        mvc.perform(get("/api/lives/upcoming"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].currentViewers").doesNotExist())
                .andExpect(jsonPath("$.content[0].startedAt").doesNotExist())
                .andExpect(jsonPath("$.content[0].streamToken").doesNotExist())
                .andExpect(jsonPath("$.content[0].agoraChannelId").doesNotExist());
    }

    @Test
    void listActiveLives_resolvesSellerNameFromUserDisplayName() throws Exception {
        asBuyer();
        var live = buildLive();
        live.start();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of(live)));
        when(viewerCountPort.get(any())).thenReturn(0L);
        when(loadSellerCardsPort.loadCards(Set.of(SELLER_ID)))
                .thenReturn(Map.of(SELLER_ID, new SellerCard("Jane Doe", null)));

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sellerName").value("Jane Doe"));
    }

    @Test
    void listActiveLives_withMultipleCardsFromSameSeller_batchesSellerLookupOnce() throws Exception {
        asBuyer();
        var live1 = buildLive();
        var live2 = buildLive();
        live1.start();
        live2.start();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of(live1, live2)));
        when(viewerCountPort.get(any())).thenReturn(0L);
        when(loadSellerCardsPort.loadCards(Set.of(SELLER_ID))).thenReturn(Map.of(SELLER_ID, new SellerCard("Jane Doe", null)));

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sellerName").value("Jane Doe"))
                .andExpect(jsonPath("$.content[0].storeId").doesNotExist())
                .andExpect(jsonPath("$.content[1].sellerName").value("Jane Doe"));

        verify(loadSellerCardsPort, times(1)).loadCards(any());
    }

    @Test
    void listUpcomingLives_resolvesSellerNameFromUserDisplayName() throws Exception {
        asBuyer();
        var live = buildScheduledLive(java.time.Instant.now().plusSeconds(3600));
        when(listUpcomingLivesUseCase.listUpcoming(any())).thenReturn(new PageImpl<>(List.of(live)));
        when(loadSellerCardsPort.loadCards(Set.of(SELLER_ID)))
                .thenReturn(Map.of(SELLER_ID, new SellerCard("Jane Doe", null)));

        mvc.perform(get("/api/lives/upcoming"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sellerName").value("Jane Doe"));
    }

    @Test
    void listActiveLives_exposesSellerAvatarUrl() throws Exception {
        asBuyer();
        var live = buildLive();
        live.start();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of(live)));
        when(viewerCountPort.get(any())).thenReturn(0L);
        when(loadSellerCardsPort.loadCards(Set.of(SELLER_ID)))
                .thenReturn(Map.of(SELLER_ID, new SellerCard("Jane Doe", "https://cdn/jane.png")));

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sellerAvatarUrl").value("https://cdn/jane.png"));
    }

    @Test
    void listActiveLives_sellerWithoutAvatar_sellerAvatarUrlIsNull() throws Exception {
        asBuyer();
        var live = buildLive();
        live.start();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of(live)));
        when(viewerCountPort.get(any())).thenReturn(0L);
        when(loadSellerCardsPort.loadCards(Set.of(SELLER_ID))).thenReturn(Map.of(SELLER_ID, new SellerCard("Jane Doe", null)));

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sellerAvatarUrl").value(nullValue()));
    }

    @Test
    void listUpcomingLives_exposesSellerAvatarUrl_nullWhenMissing() throws Exception {
        asBuyer();
        var otherSeller = UUID.randomUUID();
        var withAvatar = buildScheduledLive(java.time.Instant.now().plusSeconds(3600));
        var withoutAvatar = Live.create(otherSeller, "Other", null,
                java.time.Instant.now().plusSeconds(7200), 60, null);
        when(listUpcomingLivesUseCase.listUpcoming(any())).thenReturn(new PageImpl<>(List.of(withAvatar, withoutAvatar)));
        when(loadSellerCardsPort.loadCards(Set.of(SELLER_ID, otherSeller)))
                .thenReturn(Map.of(SELLER_ID, new SellerCard("Jane Doe", "https://cdn/jane.png")));

        mvc.perform(get("/api/lives/upcoming"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sellerAvatarUrl").value("https://cdn/jane.png"))
                .andExpect(jsonPath("$.content[1].sellerAvatarUrl").value(nullValue()));

        verify(loadSellerCardsPort, times(1)).loadCards(any());
    }

    @Test
    void listActiveLives_whenSellerCardLookupFails_still200_withNamesAndNullAvatars() throws Exception {
        asBuyer();
        var live = buildLive();
        live.start();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any()))
                .thenReturn(new PageImpl<>(List.of(live)));
        when(viewerCountPort.get(any())).thenReturn(0L);
        when(loadSellerCardsPort.loadCards(any())).thenThrow(new IllegalStateException("avatar boom"));
        when(loadSellerNamesPort.loadNames(Set.of(SELLER_ID))).thenReturn(Map.of(SELLER_ID, "Jane Doe"));

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sellerName").value("Jane Doe"))
                .andExpect(jsonPath("$.content[0].sellerAvatarUrl").value(nullValue()));
    }

    @Test
    void listUpcomingLives_whenSellerCardLookupFails_still200_withNamesAndNullAvatars() throws Exception {
        asBuyer();
        var live = buildScheduledLive(java.time.Instant.now().plusSeconds(3600));
        when(listUpcomingLivesUseCase.listUpcoming(any())).thenReturn(new PageImpl<>(List.of(live)));
        when(loadSellerCardsPort.loadCards(any())).thenThrow(new IllegalStateException("avatar boom"));
        when(loadSellerNamesPort.loadNames(Set.of(SELLER_ID))).thenReturn(Map.of(SELLER_ID, "Jane Doe"));

        mvc.perform(get("/api/lives/upcoming"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sellerName").value("Jane Doe"))
                .andExpect(jsonPath("$.content[0].sellerAvatarUrl").value(nullValue()));
    }

    // --- Category ---

    @Test
    void createLive_withCategoryId_passesItToCommandAndReturnsIt() throws Exception {
        var captor = ArgumentCaptor.forClass(CreateLiveUseCase.CreateLiveCommand.class);
        when(createLiveUseCase.createLive(captor.capture())).thenReturn(buildLiveWithCategory(CATEGORY_ID, null));

        mvc.perform(post("/api/lives")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "My Test Live",
                                  "thumbnailUrl": "https://cdn.example.com/thumb.jpg",
                                  "categoryId": "%s"
                                }
                                """.formatted(CATEGORY_ID)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categoryId").value(CATEGORY_ID.toString()));

        assertThat(captor.getValue().categoryId()).isEqualTo(CATEGORY_ID);
    }

    @Test
    void createLive_withoutCategoryId_returns400() throws Exception {
        mvc.perform(post("/api/lives")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "T", "thumbnailUrl": "https://cdn.example.com/t.jpg"}
                                """))
                .andExpect(status().isBadRequest());

        verify(createLiveUseCase, never()).createLive(any());
    }

    @Test
    void createLive_withUnavailableCategory_returns422ProblemDetail() throws Exception {
        when(createLiveUseCase.createLive(any())).thenThrow(new CategoryNotAvailableException(CATEGORY_ID));

        mvc.perform(post("/api/lives")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "My Test Live",
                                  "thumbnailUrl": "https://cdn.example.com/thumb.jpg",
                                  "categoryId": "%s"
                                }
                                """.formatted(CATEGORY_ID)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/category-not-available"))
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void listActiveLives_withCategoryId_queriesByStatusAndCategory() throws Exception {
        asBuyer();
        var live = buildLiveWithCategory(CATEGORY_ID, null);
        live.start();
        when(loadLivePort.loadByStatusAndCategory(
                eq(LiveStatus.LIVE), eq(CATEGORY_ID),
                eq(PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "startedAt")))))
                .thenReturn(new PageImpl<>(List.of(live)));
        when(viewerCountPort.get(any())).thenReturn(0L);

        mvc.perform(get("/api/lives/active").param("categoryId", CATEGORY_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].categoryId").value(CATEGORY_ID.toString()));

        verify(loadLivePort, never()).loadByStatus(any(), any());
    }

    @Test
    void listActiveLives_withoutCategoryId_usesUnfilteredQuery() throws Exception {
        asBuyer();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any())).thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk());

        verify(loadLivePort, never()).loadByStatusAndCategory(any(), any(), any());
    }

    @Test
    void listActiveLives_cardIncludesNullCategoryIdWhenUncategorized() throws Exception {
        asBuyer();
        var live = buildLive();
        live.start();
        when(loadLivePort.loadByStatus(eq(LiveStatus.LIVE), any())).thenReturn(new PageImpl<>(List.of(live)));
        when(viewerCountPort.get(any())).thenReturn(0L);

        mvc.perform(get("/api/lives/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].categoryId").isEmpty());
    }

    @Test
    void listActiveLives_withMalformedCategoryId_returns400() throws Exception {
        asBuyer();
        mvc.perform(get("/api/lives/active").param("categoryId", "not-a-uuid"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void countActiveLivesByCategory_returnsCountsInPortOrder() throws Exception {
        asBuyer();
        var otherCategoryId = UUID.randomUUID();
        when(loadLivePort.countByStatusGroupedByCategory(LiveStatus.LIVE)).thenReturn(List.of(
                new LoadLivePort.CategoryLiveCount(CATEGORY_ID, 3L),
                new LoadLivePort.CategoryLiveCount(otherCategoryId, 1L)));

        mvc.perform(get("/api/lives/active/category-counts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].categoryId").value(CATEGORY_ID.toString()))
                .andExpect(jsonPath("$[0].count").value(3))
                .andExpect(jsonPath("$[1].categoryId").value(otherCategoryId.toString()))
                .andExpect(jsonPath("$[1].count").value(1));

        verify(loadLivePort).countByStatusGroupedByCategory(LiveStatus.LIVE);
    }

    @Test
    void countActiveLivesByCategory_withNoActiveLives_returnsEmptyArray() throws Exception {
        asBuyer();
        when(loadLivePort.countByStatusGroupedByCategory(LiveStatus.LIVE)).thenReturn(List.of());

        mvc.perform(get("/api/lives/active/category-counts"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void countUpcomingLivesByCategory_returnsCountsInPortOrder() throws Exception {
        asBuyer();
        var otherCategoryId = UUID.randomUUID();
        when(listUpcomingLivesUseCase.countUpcomingByCategory()).thenReturn(List.of(
                new LoadLivePort.CategoryLiveCount(CATEGORY_ID, 4L),
                new LoadLivePort.CategoryLiveCount(otherCategoryId, 2L)));

        mvc.perform(get("/api/lives/upcoming/category-counts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].categoryId").value(CATEGORY_ID.toString()))
                .andExpect(jsonPath("$[0].count").value(4))
                .andExpect(jsonPath("$[1].categoryId").value(otherCategoryId.toString()))
                .andExpect(jsonPath("$[1].count").value(2));

        verify(listUpcomingLivesUseCase).countUpcomingByCategory();
        verify(loadLivePort, never()).countByStatusGroupedByCategory(any());
    }

    @Test
    void countUpcomingLivesByCategory_withNoUpcomingLives_returnsEmptyArray() throws Exception {
        asBuyer();
        when(listUpcomingLivesUseCase.countUpcomingByCategory()).thenReturn(List.of());

        mvc.perform(get("/api/lives/upcoming/category-counts"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void listUpcomingLives_withCategoryId_queriesUpcomingByCategory() throws Exception {
        asBuyer();
        var live = buildLiveWithCategory(CATEGORY_ID, java.time.Instant.now().plusSeconds(3600));
        when(listUpcomingLivesUseCase.listUpcomingByCategory(
                eq(CATEGORY_ID),
                eq(PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "scheduledAt")))))
                .thenReturn(new PageImpl<>(List.of(live)));

        mvc.perform(get("/api/lives/upcoming").param("categoryId", CATEGORY_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].categoryId").value(CATEGORY_ID.toString()));

        verify(listUpcomingLivesUseCase, never()).listUpcoming(any());
    }

    @Test
    void listUpcomingLives_withoutCategoryId_usesUnfilteredQuery() throws Exception {
        asBuyer();
        when(listUpcomingLivesUseCase.listUpcoming(any())).thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get("/api/lives/upcoming"))
                .andExpect(status().isOk());

        verify(listUpcomingLivesUseCase, never()).listUpcomingByCategory(any(), any());
    }

    @Test
    void listUpcomingLives_withMalformedCategoryId_returns400() throws Exception {
        asBuyer();
        mvc.perform(get("/api/lives/upcoming").param("categoryId", "not-a-uuid"))
                .andExpect(status().isBadRequest());
    }

    // --- PATCH /api/lives/{id}/category ---

    @Test
    void changeCategory_asOwnerSeller_returns200WithUpdatedLive() throws Exception {
        var captor = ArgumentCaptor.forClass(ChangeLiveCategoryUseCase.ChangeLiveCategoryCommand.class);
        when(changeLiveCategoryUseCase.changeCategory(captor.capture()))
                .thenReturn(buildLiveWithCategory(CATEGORY_ID, null));

        mvc.perform(patch("/api/lives/{id}/category", LIVE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId": "%s"}
                                """.formatted(CATEGORY_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").value(CATEGORY_ID.toString()));

        var command = captor.getValue();
        assertThat(command.liveId()).isEqualTo(LIVE_ID);
        assertThat(command.sellerId()).isEqualTo(SELLER_ID);
        assertThat(command.categoryId()).isEqualTo(CATEGORY_ID);
    }

    @Test
    void changeCategory_withMissingCategoryId_returns400() throws Exception {
        mvc.perform(patch("/api/lives/{id}/category", LIVE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verify(changeLiveCategoryUseCase, never()).changeCategory(any());
    }

    @Test
    void changeCategory_asNonSeller_returns403() throws Exception {
        setPrincipal(UUID.randomUUID(), "ROLE_BUYER");

        mvc.perform(patch("/api/lives/{id}/category", LIVE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId": "%s"}
                                """.formatted(CATEGORY_ID)))
                .andExpect(status().isForbidden());

        verify(changeLiveCategoryUseCase, never()).changeCategory(any());
    }

    @Test
    void changeCategory_withUnavailableCategory_returns422() throws Exception {
        when(changeLiveCategoryUseCase.changeCategory(any()))
                .thenThrow(new CategoryNotAvailableException(CATEGORY_ID));

        mvc.perform(patch("/api/lives/{id}/category", LIVE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId": "%s"}
                                """.formatted(CATEGORY_ID)))
                .andExpect(status().isUnprocessableEntity());
    }

    // --- GET /api/lives?sellerId= ---

    @Test
    void listBySeller_withStatusFilter_returns200() throws Exception {
        when(loadLivePort.loadBySellerIdAndStatus(eq(SELLER_ID), eq(LiveStatus.SCHEDULED)))
                .thenReturn(List.of(buildLive()));

        mvc.perform(get("/api/lives")
                        .param("sellerId", SELLER_ID.toString())
                        .param("status", "SCHEDULED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].status").value("SCHEDULED"));
    }

    @Test
    void listBySeller_withoutStatusFilter_returns200() throws Exception {
        when(loadLivePort.loadBySellerId(SELLER_ID)).thenReturn(List.of(buildLive()));

        mvc.perform(get("/api/lives").param("sellerId", SELLER_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void listBySeller_withoutPage_staysAPlainList_andNeverPages() throws Exception {
        when(loadLivePort.loadBySellerIdAndStatus(eq(SELLER_ID), eq(LiveStatus.ENDED)))
                .thenReturn(List.of(buildLive(), buildLive()));

        mvc.perform(get("/api/lives")
                        .param("sellerId", SELLER_ID.toString())
                        .param("status", "ENDED")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(2));

        verify(loadLivePort, never()).loadBySellerIdAndStatus(any(), any(), any(Pageable.class));
        verify(loadLivePort, never()).loadBySellerId(any(), any(Pageable.class));
    }

    @Test
    void listBySeller_withPage_returnsAPage_withDefaultSize20() throws Exception {
        var live = buildLive();
        when(loadLivePort.loadBySellerId(eq(SELLER_ID), any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(List.of(live), inv.getArgument(1, Pageable.class), 1));

        mvc.perform(get("/api/lives")
                        .param("sellerId", SELLER_ID.toString())
                        .param("page", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(live.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(20));

        var pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(loadLivePort).loadBySellerId(eq(SELLER_ID), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        verify(loadLivePort, never()).loadBySellerId(SELLER_ID);
    }

    @Test
    void listBySeller_withPageAndStatus_pagesThatStatus() throws Exception {
        var live = buildLive();
        live.start();
        live.end();
        when(loadLivePort.loadBySellerIdAndStatus(eq(SELLER_ID), eq(LiveStatus.ENDED), any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(List.of(live), inv.getArgument(2, Pageable.class), 6));

        mvc.perform(get("/api/lives")
                        .param("sellerId", SELLER_ID.toString())
                        .param("status", "ENDED")
                        .param("page", "1")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("ENDED"))
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.size").value(5));

        var pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(loadLivePort).loadBySellerIdAndStatus(eq(SELLER_ID), eq(LiveStatus.ENDED), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
    }


    // --- GET /api/stores/{storeId}/lives ---
    // A store is the seller's optional catalog channel: its lives are the owner's lives.

    @Test
    void listByStore_withScheduledStatus_returnsTheOwnersLivesInThatStatus() throws Exception {
        when(loadStoreOwnerPort.loadOwnerId(STORE_ID)).thenReturn(java.util.Optional.of(SELLER_ID));
        when(loadLivePort.loadBySellerIdAndStatus(eq(SELLER_ID), eq(LiveStatus.SCHEDULED)))
                .thenReturn(List.of(buildLive()));

        mvc.perform(get("/api/stores/{storeId}/lives", STORE_ID)
                        .param("status", "SCHEDULED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].status").value("SCHEDULED"))
                .andExpect(jsonPath("$[0].sellerId").value(SELLER_ID.toString()));
    }

    @Test
    void listByStore_unknownStore_returns200EmptyList() throws Exception {
        UUID unknownId = UUID.randomUUID();
        when(loadStoreOwnerPort.loadOwnerId(unknownId)).thenReturn(java.util.Optional.empty());

        mvc.perform(get("/api/stores/{storeId}/lives", unknownId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());

        verify(loadLivePort, never()).loadBySellerId(any());
        verify(loadLivePort, never()).loadBySellerIdAndStatus(any(), any());
    }

    @Test
    void listByStore_withoutStatusFilter_returnsAllOfTheOwnersLives() throws Exception {
        when(loadStoreOwnerPort.loadOwnerId(STORE_ID)).thenReturn(java.util.Optional.of(SELLER_ID));
        when(loadLivePort.loadBySellerId(eq(SELLER_ID))).thenReturn(List.of(buildLive()));

        mvc.perform(get("/api/stores/{storeId}/lives", STORE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].sellerId").value(SELLER_ID.toString()))
                .andExpect(jsonPath("$[0].storeId").doesNotExist());
    }

    @Test
    void listByStore_ownerWithNoLives_returns200EmptyArray() throws Exception {
        when(loadStoreOwnerPort.loadOwnerId(STORE_ID)).thenReturn(java.util.Optional.of(SELLER_ID));
        when(loadLivePort.loadBySellerId(eq(SELLER_ID))).thenReturn(List.of());

        mvc.perform(get("/api/stores/{storeId}/lives", STORE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
    }
}
