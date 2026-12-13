package com.livecomerce.realtime.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The composite cursor {@code f<feedVersion>.n<notificationSeq>} of {@code id:} /
 * {@code Last-Event-ID} (contract WU4, section 3.5).
 */
class StreamCursorTest {

    @Test
    void parse_compositeCursor_readsBothValues() {
        var cursor = StreamCursor.parse("f1765.n42");

        assertThat(cursor.feedVersion()).hasValue(1765L);
        assertThat(cursor.noticeSeq()).hasValue(42L);
        assertThat(cursor.isMalformed()).isFalse();
    }

    @Test
    void parse_contractExample_readsBothValues() {
        var cursor = StreamCursor.parse("f1765000000123.n1042");

        assertThat(cursor.feedVersion()).hasValue(1_765_000_000_123L);
        assertThat(cursor.noticeSeq()).hasValue(1042L);
    }

    /** Legacy format of the old feed stream: only the feed version, notifications as if absent. */
    @Test
    void parse_legacyNumericCursor_readsOnlyTheFeedVersion() {
        var cursor = StreamCursor.parse("1765");

        assertThat(cursor.feedVersion()).hasValue(1765L);
        assertThat(cursor.noticeSeq()).isEmpty();
        assertThat(cursor.isMalformed()).isFalse();
    }

    /** Version 0 never matches the current feed version, so the client gets a snapshot. */
    @Test
    void parse_feedVersionZero_isValidAndForcesASnapshotDownstream() {
        var cursor = StreamCursor.parse("f0.n42");

        assertThat(cursor.feedVersion()).hasValue(0L);
        assertThat(cursor.noticeSeq()).hasValue(42L);
    }

    @Test
    void parse_zeroNoticeSeq_isValid() {
        assertThat(StreamCursor.parse("f5.n0").noticeSeq()).hasValue(0L);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            " ", "f", "n1", "fx.n1", "f1.n", "f.n1", "f1.nx", "f1n2", "f1.n2.n3", "f1.n2.",
            "f-1.n2", "f1.n-2", "-5", "+5", "f+1.n2",
            "f9223372036854775808.n1", "f1.n9223372036854775808", "9223372036854775808",
            "99999999999999999999",
            " f1.n2", "f1.n2 ", "f1 .n2", "f1. n2", " 1765",
            "F1.N2", "f1.N2", "f0", "f1765", "n42", "f1,n2", "1.5", "0x10", "١٢٣"
    })
    void parse_malformedOrAbsent_isTreatedAsNoCursor(String raw) {
        var cursor = StreamCursor.parse(raw);

        assertThat(cursor.isMalformed()).isTrue();
        assertThat(cursor.feedVersion()).isEmpty();
        assertThat(cursor.noticeSeq()).isEmpty();
    }

    @Test
    void parse_maxLongValues_areAccepted() {
        var cursor = StreamCursor.parse("f9223372036854775807.n9223372036854775807");

        assertThat(cursor.feedVersion()).hasValue(Long.MAX_VALUE);
        assertThat(cursor.noticeSeq()).hasValue(Long.MAX_VALUE);
    }

    @ParameterizedTest
    @CsvSource({"0,0,f0.n0", "1765,42,f1765.n42", "1765000000123,1042,f1765000000123.n1042"})
    void format_writesTheCompositeCursor(long feedVersion, long noticeSeq, String expected) {
        assertThat(StreamCursor.format(feedVersion, noticeSeq)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"0,0", "1765,42", "9223372036854775807,9223372036854775807"})
    void format_thenParse_roundTrips(long feedVersion, long noticeSeq) {
        var cursor = StreamCursor.parse(StreamCursor.format(feedVersion, noticeSeq));

        assertThat(cursor.feedVersion()).isEqualTo(OptionalLong.of(feedVersion));
        assertThat(cursor.noticeSeq()).isEqualTo(OptionalLong.of(noticeSeq));
    }

    @Test
    void format_rejectsNegativeValues() {
        assertThatThrownBy(() -> StreamCursor.format(-1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StreamCursor.format(0, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
