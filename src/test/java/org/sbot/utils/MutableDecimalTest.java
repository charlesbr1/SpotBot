package org.sbot.utils;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;
import org.sbot.utils.MutableDecimal.ImmutableDecimal;

import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Random;

import static java.math.RoundingMode.HALF_UP;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.sbot.utils.MutableDecimal.Maths.LONG_TEN_POWERS_TABLE;

public class MutableDecimalTest {

    public static final MutableDecimal ONE = ImmutableDecimal.ONE;
    public static final MutableDecimal TWO = ImmutableDecimal.TWO;
    public static final MutableDecimal TEN = new ImmutableDecimal(10, (byte) 0);

    private static final BigDecimal MAX_MANTISSA = BigDecimal.valueOf(Long.MAX_VALUE);
    private static final BigDecimal MIN_MANTISSA = BigDecimal.valueOf(Long.MIN_VALUE);
    private static final BigDecimal MAX_VALUE = MAX_MANTISSA.scaleByPowerOfTen(Byte.MAX_VALUE);
    private static final BigDecimal MIN_VALUE = MIN_MANTISSA.scaleByPowerOfTen(Byte.MAX_VALUE);
    private static final MathContext REFERENCE_PRECISION = new MathContext(80);
    private static final int SAMPLES = 5_000;
    private static volatile long allocationResult;

    @Test
    void representationAndFormatting() {
        var decimal = MutableDecimal.empty();
        assertEquals(BigDecimal.ZERO, decimal.bigDecimal());
        assertSame(decimal, decimal.set(1234000000L, (byte) -6));
        assertEquals(new BigDecimal("1234.000000"), decimal.bigDecimal());
        assertEquals("1234.000000", decimal.toString());
        assertNotSame(decimal, decimal.copy());
        assertEquals(decimal, decimal.copy());
        decimal.shrinkMantissa();
        assertEquals(1234, decimal.mantissa());
        assertEquals(0, decimal.exp());
        decimal.max(1);
        assertEquals(1234, decimal.mantissa());
        decimal.max(TEN.mantissa(), (byte) 3);
        assertEquals("10000", decimal.toString());
        assertEquals(ImmutableDecimal.ZERO, MutableDecimal.of(0, (byte) -42));
        assertEquals(ONE, MutableDecimal.of(10000, (byte) -4));
        assertThrows(UnsupportedOperationException.class, ONE::hashCode);
        assertThrows(UnsupportedOperationException.class, () -> ONE.addExact(2));
        assertEquals(1, ONE.mantissa());

        var builder = new StringBuilder("value=");
        MutableDecimal.of(Long.MIN_VALUE, (byte) -2).toPlainString(builder);
        builder.append(", exponent boundary=");
        MutableDecimal.of(-1, Byte.MIN_VALUE).toPlainString(builder);
        assertEquals("value=-92233720368547758.08, exponent boundary=-0." + "0".repeat(127) + "1",
                builder.toString());
    }

    @Test
    void digitLengthAtPowersOfTen() {
        assertEquals(1, MutableDecimal.Maths.digitLength(0));
        assertEquals(19, MutableDecimal.Maths.digitLength(Long.MIN_VALUE));
        assertEquals(19, MutableDecimal.Maths.digitLength(Long.MAX_VALUE));
        for (int power = 1; power < LONG_TEN_POWERS_TABLE.length; power++) {
            long value = LONG_TEN_POWERS_TABLE[power];
            assertEquals(power, MutableDecimal.Maths.digitLength(value - 1));
            assertEquals(power, MutableDecimal.Maths.digitLength(-value + 1));
            assertEquals(power + 1, MutableDecimal.Maths.digitLength(value));
            assertEquals(power + 1, MutableDecimal.Maths.digitLength(-value));
        }
    }

