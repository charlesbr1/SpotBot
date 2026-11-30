package org.sbot.utils;

import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.util.Arrays;

import static org.sbot.utils.ArgumentValidator.requireStrictlyPositive;
import static org.sbot.utils.MutableDecimal.Maths.*;


/**
 * A decimal represented as a signed long times a power of ten with a signed byte exponent.
 * Exact operations leave the receiver unchanged if the result cannot be represented.
 * Rounded operations keep as many digits as fit, round ties away from zero, and saturate
 * at the signed bounds. Arithmetic and comparisons allocate no objects after thread warm-up.
 */
public class MutableDecimal {

    private static final ThreadLocal<ArithmeticBuffer> ARITHMETIC_BUFFER =
            ThreadLocal.withInitial(ArithmeticBuffer::new);

    public static final class ImmutableDecimal extends MutableDecimal {

        public static final MutableDecimal ZERO = new ImmutableDecimal(0L, (byte) 0);
        public static final MutableDecimal ONE = new ImmutableDecimal(1L, (byte) 0);
        public static final MutableDecimal TWO = new ImmutableDecimal(2L, (byte) 0);

        public ImmutableDecimal(long mantissa, byte exp) {
            this.mantissa = mantissa;
            this.exp = exp;
        }

        @Override
        public void mantissa(long mantissa) {
            throw new UnsupportedOperationException();
        }
        @Override
        public void exp(byte exp) {
            throw new UnsupportedOperationException();
        }
    }

    public static final class OverflowException extends ArithmeticException {
        public OverflowException(boolean exponent) {
            super(exponent ? "Exponent overflow" : "Overflow");
        }
    }

    interface Maths {
        long[] LONG_TEN_POWERS_TABLE = {
                1,                     // 0 / 10^0
                10,                    // 1 / 10^1
                100,                   // 2 / 10^2
                1000,                  // 3 / 10^3
                10000,                 // 4 / 10^4
                100000,                // 5 / 10^5
                1000000,               // 6 / 10^6
                10000000,              // 7 / 10^7
                100000000,             // 8 / 10^8
                1000000000,            // 9 / 10^9
                10000000000L,          // 10 / 10^10
                100000000000L,         // 11 / 10^11
                1000000000000L,        // 12 / 10^12
                10000000000000L,       // 13 / 10^13
                100000000000000L,      // 14 / 10^14
                1000000000000000L,     // 15 / 10^15
                10000000000000000L,    // 16 / 10^16
                100000000000000000L,   // 17 / 10^17
                1000000000000000000L   // 18 / 10^18
        };

        long[] THRESHOLDS_TABLE = {
                Long.MAX_VALUE,                     // 0
                Long.MAX_VALUE/10L,                 // 1
                Long.MAX_VALUE/100L,                // 2
                Long.MAX_VALUE/1000L,               // 3
                Long.MAX_VALUE/10000L,              // 4
                Long.MAX_VALUE/100000L,             // 5
                Long.MAX_VALUE/1000000L,            // 6
                Long.MAX_VALUE/10000000L,           // 7
                Long.MAX_VALUE/100000000L,          // 8
                Long.MAX_VALUE/1000000000L,         // 9
                Long.MAX_VALUE/10000000000L,        // 10
                Long.MAX_VALUE/100000000000L,       // 11
                Long.MAX_VALUE/1000000000000L,      // 12
                Long.MAX_VALUE/10000000000000L,     // 13
                Long.MAX_VALUE/100000000000000L,    // 14
                Long.MAX_VALUE/1000000000000000L,   // 15
                Long.MAX_VALUE/10000000000000000L,  // 16
                Long.MAX_VALUE/100000000000000000L, // 17
                Long.MAX_VALUE/1000000000000000000L // 18
        };

        static int digitLength(long value) {
            if(Long.MIN_VALUE == value) {
                return 19;
            } else if (value < 0) {
                value = -value;
            }
            if (value < 10) {
                return 1;
            }
            int r = ((64 - Long.numberOfLeadingZeros(value) + 1) * 1233) >>> 12;
            return r >= LONG_TEN_POWERS_TABLE.length || value < LONG_TEN_POWERS_TABLE[r] ? r : r + 1;
        }

    }

