package org.sbot.utils;

import org.jetbrains.annotations.NotNull;

import static java.util.Objects.requireNonNull;
import static org.sbot.utils.ArgumentValidator.requirePositive;
import static org.sbot.utils.ArgumentValidator.requireStrictlyPositive;
import static org.sbot.utils.MutableDecimal.empty;

public interface MutableDecimalParser {

    int MAX_COMPACT_DIGITS = 18;

    @NotNull
    static MutableDecimal parse(@NotNull CharSequence value) {
        MutableDecimal priceBuffer = empty();
        parse(value, priceBuffer, 0, value.length());
        return priceBuffer;
    }

    /**
     * Reads a plain decimal from the requested slice into the supplied buffer.
     * The sign, decimal point and leading zeroes do not count towards the compact
     * digit limit. The fractional exponent must fit in a signed byte.
     */
    static void parse(@NotNull CharSequence value, @NotNull MutableDecimal priceBuffer, int offset, int length) {
        requireNonNull(priceBuffer);
        requirePositive(offset);
        requireStrictlyPositive(length);
        if (offset > value.length() - length) {
            throw new NumberFormatException("Invalid decimal bounds");
        }
        int end = offset + length;
        char first = value.charAt(offset);
        boolean negative = first == '-';
        if (negative || first == '+') {
            offset++;
        }
        long mantissa = 0;
        int exponent = 0;
        int digits = 0;
        boolean point = false;
        boolean hasDigit = false;
        for (int index = offset; index < end; index++) {
            char character = value.charAt(index);
            if (character == '.') {
                if (point) {
                    throw new NumberFormatException("Provided value contains more than one decimal point");
                }
                point = true;
                continue;
            }
            int digit = character >= '0' && character <= '9'
                    ? character - '0' : Character.digit(character, 10);
            if (digit < 0) {
                throw new NumberFormatException("Character " + character + " is not a decimal digit or point");
            }
            hasDigit = true;
            if ((mantissa != 0 || digit != 0) && ++digits > MAX_COMPACT_DIGITS) {
                throw new NumberFormatException("Decimal exceeds " + MAX_COMPACT_DIGITS + " significant digits");
            }
            if (point && --exponent < Byte.MIN_VALUE) {
                throw new NumberFormatException("Decimal has too many fractional places");
            }
            mantissa = mantissa * 10 + digit;
        }
        if (!hasDigit) {
            throw new NumberFormatException("No digits found");
        }
        priceBuffer.set(negative ? -mantissa : mantissa, (byte) exponent);
    }
}
