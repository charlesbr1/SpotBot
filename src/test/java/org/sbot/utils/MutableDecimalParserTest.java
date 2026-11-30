package org.sbot.utils;

import org.junit.jupiter.api.Test;
import org.sbot.utils.MutableDecimal.ImmutableDecimal;

import java.math.BigDecimal;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.sbot.utils.MutableDecimal.ImmutableDecimal.ZERO;
import static org.sbot.utils.MutableDecimalParser.MAX_COMPACT_DIGITS;
import static org.sbot.utils.MutableDecimalTest.ONE;

class MutableDecimalParserTest {

    @Test
    void parseCharSequence() {
        assertThrows(NullPointerException.class, () -> MutableDecimalParser.parse(null));
        assertThrows(IllegalArgumentException.class, () -> MutableDecimalParser.parse(""));
        assertDoesNotThrow(() -> MutableDecimalParser.parse("1".repeat(MAX_COMPACT_DIGITS)));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("1".repeat(MAX_COMPACT_DIGITS) + 1));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("1e2"));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("1 23"));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("1a23"));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("1.2.3"));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("12..3"));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("a"));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("12x"));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("z12"));

        var value = "0";
        assertEquals(ZERO, MutableDecimalParser.parse(value));
        value = "-0";
        assertEquals(ZERO, MutableDecimalParser.parse(value));
        value = "-000";
        assertEquals(ZERO, MutableDecimalParser.parse(value));
        value = "+0";
        assertEquals(ZERO, MutableDecimalParser.parse(value));
        value = "+00";
        assertEquals(ZERO, MutableDecimalParser.parse(value));
        value = "1";
        assertEquals(ONE, MutableDecimalParser.parse(value));
        value = "+1";
        assertEquals(ONE, MutableDecimalParser.parse(value));
        value = "+0000000000000000000000000000000000000000001";
        assertEquals(ONE, MutableDecimalParser.parse(value));
        var MINUS_ONE = ImmutableDecimal.of(-1L, (byte) 0);
        value = "-1";
        assertEquals(MINUS_ONE, MutableDecimalParser.parse(value));
        value = "-0000000000000000000000000000000000000000001";
        assertEquals(MINUS_ONE, MutableDecimalParser.parse(value));
        var D123 = ImmutableDecimal.of(123L, (byte) 0);
        value = "123";
        assertEquals(D123, MutableDecimalParser.parse(value));
        value = "000000000000000000000000000000000000000000123";
        assertEquals(D123, MutableDecimalParser.parse(value));
        var MD123 = ImmutableDecimal.of(-123L, (byte) 0);
        value = "-123";
        assertEquals(MD123, MutableDecimalParser.parse(value));
        value = "-000000000000000000000000000000000000000000123";
        assertEquals(MD123, MutableDecimalParser.parse(value));
        var DP123 = ImmutableDecimal.of(123456L, (byte) -3);
        value = "123.456";
        assertEquals(DP123, MutableDecimalParser.parse(value));
        value = "+000000000000000000000000000000000000000000123.456";
        assertEquals(DP123, MutableDecimalParser.parse(value));
        var MDP123 = ImmutableDecimal.of(-123456L, (byte) -3);
        value = "-123.456";
        assertEquals(MDP123, MutableDecimalParser.parse(value));
        value = "-000000000000000000000000000000000000000000123.456";
        assertEquals(MDP123, MutableDecimalParser.parse(value));

        var B123 = ImmutableDecimal.of(1234567890123456L, (byte) -1);
        value = "123456789012345.6";
        assertEquals(B123, MutableDecimalParser.parse(value));
        value = "000000000000000000123456789012345.6";
        assertEquals(B123, MutableDecimalParser.parse(value));

        var NB123 = ImmutableDecimal.of(-1234567890123456L, (byte) -1);
        value = "-123456789012345.6";
        assertEquals(NB123, MutableDecimalParser.parse(value));
        value = "-000000000000000000123456789012345.6";
        assertEquals(NB123, MutableDecimalParser.parse(value));

        var L123 = ImmutableDecimal.of(123456L, (byte) -16);
        value = "0.0000000000123456";
        assertEquals(L123, MutableDecimalParser.parse(value));
        value = "+00000000000.0000000000123456";
        assertEquals(L123, MutableDecimalParser.parse(value));

        var NL123 = ImmutableDecimal.of(-123456L, (byte) -16);
        value = "-0.0000000000123456";
        assertEquals(NL123, MutableDecimalParser.parse(value));
        assertNotEquals(ImmutableDecimal.of(-123456L, (byte) -17), MutableDecimalParser.parse(value));
        assertNotEquals(ImmutableDecimal.of(-123456L, (byte) -15), MutableDecimalParser.parse(value));
        value = "-00000000000.0000000000123456";
        assertEquals(NL123, MutableDecimalParser.parse(value));

        var random = new Random(17);
        for (int i = 0; i < 1_000; i++) {
            value = randomDecimal(random);
            assertEquals(value, MutableDecimalParser.parse(value).toString());
        }
    }

    @Test
    void parse() {
        assertThrows(NullPointerException.class, () -> MutableDecimalParser.parse(null, MutableDecimal.empty(), 0, 3));
        assertThrows(NullPointerException.class, () -> MutableDecimalParser.parse("123", null, 0, 3));
        assertThrows(IllegalArgumentException.class, () -> MutableDecimalParser.parse("12 3", MutableDecimal.empty(), 0, 4));
        assertThrows(IllegalArgumentException.class, () -> MutableDecimalParser.parse("12a3", MutableDecimal.empty(), 0, 4));
        assertThrows(IllegalArgumentException.class, () -> MutableDecimalParser.parse("123", MutableDecimal.empty(), -1, 3));
        assertThrows(IllegalArgumentException.class, () -> MutableDecimalParser.parse("123", MutableDecimal.empty(), 0, 0));
        assertThrows(IllegalArgumentException.class, () -> MutableDecimalParser.parse("123", MutableDecimal.empty(), 0, -1));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("1.2.3", MutableDecimal.empty(), 0, 5));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("2..3", MutableDecimal.empty(), 0, 4));
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("", MutableDecimal.empty(), 0, 1));

        MutableDecimal priceBuffer = MutableDecimal.empty();
        MutableDecimalParser.parse("1", priceBuffer, 0, 1);
        assertEquals(ONE, priceBuffer);
        MutableDecimalParser.parse("123", priceBuffer, 0, 1);
        assertEquals(ONE, priceBuffer);
        MutableDecimalParser.parse("212", priceBuffer, 1, 1);
        assertEquals(ONE, priceBuffer);

        var random = new Random(89);
        for (int i = 0; i < 1_000; i++) {
            String value = randomDecimal(random);
            String surrounded = "[[" + value + "]]";
            MutableDecimalParser.parse(surrounded, priceBuffer, 2, value.length());
            assertEquals(value, priceBuffer.toString());
        }
    }

    @Test
    void parseRespectsBoundsAndPreservesTheBufferOnFailure() {
        var priceBuffer = MutableDecimal.of(21, (byte) -1);
        String sequence = "prefix=123456789.987654321/";
        MutableDecimalParser.parse(sequence, priceBuffer, 7, 19);
        assertEquals("123456789.987654321", priceBuffer.toString());
        assertThrows(NumberFormatException.class,
                () -> MutableDecimalParser.parse("prefix=1234567891234567890/", priceBuffer, 7, 19));
        assertThrows(NumberFormatException.class,
                () -> MutableDecimalParser.parse("+12", priceBuffer, 0, 1));
        assertThrows(NumberFormatException.class,
                () -> MutableDecimalParser.parse("123", priceBuffer, Integer.MAX_VALUE, 4));
        assertThrows(NumberFormatException.class,
                () -> MutableDecimalParser.parse("123", priceBuffer, 1, Integer.MAX_VALUE));
        assertEquals("123456789.987654321", priceBuffer.toString());

        MutableDecimalParser.parse("000987", priceBuffer, 0, 3);
        assertEquals(ZERO, priceBuffer);
        MutableDecimalParser.parse("-" + "0".repeat(400) + "1", priceBuffer, 0, 402);
        assertEquals("-1", priceBuffer.toString());
        assertEquals("123.45", MutableDecimalParser.parse("١٢٣.٤٥").toString());
        assertEquals(Byte.MIN_VALUE, MutableDecimalParser.parse("0." + "0".repeat(127) + "1").exp());
        assertThrows(NumberFormatException.class, () -> MutableDecimalParser.parse("0." + "0".repeat(128) + "1"));
    }

    private static String randomDecimal(Random random) {
        long coefficient = random.nextLong(-999_999_999_999_999_999L, 1_000_000_000_000_000_000L);
        return BigDecimal.valueOf(coefficient, random.nextInt(40)).toPlainString();
    }
}
