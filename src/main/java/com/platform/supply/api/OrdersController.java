package com.platform.supply.api;

import com.platform.supply.api.model.OrderDto;
import com.platform.supply.api.model.OrderStatusDto;
import com.platform.supply.api.model.OrderStatusUpdateRequestDto;
import com.platform.supply.service.OrderService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class OrdersController implements OrdersApi {

    private final OrderService orderService;
    private final OrderMapper orderMapper;

    @Override
    public ResponseEntity<List<OrderDto>> listOrders(@Nullable OrderStatusDto status, @Nullable Instant from,
            @Nullable Instant to) {
        return ResponseEntity.ok(orderService.listOrders(orderMapper.toFilter(status, from, to), orderMapper::toDto));
    }

    @Override
    public ResponseEntity<OrderDto> getOrder(UUID id) {
        return ResponseEntity.ok(orderService.getOrder(id, orderMapper::toDto));
    }

    @Override
    public ResponseEntity<OrderDto> updateOrderStatus(UUID id, OrderStatusUpdateRequestDto request) {
        var order = orderService.decideOrder(id, orderMapper.toDecision(request), orderMapper::toDto);
        return ResponseEntity.ok(order);
    }
}
