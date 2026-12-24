package com.logisphere.order_service.client;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import com.logisphere.order_service.dto.InventoryResponse;
import com.logisphere.order_service.security.JwtTokenUtil;

@Service
public class InventoryClient {

    private final RestClient inventoryRestClient;

    public InventoryClient(RestClient inventoryRestClient) {
        this.inventoryRestClient = inventoryRestClient;
    }

    public InventoryResponse getInventory(Long productId) {
        try {
            return inventoryRestClient
                    .get()
                    .uri("/inventory/{productId}", productId)
                    .retrieve()
                    .body(InventoryResponse.class);
        } catch (Exception e) {
            return null;
        }
    }

    public InventoryResponse removeStock(Long productId, Integer quantity) {
        return inventoryRestClient
                .post()
                .uri(uriBuilder -> uriBuilder
                        .path("/inventory/{productId}/remove")
                        .queryParam("quantity", quantity)
                        .build(productId))
                .header(JwtTokenUtil.INTERNAL_SERVICE_HEADER,
                        JwtTokenUtil.generateInternalServiceToken("order-service"))
                .retrieve()
                .body(InventoryResponse.class);
    }

    public InventoryResponse addStock(Long productId, Integer quantity) {
        return inventoryRestClient
                .post()
                .uri(uriBuilder -> uriBuilder
                        .path("/inventory/{productId}/add")
                        .queryParam("quantity", quantity)
                        .build(productId))
                .header(JwtTokenUtil.INTERNAL_SERVICE_HEADER,
                        JwtTokenUtil.generateInternalServiceToken("order-service"))
                .retrieve()
                .body(InventoryResponse.class);
    }
}
