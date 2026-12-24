package com.logisphere.order_service.controller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

import com.logisphere.order_service.dto.OrderRequest;
import com.logisphere.order_service.entity.Order;
import com.logisphere.order_service.repository.OrderRepository;
import com.logisphere.order_service.security.JwtTokenUtil;
import com.logisphere.order_service.service.OrderService;

@RestController
@RequestMapping("/orders")
public class OrderController {

    private final OrderService orderService;
    private final OrderRepository orderRepository;

    @Value("${service.product.url:http://localhost:8083}")
    private String productUrl;

    public OrderController(OrderService orderService, OrderRepository orderRepository) {
        this.orderService = orderService;
        this.orderRepository = orderRepository;
    }

    @PostMapping
    public ResponseEntity<?> createOrder(
            @RequestBody OrderRequest request,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Authentication required."));
        }
        String role = JwtTokenUtil.extractRole(authHeader);
        Long jwtUserId = JwtTokenUtil.extractUserId(authHeader);
        if (role == null || jwtUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid or expired token."));
        }

        if ("CUSTOMER".equals(role)) {
            if (request.getCustomerId() == null) {
                request.setCustomerId(jwtUserId);
            } else if (!jwtUserId.equals(request.getCustomerId())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Customers can only place orders for their own account."));
            }
        } else if (!"ADMIN".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Only customers or administrators can place orders."));
        }

        try {
            return ResponseEntity.ok(orderService.createOrder(request, idempotencyKey));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getOrder(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Authentication required."));
        }
        String role = JwtTokenUtil.extractRole(authHeader);
        Long jwtUserId = JwtTokenUtil.extractUserId(authHeader);
        if (role == null || jwtUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid or expired token."));
        }

        Order order = orderService.getOrder(id);

        if ("CUSTOMER".equals(role)) {
            if (!jwtUserId.equals(order.getCustomerId())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "You can only view your own orders."));
            }
            return ResponseEntity.ok(order);
        }

        if ("ADMIN".equals(role) || "SUPPLIER".equals(role) || "DELIVERY_PERSON".equals(role)) {
            return ResponseEntity.ok(order);
        }

        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Insufficient permissions."));
    }

    @GetMapping
    public ResponseEntity<?> getAllOrders(
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Authentication required."));
        }
        String role = JwtTokenUtil.extractRole(authHeader);
        if (!"ADMIN".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Admin access required."));
        }
        return ResponseEntity.ok(orderRepository.findAll());
    }

    @GetMapping("/customer/{customerId}")
    public ResponseEntity<?> getCustomerOrders(
            @PathVariable Long customerId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Authentication required."));
        }
        String role = JwtTokenUtil.extractRole(authHeader);
        Long jwtUserId = JwtTokenUtil.extractUserId(authHeader);
        if (role == null || jwtUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid or expired token."));
        }

        if (!"ADMIN".equals(role) && !("CUSTOMER".equals(role) && jwtUserId.equals(customerId))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "You can only view your own order history."));
        }

        return ResponseEntity.ok(orderRepository.findByCustomerId(customerId));
    }

    @GetMapping("/supplier/{supplierId}")
    public ResponseEntity<?> getSupplierOrders(
            @PathVariable Long supplierId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Authentication required."));
        }
        String role = JwtTokenUtil.extractRole(authHeader);
        if ("SUPPLIER".equals(role)) {
            Long jwtUserId = JwtTokenUtil.extractUserId(authHeader);
            if (jwtUserId == null || !jwtUserId.equals(supplierId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
            }
        } else if (!"ADMIN".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        }

        try {
            RestTemplate restTemplate = new RestTemplate();
            HttpHeaders headers = new HttpHeaders();
            headers.set("Authorization", authHeader);
            HttpEntity<Void> entity = new HttpEntity<>(headers);
            @SuppressWarnings("rawtypes")
            ResponseEntity<List> response = restTemplate.exchange(
                    productUrl + "/products/supplier/" + supplierId,
                    HttpMethod.GET,
                    entity,
                    List.class
            );

            List<Long> productIds = new ArrayList<>();
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                for (Object obj : response.getBody()) {
                    @SuppressWarnings("rawtypes")
                    Map product = (Map) obj;
                    productIds.add(((Number) product.get("id")).longValue());
                }
            }

            if (productIds.isEmpty()) {
                return ResponseEntity.ok(Collections.emptyList());
            }

            return ResponseEntity.ok(orderRepository.findDistinctByItemsProductIdIn(productIds));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Failed to load supplier orders."));
        }
    }
}
