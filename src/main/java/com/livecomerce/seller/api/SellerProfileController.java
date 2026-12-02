package com.livecomerce.seller.api;

import com.livecomerce.seller.application.port.in.GetSellerProfileUseCase;
import com.livecomerce.shared.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Public (permitAll for GET in SecurityConfig): a seller's profile card. The principal is null for
 * an anonymous visitor, whose {@code isFollowing} is then false.
 */
@RestController
@RequiredArgsConstructor
class SellerProfileController {

    private final GetSellerProfileUseCase getSellerProfileUseCase;

    @GetMapping("/api/sellers/{sellerId}/profile")
    ResponseEntity<SellerProfileResponse> getProfile(@PathVariable UUID sellerId,
                                                     @AuthenticationPrincipal UserPrincipal principal) {
        var viewerId = principal == null ? null : principal.getUserId();
        return ResponseEntity.ok(SellerProfileResponse.from(getSellerProfileUseCase.getProfile(sellerId, viewerId)));
    }
}
