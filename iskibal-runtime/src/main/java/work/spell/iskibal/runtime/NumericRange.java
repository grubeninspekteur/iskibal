package work.spell.iskibal.runtime;

import module java.base;

/// An immutable, lazily evaluated set of all integers between two bounds
/// (inclusive), as produced by Iskara range literals like `#{1..10}`.
///
/// Membership tests run in constant time and are numeric-aware: any [Number]
/// with an integral value inside the bounds is contained, regardless of its
/// Java type. So `#{18..65}` contains `30`, `30L` and `BigDecimal("30.0")`,
/// but neither `30.5` nor the string `"30"`.
///
/// Elements are only materialized when the set is iterated.
public final class NumericRange extends AbstractSet<BigDecimal> {

    private final BigDecimal start;
    private final BigDecimal end;
    private final int size;

    /// Creates a range from `start` to `end` (both inclusive).
    ///
    /// @param start
    ///            the lower bound, must be an integer
    /// @param end
    ///            the upper bound, must be an integer
    /// @throws IllegalArgumentException
    ///             if a bound is not an integer or the range has more than
    ///             [Integer#MAX_VALUE] elements
    public NumericRange(BigDecimal start, BigDecimal end) {
        this.start = requireIntegral(start, "start");
        this.end = requireIntegral(end, "end");
        BigDecimal count = end.subtract(start).add(BigDecimal.ONE).max(BigDecimal.ZERO);
        if (count.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
            throw new IllegalArgumentException("Range " + this + " is too large");
        }
        this.size = count.intValueExact();
    }

    private static BigDecimal requireIntegral(BigDecimal value, String name) {
        Objects.requireNonNull(value, name);
        if (value.signum() != 0 && value.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("Range " + name + " must be an integer, but was " + value);
        }
        return value;
    }

    /// Returns the lower bound (inclusive).
    public BigDecimal start() {
        return start;
    }

    /// Returns the upper bound (inclusive).
    public BigDecimal end() {
        return end;
    }

    @Override
    public boolean contains(Object o) {
        if (!(o instanceof Number)) {
            return false;
        }
        BigDecimal value = NumericHelpers.toBigDecimal(o);
        if (value.signum() != 0 && value.stripTrailingZeros().scale() > 0) {
            return false;
        }
        return value.compareTo(start) >= 0 && value.compareTo(end) <= 0;
    }

    @Override
    public int size() {
        return size;
    }

    @Override
    public Iterator<BigDecimal> iterator() {
        return new Iterator<>() {
            private int index = 0;

            @Override
            public boolean hasNext() {
                return index < size;
            }

            @Override
            public BigDecimal next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                return start.add(BigDecimal.valueOf(index++));
            }
        };
    }

    @Override
    public String toString() {
        return "#{" + start.toPlainString() + ".." + end.toPlainString() + "}";
    }
}
