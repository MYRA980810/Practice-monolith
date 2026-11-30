package com.livecomerce.seller.api;

import com.livecomerce.seller.SellerFollowApi;
import com.livecomerce.seller.application.FollowersListForbiddenException;
import com.livecomerce.seller.application.port.in.ListSellerFollowsUseCase;
import com.livecomerce.shared.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * A buyer follows a seller account (not a store). Lists are paginated ({@code page}, {@code size}:
 * default 20, capped at {@value #MAX_PAGE_SIZE}) and always newest follow first; a client
 * {@code sort} is ignored.
 * <p>
 * Public so {@code auth.infrastructure.security.SellerFollowPermitAllTest} can verify that the
 * followers/count and following routes are permitAll in SecurityConfig.
 */
@RestController
@RequiredArgsConstructor
public class SellerFollowController {

    static final int MAX_PAGE_SIZE = 100;

    private final SellerFollowApi          sellerFollowApi;
    private final ListSellerFollowsUseCase listSellerFollowsUseCase;

    @PostMapping("/api/sellers/{sellerId}/follow")
    @PreAuthorize("hasRole('BUYER')")
    ResponseEntity<Void> follow(@PathVariable UUID sellerId, @AuthenticationPrincipal UserPrincipal principal) {
        sellerFollowApi.follow(principal.getUserId(), sellerId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/sellers/{sellerId}/follow")
    @PreAuthorize("hasRole('BUYER')")
    ResponseEntity<Void> unfollow(@PathVariable UUID sellerId, @AuthenticationPrincipal UserPrincipal principal) {
        sellerFollowApi.unfollow(principal.getUserId(), sellerId);
        return ResponseEntity.noContent().build();
    }

    /** permitAll (SecurityConfig). Unknown sellers count 0, like the store endpoint did. */
    @GetMapping("/api/sellers/{sellerId}/followers/count")
    ResponseEntity<SellerFollowerCountResponse> followerCount(@PathVariable UUID sellerId) {
        return ResponseEntity.ok(new SellerFollowerCountResponse(sellerFollowApi.countFollowers(sellerId)));
    }

    /**
     * permitAll (SecurityConfig) so an anonymous visitor's profile card does not 401: the principal
     * is then null and the answer is "not following".
     */
    @GetMapping("/api/sellers/{sellerId}/following")
    ResponseEntity<SellerFollowingStatusResponse> isFollowing(
            @PathVariable UUID sellerId, @AuthenticationPrincipal UserPrincipal principal) {
        boolean following = principal != null && sellerFollowApi.isFollowing(principal.getUserId(), sellerId);
        return ResponseEntity.ok(new SellerFollowingStatusResponse(following));
    }

    /**
     * Only the seller themself (principal id = {@code sellerId} with role SELLER); anyone else gets
     * 403 FOLLOWERS_LIST_FORBIDDEN. Anonymous requests are already 401 in SecurityConfig.
     */
    @GetMapping("/api/sellers/{sellerId}/followers")
    ResponseEntity<Page<FollowerResponse>> followers(
            @PathVariable UUID sellerId, @PageableDefault(size = 20) Pageable pageable,
            @AuthenticationPrincipal UserPrincipal principal) {
        if (!isTheSeller(principal, sellerId)) {
            throw new FollowersListForbiddenException();
        }
        return ResponseEntity.ok(listSellerFollowsUseCase.listFollowers(sellerId, capped(pageable))
                .map(FollowerResponse::from));
    }

    /** The principal's followed sellers. */
    @GetMapping("/api/buyer/followed-sellers")
    @PreAuthorize("hasRole('BUYER')")
    ResponseEntity<Page<FollowedSellerResponse>> followedSellers(
            @PageableDefault(size = 20) Pageable pageable, @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(listSellerFollowsUseCase.listFollowedSellers(principal.getUserId(), capped(pageable))
                .map(FollowedSellerResponse::from));
    }

    private static boolean isTheSeller(UserPrincipal principal, UUID sellerId) {
        return principal != null
                && sellerId.equals(principal.getUserId())
                && principal.getAuthorities().stream().anyMatch(a -> "ROLE_SELLER".equals(a.getAuthority()));
    }

    private static Pageable capped(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE));
    }
}
