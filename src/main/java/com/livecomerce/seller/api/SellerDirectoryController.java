package com.livecomerce.seller.api;

import com.livecomerce.seller.application.port.in.SearchSellersUseCase;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The buyer's seller directory. {@code q} (optional, at most {@value #MAX_QUERY_LENGTH} characters,
 * else 400) matches alias, first and last name ignoring case and accents; blank = no filter.
 * Paginated ({@code page}, {@code size}: default 20, clamped to {@value SellerPaging#MAX_PAGE_SIZE})
 * in a fixed order: live first, rating desc (unrated last), review count desc, newest first; a
 * client {@code sort} is ignored. BUYER only; anonymous requests are 401 in SecurityConfig.
 */
@RestController
@RequiredArgsConstructor
class SellerDirectoryController {

    static final int MAX_QUERY_LENGTH = 100;

    private final SearchSellersUseCase searchSellersUseCase;

    @GetMapping("/api/sellers")
    @PreAuthorize("hasRole('BUYER')")
    ResponseEntity<Page<SellerDirectoryCardResponse>> search(
            @RequestParam(required = false) @Size(max = MAX_QUERY_LENGTH) String q,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(searchSellersUseCase.search(q, SellerPaging.capped(pageable))
                .map(SellerDirectoryCardResponse::from));
    }
}
