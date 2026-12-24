package com.logisphere.shipment_service.listener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.logisphere.shipment_service.event.OrderCreatedEvent;
import com.logisphere.shipment_service.repository.ShipmentRepository;
import com.logisphere.shipment_service.service.ShipmentService;

@Component
public class OrderCreatedListener {

    private static final Logger log = LoggerFactory.getLogger(OrderCreatedListener.class);

    private final ShipmentRepository shipmentRepository;
    private final ShipmentService shipmentService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public OrderCreatedListener(ShipmentRepository shipmentRepository, ShipmentService shipmentService) {
        this.shipmentRepository = shipmentRepository;
        this.shipmentService = shipmentService;
    }

    @KafkaListener(topics = "order.created", groupId = "shipment-service-group")
    public void handleOrderCreated(String eventStr) {
        try {
            if (eventStr == null || eventStr.isBlank()) {
                return;
            }
            OrderCreatedEvent event = objectMapper.readValue(eventStr.trim(), OrderCreatedEvent.class);
            if (event == null || event.getOrderId() == null) {
                log.warn("OrderCreatedEvent missing orderId, ignoring: {}", eventStr);
                return;
            }
            if (shipmentRepository.findByOrderId(event.getOrderId()).isPresent()) {
                log.info("Received OrderCreatedEvent for order {}. Shipment already exists (idempotent ignore).", event.getOrderId());
                return;
            }

            // Fallback: asynchronously create the shipment if the synchronous REST call from order-service failed.
            try {
                shipmentService.createShipment(
                        event.getOrderId(),
                        event.getCustomerId() != null ? event.getCustomerId() : 0L,
                        event.getCustomerName() != null && !event.getCustomerName().isBlank() ? event.getCustomerName() : "Customer",
                        event.getDeliveryAddress()
                );
                log.info("Created shipment asynchronously from OrderCreatedEvent for order {}.", event.getOrderId());
            } catch (RuntimeException dupEx) {
                if (shipmentRepository.findByOrderId(event.getOrderId()).isPresent()) {
                    log.info("Shipment for order {} created concurrently (idempotent ignore).", event.getOrderId());
                } else {
                    throw dupEx;
                }
            }
        } catch (Exception e) {
            log.error("Error processing OrderCreatedEvent: {}", e.getMessage(), e);
        }
    }
}
