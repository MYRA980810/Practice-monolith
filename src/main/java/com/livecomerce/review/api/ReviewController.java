package com.livecomerce.review.api;

import com.livecomerce.review.application.port.in.ListProductReviewsUseCase;
import com.livecomerce.review.application.port.in.ListSellerReviewsUseCase;
import com.livecomerce.review.application.port.in.SubmitReviewUseCase;
import com.livecomerce.shared.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
class ReviewController {

    private final SubmitReviewUseCase submitReviewUseCase;
    private final ListSellerReviewsUseCase listSellerReviewsUseCase;
    private final ListProductReviewsUseCase listProductReviewsUseCase;

    @PostMapping("/api/orders/{orderId}/review")
    @PreAuthorize("hasRole('BUYER')")
    ResponseEntity<ReviewResponse> submitReview(
            @PathVariable UUID orderId,
            @Valid @RequestBody SubmitReviewRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        var productRatings = request.productRatings().stream()
                .map(r -> new SubmitReviewUseCase.ProductRatingInput(r.orderItemId(), r.rating()))
                .toList();

        var review = submitReviewUseCase.submitReview(new SubmitReviewUseCase.SubmitReviewCommand(
                orderId,
                principal.getUserId(),
                request.descriptionAccuracyRating(),
                request.packagingConditionRating(),
                request.deliveryTimelinessRating(),
                request.sellerAttentionRating(),
                request.comment(),
                request.anonymous(),
                request.photoUrls(),
                productRatings
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(ReviewResponse.from(review));
    }

    @GetMapping("/api/sellers/{sellerId}/reviews")
    ResponseEntity<Page<SellerReviewResponse>> listSellerReviews(
            @PathVariable UUID sellerId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(listSellerReviewsUseCase.listBySeller(sellerId, pageable).map(SellerReviewResponse::from));
    }

    /** Kept for compatibility: a store shows its owner's (seller) reviews. */
    @GetMapping("/api/stores/{storeId}/reviews")
    ResponseEntity<Page<SellerReviewResponse>> listStoreReviews(
            @PathVariable UUID storeId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(listSellerReviewsUseCase.listByStore(storeId, pageable).map(SellerReviewResponse::from));
    }

    @GetMapping("/api/products/{id}/reviews")
    ResponseEntity<Page<ProductReviewResponse>> listProductReviews(
            @PathVariable UUID id,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(listProductReviewsUseCase.listByProduct(id, pageable).map(ProductReviewResponse::from));
    }
}
