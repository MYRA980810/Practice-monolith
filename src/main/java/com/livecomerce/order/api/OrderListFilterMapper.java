package com.livecomerce.order.api;

import com.livecomerce.order.application.InvalidOrderFilterException;
import com.livecomerce.order.domain.OrderListFilter;
import com.livecomerce.order.domain.OrderStatus;
import com.livecomerce.order.domain.SalesChannel;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Maps the raw query parameters of the order lists to an {@link OrderListFilter}.
 *
 * <ul>
 *   <li>{@code channel}: {@code LIVE} or {@code STORE} (case-sensitive).</li>
 *   <li>{@code status}: one or more order status codes, repeated and/or comma-separated.</li>
 *   <li>{@code from}/{@code to}: an ISO-8601 instant with offset ({@code 2026-11-01T06:00:00Z},
 *       {@code 2026-11-01T00:00:00-06:00}), kept as given ({@code from} inclusive, {@code to}
 *       exclusive), or an ISO date ({@code 2026-11-01}) read as a whole UTC day: {@code from}
 *       starts at that day's 00:00Z and {@code to} ends at the next day's 00:00Z, so
 *       {@code from=2026-11-01&to=2026-11-01} is that one full day. A {@code +} offset must be
 *       URL-encoded as {@code %2B}.</li>
 * </ul>
 *
 * Blank values are ignored. Anything else invalid, including an effective {@code from} not
 * before {@code to}, throws {@link InvalidOrderFilterException} (400, {@code INVALID_ORDER_FILTER}).
 */
final class OrderListFilterMapper {

    private OrderListFilterMapper() {}

    static OrderListFilter toFilter(String channel, Collection<String> statuses, String from, String to) {
        var fromBound = parseBound("from", from, false);
        var toBound = parseBound("to", to, true);
        if (fromBound != null && toBound != null && !fromBound.isBefore(toBound)) {
            throw new InvalidOrderFilterException("'from' must be before 'to'");
        }
        return new OrderListFilter(parseChannel(channel), parseStatuses(statuses), fromBound, toBound);
    }

    private static SalesChannel parseChannel(String raw) {
        if (isBlank(raw)) {
            return null;
        }
        return Arrays.stream(SalesChannel.values())
                .filter(c -> c.name().equals(raw.trim()))
                .findFirst()
                .orElseThrow(() -> new InvalidOrderFilterException(
                        "Invalid channel '%s'. Accepted values: %s".formatted(raw, Arrays.toString(SalesChannel.values()))));
    }

    private static Set<OrderStatus> parseStatuses(Collection<String> raw) {
        if (raw == null) {
            return Set.of();
        }
        var result = EnumSet.noneOf(OrderStatus.class);
        raw.stream()
                .filter(Objects::nonNull)
                .flatMap(v -> Arrays.stream(v.split(",")))
                .map(String::trim)
                .filter(v -> !v.isEmpty())
                .forEach(v -> result.add(parseStatus(v)));
        return result;
    }

    private static OrderStatus parseStatus(String code) {
        return Arrays.stream(OrderStatus.values())
                .filter(s -> s.getCode().equals(code))
                .findFirst()
                .orElseThrow(() -> new InvalidOrderFilterException(
                        "Invalid status '%s'. Accepted values: %s".formatted(code,
                                Arrays.stream(OrderStatus.values()).map(OrderStatus::getCode).toList())));
    }

    private static OffsetDateTime parseBound(String name, String raw, boolean upper) {
        if (isBlank(raw)) {
            return null;
        }
        var value = raw.trim();
        try {
            return OffsetDateTime.parse(value);
        } catch (DateTimeParseException notAnInstant) {
            try {
                var day = LocalDate.parse(value);
                return (upper ? day.plusDays(1) : day).atStartOfDay().atOffset(ZoneOffset.UTC);
            } catch (DateTimeParseException notADate) {
                throw new InvalidOrderFilterException((
                        "Invalid '%s' value '%s': expected an ISO-8601 instant with offset (e.g. 2026-11-01T06:00:00Z;"
                                + " URL-encode a '+' offset as %%2B, an unencoded '+' arrives as a space)"
                                + " or a date (yyyy-MM-dd)").formatted(name, raw));
            }
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
