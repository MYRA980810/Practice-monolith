package com.livecomerce.order.api;

import com.livecomerce.order.application.port.in.ListOrdersUseCase;
import com.livecomerce.order.application.port.in.ListOrdersUseCase.OrderPage;
import com.livecomerce.order.domain.BuyerServiceFeeFixtures;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.OrderListFilter;
import com.livecomerce.shared.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/seller/orders and GET /api/buyer/orders. Method security is enabled so @PreAuthorize is enforced. */
@SuppressWarnings("null")
@WebMvcTest(
        controllers = OrderListController.class,
        excludeAutoConfiguration = {SecurityAutoConfiguration.class, SecurityFilterAutoConfiguration.class, OAuth2ClientAutoConfiguration.class, OAuth2ClientWebSecurityAutoConfiguration.class}
)
@Import(OrderListControllerTest.SecurityResolverConfig.class)
class OrderListControllerTest {

    @TestConfiguration
    @EnableMethodSecurity
    static class SecurityResolverConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }

    @Autowired MockMvc mvc;

    @MockitoBean ListOrdersUseCase listOrdersUseCase;

    private static final UUID USER_ID  = UUID.randomUUID();
    private static final UUID OTHER_ID = UUID.randomUUID();
    private static final UUID STORE_ID = UUID.randomUUID();
    private static final UUID LIVE_ID  = UUID.randomUUID();

    private static final OrderListFilter NO_FILTER = OrderListFilterMapper.toFilter(null, null, null, null);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String role) {
        var principal = new UserPrincipal(
                USER_ID, "user@test.com", "hash",
                List.of(new SimpleGrantedAuthority(role)), true
        );
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private static Order storeOrderSoldBy(UUID sellerId, UUID buyerId) {
        var order = Order.openForStore(buyerId, sellerId, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        order.addItem(UUID.randomUUID(), UUID.randomUUID(), "Playera Roja", new BigDecimal("199.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        return order;
    }

    private static OrderPage pageOf(Order order, Map<UUID, Map<UUID, String>> images) {
        Page<Order> page = new PageImpl<>(List.of(order), PageRequest.of(0, 20), 1);
        return new OrderPage(page, images);
    }

    // --- GET /api/seller/orders ---

    @Test
    void seller_getsTheirOrders_asAPageOfOrderResponses() throws Exception {
        authenticateAs("ROLE_SELLER");
        var productId = UUID.randomUUID();
        var order = Order.openForLive(OTHER_ID, USER_ID, LIVE_ID, STORE_ID, "MXN");
        order.addItem(productId, UUID.randomUUID(), "Playera Roja", new BigDecimal("199.00"), "MXN", 2, 10, OrderItemType.PRODUCT);
        when(listOrdersUseCase.listSellerOrders(eq(USER_ID), eq(NO_FILTER), any()))
                .thenReturn(pageOf(order, Map.of(LIVE_ID, Map.of(productId, "https://cdn.test/img.jpg"))));

        mvc.perform(get("/api/seller/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content[0].id").value(order.getId().toString()))
                .andExpect(jsonPath("$.content[0].sellerId").value(USER_ID.toString()))
                .andExpect(jsonPath("$.content[0].salesChannel").value("LIVE"))
                .andExpect(jsonPath("$.content[0].status").value("OPEN"))
                .andExpect(jsonPath("$.content[0].productsSubtotal").value(398.00))
                .andExpect(jsonPath("$.content[0].shippingTotal").exists())
                .andExpect(jsonPath("$.content[0].serviceFee").exists())
                .andExpect(jsonPath("$.content[0].total").value(398.00))
                .andExpect(jsonPath("$.content[0].items[0].productName").value("Playera Roja"))
                .andExpect(jsonPath("$.content[0].items[0].imageUrl").value("https://cdn.test/img.jpg"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    void seller_isAlwaysThePrincipal_aClientSuppliedSellerIdIsIgnored() throws Exception {
        authenticateAs("ROLE_SELLER");
        when(listOrdersUseCase.listSellerOrders(eq(USER_ID), any(), any()))
                .thenReturn(new OrderPage(Page.empty(), Map.of()));

        mvc.perform(get("/api/seller/orders").param("sellerId", OTHER_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());

        verify(listOrdersUseCase).listSellerOrders(eq(USER_ID), any(), any());
        verify(listOrdersUseCase, never()).listSellerOrders(eq(OTHER_ID), any(), any());
    }

    @Test
    void seller_filtersAndPagingAreForwarded() throws Exception {
        authenticateAs("ROLE_SELLER");
        var expectedFilter = OrderListFilterMapper.toFilter("STORE", List.of("PAID", "SHIPPED"), "2026-11-01", "2026-11-30T00:00:00Z");
        when(listOrdersUseCase.listSellerOrders(eq(USER_ID), eq(expectedFilter), any()))
                .thenReturn(new OrderPage(Page.empty(), Map.of()));

        mvc.perform(get("/api/seller/orders")
                        .param("channel", "STORE")
                        .param("status", "PAID", "SHIPPED")
                        .param("from", "2026-11-01")
                        .param("to", "2026-11-30T00:00:00Z")
                        .param("page", "2")
                        .param("size", "5"))
                .andExpect(status().isOk());

        verify(listOrdersUseCase).listSellerOrders(eq(USER_ID), eq(expectedFilter),
                argThat((Pageable p) -> p.getPageNumber() == 2 && p.getPageSize() == 5));
    }

    @Test
    void seller_commaSeparatedStatuses_areAccepted() throws Exception {
        authenticateAs("ROLE_SELLER");
        var expectedFilter = OrderListFilterMapper.toFilter(null, List.of("PAID", "SHIPPED"), null, null);
        when(listOrdersUseCase.listSellerOrders(eq(USER_ID), eq(expectedFilter), any()))
                .thenReturn(new OrderPage(Page.empty(), Map.of()));

        mvc.perform(get("/api/seller/orders").param("status", "PAID,SHIPPED"))
                .andExpect(status().isOk());

        verify(listOrdersUseCase).listSellerOrders(eq(USER_ID), eq(expectedFilter), any());
    }

    @Test
    void seller_unknownChannel_returns400WithCode() throws Exception {
        authenticateAs("ROLE_SELLER");

        mvc.perform(get("/api/seller/orders").param("channel", "MARKETPLACE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_FILTER"))
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/invalid-order-filter"))
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(listOrdersUseCase);
    }

    @Test
    void seller_unknownStatus_returns400WithCode() throws Exception {
        authenticateAs("ROLE_SELLER");

        mvc.perform(get("/api/seller/orders").param("status", "LOST"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_FILTER"));

        verifyNoInteractions(listOrdersUseCase);
    }

    @Test
    void seller_fromAfterTo_returns400WithCode() throws Exception {
        authenticateAs("ROLE_SELLER");

        mvc.perform(get("/api/seller/orders").param("from", "2026-11-30").param("to", "2026-11-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_FILTER"));

        verifyNoInteractions(listOrdersUseCase);
    }

    @Test
    void seller_malformedDate_returns400WithCode() throws Exception {
        authenticateAs("ROLE_SELLER");

        mvc.perform(get("/api/seller/orders").param("from", "yesterday"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_FILTER"));

        verifyNoInteractions(listOrdersUseCase);
    }

    @Test
    void seller_unencodedPlusInOffset_returns400HintingAtUrlEncoding() throws Exception {
        authenticateAs("ROLE_SELLER");

        // "?from=2026-11-01T00:00:00+02:00" sent unencoded reaches the server with a space.
        mvc.perform(get("/api/seller/orders").param("from", "2026-11-01T00:00:00 02:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_FILTER"))
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/invalid-order-filter"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("%2B")));

        verifyNoInteractions(listOrdersUseCase);
    }

    @Test
    void buyer_cannotListSellerOrders() throws Exception {
        authenticateAs("ROLE_BUYER");

        mvc.perform(get("/api/seller/orders"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(listOrdersUseCase);
    }

    @Test
    void admin_cannotListSellerOrders() throws Exception {
        authenticateAs("ROLE_ADMIN");

        mvc.perform(get("/api/seller/orders"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(listOrdersUseCase);
    }

    // --- GET /api/buyer/orders ---

    @Test
    void buyer_getsTheirOrderHistory_withoutCommission() throws Exception {
        authenticateAs("ROLE_BUYER");
        var order = storeOrderSoldBy(OTHER_ID, USER_ID);
        when(listOrdersUseCase.listBuyerOrders(eq(USER_ID), eq(NO_FILTER), any()))
                .thenReturn(pageOf(order, Map.of()));

        mvc.perform(get("/api/buyer/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(order.getId().toString()))
                .andExpect(jsonPath("$.content[0].buyerId").value(USER_ID.toString()))
                .andExpect(jsonPath("$.content[0].salesChannel").value("STORE"))
                .andExpect(jsonPath("$.content[0].serviceFee").exists())
                .andExpect(jsonPath("$.content[0].commissionRate").doesNotExist())
                .andExpect(jsonPath("$.content[0].commissionAmount").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void buyer_isAlwaysThePrincipal_andStatusIsForwarded() throws Exception {
        authenticateAs("ROLE_BUYER");
        var expectedFilter = OrderListFilterMapper.toFilter(null, List.of("DELIVERED"), null, null);
        when(listOrdersUseCase.listBuyerOrders(eq(USER_ID), eq(expectedFilter), any()))
                .thenReturn(new OrderPage(Page.empty(), Map.of()));

        mvc.perform(get("/api/buyer/orders")
                        .param("status", "DELIVERED")
                        .param("buyerId", OTHER_ID.toString()))
                .andExpect(status().isOk());

        verify(listOrdersUseCase).listBuyerOrders(eq(USER_ID), eq(expectedFilter), any());
        verify(listOrdersUseCase, never()).listBuyerOrders(eq(OTHER_ID), any(), any());
    }

    @Test
    void buyer_unknownStatus_returns400WithCode() throws Exception {
        authenticateAs("ROLE_BUYER");

        mvc.perform(get("/api/buyer/orders").param("status", "LOST"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_FILTER"));

        verifyNoInteractions(listOrdersUseCase);
    }

    @Test
    void seller_cannotListBuyerOrders() throws Exception {
        authenticateAs("ROLE_SELLER");

        mvc.perform(get("/api/buyer/orders"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(listOrdersUseCase);
    }
}
