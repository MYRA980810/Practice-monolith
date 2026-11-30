package com.livecomerce.order.api;

import com.livecomerce.order.application.InvalidOrderStateException;
import com.livecomerce.order.application.OrderNotFoundException;
import com.livecomerce.order.application.OrderNotOwnedByBuyerException;
import com.livecomerce.order.application.OrderNotOwnedBySellerException;
import com.livecomerce.order.application.port.in.*;
import com.livecomerce.order.application.port.in.GetOrderUseCase.ReadyToShipResult;
import com.livecomerce.order.domain.BuyerServiceFeeFixtures;
import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderItemType;
import com.livecomerce.order.domain.OrderStatus;
import com.livecomerce.shared.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SuppressWarnings("null")
@WebMvcTest(
        controllers = OrderController.class,
        excludeAutoConfiguration = {SecurityAutoConfiguration.class, SecurityFilterAutoConfiguration.class, OAuth2ClientAutoConfiguration.class, OAuth2ClientWebSecurityAutoConfiguration.class}
)
@Import(OrderControllerTest.SecurityResolverConfig.class)
class OrderControllerTest {

    @TestConfiguration
    static class SecurityResolverConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }

    @Autowired MockMvc mvc;

    @MockitoBean PlaceOrderItemUseCase placeOrderItemUseCase;
    @MockitoBean FinalizeOrderUseCase finalizeOrderUseCase;
    @MockitoBean GetOrderUseCase getOrderUseCase;
    @MockitoBean ShipOrderUseCase shipOrderUseCase;
    @MockitoBean DeliverOrderUseCase deliverOrderUseCase;

    private static final UUID BUYER_ID  = UUID.randomUUID();
    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID STORE_ID  = UUID.randomUUID();
    private static final UUID ORDER_ID  = UUID.randomUUID();
    private static final UUID LIVE_ID   = UUID.randomUUID();

    @BeforeEach
    void setUpBuyerPrincipal() {
        setPrincipal(BUYER_ID, "ROLE_BUYER");
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void setPrincipal(UUID userId, String role) {
        var principal = new UserPrincipal(
                userId, "user@test.com", "hash",
                List.of(new SimpleGrantedAuthority(role)), true
        );
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private static Order buildOrder() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
        order.addItem(UUID.randomUUID(), UUID.randomUUID(), "Playera Roja", new BigDecimal("199.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        return order;
    }

    // --- POST /api/orders/items ---

    @Test
    void placeItem_withValidRequest_returns201WithOrder() throws Exception {
        var productId = UUID.randomUUID();
        var variantId = UUID.randomUUID();
        when(placeOrderItemUseCase.placeItem(any())).thenReturn(buildOrder());

        mvc.perform(post("/api/orders/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s","variantId":"%s","quantity":2}
                                """.formatted(productId, variantId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[0].productName").value("Playera Roja"));

        verify(placeOrderItemUseCase).placeItem(
                PlaceOrderItemUseCase.PlaceOrderItemCommand.forStore(BUYER_ID, productId, variantId, 2));
    }

    @Test
    void placeItem_ignoresClientSuppliedStorePriceNameAndCurrency() throws Exception {
        var productId = UUID.randomUUID();
        var variantId = UUID.randomUUID();
        when(placeOrderItemUseCase.placeItem(any())).thenReturn(buildOrder());

        mvc.perform(post("/api/orders/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "storeId":"%s",
                                  "productId":"%s",
                                  "variantId":"%s",
                                  "productName":"Cheap",
                                  "unitPrice":0.01,
                                  "currency":"USD",
                                  "quantity":1
                                }
                                """.formatted(STORE_ID, productId, variantId)))
                .andExpect(status().isCreated());

        // Only product, variant and quantity reach the use case; the rest is resolved server-side.
        verify(placeOrderItemUseCase).placeItem(
                PlaceOrderItemUseCase.PlaceOrderItemCommand.forStore(BUYER_ID, productId, variantId, 1));
    }

    @Test
    void placeItem_withLiveSessionId_returns400_livePurchasesGoThroughTheLiveBuyEndpoint() throws Exception {
        mvc.perform(post("/api/orders/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"liveSessionId":"%s","productId":"%s","variantId":"%s","quantity":1}
                                """.formatted(LIVE_ID, UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isBadRequest());

        org.mockito.Mockito.verifyNoInteractions(placeOrderItemUseCase);
    }

    @Test
    void placeItem_withoutVariant_returns400() throws Exception {
        mvc.perform(post("/api/orders/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s","quantity":1}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void placeItem_withMissingFields_returns400() throws Exception {
        mvc.perform(post("/api/orders/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    // --- GET /api/orders/active ---

    @Test
    void getActive_whenOrderExists_returns200() throws Exception {
        when(getOrderUseCase.getActiveOrder(BUYER_ID, LIVE_ID)).thenReturn(Optional.of(buildOrder()));

        mvc.perform(get("/api/orders/active").param("liveSessionId", LIVE_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void getActive_whenNoOrder_returns204() throws Exception {
        when(getOrderUseCase.getActiveOrder(any(), any())).thenReturn(Optional.empty());

        mvc.perform(get("/api/orders/active").param("liveSessionId", LIVE_ID.toString()))
                .andExpect(status().isNoContent());
    }

    // --- POST /api/orders/{id}/finalize ---

    @Test
    void finalize_withValidRequest_returns200() throws Exception {
        var finalized = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
        when(finalizeOrderUseCase.finalizeOrder(any())).thenReturn(finalized);

        mvc.perform(post("/api/orders/{id}/finalize", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"shippingAddress":"Calle 123, CDMX"}
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void finalize_whenOrderAlreadyFinalized_returns409() throws Exception {
        when(finalizeOrderUseCase.finalizeOrder(any()))
                .thenThrow(new InvalidOrderStateException(ORDER_ID, OrderStatus.PAID, "finalize"));

        mvc.perform(post("/api/orders/{id}/finalize", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"shippingAddress":"Calle 123"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/invalid-order-state"));
    }

    // --- GET /api/orders/{id} ---

    @Test
    void getById_whenOrderExists_returns200() throws Exception {
        when(getOrderUseCase.getById(ORDER_ID, BUYER_ID)).thenReturn(buildOrder());

        mvc.perform(get("/api/orders/{id}", ORDER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buyerId").value(BUYER_ID.toString()));
    }

    @Test
    void getById_whenNotFound_returns404() throws Exception {
        when(getOrderUseCase.getById(ORDER_ID, BUYER_ID)).thenThrow(new OrderNotFoundException(ORDER_ID));

        mvc.perform(get("/api/orders/{id}", ORDER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/order-not-found"));
    }

    @Test
    void getById_whenNotOwner_returns403() throws Exception {
        var strangerId = UUID.randomUUID();
        setPrincipal(strangerId, "ROLE_BUYER");
        when(getOrderUseCase.getById(ORDER_ID, strangerId))
                .thenThrow(new AccessDeniedException("Order does not belong to user"));

        mvc.perform(get("/api/orders/{id}", ORDER_ID))
                .andExpect(status().isForbidden());
    }

    @Test
    void getById_asOwningSeller_returns200() throws Exception {
        var sellerId = UUID.randomUUID();
        setPrincipal(sellerId, "ROLE_SELLER");
        when(getOrderUseCase.getById(ORDER_ID, sellerId)).thenReturn(buildOrder());

        mvc.perform(get("/api/orders/{id}", ORDER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storeId").value(STORE_ID.toString()));
    }

    // --- GET /api/orders?liveSessionId= (SELLER, JWT-scoped storeId) ---

    @Test
    void getByLive_asSeller_returns200WithListAndImageUrls() throws Exception {
        var sellerId = UUID.randomUUID();
        setPrincipal(sellerId, "ROLE_SELLER");
        var order = buildOrder();
        var productId = order.getItems().get(0).getProductId();
        when(getOrderUseCase.getReadyToShipByLive(sellerId, LIVE_ID))
                .thenReturn(new ReadyToShipResult(List.of(order), java.util.Map.of(productId, "https://cdn.test/img.jpg")));

        mvc.perform(get("/api/orders").param("liveSessionId", LIVE_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].storeId").value(STORE_ID.toString()))
                .andExpect(jsonPath("$[0].items[0].imageUrl").value("https://cdn.test/img.jpg"));
    }

    @Test
    void getByLive_foreignLive_returns200WithEmptyList() throws Exception {
        var sellerId = UUID.randomUUID();
        setPrincipal(sellerId, "ROLE_SELLER");
        var foreignLiveId = UUID.randomUUID();
        when(getOrderUseCase.getReadyToShipByLive(sellerId, foreignLiveId))
                .thenReturn(new ReadyToShipResult(List.of(), java.util.Map.of()));

        mvc.perform(get("/api/orders").param("liveSessionId", foreignLiveId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void getByLive_clientSuppliedStoreIdIgnored_storeIdAlwaysResolvedFromJwt() throws Exception {
        var sellerId = UUID.randomUUID();
        setPrincipal(sellerId, "ROLE_SELLER");
        when(getOrderUseCase.getReadyToShipByLive(sellerId, LIVE_ID))
                .thenReturn(new ReadyToShipResult(List.of(), java.util.Map.of()));

        mvc.perform(get("/api/orders")
                        .param("storeId", UUID.randomUUID().toString())
                        .param("liveSessionId", LIVE_ID.toString()))
                .andExpect(status().isOk());

        verify(getOrderUseCase).getReadyToShipByLive(sellerId, LIVE_ID);
    }

    @Test
    void getByLive_missingImageUrl_returnsNullImageUrl() throws Exception {
        var sellerId = UUID.randomUUID();
        setPrincipal(sellerId, "ROLE_SELLER");
        var order = buildOrder();
        when(getOrderUseCase.getReadyToShipByLive(sellerId, LIVE_ID))
                .thenReturn(new ReadyToShipResult(List.of(order), java.util.Map.of()));

        mvc.perform(get("/api/orders").param("liveSessionId", LIVE_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].items[0].imageUrl").doesNotExist());
    }

    // --- POST /api/orders/{id}/ship (SELLER) ---

    @Test
    void ship_asSeller_passesTheAuthenticatedSellerToTheUseCase() throws Exception {
        var sellerId = UUID.randomUUID();
        setPrincipal(sellerId, "ROLE_SELLER");
        var shipped = buildOrder();
        when(shipOrderUseCase.ship(any())).thenReturn(shipped);

        mvc.perform(post("/api/orders/{id}/ship", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"trackingNumber":"MX123456789"}
                                """))
                .andExpect(status().isOk());

        verify(shipOrderUseCase).ship(new ShipOrderUseCase.ShipOrderCommand(ORDER_ID, sellerId, "MX123456789"));
    }

    @Test
    void ship_orderOfAnotherSeller_returns403() throws Exception {
        var sellerId = UUID.randomUUID();
        setPrincipal(sellerId, "ROLE_SELLER");
        when(shipOrderUseCase.ship(any())).thenThrow(new OrderNotOwnedBySellerException(ORDER_ID, sellerId));

        mvc.perform(post("/api/orders/{id}/ship", ORDER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"trackingNumber":"MX123456789"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/order-not-owned-by-seller"));
    }

    // --- POST /api/orders/{id}/deliver (BUYER) ---

    @Test
    void deliver_returns200() throws Exception {
        var delivered = buildOrder();
        when(deliverOrderUseCase.deliver(any())).thenReturn(delivered);

        mvc.perform(post("/api/orders/{id}/deliver", ORDER_ID))
                .andExpect(status().isOk());

        verify(deliverOrderUseCase).deliver(new DeliverOrderUseCase.DeliverOrderCommand(ORDER_ID, BUYER_ID));
    }

    @Test
    void deliver_whenNotOwned_returns403() throws Exception {
        when(deliverOrderUseCase.deliver(any()))
                .thenThrow(new OrderNotOwnedByBuyerException(ORDER_ID, BUYER_ID));

        mvc.perform(post("/api/orders/{id}/deliver", ORDER_ID))
                .andExpect(status().isForbidden());
    }

    @Test
    void deliver_whenWrongStatus_returns409() throws Exception {
        when(deliverOrderUseCase.deliver(any()))
                .thenThrow(new InvalidOrderStateException(ORDER_ID, OrderStatus.PAID, "deliver"));

        mvc.perform(post("/api/orders/{id}/deliver", ORDER_ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/invalid-order-state"));
    }

    // --- frozen commission: visible to the seller, never to the buyer ---

    private static Order buildPaidOrderWithCommission() {
        var order = Order.openForLive(BUYER_ID, SELLER_ID, LIVE_ID, STORE_ID, "MXN");
        var item = order.addItem(UUID.randomUUID(), UUID.randomUUID(), "Playera Roja", new BigDecimal("200.00"), "MXN", 1, 10, OrderItemType.PRODUCT);
        order.confirmItemPayment(item.getId());
        order.finalizeWith("Calle 123");
        order.freezeCommission(new BigDecimal("0.08"));
        return order;
    }

    @Test
    void getById_asBuyer_neverExposesTheCommission() throws Exception {
        when(getOrderUseCase.getById(ORDER_ID, BUYER_ID)).thenReturn(buildPaidOrderWithCommission());

        mvc.perform(get("/api/orders/{id}", ORDER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.commissionRate").doesNotExist())
                .andExpect(jsonPath("$.commissionAmount").doesNotExist());
    }

    @Test
    void getById_asTheOrdersSeller_exposesTheFrozenCommission() throws Exception {
        setPrincipal(SELLER_ID, "ROLE_SELLER");
        when(getOrderUseCase.getById(ORDER_ID, SELLER_ID)).thenReturn(buildPaidOrderWithCommission());

        mvc.perform(get("/api/orders/{id}", ORDER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.commissionRate").value(0.08))
                .andExpect(jsonPath("$.commissionAmount").value(16.00));
    }

    @Test
    void readyToShip_exposesTheFrozenCommissionToTheSeller() throws Exception {
        setPrincipal(SELLER_ID, "ROLE_SELLER");
        when(getOrderUseCase.getReadyToShipByLive(SELLER_ID, LIVE_ID))
                .thenReturn(new ReadyToShipResult(List.of(buildPaidOrderWithCommission()), java.util.Map.of()));

        mvc.perform(get("/api/orders").param("liveSessionId", LIVE_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].commissionRate").value(0.08))
                .andExpect(jsonPath("$[0].commissionAmount").value(16.00));
    }

    // --- buyer service fee: disclosed to buyer and seller, part of the order total ---

    private static Order buildStoreOrder() {
        var order = Order.openForStore(BUYER_ID, SELLER_ID, STORE_ID, "MXN", BuyerServiceFeeFixtures.approved());
        order.addItem(UUID.randomUUID(), UUID.randomUUID(), "Playera Roja", new BigDecimal("199.00"), "MXN", 2, 10, OrderItemType.PRODUCT);
        return order;
    }

    @Test
    void placeItem_storeOrder_disclosesTheServiceFeeAndTheTotalBeforePayment() throws Exception {
        when(placeOrderItemUseCase.placeItem(any())).thenReturn(buildStoreOrder());

        mvc.perform(post("/api/orders/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s","variantId":"%s","quantity":2}
                                """.formatted(UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.serviceFee").value(2.00))
                .andExpect(jsonPath("$.total").value(400.00));
    }

    @Test
    void getById_asTheOrdersSeller_showsTheServiceFeeToo() throws Exception {
        setPrincipal(SELLER_ID, "ROLE_SELLER");
        when(getOrderUseCase.getById(ORDER_ID, SELLER_ID)).thenReturn(buildStoreOrder());

        mvc.perform(get("/api/orders/{id}", ORDER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceFee").value(2.00))
                .andExpect(jsonPath("$.total").value(400.00));
    }

    @Test
    void getById_liveOrder_hasAZeroServiceFee() throws Exception {
        when(getOrderUseCase.getById(ORDER_ID, BUYER_ID)).thenReturn(buildOrder());

        mvc.perform(get("/api/orders/{id}", ORDER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceFee").value(0.00))
                .andExpect(jsonPath("$.total").value(199.00));
    }

    // --- amount breakdown: productsSubtotal + shippingTotal + serviceFee = total ---

    @Test
    void getById_storeOrder_exposesTheAmountBreakdown() throws Exception {
        var order = buildStoreOrder();
        order.addItem(null, null, "Envío", new BigDecimal("99.00"), "MXN", 1, 10, OrderItemType.SHIPPING);
        when(getOrderUseCase.getById(ORDER_ID, BUYER_ID)).thenReturn(order);

        mvc.perform(get("/api/orders/{id}", ORDER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productsSubtotal").value(398.00))
                .andExpect(jsonPath("$.shippingTotal").value(99.00))
                .andExpect(jsonPath("$.serviceFee").value(2.00))
                .andExpect(jsonPath("$.total").value(499.00));
    }

    @Test
    void getById_cancelledStoreOrder_showsNoServiceFee() throws Exception {
        var order = buildStoreOrder();
        order.finalizeWith("Calle 1");
        when(getOrderUseCase.getById(ORDER_ID, BUYER_ID)).thenReturn(order);

        mvc.perform(get("/api/orders/{id}", ORDER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.productsSubtotal").value(398.00))
                .andExpect(jsonPath("$.shippingTotal").value(0.00))
                .andExpect(jsonPath("$.serviceFee").value(0.00))
                .andExpect(jsonPath("$.total").value(398.00));
    }

    @Test
    void getActive_liveOrder_exposesSellerChannelAndTheAmountBreakdown() throws Exception {
        when(getOrderUseCase.getActiveOrder(BUYER_ID, LIVE_ID)).thenReturn(Optional.of(buildOrder()));

        mvc.perform(get("/api/orders/active").param("liveSessionId", LIVE_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sellerId").value(SELLER_ID.toString()))
                .andExpect(jsonPath("$.salesChannel").value("LIVE"))
                .andExpect(jsonPath("$.productsSubtotal").value(199.00))
                .andExpect(jsonPath("$.shippingTotal").value(0.00))
                .andExpect(jsonPath("$.serviceFee").value(0.00))
                .andExpect(jsonPath("$.total").value(199.00));
    }
}
