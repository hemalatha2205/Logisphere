package com.logisphere.delivery_service.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.logisphere.delivery_service.entity.DeliveryAssignment;
import com.logisphere.delivery_service.entity.DeliveryPerson;
import com.logisphere.delivery_service.security.JwtTokenUtil;
import com.logisphere.delivery_service.service.DeliveryAssignmentService;
import com.logisphere.delivery_service.service.DeliveryPersonService;

@RestController
@RequestMapping("/assignments")
public class DeliveryAssignmentController {

    private final DeliveryAssignmentService service;
    private final DeliveryPersonService deliveryPersonService;

    public DeliveryAssignmentController(
            DeliveryAssignmentService service,
            DeliveryPersonService deliveryPersonService) {
        this.service = service;
        this.deliveryPersonService = deliveryPersonService;
    }

    @PostMapping("/auto-assign")
    public ResponseEntity<?> autoAssignShipment(
            @RequestParam Long shipmentId,
            @RequestParam String trackingNumber,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = JwtTokenUtil.INTERNAL_SERVICE_HEADER, required = false) String internalToken) {

        boolean isInternal = JwtTokenUtil.isValidInternalServiceToken(internalToken);
        if (!isInternal) {
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Authentication required."));
            }
            String role = JwtTokenUtil.extractRole(authHeader);
            if (!"ADMIN".equals(role)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Admin access required."));
            }
        }

        return ResponseEntity.ok(service.autoAssignShipment(shipmentId, trackingNumber));
    }

    @PostMapping
    public ResponseEntity<?> assignShipment(
            @RequestParam Long shipmentId,
            @RequestParam Long deliveryPersonId,
            @RequestParam String trackingNumber,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Authentication required."));
        }
        String role = JwtTokenUtil.extractRole(authHeader);
        if (!"ADMIN".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Admin access required."));
        }

        return ResponseEntity.ok(service.assignShipment(shipmentId, deliveryPersonId, trackingNumber));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getAssignment(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = JwtTokenUtil.INTERNAL_SERVICE_HEADER, required = false) String internalToken) {

        DeliveryAssignment assignment = service.getAssignment(id);
        ResponseEntity<?> accessErr = checkAssignmentReadAccess(assignment.getDeliveryPersonId(), authHeader, internalToken);
        if (accessErr != null) return accessErr;
        return ResponseEntity.ok(assignment);
    }

    @GetMapping("/shipment/{shipmentId}")
    public ResponseEntity<?> getByShipment(
            @PathVariable Long shipmentId,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = JwtTokenUtil.INTERNAL_SERVICE_HEADER, required = false) String internalToken) {

        DeliveryAssignment assignment = service.getByShipmentId(shipmentId);
        ResponseEntity<?> accessErr = checkAssignmentReadAccess(assignment.getDeliveryPersonId(), authHeader, internalToken);
        if (accessErr != null) return accessErr;
        return ResponseEntity.ok(assignment);
    }

    @GetMapping("/delivery-person/{deliveryPersonId}/workload")
    public ResponseEntity<?> getWorkload(
            @PathVariable Long deliveryPersonId,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = JwtTokenUtil.INTERNAL_SERVICE_HEADER, required = false) String internalToken) {

        ResponseEntity<?> accessErr = checkAssignmentReadAccess(deliveryPersonId, authHeader, internalToken);
        if (accessErr != null) return accessErr;
        return ResponseEntity.ok(service.getActiveWorkload(deliveryPersonId));
    }

    private ResponseEntity<?> checkAssignmentReadAccess(
            Long deliveryPersonId,
            String authHeader,
            String internalToken) {

        if (JwtTokenUtil.isValidInternalServiceToken(internalToken)) {
            return null;
        }
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Authentication required."));
        }
        String role = JwtTokenUtil.extractRole(authHeader);
        Long jwtUserId = JwtTokenUtil.extractUserId(authHeader);
        if (role == null || jwtUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid or expired token."));
        }
        if ("ADMIN".equals(role)) {
            return null;
        }
        if ("DELIVERY_PERSON".equals(role)) {
            DeliveryPerson person = deliveryPersonService.getById(deliveryPersonId);
            if (person != null && jwtUserId.equals(person.getUserId())) {
                return null;
            }
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied to this delivery assignment."));
    }
}
