package com.livecomerce.order.api;

import com.livecomerce.order.application.port.in.ListOrdersUseCase;
import com.livecomerce.order.domain.OrderListFilter;
import com.livecomerce.shared.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The caller's own orders, paginated ({@code page}, {@code size}: default 20, capped at 100) and
 * always newest first ({@code createdAt} desc, then {@code id} desc): a client {@code sort} is
 * ignored. The party is always the principal; there is no seller/buyer id parameter.
 *
 * <p>Filters (all optional): {@code status} is one or more order statuses (repeated or
 * comma-separated); {@code channel} is {@code LIVE} or {@code STORE}; {@code from} (inclusive)
 * and {@code to} (exclusive) bound {@code createdAt} — see {@link OrderListFilter#parse} for the
 * accepted formats. An invalid value is a 400 with {@code code = INVALID_ORDER_FILTER}.
 */
@RestController
@RequiredArgsConstructor
class OrderListController {

    private final ListOrdersUseCase listOrdersUseCase;

    @GetMapping("/api/seller/orders")
    @PreAuthorize("hasRole('SELLER')")
    ResponseEntity<Page<OrderResponse>> listSellerOrders(
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) List<String> status,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @PageableDefault(size = 20) Pageable pageable,
            @AuthenticationPrincipal UserPrincipal principal) {

        var filter = OrderListFilter.parse(channel, status, from, to);
        var result = listOrdersUseCase.listSellerOrders(principal.getUserId(), filter, pageable);
        return ResponseEntity.ok(result.orders()
                .map(order -> OrderResponse.forSeller(order, result.imageUrlsFor(order))));
    }

    @GetMapping("/api/buyer/orders")
    @PreAuthorize("hasRole('BUYER')")
    ResponseEntity<Page<OrderResponse>> listBuyerOrders(
            @RequestParam(required = false) List<String> status,
            @PageableDefault(size = 20) Pageable pageable,
            @AuthenticationPrincipal UserPrincipal principal) {

        var filter = OrderListFilter.parse(null, status, null, null);
        var result = listOrdersUseCase.listBuyerOrders(principal.getUserId(), filter, pageable);
        return ResponseEntity.ok(result.orders()
                .map(order -> OrderResponse.from(order, result.imageUrlsFor(order))));
    }
}
