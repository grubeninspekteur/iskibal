package work.spell.iskibal.mavenplugin.tests;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import work.spell.iskibal.mavenplugin.tests.generated.DeliveryRules;

/// Tests for the rules generated from `delivery_rules.iskara`, which call JDK
/// APIs. These only compile if the plugin resolves Java types (e.g. converting
/// the number literal in `plusDays: 3` to the `long` parameter).
class DeliveryRulesTest {

    @Test
    @DisplayName("Weekday order in 2025 is delivered three days later")
    void weekdayOrder() {
        var rules = new DeliveryRules(LocalDate.of(2025, 3, 5));

        rules.evaluate();

        assertThat(rules.getDeliveryDate()).isEqualTo(LocalDate.of(2025, 3, 8));
        assertThat(rules.getWeekendOrder()).isFalse();
        assertThat(rules.getNextYearOrder()).isFalse();
    }

    @Test
    @DisplayName("Sunday order in 2026 is flagged twice")
    void sundayOrderNextYear() {
        var rules = new DeliveryRules(LocalDate.of(2026, 1, 4));

        rules.evaluate();

        assertThat(rules.getDeliveryDate()).isEqualTo(LocalDate.of(2026, 1, 7));
        assertThat(rules.getWeekendOrder()).isTrue();
        assertThat(rules.getNextYearOrder()).isTrue();
    }
}
