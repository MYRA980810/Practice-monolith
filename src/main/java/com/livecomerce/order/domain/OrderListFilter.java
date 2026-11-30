package com.livecomerce.order.domain;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * Optional filters of an order list. Every {@code null}/empty value matches everything.
 *
 * <ul>
 *   <li>{@code channel}: the order's {@link SalesChannel}.</li>
 *   <li>{@code statuses}: the order's status is any of them.</li>
 *   <li>{@code from}/{@code to}: a half-open range on {@code createdAt},
 *       {@code from <= createdAt < to}.</li>
 * </ul>
 */
public record OrderListFilter(SalesChannel channel, Set<OrderStatus> statuses, OffsetDateTime from, OffsetDateTime to) {

    public OrderListFilter {
        statuses = statuses == null || statuses.isEmpty() ? Set.of() : Set.copyOf(statuses);
        if (from != null && to != null && !from.isBefore(to)) {
            throw new InvalidOrderFilterException("'from' must be before 'to'");
        }
    }

    /**
     * Parses raw request values. Values are case-sensitive codes ({@code STORE}, {@code PAID}); a
     * status value may also be comma-separated. {@code from}/{@code to} take an ISO-8601 instant
     * with offset ({@code 2026-11-01T06:00:00Z}, {@code 2026-11-01T00:00:00-06:00}), kept as
     * given ({@code from} inclusive, {@code to} exclusive), or an ISO date ({@code 2026-11-01})
     * read as a whole UTC day: {@code from} starts at that day's 00:00Z and {@code to} ends at
     * the next day's 00:00Z, so {@code from=2026-11-01&to=2026-11-01} is that one full day.
     *
     * @throws InvalidOrderFilterException on an unknown channel/status, a malformed date or a
     *                                     range whose effective {@code from} is not before {@code to}
     */
    public static OrderListFilter parse(String channel, Collection<String> statuses, String from, String to) {
        return new OrderListFilter(
                parseChannel(channel),
                parseStatuses(statuses),
                parseBound("from", from, false),
                parseBound("to", to, true));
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
                .filter(v -> v != null)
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
                throw new InvalidOrderFilterException(
                        "Invalid '%s' value '%s': expected an ISO-8601 instant with offset or a date (yyyy-MM-dd)"
                                .formatted(name, raw));
            }
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
