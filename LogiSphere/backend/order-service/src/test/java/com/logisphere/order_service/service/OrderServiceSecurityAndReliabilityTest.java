package com.logisphere.order_service.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import com.logisphere.order_service.client.InventoryClient;
import com.logisphere.order_service.client.ProductClient;
import com.logisphere.order_service.client.ShipmentClient;
import com.logisphere.order_service.controller.OrderController;
import com.logisphere.order_service.dto.InventoryResponse;
import com.logisphere.order_service.dto.OrderItemRequest;
import com.logisphere.order_service.dto.OrderRequest;
import com.logisphere.order_service.entity.Order;
import com.logisphere.order_service.entity.OrderIdempotencyKey;
import com.logisphere.order_service.repository.OrderIdempotencyKeyRepository;
import com.logisphere.order_service.repository.OrderRepository;
import com.logisphere.order_service.security.JwtTokenUtil;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

class OrderServiceSecurityAndReliabilityTest {

    private static final String TEST_SECRET = "TestLogiSphereSecretKeyForUnitTestsOnly2026_123456";
    private OrderRepository orderRepository;
    private OrderIdempotencyKeyRepository idempotencyKeyRepository;
    private InventoryClient inventoryClient;
    private ShipmentClient shipmentClient;
    private ProductClient productClient;
    private KafkaTemplate<String, String> kafkaTemplate;
    private OrderService orderService;
    private OrderController orderController;

    private static String activeSecret() {
        String env = System.getenv("JWT_SECRET");
        return (env != null && !env.isBlank()) ? env : TEST_SECRET;
    }

    @BeforeAll
    static void initSecret() {
        String env = System.getenv("JWT_SECRET");
        if (env == null || env.isBlank()) {
            System.setProperty("jwt.secret", TEST_SECRET);
        }
    }

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        idempotencyKeyRepository = mock(OrderIdempotencyKeyRepository.class);
        inventoryClient = mock(InventoryClient.class);
        shipmentClient = mock(ShipmentClient.class);
        productClient = mock(ProductClient.class);
        kafkaTemplate = mock(KafkaTemplate.class);
        orderService = new OrderService(
                orderRepository, idempotencyKeyRepository, inventoryClient, shipmentClient, productClient, kafkaTemplate
        );
        orderController = new OrderController(orderService, orderRepository);
    }

    private String userBearer(Long userId, String role) {
        SecretKey key = Keys.hmacShaKeyFor(activeSecret().getBytes(StandardCharsets.UTF_8));
        return "Bearer " + Jwts.builder()
                .subject("u" + userId + "@test.com")
                .claim("userId", userId)
                .claim("role", role)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key)
                .compact();
    }

    private OrderRequest makeRequest(Long customerId, Long productId, int qty, BigDecimal clientPrice) {
        OrderItemRequest item = new OrderItemRequest();
        item.setProductId(productId);
        item.setQuantity(qty);
        item.setPrice(clientPrice);
        OrderRequest req = new OrderRequest();
        req.setCustomerId(customerId);
        req.setCustomerName("Test \"Buyer\"");
        req.setDeliveryAddress("1 Main St");
        req.setItems(List.of(item));
        return req;
    }

    @Test
    void createOrder_usesAuthoritativeProductPrice_ignoringTamperedClientPrice() {
        when(idempotencyKeyRepository.findById("idem-price-1")).thenReturn(Optional.empty());
        when(productClient.getProduct(10L)).thenReturn(Map.of(
                "id", 10L, "name", "Widget", "price", 250.50, "imageUrl", "https://example.com/w.png"
        ));
        InventoryResponse inv = new InventoryResponse();
        inv.setProductId(10L);
        inv.setQuantity(10);
        when(inventoryClient.getInventory(10L)).thenReturn(inv);
        when(orderRepository.save(any(Order.class))).thenAnswer(a -> {
            Order o = a.getArgument(0);
            ReflectionTestUtils.setField(o, "id", 99L);
            return o;
        });

        Order saved = orderService.createOrder(makeRequest(5L, 10L, 2, new BigDecimal("0.01")), "idem-price-1");

        assertEquals(0, new BigDecimal("501.00").compareTo(saved.getTotalAmount()));
        assertEquals(0, new BigDecimal("250.50").compareTo(saved.getItems().get(0).getPrice()));
        verify(inventoryClient, times(1)).removeStock(10L, 2);
        verify(idempotencyKeyRepository, times(1)).save(any(OrderIdempotencyKey.class));
        verify(kafkaTemplate, times(1)).send(eq("order.created"), eq("99"), anyString());
    }

    @Test
    void createOrder_compensatesInventory_whenOrderSaveFails() {
        when(productClient.getProduct(10L)).thenReturn(Map.of("id", 10L, "name", "Widget", "price", 100));
        InventoryResponse inv = new InventoryResponse();
        inv.setProductId(10L);
        inv.setQuantity(5);
        when(inventoryClient.getInventory(10L)).thenReturn(inv);
        when(orderRepository.save(any(Order.class))).thenThrow(new RuntimeException("DB write failure"));

        assertThrows(RuntimeException.class, () -> orderService.createOrder(makeRequest(5L, 10L, 2, BigDecimal.TEN)));

        verify(inventoryClient, times(1)).removeStock(10L, 2);
        verify(inventoryClient, times(1)).addStock(10L, 2);
    }

    @Test
    void createOrder_withExistingPersistentIdempotencyKey_doesNotDeductTwice() {
        Order persisted = new Order();
        ReflectionTestUtils.setField(persisted, "id", 42L);
        when(idempotencyKeyRepository.findById("same-key-1"))
                .thenReturn(Optional.of(new OrderIdempotencyKey("same-key-1", 42L, LocalDateTime.now())));
        when(orderRepository.findById(42L)).thenReturn(Optional.of(persisted));

        Order result = orderService.createOrder(makeRequest(5L, 10L, 1, new BigDecimal("50")), "same-key-1");

        assertEquals(42L, result.getId());
        verifyNoInteractions(inventoryClient);
        verifyNoInteractions(productClient);
    }

    @Test
    void controller_enforcesAuthAndOwnership_andRejectsInternalTokenAsUser() {
        OrderRequest req = makeRequest(5L, 10L, 1, BigDecimal.TEN);
        String internalAsBearer = "Bearer " + JwtTokenUtil.generateInternalServiceToken("order-service");

        assertEquals(HttpStatus.UNAUTHORIZED, orderController.createOrder(req, null, null).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, orderController.createOrder(req, internalAsBearer, null).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, orderController.createOrder(req, userBearer(99L, "CUSTOMER"), null).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, orderController.getCustomerOrders(5L, null).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, orderController.getCustomerOrders(5L, userBearer(99L, "CUSTOMER")).getStatusCode());

        when(orderRepository.findByCustomerId(5L)).thenReturn(List.of());
        ResponseEntity<?> ownResp = orderController.getCustomerOrders(5L, userBearer(5L, "CUSTOMER"));
        assertEquals(HttpStatus.OK, ownResp.getStatusCode());
    }
}
