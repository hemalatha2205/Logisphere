package com.logisphere.shipment_service.client;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import com.logisphere.shipment_service.security.JwtTokenUtil;

@Service
public class DeliveryClient {

    private final RestClient deliveryRestClient;

    public DeliveryClient(RestClient deliveryRestClient) {
        this.deliveryRestClient = deliveryRestClient;
    }

    public void autoAssignShipment(Long shipmentId, String trackingNumber) {
        deliveryRestClient
                .post()
                .uri(uriBuilder -> uriBuilder
                        .path("/assignments/auto-assign")
                        .queryParam("shipmentId", shipmentId)
                        .queryParam("trackingNumber", trackingNumber)
                        .build())
                .header(JwtTokenUtil.INTERNAL_SERVICE_HEADER,
                        JwtTokenUtil.generateInternalServiceToken("shipment-service"))
                .retrieve()
                .toBodilessEntity();
    }

    @SuppressWarnings("rawtypes")
    public boolean isDriverAssignedToShipment(Long shipmentId, Long userId) {
        if (shipmentId == null || userId == null) {
            return false;
        }
        try {
            List assignments = deliveryRestClient
                    .get()
                    .uri("/delivery-persons/user/{userId}/assignments", userId)
                    .header(JwtTokenUtil.INTERNAL_SERVICE_HEADER,
                            JwtTokenUtil.generateInternalServiceToken("shipment-service"))
                    .retrieve()
                    .body(List.class);

            if (assignments == null) {
                return false;
            }
            for (Object obj : assignments) {
                if (obj instanceof Map map && map.get("shipmentId") instanceof Number num) {
                    if (num.longValue() == shipmentId) {
                        return true;
                    }
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}
