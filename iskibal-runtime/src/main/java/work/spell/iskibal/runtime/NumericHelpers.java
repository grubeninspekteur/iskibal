package work.spell.iskibal.runtime;

import module java.base;

/// Runtime helper methods for type-safe numeric operations in generated rule
/// code.
///
/// These methods handle automatic type coercion between different numeric types
/// (int, long, double, BigDecimal) that may be returned from fact properties.
public final class NumericHelpers {

    private NumericHelpers() {
        // Utility class
    }

    /// Converts any numeric value to BigDecimal for consistent arithmetic.
    ///
    /// @param value
    ///            the value to convert
    /// @return the value as BigDecimal
    /// @throws IllegalArgumentException
    ///             if the value cannot be converted
    public static BigDecimal toBigDecimal(Object value) {
        if (value instanceof BigDecimal bd)
            return bd;
        if (value instanceof Integer i)
            return BigDecimal.valueOf(i);
        if (value instanceof Long l)
            return BigDecimal.valueOf(l);
        if (value instanceof Double d)
            return BigDecimal.valueOf(d);
        if (value instanceof Number n)
            return BigDecimal.valueOf(n.doubleValue());
        throw new IllegalArgumentException("Cannot convert to BigDecimal: " + value);
    }

    /// Checks if a value is numeric.
    ///
    /// @param value
    ///            the value to check
    /// @return true if the value is a Number
    public static boolean isNumeric(Object value) {
        return value instanceof Number;
    }

    /// Performs numeric-aware equality comparison.
    ///
    /// If both values are numeric, they are compared as BigDecimal values.
    /// Otherwise, standard equals comparison is used.
    ///
    /// @param left
    ///            the left operand
    /// @param right
    ///            the right operand
    /// @return true if the values are equal
    public static boolean equalsNumericAware(Object left, Object right) {
        if (isNumeric(left) && isNumeric(right)) {
            return compareNumeric(left, right) == 0;
        }
        return Objects.equals(left, right);
    }

    /// Compares two numeric values.
    ///
    /// @param left
    ///            the left operand
    /// @param right
    ///            the right operand
    /// @return negative if left < right, zero if equal, positive if left >
    ///         right
    public static int compareNumeric(Object left, Object right) {
        return toBigDecimal(left).compareTo(toBigDecimal(right));
    }

    /// Compares two values for ordering.
    ///
    /// Numeric values of any type are compared by their decimal value. Other
    /// values are compared via [Comparable#compareTo(Object)] if the left operand
    /// is comparable to the right one (for example two strings, two
    /// `LocalDate`s, or two constants of the same enum).
    ///
    /// @param left
    ///            the left operand, must not be `null`
    /// @param right
    ///            the right operand, must not be `null`
    /// @return negative if left < right, zero if equal, positive if left > right
    /// @throws IllegalArgumentException
    ///             if the values cannot be compared with each other
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static int compareValues(Object left, Object right) {
        if (isNumeric(left) && isNumeric(right)) {
            return compareNumeric(left, right);
        }
        if (left instanceof Comparable comparable && left.getClass().isInstance(right)) {
            return comparable.compareTo(right);
        }
        if (right instanceof Comparable comparable && right.getClass().isInstance(left)) {
            return -comparable.compareTo(left);
        }
        throw new IllegalArgumentException("Cannot compare " + describe(left) + " with " + describe(right));
    }

    /// Evaluates `left > right`. Returns `false` if either operand is `null`.
    ///
    /// @param left
    ///            the left operand
    /// @param right
    ///            the right operand
    /// @return whether left is greater than right
    /// @see #compareValues(Object, Object)
    public static boolean greaterThan(Object left, Object right) {
        return left != null && right != null && compareValues(left, right) > 0;
    }

    /// Evaluates `left >= right`. Returns `false` if either operand is `null`.
    ///
    /// @param left
    ///            the left operand
    /// @param right
    ///            the right operand
    /// @return whether left is greater than or equal to right
    /// @see #compareValues(Object, Object)
    public static boolean greaterOrEqual(Object left, Object right) {
        return left != null && right != null && compareValues(left, right) >= 0;
    }

    /// Evaluates `left < right`. Returns `false` if either operand is `null`.
    ///
    /// @param left
    ///            the left operand
    /// @param right
    ///            the right operand
    /// @return whether left is less than right
    /// @see #compareValues(Object, Object)
    public static boolean lessThan(Object left, Object right) {
        return left != null && right != null && compareValues(left, right) < 0;
    }