    protected long mantissa; // mantissa

    protected byte exp; // exponent

    @NotNull
    public static MutableDecimal empty() {
        return new MutableDecimal();
    }

    @NotNull
    public static MutableDecimal of(long value, byte scale) {
        return empty().set(value, scale);
    }

    @NotNull
    public final BigDecimal bigDecimal() {
        return BigDecimal.valueOf(mantissa, -exp);
    }

    public final long mantissa() {
        return mantissa;
    }

    public void mantissa(long mantissa) {
        this.mantissa = mantissa;
    }

    public final byte exp() {
        return exp;
    }

    public void exp(byte exp) {
        this.exp = exp;
    }

    @NotNull
    public final MutableDecimal set(long mantissa, byte exp) {
        mantissa(mantissa);
        exp(exp);
        return this;
    }

    public final void setOverflow(boolean positive, int scale) {
        boolean zero = scale <= Byte.MIN_VALUE;
        mantissa(zero ? 0L : positive ? Long.MAX_VALUE : -Long.MAX_VALUE);
        exp(zero ? (byte) 0 : Byte.MAX_VALUE);
    }

    @NotNull
    public final MutableDecimal copy() {
        return empty().set(mantissa, exp);
    }

    // if the mantissa is for instance xxxx0000, reduce it to xxxx updating exponent accordingly
    public final void shrinkMantissa() {
        // increase scale keeping same precision
        while (exp < Byte.MAX_VALUE && 0L != mantissa && 0L == mantissa % 10L) {
            exp((byte) (exp + 1));
            mantissa(mantissa / 10L);
        }
    }

    /**
     * Drops digits from the mantissa, rounding ties away from zero.
     * For example, rounding 1.235 by one digit yields 1.24.
     */
    public void roundHalfUp(int dropDigits) {
        requireStrictlyPositive(dropDigits);
        if (dropDigits >= LONG_TEN_POWERS_TABLE.length || dropDigits + exp > Byte.MAX_VALUE) {
            throw new OverflowException(true);
        }
        long power = LONG_TEN_POWERS_TABLE[dropDigits];
        long remainder = mantissa % power;
        long adjustment = Math.abs(remainder) >= power / 2 ? Long.signum(remainder) : 0;
        set(mantissa / power + adjustment, (byte) (exp + dropDigits));
    }

    public final void max(@NotNull MutableDecimal mutableDecimal) {
        max(mutableDecimal.mantissa, mutableDecimal.exp);
    }

    public final void max(long value) {
        max(value, (byte) 0);
    }

    public final void max(long mantissa, byte exp) {
        if (compareTo(mantissa, exp) < 0) {
            set(mantissa, exp);
        }
    }

    public final int compareAbsTo(@NotNull MutableDecimal other) {
        return compareMagnitude(mantissa, exp, other.mantissa, other.exp);
    }

    public final int compareAbsTo(long value) {
        return compareMagnitude(mantissa, exp, value, 0);
    }

    public final int compareTo(@NotNull MutableDecimal other) {
        return compareTo(other.mantissa, other.exp);
    }

    public final int compareTo(long value) {
        return compareTo(value, (byte) 0);
    }

    public final int compareTo(long value, byte exponent) {
        return compareTo(mantissa, exp, value, exponent);
    }

    public static int compareTo(long left, byte leftExp, long right, byte rightExp) {
        if (leftExp == rightExp) {
            return Long.compare(left, right);
        }
        int leftSign = Long.signum(left);
        int rightSign = Long.signum(right);
        if (leftSign != rightSign) {
            return Integer.compare(leftSign, rightSign);
        }
        return leftSign * compareMagnitude(left, leftExp, right, rightExp);
    }

