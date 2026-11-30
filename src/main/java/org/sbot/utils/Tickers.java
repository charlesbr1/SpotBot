package org.sbot.utils;

import org.jetbrains.annotations.NotNull;

import static java.util.Objects.requireNonNull;
import static org.sbot.utils.MutableDecimal.ImmutableDecimal.*;
import static org.sbot.utils.MutableDecimal.Maths.digitLength;

public interface Tickers {

    @NotNull
    static String getSymbol(@NotNull String ticker) {
        return ticker.length() <= 4 && ticker.contains("USD") ? "$" :
                (ticker.equals("EUR") ? "€" :
                (ticker.equals("YEN") ? "¥" :
                (ticker.equals("GBP") ? "£" :
                (ticker.equals("BTC") ? "₿" : ticker.toLowerCase()))));
    }

    static String formatPrice(@NotNull MutableDecimal price, @NotNull String ticker) {
        requireNonNull(ticker);
        if (price.compareTo(ZERO) == 0) {
            return "0 " + getSymbol(ticker);
        }
        MutableDecimal number = price.copy();

        if(number.exp < 1) { // decimals after the comma
            int maximumFractionDigits = 5; // default 5 digits after the zeros after the comma
            if (number.compareAbsTo(TWO) > 0) { // 2 digits after the comma
                maximumFractionDigits = 2;
            } else if (number.compareAbsTo(ONE) >= 0) { // 4 digits after the comma
                maximumFractionDigits = 4;
            }
            if (number.exp < -maximumFractionDigits) {
                var delta = Math.min(digitLength(number.mantissa), -number.exp) - maximumFractionDigits;
                if(delta > 0) {
                    number.roundHalfUp(delta);
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        number.shrinkMantissa();
        number.toPlainString(sb);
        return sb.append(' ').append(getSymbol(ticker)).toString();
    }
}
