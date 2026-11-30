package com.livecomerce.order.domain;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderListFilterTest {

    @Test
    void noValues_matchesEverything() {
        var filter = OrderListFilter.parse(null, null, null, null);

        assertThat(filter.channel()).isNull();
        assertThat(filter.statuses()).isEmpty();
        assertThat(filter.from()).isNull();
        assertThat(filter.to()).isNull();
    }

    @Test
    void blankValues_areIgnored() {
        var filter = OrderListFilter.parse(" ", List.of("", " "), "", " ");

        assertThat(filter.channel()).isNull();
        assertThat(filter.statuses()).isEmpty();
        assertThat(filter.from()).isNull();
        assertThat(filter.to()).isNull();
    }

    @Test
    void channel_isParsed() {
        assertThat(OrderListFilter.parse("STORE", null, null, null).channel()).isEqualTo(SalesChannel.STORE);
        assertThat(OrderListFilter.parse("LIVE", null, null, null).channel()).isEqualTo(SalesChannel.LIVE);
    }

    @Test
    void unknownChannel_isRejected() {
        assertThatThrownBy(() -> OrderListFilter.parse("MARKETPLACE", null, null, null))
                .isInstanceOf(InvalidOrderFilterException.class)
                .hasMessageContaining("channel");
    }

    @Test
    void lowercaseChannel_isRejected() {
        assertThatThrownBy(() -> OrderListFilter.parse("store", null, null, null))
                .isInstanceOf(InvalidOrderFilterException.class);
    }

    @Test
    void severalStatuses_areParsed_includingCommaSeparatedValues() {
        var filter = OrderListFilter.parse(null, List.of("PAID,SHIPPED", "DELIVERED"), null, null);

        assertThat(filter.statuses())
                .containsExactlyInAnyOrder(OrderStatus.PAID, OrderStatus.SHIPPED, OrderStatus.DELIVERED);
    }

    @Test
    void unknownStatus_isRejected() {
        assertThatThrownBy(() -> OrderListFilter.parse(null, List.of("PAID", "LOST"), null, null))
                .isInstanceOf(InvalidOrderFilterException.class)
                .hasMessageContaining("status");
    }

    @Test
    void instants_areKept_fromInclusiveToExclusive() {
        var filter = OrderListFilter.parse(null, null, "2026-11-01T06:00:00Z", "2026-11-02T06:00:00-06:00");

        assertThat(filter.from()).isEqualTo(OffsetDateTime.parse("2026-11-01T06:00:00Z"));
        assertThat(filter.to()).isEqualTo(OffsetDateTime.parse("2026-11-02T06:00:00-06:00"));
    }

    @Test
    void dates_coverWholeUtcDays_fromStartOfDayToStartOfTheDayAfterTo() {
        var filter = OrderListFilter.parse(null, null, "2026-11-01", "2026-11-30");

        assertThat(filter.from()).isEqualTo(OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC));
        assertThat(filter.to()).isEqualTo(OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC));
    }

    @Test
    void sameDate_forBothBounds_isOneWholeDay() {
        var filter = OrderListFilter.parse(null, null, "2026-11-01", "2026-11-01");

        assertThat(filter.from()).isEqualTo(OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC));
        assertThat(filter.to()).isEqualTo(OffsetDateTime.of(2026, 11, 2, 0, 0, 0, 0, ZoneOffset.UTC));
    }

    @Test
    void onlyOneBound_isAllowed() {
        assertThat(OrderListFilter.parse(null, null, "2026-11-01", null).to()).isNull();
        assertThat(OrderListFilter.parse(null, null, null, "2026-11-01").from()).isNull();
    }

    @Test
    void malformedDate_isRejected() {
        assertThatThrownBy(() -> OrderListFilter.parse(null, null, "yesterday", null))
                .isInstanceOf(InvalidOrderFilterException.class)
                .hasMessageContaining("from");
        assertThatThrownBy(() -> OrderListFilter.parse(null, null, null, "2026-13-01"))
                .isInstanceOf(InvalidOrderFilterException.class)
                .hasMessageContaining("to");
    }

    @Test
    void fromAfterTo_isRejected() {
        assertThatThrownBy(() -> OrderListFilter.parse(null, null, "2026-11-02", "2026-11-01"))
                .isInstanceOf(InvalidOrderFilterException.class);
        assertThatThrownBy(() -> OrderListFilter.parse(null, null, "2026-11-02T00:00:00Z", "2026-11-01T00:00:00Z"))
                .isInstanceOf(InvalidOrderFilterException.class);
    }

    @Test
    void emptyInstantRange_isRejected() {
        assertThatThrownBy(() -> OrderListFilter.parse(null, null, "2026-11-01T00:00:00Z", "2026-11-01T00:00:00Z"))
                .isInstanceOf(InvalidOrderFilterException.class);
    }

    @Test
    void invalidFilterException_carriesItsCode() {
        assertThat(InvalidOrderFilterException.CODE).isEqualTo("INVALID_ORDER_FILTER");
    }
}
