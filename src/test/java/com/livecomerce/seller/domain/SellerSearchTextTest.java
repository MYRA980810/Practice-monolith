package com.livecomerce.seller.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SellerSearchTextTest {

    @Test
    void of_stripsAccents_lowercases_andJoinsTheParts() {
        assertThat(SellerSearchText.of("MaríaSTORE", "José", "Pérez")).isEqualTo("mariastore jose perez");
    }

    @Test
    void of_turnsEnyeIntoPlainN() {
        assertThat(SellerSearchText.of(null, "Ñandú", "Muñoz")).isEqualTo("nandu munoz");
    }

    @Test
    void of_skipsNullAndBlankParts() {
        assertThat(SellerSearchText.of(null, "  ", "Gómez")).isEqualTo("gomez");
        assertThat(SellerSearchText.of(null, null, null)).isEmpty();
    }

    @Test
    void of_collapsesAndTrimsWhitespace() {
        assertThat(SellerSearchText.of("  a   b ", "\tAna\n", "  Lu  ")).isEqualTo("a b ana lu");
    }

    @Test
    void normalizeQuery_appliesTheSameRules() {
        assertThat(SellerSearchText.normalizeQuery("  ÁNGEL   Ñu ")).isEqualTo("angel nu");
        assertThat(SellerSearchText.normalizeQuery(null)).isEmpty();
        assertThat(SellerSearchText.normalizeQuery("   ")).isEmpty();
    }
}
