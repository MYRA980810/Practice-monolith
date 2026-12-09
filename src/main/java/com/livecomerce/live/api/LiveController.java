package com.livecomerce.live.api;

import com.livecomerce.live.LoadStoreOwnerPort;
import com.livecomerce.live.application.LiveFeedCardAssembler;
import com.livecomerce.live.application.port.in.CancelLiveUseCase;
import com.livecomerce.live.application.port.in.ChangeLiveCategoryUseCase;
import com.livecomerce.live.application.port.in.CreateLiveUseCase;
import com.livecomerce.live.application.port.in.EndLiveUseCase;
import com.livecomerce.live.application.port.in.ListUpcomingLivesUseCase;
import com.livecomerce.live.application.port.in.RecordViewerHeartbeatUseCase;
import com.livecomerce.live.application.port.in.StartLiveUseCase;
import com.livecomerce.live.application.port.out.LiveFeedPort;
import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.live.domain.LiveNotFoundException;
import com.livecomerce.live.domain.LiveStatus;
import com.livecomerce.shared.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
class LiveController {

    static final String FEED_VERSION_HEADER = "X-Feed-Version";

    private static final Logger log = LoggerFactory.getLogger(LiveController.class);

    private final CreateLiveUseCase createLiveUseCase;
    private final StartLiveUseCase startLiveUseCase;
    private final EndLiveUseCase endLiveUseCase;
    private final CancelLiveUseCase cancelLiveUseCase;
    private final ChangeLiveCategoryUseCase changeLiveCategoryUseCase;
    private final RecordViewerHeartbeatUseCase recordViewerHeartbeatUseCase;
    private final ListUpcomingLivesUseCase listUpcomingLivesUseCase;
    private final LoadLivePort loadLivePort;
    private final LiveFeedCardAssembler liveFeedCardAssembler;
    private final LiveFeedPort liveFeedPort;
    private final LoadStoreOwnerPort loadStoreOwnerPort;

