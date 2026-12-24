package com.logisphere.order_service.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.logisphere.order_service.client.InventoryClient;
import com.logisphere.order_service.client.ProductClient;
import com.logisphere.order_service.client.ShipmentClient;
import com.logisphere.order_service.dto.InventoryResponse;
import com.logisphere.order_service.dto.OrderItemRequest;
import com.logisphere.order_service.dto.OrderRequest;
import com.logisphere.order_service.entity.Order;
import com.logisphere.order_service.entity.OrderIdempotencyKey;
import com.logisphere.order_service.entity.OrderItem;
import com.logisphere.order_service.entity.OrderStatus;
import com.logisphere.order_service.repository.OrderIdempotencyKeyRepository;
import com.logisphere.order_service.repository.OrderRepository;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private record DeductedStock(Long productId, int quantity) {}
    private record ValidatedLine(Long productId, int quantity, BigDecimal authoritativePrice, String productName, String imageUrl) {}

    private final OrderRepository orderRepository;
    private final OrderIdempotencyKeyRepository idempotencyKeyRepository;
    private final InventoryClient inventoryClient;
    private final ShipmentClient shipmentClient;
    private final ProductClient productClient;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public OrderService(
            OrderRepository orderRepository,
            OrderIdempotencyKeyRepository idempotencyKeyRepository,
            InventoryClient inventoryClient,
            ShipmentClient shipmentClient,
            ProductClient productClient,
            KafkaTemplate<String, String> kafkaTemplate) {
        this.orderRepository = orderRepository;
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.inventoryClient = inventoryClient;
        this.shipmentClient = shipmentClient;
        this.productClient = productClient;
        this.kafkaTemplate = kafkaTemplate;
    }

    public Order createOrder(OrderRequest request) {
        return createOrder(request, null);
    }

    public Order createOrder(OrderRequest request, String idempotencyKey) {
        String cleanKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : null;
        if (cleanKey != null && cleanKey.length() > 128) {
            throw new IllegalArgumentException("Idempotency-Key must be at most 128 characters");
        }

        if (cleanKey != null) {
            Optional<OrderIdempotencyKey> existing = idempotencyKeyRepository.findById(cleanKey);
            if (existing.isPresent()) {
                return orderRepository.findById(existing.get().getOrderId())
                        .orElseThrow(() -> new IllegalStateException("Order not found for idempotency key"));
            }
        }

        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new IllegalArgumentException("Order must contain at least one product");
        }

        // Validate items, fetch authoritative price from product-service, and pre-check stock.
        List<ValidatedLine> validatedLines = new ArrayList<>();
        for (OrderItemRequest itemRequest : request.getItems()) {
            if (itemRequest.getProductId() == null) {
                throw new IllegalArgumentException("Product ID is required");
            }
            if (itemRequest.getQuantity() == null || itemRequest.getQuantity() <= 0) {
                throw new IllegalArgumentException("Product quantity must be greater than 0");
            }

            Map<String, Object> prod = productClient.getProduct(itemRequest.getProductId());
            if (prod == null || prod.get("price") == null) {
                throw new IllegalArgumentException("Product not found or missing price for ID: " + itemRequest.getProductId());
            }

            BigDecimal authoritativePrice = new BigDecimal(prod.get("price").toString());
            if (authoritativePrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Invalid product price for ID: " + itemRequest.getProductId());
            }

            String prodName = prod.get("name") != null
                    ? prod.get("name").toString()
                    : (itemRequest.getProductName() != null && !itemRequest.getProductName().isBlank()
                            ? itemRequest.getProductName()
                            : "Product #" + itemRequest.getProductId());
            String imgUrl = prod.get("imageUrl") != null
                    ? prod.get("imageUrl").toString()
                    : itemRequest.getImageUrl();

            InventoryResponse inventory = inventoryClient.getInventory(itemRequest.getProductId());
            if (inventory == null) {
                throw new IllegalStateException("Inventory not found for product ID: " + itemRequest.getProductId());
            }
            if (inventory.getQuantity() < itemRequest.getQuantity()) {
                throw new IllegalStateException(
                        "Insufficient stock for product ID: " + itemRequest.getProductId()
                                + ". Available: " + inventory.getQuantity()
                                + ", Requested: " + itemRequest.getQuantity()
                );
            }

            validatedLines.add(new ValidatedLine(
                    itemRequest.getProductId(),
                    itemRequest.getQuantity(),
                    authoritativePrice,
                    prodName,
                    imgUrl
            ));
        }

        // Deduct inventory atomically and track deductions for compensation if anything fails.
        List<DeductedStock> deducted = new ArrayList<>();
        Order savedOrder;
        try {
            for (ValidatedLine line : validatedLines) {
                inventoryClient.removeStock(line.productId(), line.quantity());
                deducted.add(new DeductedStock(line.productId(), line.quantity()));
            }

            Order order = new Order();
            order.setCustomerId(request.getCustomerId());
            order.setCustomerName(request.getCustomerName());
            order.setDeliveryAddress(request.getDeliveryAddress() != null ? request.getDeliveryAddress() : "Default Delivery Address");
            order.setStatus(OrderStatus.PLACED);

            BigDecimal total = BigDecimal.ZERO;
            for (ValidatedLine line : validatedLines) {
                OrderItem item = new OrderItem();
                item.setProductId(line.productId());
                item.setQuantity(line.quantity());
                item.setPrice(line.authoritativePrice());
                item.setProductName(line.productName());
                item.setImageUrl(line.imageUrl());
                item.setOrder(order);
                order.getItems().add(item);

                total = total.add(line.authoritativePrice().multiply(BigDecimal.valueOf(line.quantity())));
            }
            order.setTotalAmount(total);

            savedOrder = orderRepository.save(order);

            if (cleanKey != null) {
                try {
                    idempotencyKeyRepository.save(
                            new OrderIdempotencyKey(cleanKey, savedOrder.getId(), LocalDateTime.now())
                    );
                } catch (DataIntegrityViolationException dupEx) {
                    // Concurrent request already persisted this idempotency key; compensate & return winner.
                    compensateInventory(deducted);
                    deducted.clear();
                    orderRepository.delete(savedOrder);
                    OrderIdempotencyKey winner = idempotencyKeyRepository.findById(cleanKey)
                            .orElseThrow(() -> dupEx);
                    return orderRepository.findById(winner.getOrderId()).orElseThrow(() -> dupEx);
                }
            }
        } catch (Exception ex) {
            compensateInventory(deducted);
            throw ex;
        }

        try {
            shipmentClient.createShipment(
                    savedOrder.getId(),
                    savedOrder.getCustomerId(),
                    savedOrder.getCustomerName(),
                    savedOrder.getDeliveryAddress()
            );
        } catch (Exception e) {
            log.error("Could not synchronously create shipment for order {}: {}", savedOrder.getId(), e.getMessage());
        }

        try {
            Map<String, Object> eventPayload = new HashMap<>();
            eventPayload.put("orderId", savedOrder.getId());
            eventPayload.put("customerId", savedOrder.getCustomerId());
            eventPayload.put("customerName", savedOrder.getCustomerName() != null ? savedOrder.getCustomerName() : "");
            eventPayload.put("deliveryAddress", savedOrder.getDeliveryAddress() != null ? savedOrder.getDeliveryAddress() : "");
            eventPayload.put("status", savedOrder.getStatus().name());
            String eventJson = objectMapper.writeValueAsString(eventPayload);
            kafkaTemplate.send("order.created", String.valueOf(savedOrder.getId()), eventJson);
        } catch (Exception e) {
            log.error("Failed to publish OrderCreatedEvent to Kafka for order {}: {}", savedOrder.getId(), e.getMessage());
        }

        return savedOrder;
    }

    private void compensateInventory(List<DeductedStock> deducted) {
        for (DeductedStock stock : deducted) {
            try {
                inventoryClient.addStock(stock.productId(), stock.quantity());
                log.warn("Compensated inventory for product {} (+{}) after order failure", stock.productId(), stock.quantity());
            } catch (Exception ce) {
                log.error("CRITICAL: Failed to compensate inventory for product {} (+{}): {}",
                        stock.productId(), stock.quantity(), ce.getMessage());
            }
        }
    }

    public Order getOrder(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Order not found with id: " + id));
    }

    public List<Order> getOrdersByCustomer(Long customerId) {
        return orderRepository.findByCustomerId(customerId);
    }

    public List<Order> getAllOrders() {
        return orderRepository.findAll();
    }
}
