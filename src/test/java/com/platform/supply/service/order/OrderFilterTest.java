package com.platform.supply.service.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.supply.entities.order.OrderStatus;
import com.platform.supply.entities.order.PurchaseOrder;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderFilterTest {

    private static final Instant FROM = Instant.parse("2026-11-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-01T00:00:00Z");

    @Mock
    private Root<PurchaseOrder> root;

    @Mock
    private CriteriaQuery<?> query;

    @Mock
    private CriteriaBuilder criteriaBuilder;

    @Mock
    private Path<OrderStatus> statusPath;

    @Mock
    private Path<Instant> createdAtPath;

    @Mock
    private Predicate predicate;

    @Test
    void toSpecification_shouldNotRestrictOrders_whenNoCriteriaGiven() {
        var specification = new OrderFilter(null, null, null).toSpecification();

        specification.toPredicate(root, query, criteriaBuilder);

        verifyNoInteractions(criteriaBuilder);
    }

    @Test
    void toSpecification_shouldMatchStatus_whenStatusGiven() {
        when(root.<OrderStatus>get("status")).thenReturn(statusPath);
        when(criteriaBuilder.equal(statusPath, OrderStatus.PENDING)).thenReturn(predicate);

        var result = new OrderFilter(OrderStatus.PENDING, null, null).toSpecification()
                .toPredicate(root, query, criteriaBuilder);

        assertThat(result).isSameAs(predicate);
    }

    @Test
    void toSpecification_shouldIncludeLowerBound_whenFromGiven() {
        when(root.<Instant>get("createdAt")).thenReturn(createdAtPath);
        when(criteriaBuilder.greaterThanOrEqualTo(createdAtPath, FROM)).thenReturn(predicate);

        var result = new OrderFilter(null, FROM, null).toSpecification().toPredicate(root, query, criteriaBuilder);

        assertThat(result).isSameAs(predicate);
    }

    @Test
    void toSpecification_shouldExcludeUpperBound_whenToGiven() {
        when(root.<Instant>get("createdAt")).thenReturn(createdAtPath);
        when(criteriaBuilder.lessThan(createdAtPath, TO)).thenReturn(predicate);

        var result = new OrderFilter(null, null, TO).toSpecification().toPredicate(root, query, criteriaBuilder);

        assertThat(result).isSameAs(predicate);
    }

    @Test
    void toSpecification_shouldApplyEveryCriterion_whenAllCriteriaGiven() {
        when(root.<OrderStatus>get("status")).thenReturn(statusPath);
        when(root.<Instant>get("createdAt")).thenReturn(createdAtPath);

        new OrderFilter(OrderStatus.ACCEPTED, FROM, TO).toSpecification().toPredicate(root, query, criteriaBuilder);

        verify(criteriaBuilder).equal(statusPath, OrderStatus.ACCEPTED);
        verify(criteriaBuilder).greaterThanOrEqualTo(createdAtPath, FROM);
        verify(criteriaBuilder).lessThan(createdAtPath, TO);
    }
}
