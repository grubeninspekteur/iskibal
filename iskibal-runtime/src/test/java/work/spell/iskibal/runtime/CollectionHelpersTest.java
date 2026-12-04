package work.spell.iskibal.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static work.spell.iskibal.runtime.CollectionHelpers.*;

import module java.base;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class CollectionHelpersTest {

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    @Nested
    @DisplayName("Ranges")
    class Ranges {

        @Test
        @DisplayName("contains numbers of any type with an integral value inside the bounds")
        void containsAnyNumericType() {
            Set<BigDecimal> range = range(bd("18"), bd("65"));
            assertThat(range.contains(30)).isTrue();
            assertThat(range.contains(30L)).isTrue();
            assertThat(range.contains(bd("30.0"))).isTrue();
            assertThat(range.contains(18)).isTrue();
            assertThat(range.contains(65)).isTrue();
        }

        @Test
        @DisplayName("does not contain values outside the bounds, fractions or non-numbers")
        void rejectsNonMembers() {
            Set<BigDecimal> range = range(bd("18"), bd("65"));
            assertThat(range.contains(17)).isFalse();
            assertThat(range.contains(66)).isFalse();
            assertThat(range.contains(30.5)).isFalse();
            assertThat(range.contains("30")).isFalse();
            assertThat(range.contains(null)).isFalse();
        }

        @Test
        @DisplayName("is not expanded eagerly")
        void lazy() {
            Set<BigDecimal> huge = range(bd("1"), bd("2000000000"));
            assertThat(huge).hasSize(2_000_000_000);
            assertThat(huge.contains(1_999_999_999)).isTrue();
        }

        @Test
        @DisplayName("iterates its elements in order")
        void iteration() {
            assertThat(range(bd("-1"), bd("2"))).containsExactly(bd("-1"), bd("0"), bd("1"), bd("2"));
            assertThat(range(bd("3"), bd("1"))).isEmpty();
        }

        @Test
        @DisplayName("equals a set with the same elements")
        void equality() {
            assertThat(range(bd("1"), bd("3"))).isEqualTo(Set.of(bd("1"), bd("2"), bd("3")));
        }

        @Test
        @DisplayName("rejects fractional bounds")
        void fractionalBounds() {
            assertThatThrownBy(() -> range(bd("1.5"), bd("3"))).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("Set unions")
    class Unions {

        @Test
        @DisplayName("contains elements of every member set, numeric-aware")
        void containsMembers() {
            Set<Object> union = unionSets(range(bd("1"), bd("1000000")), Set.of(bd("2000000"), "x"));
            assertThat(union.contains(500_000)).isTrue();
            assertThat(union.contains(2_000_000)).isTrue();
            assertThat(union.contains("x")).isTrue();
            assertThat(union.contains(1_500_000)).isFalse();
        }

        @Test
        @DisplayName("iterates distinct elements")
        void iteration() {
            Set<BigDecimal> union = unionSets(range(bd("1"), bd("3")), range(bd("2"), bd("4")));
            assertThat(union).containsExactly(bd("1"), bd("2"), bd("3"), bd("4"));
        }
    }

    @Nested
    @DisplayName("containsValue")
    class ContainsValue {

        @Test
        @DisplayName("finds numbers regardless of their Java type")
        void numericAware() {
            assertThat(containsValue(Set.of(bd("1"), bd("2")), 2)).isTrue();
            assertThat(containsValue(List.of(bd("1.50")), 1.5)).isTrue();
            assertThat(containsValue(List.of(1, 2), bd("3"))).isFalse();
        }

        @Test
        @DisplayName("searches map keys")
        void mapKeys() {
            assertThat(containsValue(Map.of(bd("1"), "one"), 1)).isTrue();
            assertThat(containsValue(Map.of("a", 1), "a")).isTrue();
            assertThat(containsValue(Map.of("a", 1), 1)).isFalse();
        }

        @Test
        @DisplayName("searches substrings of strings")
        void strings() {
            assertThat(containsValue("Hello World", "World")).isTrue();
            assertThat(containsValue("Hello World", "world")).isFalse();
        }

        @Test
        @DisplayName("handles null containers and elements")
        void nulls() {
            assertThat(containsValue(null, 1)).isFalse();
            assertThat(containsValue(Set.of(1), null)).isFalse();
            assertThat(containsValue(Arrays.asList(1, null), null)).isTrue();
        }

        @Test
        @DisplayName("rejects unsupported containers")
        void unsupported() {
            assertThatThrownBy(() -> containsValue(42, 1)).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