    /// Evaluates `left <= right`. Returns `false` if either operand is `null`.
    ///
    /// @param left
    ///            the left operand
    /// @param right
    ///            the right operand
    /// @return whether left is less than or equal to right
    /// @see #compareValues(Object, Object)
    public static boolean lessOrEqual(Object left, Object right) {
        return left != null && right != null && compareValues(left, right) <= 0;
    }

    private static String describe(Object value) {
        return value == null ? "null" : value.getClass().getName() + " '" + value + "'";
    }

    /// Adds two numeric values.
    ///
    /// @param left
    ///            the left operand
    /// @param right
    ///            the right operand
    /// @return the sum as BigDecimal
    public static BigDecimal addNumeric(Object left, Object right) {
        return toBigDecimal(left).add(toBigDecimal(right));
    }

    /// Subtracts two numeric values.
    ///
    /// @param left
    ///            the left operand
    /// @param right
    ///            the right operand
    /// @return the difference as BigDecimal
    public static BigDecimal subtractNumeric(Object left, Object right) {
        return toBigDecimal(left).subtract(toBigDecimal(right));
    }

    /// Multiplies two numeric values, rounding the result according to the given
    /// math context.
    ///
    /// @param left
    ///            the left operand
    /// @param right
    ///            the right operand
    /// @param mathContext
    ///            precision and rounding mode of the result
    /// @return the product as BigDecimal
    public static BigDecimal multiplyNumeric(Object left, Object right, MathContext mathContext) {
        return toBigDecimal(left).multiply(toBigDecimal(right), mathContext);
    }

    /// Divides two numeric values, rounding the result according to the given
    /// math context.
    ///
    /// Trailing zeros of the quotient are removed down to the scale an exact
    /// division would have produced, so `10 / 4` yields `2.5` rather than
    /// `2.500000000000000000000000000000000`.
    ///
    /// @param left
    ///            the left operand
    /// @param right
    ///            the right operand
    /// @param mathContext
    ///            precision and rounding mode of the result
    /// @return the quotient as BigDecimal
    /// @throws ArithmeticException
    ///             if `right` is zero, or the math context has unlimited precision
    ///             and the exact quotient has a non-terminating decimal expansion
    public static BigDecimal divideNumeric(Object left, Object right, MathContext mathContext) {
        return toBigDecimal(left).divide(toBigDecimal(right), mathContext);
    }

    /// Converts a numeric value to int. Uses exact conversion for BigDecimal.
    ///
    /// @param value
    ///            the value to convert
    /// @return the value as int
    /// @throws ArithmeticException
    ///             if the value cannot be represented exactly as int
    public static int toInt(Object value) {
        if (value instanceof Integer i)
            return i;
        if (value instanceof BigDecimal bd)
            return bd.intValueExact();
        if (value instanceof Number n)
            return n.intValue();
        throw new IllegalArgumentException("Cannot convert to int: " + value);
    }

    /// Converts a numeric value to long. Uses exact conversion for BigDecimal.
    ///
    /// @param value
    ///            the value to convert
    /// @return the value as long
    /// @throws ArithmeticException
    ///             if the value cannot be represented exactly as long
    public static long toLong(Object value) {
        if (value instanceof Long l)
            return l;
        if (value instanceof Integer i)
            return i.longValue();
        if (value instanceof BigDecimal bd)
            return bd.longValueExact();
        if (value instanceof Number n)
            return n.longValue();
        throw new IllegalArgumentException("Cannot convert to long: " + value);
    }

    /// Converts a numeric value to float.
    ///
    /// @param value
    ///            the value to convert
    /// @return the value as float
    public static float toFloat(Object value) {
        if (value instanceof Float f)
            return f;
        if (value instanceof BigDecimal bd)
            return bd.floatValue();
        if (value instanceof Number n)
            return n.floatValue();
        throw new IllegalArgumentException("Cannot convert to float: " + value);
    }

    /// Converts a numeric value to double.
    ///
    /// @param value
    ///            the value to convert
    /// @return the value as double
    public static double toDouble(Object value) {
        if (value instanceof Double d)
            return d;
        if (value instanceof BigDecimal bd)
            return bd.doubleValue();
        if (value instanceof Number n)
            return n.doubleValue();
        throw new IllegalArgumentException("Cannot convert to double: " + value);
    }

    /// Converts a numeric value to BigInteger.
    ///
    /// @param value
    ///            the value to convert
    /// @return the value as BigInteger
    public static java.math.BigInteger toBigInteger(Object value) {
        if (value instanceof java.math.BigInteger bi)
            return bi;
        if (value instanceof BigDecimal bd)
            return bd.toBigInteger();
        if (value instanceof Number n)
            return java.math.BigInteger.valueOf(n.longValue());
        throw new IllegalArgumentException("Cannot convert to BigInteger: " + value);
    }
}
