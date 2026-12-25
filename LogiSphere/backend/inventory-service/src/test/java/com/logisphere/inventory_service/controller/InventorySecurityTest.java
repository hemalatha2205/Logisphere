package com.logisphere.inventory_service.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.logisphere.inventory_service.entity.Inventory;
import com.logisphere.inventory_service.repository.InventoryRepository;
import com.logisphere.inventory_service.security.JwtTokenUtil;
import com.logisphere.inventory_service.service.InventoryService;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

class InventorySecurityTest {

    private static final String TEST_SECRET = "TestLogiSphereSecretKeyForUnitTestsOnly2026_123456";
    private InventoryRepository inventoryRepository;
    private InventoryService inventoryService;
    private InventoryController controller;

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

    @BeforeEach
    void setUp() {
        inventoryRepository = mock(InventoryRepository.class);
        inventoryService = mock(InventoryService.class);
        controller = new InventoryController(inventoryRepository, inventoryService);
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

    @Test
    void removeStock_rejectsUnauthAndCustomerAndForgedInternal() {
        assertEquals(HttpStatus.UNAUTHORIZED, controller.removeStock(8L, 1, null, null).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.removeStock(8L, 1, null, "forged-token").getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.removeStock(8L, 1, userBearer(23L, "CUSTOMER"), null).getStatusCode());
        verifyNoInteractions(inventoryService);
    }

    @Test
    void removeStock_allowsValidInternalServiceTokenAndAdmin() {
        Inventory inv = new Inventory();
        inv.setProductId(8L);
        inv.setQuantity(20);
        when(inventoryService.removeStock(8L, 2)).thenReturn(inv);

        String internal = JwtTokenUtil.generateInternalServiceToken("order-service");
        assertEquals(HttpStatus.OK, controller.removeStock(8L, 2, null, internal).getStatusCode());
        assertEquals(HttpStatus.OK, controller.removeStock(8L, 2, userBearer(1L, "ADMIN"), null).getStatusCode());
    }

    @Test
    void internalToken_isRejectedAsUserJwt_andCustomerJwtRejectedAsInternal() {
        String internal = JwtTokenUtil.generateInternalServiceToken("order-service");
        assertTrue(JwtTokenUtil.isValidInternalServiceToken(internal));
        assertNull(JwtTokenUtil.extractRole("Bearer " + internal));
        assertNull(JwtTokenUtil.extractUserId("Bearer " + internal));

        String rawCustomer = userBearer(23L, "CUSTOMER").substring(7);
        assertFalse(JwtTokenUtil.isValidInternalServiceToken(rawCustomer));
    }

    @Test
    void removeStock_returnsConflictOnInsufficientStock() {
        when(inventoryService.removeStock(8L, 999)).thenThrow(new IllegalStateException("Insufficient stock"));
        String internal = JwtTokenUtil.generateInternalServiceToken("order-service");
        assertEquals(HttpStatus.CONFLICT, controller.removeStock(8L, 999, null, internal).getStatusCode());
    }
}
