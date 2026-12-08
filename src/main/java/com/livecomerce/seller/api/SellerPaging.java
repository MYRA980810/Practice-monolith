package com.livecomerce.seller.api;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * Paging of the seller module's lists: the page size is clamped to {@value #MAX_PAGE_SIZE} (not
 * rejected) and the client sort is dropped, because every list has a fixed order. The global
 * resolver limit (PaginationConfig) clamps too; this keeps the rule local to the controllers and
 * their slice tests.
 */
final class SellerPaging {

    static final int MAX_PAGE_SIZE = 100;

    private SellerPaging() {}

    static Pageable capped(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE));
    }
}