    private static int compareMagnitude(long left, int leftExp, long right, int rightExp) {
        if (left == 0 || right == 0) {
            return Boolean.compare(left != 0, right != 0);
        }
        long leftMagnitude = Math.abs(left);
        long rightMagnitude = Math.abs(right);
        if (leftExp == rightExp) {
            return Long.compareUnsigned(leftMagnitude, rightMagnitude);
        }
        int adjusted = Integer.compare(leftExp + digitLength(left), rightExp + digitLength(right));
        if (adjusted != 0) {
            return adjusted;
        }
        if (leftExp > rightExp) {
            return compareScaledMagnitude(leftMagnitude, leftExp - rightExp, rightMagnitude);
        }
        return -compareScaledMagnitude(rightMagnitude, rightExp - leftExp, leftMagnitude);
    }

    private static int compareScaledMagnitude(long left, int difference, long right) {
        long power = LONG_TEN_POWERS_TABLE[difference];
        int comparison = Long.compareUnsigned(left, Long.divideUnsigned(right, power));
        return comparison == 0 && Long.remainderUnsigned(right, power) != 0 ? -1 : comparison;
    }

    public final void subtractExact(@NotNull MutableDecimal mutableDecimal) {
        subtractExact(mutableDecimal.mantissa, mutableDecimal.exp);
    }

    public final void subtractExact(long value) {
        subtractExact(value, (byte) 0);
    }

    public final void subtractExact(long mantissa, byte exp) {
        add(mantissa, exp, true, true);
    }

    public final void subtractRounded(@NotNull MutableDecimal mutableDecimal) {
        subtractRounded(mutableDecimal.mantissa, mutableDecimal.exp);
    }

    public final void subtractRounded(long value) {
        subtractRounded(value, (byte) 0);
    }

    public final void subtractRounded(long mantissa, byte exp) {
        add(mantissa, exp, true, false);
    }

    public final void addExact(@NotNull MutableDecimal mutableDecimal) {
        addExact(mutableDecimal.mantissa, mutableDecimal.exp);
    }

    public final void addExact(long value) {
        addExact(value, (byte) 0);
    }

    public final void addExact(long mantissa, byte exp) {
        add(mantissa, exp, false, true);
    }

    public final void addRounded(@NotNull MutableDecimal mutableDecimal) {
        addRounded(mutableDecimal.mantissa, mutableDecimal.exp);
    }

    public final void addRounded(long value) {
        addRounded(value, (byte) 0);
    }

    public final void addRounded(long mantissa, byte exp) {
        add(mantissa, exp, false, false);
    }

    private void add(long value, int exponent, boolean subtract, boolean exact) {
        int commonExp = Math.min(exp, exponent);
        long left = mantissa;
        long right = value;
        int leftShift = exp - commonExp;
        int rightShift = exponent - commonExp;
        if (canScale(left, leftShift) && canScale(right, rightShift)) {
            left = scale(left, leftShift);
            right = scale(right, rightShift);
            long result = subtract ? left - right : left + right;
            long overflow = subtract ? (left ^ right) & (left ^ result) : (left ^ result) & (right ^ result);
            if (overflow >= 0) {
                storeNormalized(result, commonExp);
                return;
            }
        }
        ArithmeticBuffer buffer = ARITHMETIC_BUFFER.get();
        boolean negative = buffer.add(mantissa, exp, value, exponent, subtract);
        buffer.store(this, negative, exact, false);
    }

    private static boolean canScale(long value, int shift) {
        if (value == 0 || shift == 0) {
            return true;
        }
        if (shift >= LONG_TEN_POWERS_TABLE.length) {
            return false;
        }
        long power = LONG_TEN_POWERS_TABLE[shift];
        return value >= Long.MIN_VALUE / power && value <= THRESHOLDS_TABLE[shift];
    }

    private static long scale(long value, int shift) {
        return value == 0 ? 0 : value * LONG_TEN_POWERS_TABLE[shift];
    }

    private void storeNormalized(long value, int exponent) {
        if (value == 0) {
            set(0, (byte) 0);
            return;
        }
        while (exponent < Byte.MAX_VALUE && value % 10 == 0) {
            value /= 10;
            exponent++;
        }
        set(value, (byte) exponent);
    }