    @PostMapping("/api/lives")
    @PreAuthorize("hasRole('SELLER')")
    ResponseEntity<LiveResponse> createLive(
            @Valid @RequestBody CreateLiveRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        var live = createLiveUseCase.createLive(new CreateLiveUseCase.CreateLiveCommand(
                principal.getUserId(),
                request.title(),
                request.thumbnailUrl(),
                request.scheduledAt(),
                Objects.requireNonNullElse(request.displayDurationSeconds(), 60),
                request.categoryId()
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(LiveResponse.from(live));
    }

    @PostMapping("/api/lives/{id}/start")
    @PreAuthorize("hasRole('SELLER')")
    ResponseEntity<LiveBroadcastResponse> startLive(
            @PathVariable UUID id,
            @Valid @RequestBody StartLiveRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        var live = startLiveUseCase.startLive(new StartLiveUseCase.StartLiveCommand(
                id, principal.getUserId(), request.rtcUid()
        ));
        return ResponseEntity.ok(LiveBroadcastResponse.from(live));
    }

    @PostMapping("/api/lives/{id}/end")
    @PreAuthorize("hasRole('SELLER')")
    ResponseEntity<LiveResponse> endLive(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {

        var live = endLiveUseCase.endLive(new EndLiveUseCase.EndLiveCommand(id, principal.getUserId()));
        return ResponseEntity.ok(LiveResponse.from(live));
    }

    @PostMapping("/api/lives/{id}/cancel")
    @PreAuthorize("hasRole('SELLER')")
    ResponseEntity<LiveResponse> cancelLive(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {

        var live = cancelLiveUseCase.cancelLive(new CancelLiveUseCase.CancelLiveCommand(id, principal.getUserId()));
        return ResponseEntity.ok(LiveResponse.from(live));
    }

    @PatchMapping("/api/lives/{id}/category")
    @PreAuthorize("hasRole('SELLER')")
    ResponseEntity<LiveResponse> changeCategory(
            @PathVariable UUID id,
            @Valid @RequestBody ChangeLiveCategoryRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        var live = changeLiveCategoryUseCase.changeCategory(new ChangeLiveCategoryUseCase.ChangeLiveCategoryCommand(
                id, principal.getUserId(), request.categoryId()
        ));
        return ResponseEntity.ok(LiveResponse.from(live));
    }

    @PostMapping("/api/lives/{id}/heartbeat")
    ResponseEntity<HeartbeatResponse> heartbeat(
            @PathVariable UUID id,
            @Valid @RequestBody HeartbeatRequest request) {

        long count = recordViewerHeartbeatUseCase.recordHeartbeat(
                new RecordViewerHeartbeatUseCase.RecordHeartbeatCommand(id, request.viewerId()));
        return ResponseEntity.ok(new HeartbeatResponse(count));
    }

    @GetMapping("/api/lives/{id}")
    ResponseEntity<LiveResponse> getLive(@PathVariable UUID id) {
        return loadLivePort.loadById(id)
                .map(LiveResponse::from)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new LiveNotFoundException(id));
    }

    @PreAuthorize("hasRole('BUYER')")
    @GetMapping("/api/lives/active")
    ResponseEntity<Page<LiveFeedCardResponse>> listActiveLives(
            @RequestParam(required = false) UUID categoryId,
            @PageableDefault(size = 20, sort = "startedAt", direction = Sort.Direction.DESC) Pageable pageable) {

        // Read before the query: an event landing in between is then re-applied by the client
        // (idempotent by live id) instead of being skipped as already included.
        Long feedVersion = readFeedVersion();
        var page = categoryId != null
                ? loadLivePort.loadByStatusAndCategory(LiveStatus.LIVE, categoryId, pageable)
                : loadLivePort.loadByStatus(LiveStatus.LIVE, pageable);
        var response = ResponseEntity.ok();
        if (feedVersion != null) {
            response.header(FEED_VERSION_HEADER, String.valueOf(feedVersion));
        }
        return response.body(liveFeedCardAssembler.assembleFeedCards(page).map(LiveFeedCardResponse::from));
    }

    /**
     * The feed version lives in Redis; when it's unreachable the list is still served from the
     * database, just without the header (clients then can't align it with the live stream).
     */
    private Long readFeedVersion() {
        try {
            return liveFeedPort.currentVersion();
        } catch (DataAccessException e) {
            log.warn("Live feed version unavailable, serving active lives without {}: {}",
                    FEED_VERSION_HEADER, e.getMessage());
            return null;
        }
    }

    @PreAuthorize("hasRole('BUYER')")
    @GetMapping("/api/lives/active/category-counts")
    ResponseEntity<List<LiveCategoryCountResponse>> countActiveLivesByCategory() {
        return ResponseEntity.ok(loadLivePort.countByStatusGroupedByCategory(LiveStatus.LIVE)
                .stream().map(LiveCategoryCountResponse::from).toList());
    }

    @PreAuthorize("hasRole('BUYER')")
    @GetMapping("/api/lives/upcoming/category-counts")
    ResponseEntity<List<LiveCategoryCountResponse>> countUpcomingLivesByCategory() {
        return ResponseEntity.ok(listUpcomingLivesUseCase.countUpcomingByCategory()
                .stream().map(LiveCategoryCountResponse::from).toList());
    }

    @PreAuthorize("hasRole('BUYER')")
    @GetMapping("/api/lives/upcoming")
    ResponseEntity<Page<LiveUpcomingCardResponse>> listUpcomingLives(
            @RequestParam(required = false) UUID categoryId,
            @PageableDefault(size = 20, sort = "scheduledAt", direction = Sort.Direction.ASC) Pageable pageable) {

        var page = categoryId != null
                ? listUpcomingLivesUseCase.listUpcomingByCategory(categoryId, pageable)
                : listUpcomingLivesUseCase.listUpcoming(pageable);
        return ResponseEntity.ok(liveFeedCardAssembler.assembleUpcomingCards(page).map(LiveUpcomingCardResponse::from));
    }

    /**
     * The seller's lives, optionally filtered by {@code status}. Without a {@code page} parameter
     * the response is the full JSON array (unchanged legacy contract). With {@code page} it is a
     * {@link Page} ({@code size}: default 20, capped at 100) in a fixed order — see
     * {@link LoadLivePort#loadBySellerIdAndStatus(UUID, LiveStatus, Pageable)}; a client
     * {@code sort} is ignored.
     */
    @GetMapping("/api/lives")
    ResponseEntity<?> listBySeller(
            @RequestParam UUID sellerId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page,
            @PageableDefault(size = 20) Pageable pageable) {

        if (page != null) {
            var lives = status != null
                    ? loadLivePort.loadBySellerIdAndStatus(sellerId, LiveStatus.fromCode(status), pageable)
                    : loadLivePort.loadBySellerId(sellerId, pageable);
            return ResponseEntity.ok(lives.map(LiveResponse::from));
        }

        var lives = status != null
                ? loadLivePort.loadBySellerIdAndStatus(sellerId, LiveStatus.fromCode(status))
                : loadLivePort.loadBySellerId(sellerId);

        return ResponseEntity.ok(lives.stream().map(LiveResponse::from).toList());
    }

    @GetMapping("/api/stores/{storeId}/lives")
    ResponseEntity<List<LiveResponse>> listByStore(
            @PathVariable UUID storeId,
            @RequestParam(required = false) String status) {

        // A store is the seller's optional catalog channel: its lives are its owner's lives.
        var ownerId = loadStoreOwnerPort.loadOwnerId(storeId);
        if (ownerId.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }
        var lives = status != null
                ? loadLivePort.loadBySellerIdAndStatus(ownerId.get(), LiveStatus.fromCode(status))
                : loadLivePort.loadBySellerId(ownerId.get());

        return ResponseEntity.ok(lives.stream().map(LiveResponse::from).toList());
    }
}
