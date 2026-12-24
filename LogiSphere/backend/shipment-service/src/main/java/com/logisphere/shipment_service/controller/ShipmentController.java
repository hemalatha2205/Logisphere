package com.logisphere.shipment_service.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.logisphere.shipment_service.client.DeliveryClient;
import com.logisphere.shipment_service.entity.Shipment;
import com.logisphere.shipment_service.entity.ShipmentStatus;
import com.logisphere.shipment_service.security.JwtTokenUtil;
import com.logisphere.shipment_service.service.ShipmentService;

@RestController
@RequestMapping("/shipments")
public class ShipmentController {

    private final ShipmentService shipmentService;
    private final DeliveryClient deliveryClient;

    public ShipmentController(ShipmentService shipmentService, DeliveryClient deliveryClient) {
        this.shipmentService = shipmentService;
        this.deliveryClient = deliveryClient;
    }

    @PostMapping
    public ResponseEntity<?> createShipment(
            @RequestParam Long orderId,
            @RequestParam Long customerId,
            @RequestParam String customerName,
            @RequestParam(required = false) String deliveryAddress,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = JwtTokenUtil.INTERNAL_SERVICE_HEADER, required = false) String internalToken) {

        boolean isInternal = JwtTokenUtil.isValidInternalServiceToken(internalToken);
        String role = isInternal ? null : JwtTokenUtil.extractRole(authHeader);

        if (!isInternal && !"ADMIN".equals(role)) {
            if (authHeader == null || !authHeader.startsWith("Bearer ") || role == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Authentication required."));
            }
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Only internal services or administrators can create shipments."));
        }

        return ResponseEntity.ok(
                shipmentService.createShipment(orderId, customerId, customerName, deliveryAddress)
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getShipment(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = JwtTokenUtil.INTERNAL_SERVICE_HEADER, required = false) String internalToken) {

        Shipment shipment = shipmentService.getShipment(id);
        ResponseEntity<?> accessErr = checkShipmentReadAccess(shipment, authHeader, internalToken);
        if (accessErr != null) return accessErr;
        return ResponseEntity.ok(shipment);
    }

    @GetMapping("/order/{orderId}")
    public ResponseEntity<?> getShipmentByOrderId(
            @PathVariable Long orderId,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = JwtTokenUtil.INTERNAL_SERVICE_HEADER, required = false) String internalToken) {

        Shipment shipment = shipmentService.getShipmentByOrderId(orderId);
        ResponseEntity<?> accessErr = checkShipmentReadAccess(shipment, authHeader, internalToken);
        if (accessErr != null) return accessErr;
        return ResponseEntity.ok(shipment);
    }

    @GetMapping
    public ResponseEntity<?> getAllShipments(
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Authentication required."));
        }
        String role = JwtTokenUtil.extractRole(authHeader);
        if (!"ADMIN".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Admin access required."));
        }
        return ResponseEntity.ok(shipmentService.getAllShipments());
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<?> updateStatus(
            @PathVariable Long id,
            @RequestParam ShipmentStatus status,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Authentication required."));
        }
        String role = JwtTokenUtil.extractRole(authHeader);
        Long jwtUserId = JwtTokenUtil.extractUserId(authHeader);
        if (role == null || jwtUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid or expired token."));
        }

        if ("DELIVERY_PERSON".equals(role)) {
            if (!deliveryClient.isDriverAssignedToShipment(id, jwtUserId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "You can only update status for shipments assigned to you."));
            }
        } else if (!"ADMIN".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Only administrators or assigned delivery partners can update shipment status."));
        }

        return ResponseEntity.ok(shipmentService.updateStatus(id, status));
    }

    private ResponseEntity<?> checkShipmentReadAccess(
            Shipment shipment,
            String authHeader,
            String internalToken) {

        if (JwtTokenUtil.isValidInternalServiceToken(internalToken)) {
            return null;
        }
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Authentication required."));
        }
        String role = JwtTokenUtil.extractRole(authHeader);
        Long jwtUserId = JwtTokenUtil.extractUserId(authHeader);
        if (role == null || jwtUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid or expired token."));
        }
        if ("ADMIN".equals(role)) {
            return null;
        }
        if ("CUSTOMER".equals(role) && jwtUserId.equals(shipment.getCustomerId())) {
            return null;
        }
        if ("DELIVERY_PERSON".equals(role) && deliveryClient.isDriverAssignedToShipment(shipment.getId(), jwtUserId)) {
            return null;
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error", "Access denied to this shipment."));
    }
}
