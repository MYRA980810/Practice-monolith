package com.livecomerce.seller.api;

import com.livecomerce.seller.application.port.in.GetSellerProfileUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Public (permitAll for GET in SecurityConfig): a seller's profile card. */
@RestController
@RequiredArgsConstructor
class SellerProfileController {

    private final GetSellerProfileUseCase getSellerProfileUseCase;

    @GetMapping("/api/sellers/{sellerId}/profile")
    ResponseEntity<SellerProfileResponse> getProfile(@PathVariable UUID sellerId) {
        return ResponseEntity.ok(SellerProfileResponse.from(getSellerProfileUseCase.getProfile(sellerId)));
    }
}
