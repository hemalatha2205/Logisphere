package com.logisphere.inventory_service.controller;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

import com.logisphere.inventory_service.entity.Inventory;
import com.logisphere.inventory_service.repository.InventoryRepository;
import com.logisphere.inventory_service.security.JwtTokenUtil;
import com.logisphere.inventory_service.service.InventoryService;

@RestController
@RequestMapping("/inventory")
public class InventoryController {

    private final InventoryRepository inventoryRepository;
    private final InventoryService inventoryService;
    private final RestTemplate restTemplate = new RestTemplate();

    public InventoryController(
            InventoryRepository inventoryRepository,
            InventoryService inventoryService) {
        this.inventoryRepository = inventoryRepository;
        this.inventoryService = inventoryService;
    }

    @Value("${service.product.url:http://localhost:8083}")
    private String productUrl;

    private ResponseEntity<?> checkAuthForProduct(
            Long productId,
            String authHeader,
            String internalToken,
            boolean allowInternalService) {

        if (allowInternalService && JwtTokenUtil.isValidInternalServiceToken(internalToken)) {
            return null;
        }

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Authentication required."));
        }

        String role = JwtTokenUtil.extractRole(authHeader);
        if (role == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid or expired token."));
        }

        if ("ADMIN".equals(role)) {
            return null;
        }

        if (!"SUPPLIER".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Insufficient permissions."));
        }

        Long supplierId = JwtTokenUtil.extractUserId(authHeader);
        if (supplierId == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Insufficient permissions."));
        }

        try {
            @SuppressWarnings("rawtypes")
            ResponseEntity<Map> response = restTemplate.getForEntity(productUrl + "/products/" + productId, Map.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                Number prodSupplierId = (Number) response.getBody().get("supplierId");
                if (prodSupplierId != null && prodSupplierId.longValue() == supplierId) {
                    return null;
                }
            }
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Unable to verify product ownership."));
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error", "You can only manage inventory for your own products."));
    }

    @PostMapping
    public ResponseEntity<?> createInventory(
            @RequestBody Inventory inventory,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = JwtTokenUtil.INTERNAL_SERVICE_HEADER, required = false) String internalToken) {

        ResponseEntity<?> authError = checkAuthForProduct(inventory.getProductId(), authHeader, internalToken, false);
        if (authError != null) return authError;

        Inventory savedInventory = inventoryRepository.save(inventory);
        return ResponseEntity.ok(savedInventory);
    }

    @GetMapping("/{productId}")
    public ResponseEntity<Inventory> getInventory(@PathVariable Long productId) {
        return inventoryRepository
                .findByProductId(productId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping
    public ResponseEntity<?> getAllInventory(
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
        return ResponseEntity.ok(inventoryRepository.findAll());
    }

    @PostMapping("/{productId}/add")
    public ResponseEntity<?> addStock(
            @PathVariable Long productId,
            @RequestParam int quantity,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = JwtTokenUtil.INTERNAL_SERVICE_HEADER, required = false) String internalToken) {

        ResponseEntity<?> authError = checkAuthForProduct(productId, authHeader, internalToken, true);
        if (authError != null) return authError;

        try {
            return ResponseEntity.ok(inventoryService.addStock(productId, quantity));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{productId}/remove")
    public ResponseEntity<?> removeStock(
            @PathVariable Long productId,
            @RequestParam int quantity,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = JwtTokenUtil.INTERNAL_SERVICE_HEADER, required = false) String internalToken) {

        ResponseEntity<?> authError = checkAuthForProduct(productId, authHeader, internalToken, true);
        if (authError != null) return authError;

        try {
            return ResponseEntity.ok(inventoryService.removeStock(productId, quantity));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
        }
    }
}