    private static boolean exponentFits(int exponent) {
        return exponent >= Byte.MIN_VALUE && exponent <= Byte.MAX_VALUE;
    }

    public final void multiplyExact(@NotNull MutableDecimal mutableDecimal) {
        multiplyExact(mutableDecimal.mantissa, mutableDecimal.exp);
    }

    public final void multiplyExact(long value) {
        multiplyExact(value, (byte) 0);
    }

    public final void multiplyExact(long mantissa, byte exp) {
        multiply(mantissa, this.exp + exp, true);
    }

    public final void multiplyRounded(@NotNull MutableDecimal mutableDecimal) {
        multiplyRounded(mutableDecimal.mantissa, mutableDecimal.exp);
    }

    public final void multiplyRounded(long value) {
        multiplyRounded(value, (byte) 0);
    }

    public final void multiplyRounded(long mantissa, byte exp) {
        multiply(mantissa, this.exp + exp, false);
    }

    private void multiply(long value, int exponent, boolean exact) {
        long product = mantissa * value;
        if (mantissa == 0 || value == 0) {
            set(0, (byte) 0);
        } else if (exponentFits(exponent) && Math.multiplyHigh(mantissa, value) == (product >> 63)) {
            storeNormalized(product, exponent);
        } else {
            ArithmeticBuffer buffer = ARITHMETIC_BUFFER.get();
            buffer.multiply(mantissa, value, exponent);
            buffer.store(this, (mantissa < 0) != (value < 0), exact, false);
        }
    }

    public final void divideExact(@NotNull MutableDecimal mutableDecimal) {
        divideExact(mutableDecimal.mantissa, mutableDecimal.exp);
    }

    public final void divideExact(long value) {
        divideExact(value, (byte) 0);
    }

    public final void divideExact(long mantissa, byte exp) {
        divide(mantissa, this.exp - exp, true);
    }

    public final void divideRounded(@NotNull MutableDecimal mutableDecimal) {
        divideRounded(mutableDecimal.mantissa, mutableDecimal.exp);
    }

    public final void divideRounded(long value) {
        divideRounded(value, (byte) 0);
    }


    public final void divideRounded(long mantissa, byte exp) {
        divide(mantissa, this.exp - exp, false);
    }

    private void divide(long divisor, int exponent, boolean exact) {
        requireNonzeroDivisor(divisor);
        if (mantissa == 0) {
            set(0, (byte) 0);
        } else if (exponentFits(exponent) && (mantissa != Long.MIN_VALUE || divisor != -1)
                && mantissa % divisor == 0) {
            storeNormalized(mantissa / divisor, exponent);
        } else {
            ArithmeticBuffer buffer = ARITHMETIC_BUFFER.get();
            buffer.setMagnitude(mantissa, exponent);
            boolean hasTail = buffer.divide(Math.abs(divisor));
            buffer.store(this, (mantissa < 0) != (divisor < 0), exact, hasTail);
        }
    }

    /**
     * Multiplies and divides with one final rounding, including when the intermediate
     * product exceeds a signed long.
     */
    public final void multiplyDivideRounded(long multiplier, long divisor) {
        requireNonzeroDivisor(divisor);
        if (mantissa == 0 || multiplier == 0) {
            set(0, (byte) 0);
            return;
        }
        long product = mantissa * multiplier;
        if ((product != Long.MIN_VALUE || divisor != -1)
                && Math.multiplyHigh(mantissa, multiplier) == (product >> 63)
                && product % divisor == 0) {
            storeNormalized(product / divisor, exp);
            return;
        }
        ArithmeticBuffer buffer = ARITHMETIC_BUFFER.get();
        if (Math.multiplyHigh(mantissa, multiplier) == (product >> 63)) {
            buffer.setMagnitude(product, exp);
        } else {
            buffer.multiply(mantissa, multiplier, exp);
        }
        boolean hasTail = buffer.divide(Math.abs(divisor));
        buffer.store(this, (mantissa < 0) ^ (multiplier < 0) ^ (divisor < 0), false, hasTail);
    }

