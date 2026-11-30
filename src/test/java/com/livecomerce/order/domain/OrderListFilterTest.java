package com.livecomerce.order.domain;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderListFilterTest {

    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-11-01T00:00:00Z");

    @Test
    void none_matchesEverything() {
        var filter = OrderListFilter.none();

        assertThat(filter.channel()).isNull();
        assertThat(filter.statuses()).isEmpty();
        assertThat(filter.from()).isNull();
        assertThat(filter.to()).isNull();
    }

    @Test
    void nullStatuses_becomeEmpty_andStatusesAreCopied() {
        assertThat(new OrderListFilter(null, null, null, null).statuses()).isEmpty();

        var statuses = EnumSet.of(OrderStatus.PAID);
        var filter = new OrderListFilter(SalesChannel.STORE, statuses, null, null);
        statuses.add(OrderStatus.SHIPPED);

        assertThat(filter.statuses()).containsExactly(OrderStatus.PAID);
    }

    @Test
    void openRanges_areAllowed() {
        assertThat(new OrderListFilter(null, Set.of(), T0, null).from()).isEqualTo(T0);
        assertThat(new OrderListFilter(null, Set.of(), null, T0).to()).isEqualTo(T0);
    }

    @Test
    void fromMustBeBeforeTo() {
        assertThat(new OrderListFilter(null, Set.of(), T0, T0.plusSeconds(1)).to()).isEqualTo(T0.plusSeconds(1));
        assertThatThrownBy(() -> new OrderListFilter(null, Set.of(), T0, T0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OrderListFilter(null, Set.of(), T0.plusDays(1), T0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
