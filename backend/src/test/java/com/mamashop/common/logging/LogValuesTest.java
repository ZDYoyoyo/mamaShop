package com.mamashop.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LogValuesTest {

    @Test
    void replacesLineBreaksAndControlCharacters() {
        assertThat(LogValues.safe("M123\r\n2026-12-07 INFO 假的一行\t!")).isEqualTo("M123__2026-12-07 INFO 假的一行_!");
    }

    @Test
    void truncatesLongValues() {
        assertThat(LogValues.safe("x".repeat(100))).isEqualTo("x".repeat(64) + "…");
    }

    @Test
    void keepsNullAndNormalValues() {
        assertThat(LogValues.safe(null)).isNull();
        assertThat(LogValues.safe("2000933")).isEqualTo("2000933");
    }
}
