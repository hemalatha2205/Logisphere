package com.logisphere.product_service.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Optional;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.logisphere.product_service.entity.Product;
import com.logisphere.product_service.repository.ProductRepository;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

class ProductDeleteSecurityTest {

    private static final String TEST_SECRET = "TestLogiSphereSecretKeyForUnitTestsOnly2026_123456";
    private ProductRepository productRepository;
    private ProductController controller;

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
        productRepository = mock(ProductRepository.class);
        controller = new ProductController(productRepository);
    }

    private String bearer(Long userId, String role) {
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
    void deleteProduct_enforcesAuthOwnershipAndNotFound() {
        Product p = new Product();
        p.setSupplierId(25L);
        when(productRepository.findById(8L)).thenReturn(Optional.of(p));
        when(productRepository.findById(999L)).thenReturn(Optional.empty());

        assertEquals(HttpStatus.UNAUTHORIZED, controller.deleteProduct(8L, null).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.deleteProduct(8L, bearer(23L, "CUSTOMER")).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.deleteProduct(8L, bearer(99L, "SUPPLIER")).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.deleteProduct(999L, bearer(1L, "ADMIN")).getStatusCode());
        verify(productRepository, never()).deleteById(anyLong());

        assertEquals(HttpStatus.OK, controller.deleteProduct(8L, bearer(25L, "SUPPLIER")).getStatusCode());
        assertEquals(HttpStatus.OK, controller.deleteProduct(8L, bearer(1L, "ADMIN")).getStatusCode());
        verify(productRepository, times(2)).deleteById(8L);
    }
}
