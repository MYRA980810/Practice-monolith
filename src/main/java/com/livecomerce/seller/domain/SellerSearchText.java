package com.livecomerce.seller.domain;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Accent- and case-insensitive text used by the seller directory search: NFD, combining marks
 * removed, lower case, whitespace collapsed. Stored rows and query terms go through the same
 * normalization so a plain {@code LIKE} matches them. V70's SQL backfill mirrors it for Latin names.
 */
public final class SellerSearchText {

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private SellerSearchText() {}

    /** Searchable text of a seller: alias, first and last name, nulls and blanks skipped. */
    public static String of(String alias, String firstName, String lastName) {
        return Stream.of(alias, firstName, lastName)
                .filter(Objects::nonNull)
                .map(SellerSearchText::normalizeQuery)
                .filter(part -> !part.isEmpty())
                .collect(Collectors.joining(" "));
    }

    /** Normalizes a single query term (or any free text); null becomes empty. */
    public static String normalizeQuery(String text) {
        if (text == null) {
            return "";
        }
        var decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        var stripped = MARKS.matcher(decomposed).replaceAll("");
        return WHITESPACE.matcher(stripped.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }
}