    private void requireNonzeroDivisor(long divisor) {
        if (divisor == 0) {
            throw new ArithmeticException(mantissa == 0 ? "Division undefined" : "Division by zero");
        }
    }

    /**
     * An unsigned decimal coefficient in a reusable digit buffer indexed by powers of ten.
     * The active bounds cover the sum or difference of two byte exponents and up to
     * 38 product digits. Division generates only the digits needed to round the result.
     */
    private static final class ArithmeticBuffer {
        private static final int MIN_WORK_EXP = 2 * Byte.MIN_VALUE;
        private static final int MAX_WORK_EXP = 2 * Byte.MAX_VALUE + 39;
        private static final int ROUNDING_FLOOR = Byte.MIN_VALUE - 1;
        private final byte[] digits = new byte[MAX_WORK_EXP - MIN_WORK_EXP + 1];

        private int lowest;
        private int highest;

        private void setMagnitude(long value, int exponent) {
            lowest = exponent;
            long remaining = negativeMagnitude(value);
            do {
                put(exponent++, (int) -(remaining % 10));
                remaining /= 10;
            } while (remaining != 0);
            highest = exponent - 1;
        }

        private boolean add(long left, int leftExp, long right, int rightExp, boolean subtract) {
            boolean negative = left < 0;
            boolean rightNegative = (right < 0) != subtract;
            boolean subtractMagnitudes = negative != rightNegative;
            if (subtractMagnitudes && compareMagnitude(left, leftExp, right, rightExp) < 0) {
                long savedLeft = left;
                left = right;
                right = savedLeft;
                int savedExp = leftExp;
                leftExp = rightExp;
                rightExp = savedExp;
                negative = rightNegative;
            }
            left = negativeMagnitude(left);
            right = negativeMagnitude(right);
            lowest = Math.min(leftExp, rightExp);
            int exponent = lowest;
            int carry = 0;
            do {
                int digit = carry;
                if (exponent >= leftExp) {
                    digit -= (int) (left % 10);
                    left /= 10;
                }
                if (exponent >= rightExp) {
                    digit += (int) (right % 10) * (subtractMagnitudes ? 1 : -1);
                    right /= 10;
                }
                carry = digit >= 10 ? 1 : digit < 0 ? -1 : 0;
                put(exponent++, digit - carry * 10);
            } while (left != 0 || right != 0 || carry != 0);
            highest = exponent - 1;
            return negative;
        }

        private void multiply(long left, long right, int exponent) {
            int length = digitLength(left) + digitLength(right);
            lowest = exponent;
            highest = exponent + length - 1;
            Arrays.fill(digits, index(lowest), index(highest) + 1, (byte) 0);
            long leftDigits = negativeMagnitude(left);
            long rightDigits = negativeMagnitude(right);
            for (int row = exponent; leftDigits != 0; row++, leftDigits /= 10) {
                int digit = (int) -(leftDigits % 10);
                int column = row;
                int carry = 0;
                for (long remaining = rightDigits; remaining != 0; remaining /= 10) {
                    int sum = get(column) + digit * (int) -(remaining % 10) + carry;
                    put(column++, sum % 10);
                    carry = sum / 10;
                }
                put(column, carry);
            }
        }

        private boolean divide(long divisor) {
            long remainder = 0;
            int top = MIN_WORK_EXP - 1;
            int exponent = highest;
            for (; exponent >= lowest || remainder != 0 && exponent >= roundingFloor(top); exponent--) {
                int next = exponent >= lowest ? get(exponent) : 0;
                int quotientDigit;
                if (remainder >= 0 && remainder <= (Long.MAX_VALUE - next) / 10) {
                    long partial = remainder * 10 + next;
                    quotientDigit = (int) Long.divideUnsigned(partial, divisor);
                    remainder = Long.remainderUnsigned(partial, divisor);
                } else {
                    long low = remainder * 10;
                    long high = Math.unsignedMultiplyHigh(remainder, 10);
                    long partial = low + next;
                    if (Long.compareUnsigned(partial, low) < 0) {
                        high++;
                    }
                    quotientDigit = 0;
                    while (high != 0 || Long.compareUnsigned(partial, divisor) >= 0) {
                        if (Long.compareUnsigned(partial, divisor) < 0) {
                            high--;
                        }
                        partial -= divisor;
                        quotientDigit++;
                    }
                    remainder = partial;
                }
                put(exponent, quotientDigit);
                if (exponent > top && quotientDigit != 0) {
                    top = exponent;
                }
            }
            // Search past leading zeroes when the quotient is smaller than one.
            highest = top;
            lowest = exponent + 1;
            return remainder != 0;
        }