    @Test
    void comparesWithSignedBoundsAndUnequalExponents() {
        var value = MutableDecimal.of(Long.MIN_VALUE, (byte) 0);
        assertEquals(1, value.compareAbsTo(Long.MAX_VALUE));
        assertEquals(-1, value.compareAbsTo(MutableDecimal.of(1, (byte) 19)));
        assertEquals(1, value.compareAbsTo(MutableDecimal.of(922337203685477580L, (byte) 1)));
        assertEquals(-1, value.compareTo(-922337203685477580L, (byte) 1));
        assertEquals(1, value.compareTo(-923L, (byte) 16));
        assertEquals(-1, MutableDecimal.of(91, (byte) 17).compareAbsTo(Long.MIN_VALUE));
        assertEquals(1, MutableDecimal.of(3, (byte) 2).compareAbsTo(-40));
    }

    @Test
    void roundHalfUpUsesTheRequestedMantissaPrecision() {
        var value = MutableDecimal.of(1235, (byte) -3);
        value.roundHalfUp(1);
        assertEquals("1.24", value.toString());
        value.set(-1235, (byte) -3).roundHalfUp(1);
        assertEquals("-1.24", value.toString());
        value.set(-1234, (byte) -3).roundHalfUp(1);
        assertEquals("-1.23", value.toString());
        value.set(1, Byte.MAX_VALUE);
        assertThrows(MutableDecimal.OverflowException.class, () -> value.roundHalfUp(1));
        assertThrows(IllegalArgumentException.class, () -> value.roundHalfUp(0));
        assertEquals(Byte.MAX_VALUE, value.exp());
    }

    @Test
    void exactOperationsRecoverRepresentableResultsAndLeaveTheReceiverIntactOnFailure() {
        var value = MutableDecimal.of(Long.MIN_VALUE, (byte) 0);
        value.subtractExact(Long.MIN_VALUE);
        assertDecimal(BigDecimal.ZERO, value);
        value.set(Long.MAX_VALUE, (byte) 0).addExact(3);
        assertDecimal(new BigDecimal("9223372036854775810"), value);
        value.set(Long.MIN_VALUE, (byte) 0).addExact(-2);
        assertDecimal(new BigDecimal("-9223372036854775810"), value);
        value.set(100, Byte.MIN_VALUE).multiplyExact(1, (byte) -1);
        assertDecimal(BigDecimal.ONE.scaleByPowerOfTen(Byte.MIN_VALUE + 1), value);
        value.set(1, Byte.MAX_VALUE).multiplyExact(1, (byte) 1);
        assertDecimal(BigDecimal.TEN.scaleByPowerOfTen(Byte.MAX_VALUE), value);
        value.set(500, Byte.MIN_VALUE).divideExact(2, (byte) 1);
        assertDecimal(BigDecimal.valueOf(25).scaleByPowerOfTen(Byte.MIN_VALUE), value);
        value.set(1, (byte) 0).divideExact(16);
        assertDecimal(new BigDecimal("0.0625"), value);

        value.set(7, (byte) 2);
        assertThrows(MutableDecimal.OverflowException.class, () -> value.addExact(1, Byte.MIN_VALUE));
        assertThrows(MutableDecimal.OverflowException.class, () -> value.multiplyExact(Long.MAX_VALUE, Byte.MAX_VALUE));
        assertThrows(MutableDecimal.OverflowException.class, () -> value.divideExact(3, (byte) 1));
        assertThrows(ArithmeticException.class, () -> value.divideExact(0, (byte) 1));
        assertEquals(7, value.mantissa());
        assertEquals(2, value.exp());
    }

