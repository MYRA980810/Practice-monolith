package com.livecomerce.realtime.domain;

import java.util.OptionalLong;

/**
 * The composite SSE cursor sent in {@code id:} and received in {@code Last-Event-ID}:
 * {@code f<feedVersion>.n<notificationSeq>}, e.g. {@code f1765000000123.n1042} (contract WU4,
 * section 3.5). The format is stable and clients may build it themselves (e.g. {@code f0.n<S>} to
 * force a feed snapshot while replaying notifications after {@code S}).
 * <p>
 * Parsing is strict and never throws: anything that is not exactly {@code f<digits>.n<digits>} or
 * the legacy bare {@code <digits>} of the old feed stream (no sign, no whitespace, lowercase
 * prefixes, ASCII digits, within {@code long} range) is malformed, which callers handle like an
 * absent cursor (feed snapshot, no notification replay). A legacy numeric cursor carries only the
 * feed version. {@code f<V>} alone (without {@code .n}) is malformed too; it ends in a snapshot
 * either way.
 *
 * @param feedVersion feed version the client already has, if the cursor carries one
 * @param noticeSeq   highest notification {@code seq} the client already has, if the cursor carries one
 */
public record StreamCursor(OptionalLong feedVersion, OptionalLong noticeSeq) {

    private static final StreamCursor MALFORMED = new StreamCursor(OptionalLong.empty(), OptionalLong.empty());

    public StreamCursor {
        if (feedVersion == null || noticeSeq == null) {
            throw new IllegalArgumentException("Use OptionalLong.empty() instead of null");
        }
    }

    /** Parses a {@code Last-Event-ID} value; {@code null}, blank or malformed input yields {@link #isMalformed()}. */
    public static StreamCursor parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            return MALFORMED;
        }
        if (raw.charAt(0) != 'f') {
            var legacyVersion = parseNonNegative(raw);
            return legacyVersion.isPresent() ? new StreamCursor(legacyVersion, OptionalLong.empty()) : MALFORMED;
        }
        int separator = raw.indexOf(".n");
        if (separator < 0) {
            return MALFORMED;
        }
        var feedVersion = parseNonNegative(raw.substring(1, separator));
        var noticeSeq = parseNonNegative(raw.substring(separator + 2));
        if (feedVersion.isEmpty() || noticeSeq.isEmpty()) {
            return MALFORMED;
        }
        return new StreamCursor(feedVersion, noticeSeq);
    }

    /** Writes the cursor of a frame: both current values of the connection, never negative. */
    public static String format(long feedVersion, long noticeSeq) {
        if (feedVersion < 0 || noticeSeq < 0) {
            throw new IllegalArgumentException(
                    "Cursor values must not be negative: f=" + feedVersion + ", n=" + noticeSeq);
        }
        return "f" + feedVersion + ".n" + noticeSeq;
    }

    /** True when the input was absent or malformed: the cursor carries neither value. */
    public boolean isMalformed() {
        return feedVersion.isEmpty() && noticeSeq.isEmpty();
    }

    /** Only ASCII digits (so no sign, whitespace or non-Latin digits), within {@code long} range. */
    private static OptionalLong parseNonNegative(String digits) {
        if (digits.isEmpty() || digits.length() > 19) {
            return OptionalLong.empty();
        }
        for (int i = 0; i < digits.length(); i++) {
            char c = digits.charAt(i);
            if (c < '0' || c > '9') {
                return OptionalLong.empty();
            }
        }
        try {
            return OptionalLong.of(Long.parseLong(digits));
        } catch (NumberFormatException overflow) {
            return OptionalLong.empty();
        }
    }
}
