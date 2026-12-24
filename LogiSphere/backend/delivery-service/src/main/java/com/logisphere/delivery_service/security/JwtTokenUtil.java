package com.logisphere.delivery_service.security;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

public final class JwtTokenUtil {
    public static final String INTERNAL_SERVICE_HEADER = "X-Internal-Service-Token";
    private static final long INTERNAL_TOKEN_TTL_MS = 5 * 60 * 1000L;

    private static String resolveSecret() {
        String env = System.getenv("JWT_SECRET");
        if (env != null && !env.isBlank()) {
            return env;
        }
        String prop = System.getProperty("jwt.secret");
        if (prop != null && !prop.isBlank()) {
            return prop;
        }
        throw new IllegalStateException("JWT_SECRET or jwt.secret must be configured");
    }

    private static SecretKey getSecretKey() {
        return Keys.hmacShaKeyFor(resolveSecret().getBytes(StandardCharsets.UTF_8));
    }

    private JwtTokenUtil() {}

    private static Claims getClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSecretKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public static String generateInternalServiceToken(String serviceName) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .issuer(serviceName)
                .subject("service:" + serviceName)
                .claim("typ", "internal")
                .claim("role", "SERVICE")
                .issuedAt(new Date(now))
                .expiration(new Date(now + INTERNAL_TOKEN_TTL_MS))
                .signWith(getSecretKey())
                .compact();
    }

    public static boolean isValidInternalServiceToken(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        try {
            Claims claims = getClaims(token.trim());
            return "internal".equals(claims.get("typ", String.class))
                    && "SERVICE".equals(claims.get("role", String.class));
        } catch (Exception e) {
            return false;
        }
    }

    public static Long extractUserId(String bearerHeader) {
        if (bearerHeader == null || !bearerHeader.startsWith("Bearer ")) {
            return null;
        }
        try {
            Claims claims = getClaims(bearerHeader.substring(7));
            if ("internal".equals(claims.get("typ", String.class)) || "SERVICE".equals(claims.get("role", String.class))) {
                return null;
            }
            Number userId = claims.get("userId", Number.class);
            return userId == null ? null : userId.longValue();
        } catch (Exception e) {
            return null;
        }
    }

    public static String extractRole(String bearerHeader) {
        if (bearerHeader == null || !bearerHeader.startsWith("Bearer ")) {
            return null;
        }
        try {
            Claims claims = getClaims(bearerHeader.substring(7));
            if ("internal".equals(claims.get("typ", String.class)) || "SERVICE".equals(claims.get("role", String.class))) {
                return null;
            }
            return claims.get("role", String.class);
        } catch (Exception e) {
            return null;
        }
    }

    public static String extractEmail(String bearerHeader) {
        if (bearerHeader == null || !bearerHeader.startsWith("Bearer ")) {
            return null;
        }
        try {
            Claims claims = getClaims(bearerHeader.substring(7));
            if ("internal".equals(claims.get("typ", String.class)) || "SERVICE".equals(claims.get("role", String.class))) {
                return null;
            }
            return claims.getSubject();
        } catch (Exception e) {
            return null;
        }
    }
}
