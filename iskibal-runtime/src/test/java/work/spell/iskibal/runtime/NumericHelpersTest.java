package work.spell.iskibal.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static work.spell.iskibal.runtime.NumericHelpers.*;

import module java.base;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class NumericHelpersTest {

    @Nested
    @DisplayName("Division and multiplication")
    class Arithmetic {

        @Test
        @DisplayName("non-terminating division is rounded to the math context")
        void nonTerminatingDivision() {
            assertThat(divideNumeric(1, 3, new MathContext(5, RoundingMode.HALF_UP)))
                    .isEqualTo(new BigDecimal("0.33333"));
            assertThat(divideNumeric(2, 3, new MathContext(5, RoundingMode.HALF_UP)))
                    .isEqualTo(new BigDecimal("0.66667"));
            assertThat(divideNumeric(2, 3, new MathContext(5, RoundingMode.DOWN))).isEqualTo(new BigDecimal("0.66666"));
        }

        @Test
        @DisplayName("exact division keeps the natural scale")
        void exactDivision() {
            assertThat(divideNumeric(new BigDecimal("10"), 4, MathContext.DECIMAL128)).isEqualTo(new BigDecimal("2.5"));
        }

        @Test
        @DisplayName("unlimited precision still rejects non-terminating results")
        void unlimitedPrecision() {
            assertThatThrownBy(() -> divideNumeric(1, 3, MathContext.UNLIMITED))
                    .isInstanceOf(ArithmeticException.class);
        }

        @Test
        @DisplayName("division by zero fails")
        void divisionByZero() {
            assertThatThrownBy(() -> divideNumeric(1, 0, MathContext.DECIMAL128))
                    .isInstanceOf(ArithmeticException.class);
        }

        @Test
        @DisplayName("multiplication is rounded to the math context")
        void multiplication() {
            assertThat(multiplyNumeric(new BigDecimal("1.25"), 3, new MathContext(2, RoundingMode.HALF_UP)))
                    .isEqualTo(new BigDecimal("3.8"));
            assertThat(multiplyNumeric(new BigDecimal("1.25"), 3, MathContext.DECIMAL128))
                    .isEqualTo(new BigDecimal("3.75"));
        }
    }

    @Nested
    @DisplayName("Comparisons")
    class Comparisons {

        @Test
        @DisplayName("numbers of different types are compared by value")
        void mixedNumericTypes() {
            assertThat(compareValues(30, new BigDecimal("30.0"))).isZero();
            assertThat(greaterThan(31L, new BigDecimal("30"))).isTrue();
            assertThat(lessThan(1.5d, 2)).isTrue();
        }

        @Test
        @DisplayName("strings are compared lexicographically")
        void strings() {
            assertThat(lessThan("Alice", "Bob")).isTrue();
            assertThat(greaterOrEqual("Bob", "Bob")).isTrue();
            assertThat(greaterThan("Alice", "Bob")).isFalse();
        }

        @Test
        @DisplayName("dates are compared chronologically")
        void dates() {
            var earlier = LocalDate.of(2020, 1, 1);
            var later = LocalDate.of(2021, 6, 30);
            assertThat(lessThan(earlier, later)).isTrue();
            assertThat(lessOrEqual(later, later)).isTrue();
            assertThat(greaterThan(earlier, later)).isFalse();
        }

        @Test
        @DisplayName("enum constants are compared by ordinal")
        void enums() {
            assertThat(lessThan(RoundingMode.UP, RoundingMode.DOWN)).isTrue();
        }

        @Test
        @DisplayName("comparisons with null are false")
        void nullOperands() {
            assertThat(greaterThan(null, 1)).isFalse();
            assertThat(greaterOrEqual(1, null)).isFalse();
            assertThat(lessThan(null, null)).isFalse();
            assertThat(lessOrEqual(null, "a")).isFalse();
        }

        @Test
        @DisplayName("incomparable values are rejected with a descriptive message")
        void incomparable() {
            assertThatThrownBy(() -> compareValues("30", 30)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("java.lang.String '30'").hasMessageContaining("java.lang.Integer '30'");
        }
    }
}