        private static int roundingFloor(int top) {
            return Math.max(ROUNDING_FLOOR, top - 19);
        }

        private void store(MutableDecimal target, boolean negative, boolean exact, boolean hasTail) {
            int top = highest;
            while (top >= lowest && get(top) == 0) {
                top--;
            }
            long limit = negative ? Long.MIN_VALUE : -Long.MAX_VALUE;
            if (top >= lowest) {
                candidate:
                for (int exponent = Math.max(Byte.MIN_VALUE, top - 18); exponent <= Byte.MAX_VALUE; exponent++) {
                    // Accumulate as negative to fit the asymmetric signed limit.
                    long value = 0;
                    for (int position = top; position >= exponent; position--) {
                        int digit = position >= lowest ? get(position) : 0;
                        if (value < limit / 10 || value * 10 < limit + digit) {
                            continue candidate;
                        }
                        value = value * 10 - digit;
                    }
                    if (exact) {
                        requireExact(exponent, hasTail);
                    } else if (exponent - 1 <= top && exponent - 1 >= lowest && get(exponent - 1) >= 5) {
                        if (value == limit) {
                            continue;
                        }
                        value--;
                    }
                    target.storeNormalized(negative ? value : -value, exponent);
                    return;
                }
                if (exact) {
                    throw new OverflowException(true);
                }
                target.set(negative ? Long.MIN_VALUE : Long.MAX_VALUE, Byte.MAX_VALUE);
            } else {
                if (exact && hasTail) {
                    throw new OverflowException(true);
                }
                target.set(0, (byte) 0);
            }
        }

        private void requireExact(int exponent, boolean hasTail) {
            if (hasTail) {
                throw new OverflowException(false);
            }
            for (int position = Math.min(highest, exponent - 1); position >= lowest; position--) {
                if (get(position) != 0) {
                    throw new OverflowException(position < Byte.MIN_VALUE);
                }
            }
        }

        private static long negativeMagnitude(long number) {
            return number > 0 ? -number : number;
        }

        private static int index(int exponent) {
            return exponent - MIN_WORK_EXP;
        }

        private int get(int exponent) {
            return digits[index(exponent)];
        }

        private void put(int exponent, int digit) {
            digits[index(exponent)] = (byte) digit;
        }
    }

    @Override
    public final String toString() {
        var sb = new StringBuilder();
        toPlainString(sb);
        return sb.toString();
    }

    public final void toPlainString(@NotNull StringBuilder stringBuilder) {
        int start = stringBuilder.length();
        stringBuilder.append(mantissa);
        if (mantissa == 0) {
            return;
        }
        if (exp >= 0) {
            for (int i = 0; i < exp; i++) {
                stringBuilder.append('0');
            }
            return;
        }
        int firstDigit = start + (mantissa < 0 ? 1 : 0);
        int point = stringBuilder.length() + exp;
        if (point > firstDigit) {
            stringBuilder.insert(point, '.');
        } else {
            for (int i = point; i < firstDigit; i++) {
                stringBuilder.insert(firstDigit, '0');
            }
            stringBuilder.insert(firstDigit, "0.");
        }
    }

    @Override
    public final boolean equals(Object o) {
        return this == o || o instanceof MutableDecimal other && compareTo(other) == 0;
    }

    @Override
    public final int hashCode() {
        // probably a bad idea to use a mutable value as a key in a map
        throw new UnsupportedOperationException();
    }
}