    @Test
    void roundedOperationsHandleExtremeScalesAndTies() {
        var value = MutableDecimal.of(1, Byte.MAX_VALUE);
        value.addRounded(5, (byte) 108);
        assertDecimal(new BigDecimal("1000000000000000001").scaleByPowerOfTen(109), value);
        value.set(1, Byte.MAX_VALUE).subtractRounded(6, (byte) 108);
        assertDecimal(new BigDecimal("9999999999999999994").scaleByPowerOfTen(108).round(new MathContext(18, HALF_UP)), value);
        value.set(5, Byte.MIN_VALUE).divideRounded(10);
        assertDecimal(BigDecimal.ONE.scaleByPowerOfTen(Byte.MIN_VALUE), value);
        value.set(-5, Byte.MIN_VALUE).divideRounded(10);
        assertDecimal(BigDecimal.ONE.negate().scaleByPowerOfTen(Byte.MIN_VALUE), value);
        value.set(49, Byte.MIN_VALUE).divideRounded(100);
        assertDecimal(BigDecimal.ZERO, value);
        value.set(130, Byte.MIN_VALUE).multiplyRounded(1, (byte) -1);
        assertDecimal(BigDecimal.valueOf(13).scaleByPowerOfTen(Byte.MIN_VALUE), value);
        value.set(Long.MIN_VALUE, Byte.MAX_VALUE).divideRounded(-1);
        assertDecimal(MAX_VALUE, value);
        value.set(Long.MAX_VALUE, Byte.MAX_VALUE).multiplyRounded(-10);
        assertDecimal(MIN_VALUE, value);
        value.set(Long.MAX_VALUE, (byte) 0).multiplyDivideRounded(Long.MIN_VALUE, Long.MIN_VALUE);
        assertEquals(Long.MAX_VALUE, value.mantissa());
        value.set(-1, (byte) -10).multiplyDivideRounded(-3, 2);
        assertDecimal(new BigDecimal("0.00000000015"), value);
        assertThrows(ArithmeticException.class, () -> value.multiplyDivideRounded(0, 0));
    }

    @Test
    void randomizedArithmeticMatchesBigDecimalAcrossBothSignedRanges() {
        var random = new Random(41);
        var left = MutableDecimal.empty();
        var right = MutableDecimal.empty();
        var actual = MutableDecimal.empty();
        for (int i = 0; i < SAMPLES; i++) {
            byte leftExp = (byte) random.nextInt();
            byte rightExp = i % 2 == 0 ? (byte) random.nextInt() : (byte) (leftExp + random.nextInt(-20, 21));
            long leftMantissa = mantissa(random, i);
            long rightMantissa = mantissa(random, i + 1);
            left.set(leftMantissa, leftExp);
            right.set(rightMantissa, rightExp);
            BigDecimal a = left.bigDecimal();
            BigDecimal b = right.bigDecimal();
            assertEquals(a.compareTo(b), left.compareTo(right));
            assertEquals(a.abs().compareTo(b.abs()), left.compareAbsTo(right));

            actual.set(leftMantissa, leftExp).addRounded(right);
            assertDecimal(rounded(a.add(b), BigDecimal.ONE), actual);
            actual.set(leftMantissa, leftExp).subtractRounded(right);
            assertDecimal(rounded(a.subtract(b), BigDecimal.ONE), actual);
            actual.set(leftMantissa, leftExp).multiplyRounded(right);
            assertDecimal(rounded(a.multiply(b), BigDecimal.ONE), actual);
            if (rightMantissa != 0) {
                actual.set(leftMantissa, leftExp).divideRounded(right);
                assertDecimal(rounded(a, b), actual);
                long multiplier = mantissa(random, i + 3);
                actual.set(leftMantissa, leftExp).multiplyDivideRounded(multiplier, rightMantissa);
                assertDecimal(rounded(a.multiply(BigDecimal.valueOf(multiplier)), BigDecimal.valueOf(rightMantissa)), actual);
            }
        }
    }

    @Test
    void randomizedExactOperationsAgreeOnRepresentability() {
        var random = new Random(85);
        var left = MutableDecimal.empty();
        var right = MutableDecimal.empty();
        for (int i = 0; i < 1_000; i++) {
            byte leftExp = (byte) random.nextInt();
            byte rightExp = i % 2 == 0 ? (byte) random.nextInt() : leftExp;
            long leftMantissa = mantissa(random, i);
            long rightMantissa = mantissa(random, i + 1);
            BigDecimal a = left.set(leftMantissa, leftExp).bigDecimal();
            BigDecimal b = right.set(rightMantissa, rightExp).bigDecimal();

            assertExact(a.add(b), left, () -> left.addExact(right));
            left.set(leftMantissa, leftExp);
            assertExact(a.subtract(b), left, () -> left.subtractExact(right));
            left.set(leftMantissa, leftExp);
            assertExact(a.multiply(b), left, () -> left.multiplyExact(right));
            left.set(leftMantissa, leftExp);
            if (rightMantissa != 0) {
                BigDecimal expected;
                try {
                    expected = a.divide(b);
                } catch (ArithmeticException nonterminating) {
                    expected = null;
                }
                assertExact(expected, left, () -> left.divideExact(right));
            }
        }
    }

