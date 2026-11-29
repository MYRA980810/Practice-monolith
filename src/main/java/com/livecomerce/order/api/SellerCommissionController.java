package com.livecomerce.order.api;

import com.livecomerce.order.application.port.in.GetSellerCommissionUseCase;
import com.livecomerce.shared.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/seller/commission")
@RequiredArgsConstructor
class SellerCommissionController {

    private final GetSellerCommissionUseCase getSellerCommissionUseCase;

    /** The caller's own commission tier per channel; the seller is always the principal. */
    @GetMapping
    @PreAuthorize("hasRole('SELLER')")
    ResponseEntity<SellerCommissionResponse> get(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(SellerCommissionResponse.from(
                getSellerCommissionUseCase.getCommission(principal.getUserId())));
    }
}
