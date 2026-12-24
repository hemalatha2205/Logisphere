package com.logisphere.order_service.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.logisphere.order_service.entity.OrderIdempotencyKey;

public interface OrderIdempotencyKeyRepository extends JpaRepository<OrderIdempotencyKey, String> {
}
