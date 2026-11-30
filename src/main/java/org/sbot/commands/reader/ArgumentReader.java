package org.sbot.commands.reader;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.sbot.entities.alerts.Alert.Type;
import org.sbot.entities.alerts.ClientType;
import org.sbot.exchanges.Exchange;
import org.sbot.utils.Dates;
import org.sbot.utils.MutableDecimal;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Optional;

import static java.util.function.Predicate.not;
import static org.sbot.utils.ArgumentValidator.requireExchangePair;
import static org.sbot.utils.ArgumentValidator.requireRealExchange;

public interface ArgumentReader {

    @NotNull
    default Exchange getMandatoryExchange(@NotNull String fieldName) {
        return requireRealExchange(getString(fieldName).filter(not(String::isBlank)).orElseThrow(() -> new IllegalArgumentException("Missing argument " + fieldName)));
    }

    @NotNull
    default String getMandatoryPair(@NotNull Exchange exchange, @NotNull String fieldName) {
        return requireExchangePair(exchange, getString(fieldName).filter(not(String::isBlank)).orElseThrow(() -> new IllegalArgumentException("Missing argument " + fieldName)));
    }

    @NotNull
    default String getMandatoryString(@NotNull String fieldName) {
        return getString(fieldName).filter(not(String::isBlank)).orElseThrow(() -> new IllegalArgumentException("Missing argument " + fieldName));
    }

    @NotNull
    default MutableDecimal getMandatoryDecimal(@NotNull String fieldName) {
        return getDecimal(fieldName).orElseThrow(() -> new IllegalArgumentException("Missing or invalid number argument " + fieldName));
    }

    default long getMandatoryLong(@NotNull String fieldName) {
        return getLong(fieldName).orElseThrow(() -> new IllegalArgumentException("Missing or invalid integer argument " + fieldName));
    }

    @NotNull
    default Long getMandatoryDateTime(@NotNull Locale locale, @Nullable ZoneId timezone, @NotNull Clock clock, @NotNull String fieldName) {
        return getDateTime(locale, timezone, clock, fieldName).orElseThrow(() -> new IllegalArgumentException("Missing or malformed date time argument " + fieldName + "\nexpected format : " + Dates.DATE_TIME_FORMAT));
    }

    default Type getMandatoryType(@NotNull String fieldName) {
        return getType(fieldName).orElseThrow(() -> new IllegalArgumentException("Missing or bad alert type"));
    }

    @NotNull
    default ArgumentReader reversed() {
        return this;
    }


    Optional<String> getString(@NotNull String fieldName);

    Optional<MutableDecimal> getDecimal(@NotNull String fieldName);

    Optional<Long> getLong(@NotNull String fieldName);

    Optional<Long> getDateTime(@NotNull Locale locale, @Nullable ZoneId timezone, @NotNull Clock clock, @NotNull String fieldName);

    Optional<LocalDateTime> getLocalDateTime(@NotNull Locale locale, @NotNull String fieldName);

    Optional<Long> getUserId(@NotNull ClientType clientType, @NotNull String fieldName);

    Optional<Type> getType(@NotNull String fieldName);

    Optional<String> getLastArgs(@NotNull String fieldName);
}
