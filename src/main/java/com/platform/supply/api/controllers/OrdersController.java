package com.platform.supply.api.controllers;

import com.platform.supply.api.OrdersApi;
import com.platform.supply.dto.OrderDto;
import com.platform.supply.dto.OrderStatusDto;
import com.platform.supply.dto.OrderStatusUpdateRequestDto;
import com.platform.supply.service.order.OrderService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class OrdersController implements OrdersApi {

    private final OrderService orderService;

    @Override
    public ResponseEntity<List<OrderDto>> listOrders(@Nullable OrderStatusDto status, @Nullable Instant from,
            @Nullable Instant to) {
        return ResponseEntity.ok(orderService.listOrders(status, from, to));
    }

    @Override
    public ResponseEntity<OrderDto> getOrder(UUID id) {
        return ResponseEntity.ok(orderService.getOrder(id));
    }

    @Override
    public ResponseEntity<OrderDto> updateOrderStatus(UUID id, OrderStatusUpdateRequestDto request) {
        return ResponseEntity.ok(orderService.decideOrder(id, request));
    }
}