    private static void assertExact(BigDecimal expected, MutableDecimal value, Runnable operation) {
        if (expected != null) {
            BigDecimal normalized = expected.stripTrailingZeros();
            int exponent = Math.min(-normalized.scale(), Byte.MAX_VALUE);
            BigDecimal coefficient = normalized.scaleByPowerOfTen(-exponent);
            if (exponent >= Byte.MIN_VALUE && coefficient.compareTo(MIN_MANTISSA) >= 0
                    && coefficient.compareTo(MAX_MANTISSA) <= 0) {
                operation.run();
                assertDecimal(expected, value);
                return;
            }
        }
        long mantissa = value.mantissa();
        byte exponent = value.exp();
        assertThrows(MutableDecimal.OverflowException.class, operation::run);
        assertEquals(mantissa, value.mantissa());
        assertEquals(exponent, value.exp());
    }

    @Test
    void reusedArithmeticAndParserPathsAllocateNoBytesAfterWarmUp() {
        var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        var memoryBean = (ThreadMXBean) bean;
        assumeTrue(memoryBean.isThreadAllocatedMemorySupported() && memoryBean.isThreadAllocatedMemoryEnabled());
        var value = MutableDecimal.empty();
        var builder = new StringBuilder(64);
        long thread = Thread.currentThread().threadId();

        for (int i = 0; i < 3; i++) {
            exerciseWithoutAllocation(value, builder);
        }
        long before = memoryBean.getThreadAllocatedBytes(thread);
        exerciseWithoutAllocation(value, builder);
        long used = memoryBean.getThreadAllocatedBytes(thread) - before;
        assertEquals(0, used);
    }

    private static void exerciseWithoutAllocation(MutableDecimal value, StringBuilder builder) {
        long checksum = 0;
        for (int i = 0; i < 20_000; i++) {
            MutableDecimalParser.parse("[781.23314567]", value, 1, 12);
            value.subtractExact(707, (byte) 0);
            value.multiplyExact(25);
            value.divideRounded(7);
            value.addRounded(i, (byte) -120);
            value.multiplyRounded(i);
            value.multiplyDivideRounded(Long.MAX_VALUE, Long.MIN_VALUE);
            builder.setLength(0);
            value.toPlainString(builder);
            checksum += value.mantissa() + value.exp() + value.compareAbsTo(i) + builder.length();
        }
        allocationResult = checksum;
    }

    private static long mantissa(Random random, int i) {
        return switch (i % 13) {
            case 0 -> Long.MIN_VALUE;
            case 1 -> Long.MAX_VALUE;
            case 2 -> 0;
            case 3 -> random.nextInt(-9, 10);
            case 4 -> random.nextInt(1_000);
            default -> random.nextLong();
        };
    }

    private static BigDecimal rounded(BigDecimal numerator, BigDecimal divisor) {
        if (numerator.signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal approximate = numerator.divide(divisor, REFERENCE_PRECISION);
        int firstExponent = Math.max(Byte.MIN_VALUE, approximate.precision() - approximate.scale() - 19);
        for (int exponent = firstExponent; exponent <= Byte.MAX_VALUE; exponent++) {
            BigDecimal candidate = numerator.divide(divisor, -exponent, HALF_UP);
            BigDecimal coefficient = candidate.scaleByPowerOfTen(-exponent);
            if (coefficient.compareTo(MIN_MANTISSA) >= 0 && coefficient.compareTo(MAX_MANTISSA) <= 0) {
                return candidate;
            }
        }
        return approximate.signum() < 0 ? MIN_VALUE : MAX_VALUE;
    }

    private static void assertDecimal(BigDecimal expected, MutableDecimal actual) {
        assertEquals(0, expected.compareTo(actual.bigDecimal()), () -> "expected " + expected + ", got " + actual.bigDecimal());
    }
}
