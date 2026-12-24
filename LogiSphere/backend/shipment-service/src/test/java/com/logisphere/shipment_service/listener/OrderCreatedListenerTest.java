package com.logisphere.shipment_service.listener;

import static org.mockito.Mockito.*;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.logisphere.shipment_service.entity.Shipment;
import com.logisphere.shipment_service.repository.ShipmentRepository;
import com.logisphere.shipment_service.service.ShipmentService;

class OrderCreatedListenerTest {

    private ShipmentRepository shipmentRepository;
    private ShipmentService shipmentService;
    private OrderCreatedListener listener;

    @BeforeEach
    void setUp() {
        shipmentRepository = mock(ShipmentRepository.class);
        shipmentService = mock(ShipmentService.class);
        listener = new OrderCreatedListener(shipmentRepository, shipmentService);
    }

    @Test
    void createsShipment_whenMissing() {
        when(shipmentRepository.findByOrderId(55L)).thenReturn(Optional.empty());
        String json = "{\"orderId\":55,\"customerId\":23,\"customerName\":\"Alice\",\"deliveryAddress\":\"10 Oak Rd\",\"status\":\"PLACED\"}";

        listener.handleOrderCreated(json);

        verify(shipmentService, times(1)).createShipment(55L, 23L, "Alice", "10 Oak Rd");
    }

    @Test
    void ignoresEvent_whenShipmentAlreadyExists() {
        when(shipmentRepository.findByOrderId(55L)).thenReturn(Optional.of(new Shipment()));
        String json = "{\"orderId\":55,\"customerId\":23,\"customerName\":\"Alice\",\"deliveryAddress\":\"10 Oak Rd\",\"status\":\"PLACED\"}";

        listener.handleOrderCreated(json);

        verifyNoInteractions(shipmentService);
    }
}
