package org.sbot.exchanges;

import org.jetbrains.annotations.NotNull;

import static java.util.Objects.requireNonNull;

public record ExchangePair(@NotNull Exchange exchange, @NotNull String pair) {
    public ExchangePair {
        requireNonNull(exchange);
        requireNonNull(pair);
    }

    public static ExchangePair of(@NotNull Exchange exchange, @NotNull String pair) {
        return new ExchangePair(exchange, pair);
    }

    public static ExchangePair of(@NotNull String exchange, @NotNull String pair) {
        return of(Exchange.of(exchange), pair);
    }
}
