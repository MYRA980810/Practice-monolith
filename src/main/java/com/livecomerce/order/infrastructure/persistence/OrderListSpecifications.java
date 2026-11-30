package com.livecomerce.order.infrastructure.persistence;

import com.livecomerce.order.domain.Order;
import com.livecomerce.order.domain.OrderListFilter;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.UUID;

/**
 * Criteria of the seller/buyer order lists. The party predicate is always present; the other
 * filters only become predicates when set, so a bare list is {@code WHERE seller_id = ?} (or
 * {@code buyer_id = ?}) ordered by {@code created_at DESC, id DESC}, served by the V68 indexes.
 */
final class OrderListSpecifications {

    private OrderListSpecifications() {}

    static Specification<Order> soldBy(UUID sellerId, OrderListFilter filter) {
        return scopedTo("sellerId", sellerId, filter);
    }

    static Specification<Order> boughtBy(UUID buyerId, OrderListFilter filter) {
        return scopedTo("buyerId", buyerId, filter);
    }

    private static Specification<Order> scopedTo(String partyAttribute, UUID partyId, OrderListFilter filter) {
        return (root, query, cb) -> {
            var predicates = new ArrayList<Predicate>();
            predicates.add(cb.equal(root.get(partyAttribute), partyId));
            if (filter.channel() != null) {
                predicates.add(cb.equal(root.get("salesChannel"), filter.channel()));
            }
            if (!filter.statuses().isEmpty()) {
                predicates.add(root.get("status").in(filter.statuses()));
            }
            if (filter.from() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), filter.from()));
            }
            if (filter.to() != null) {
                predicates.add(cb.lessThan(root.get("createdAt"), filter.to()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
