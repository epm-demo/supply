package com.platform.supply.service.order;

import com.platform.supply.entities.order.OrderStatus;
import com.platform.supply.entities.order.PurchaseOrder;
import java.time.Instant;
import java.util.ArrayList;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

public record OrderFilter(
        @Nullable OrderStatus status,
        @Nullable Instant createdFrom,
        @Nullable Instant createdBefore) {

    private static final String STATUS = "status";
    private static final String CREATED_AT = "createdAt";

    public Specification<PurchaseOrder> toSpecification() {
        var conditions = new ArrayList<Specification<PurchaseOrder>>();
        if (status != null) {
            conditions.add((order, query, criteria) -> criteria.equal(order.get(STATUS), status));
        }
        if (createdFrom != null) {
            conditions
                    .add((order, query, criteria) -> criteria.greaterThanOrEqualTo(order.get(CREATED_AT), createdFrom));
        }
        if (createdBefore != null) {
            conditions.add((order, query, criteria) -> criteria.lessThan(order.get(CREATED_AT), createdBefore));
        }
        return Specification.allOf(conditions);
    }
}
