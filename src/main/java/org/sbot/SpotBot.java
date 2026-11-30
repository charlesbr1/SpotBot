package org.sbot;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.sbot.services.context.Context;
import org.sbot.services.context.Context.Parameters;
import org.sbot.services.dao.sql.LegacySqliteImport;
import org.sbot.services.dao.sql.jdbi.JDBIRepository;
import org.sbot.services.discord.Discord;
import org.sbot.utils.PropertiesReader;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.stream.Stream;

import static java.time.temporal.ChronoUnit.HOURS;
import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;
import static org.sbot.commands.Commands.SPOTBOT_COMMANDS;
import static org.sbot.commands.interactions.Interactions.SPOTBOT_INTERACTIONS;
import static org.sbot.services.context.Context.Parameters.MAX_CHECK_PERIOD;
import static org.sbot.services.context.Context.Parameters.MAX_HOURLY_SYNC_DELTA;
import static org.sbot.utils.ArgumentValidator.*;
import static org.sbot.utils.Dates.nowUtc;
import static org.sbot.utils.PropertiesReader.loadProperties;


public class SpotBot {

    static final String VERSION = "1.1.2";

    private static final Logger LOGGER = LogManager.getLogger(SpotBot.class);

    public static final PropertiesReader appProperties = loadProperties("spotbot.properties");

    public static final String DATABASE_URL_PROPERTY = "database.url";
    public static final String DISCORD_BOT_TOKEN_FILE_PROPERTY = "discord.token.file";
    public static final String ALERTS_CHECK_PERIOD_MINUTES_PROPERTY = "alerts.check.period.minutes";
    public static final String ALERTS_HOURLY_SYNC_DELTA_MINUTES_PROPERTY = "alerts.check.hourly-sync.delta.minutes";

    private static final int DEFAULT_CHECK_PERIOD_MINUTES = 15;
    private static final int DEFAULT_HOURLY_SYNC_DELTA_MINUTES = 3;

    private static final DateTimeFormatter SCHEDULE_FORMAT = DateTimeFormatter.ofPattern("HH'h'mm");
    private static final String MIGRATE_SQLITE = "--migrate-sqlite";
    private static final int EXIT_BAD_PARAMETERS = 1;
    private static final int EXIT_APP_ERROR = 2;


    @NotNull
    private static Parameters appParameters(String[] args) {
        var params = Stream.ofNullable(args).flatMap(Stream::of).toList();
        if(params.size() == 1 && requireOneItem(params).equals("-help")) {
            System.out.println(help(true));
            System.exit(0);
        }
        try {
            return getParameters(params);
        } catch (IllegalArgumentException e) {
            LOGGER.error("Invalid parameters, aborting...", e);
            System.exit(EXIT_BAD_PARAMETERS);
            throw e;
        }
    }

    public static void main(String[] args) {
        if (args.length > 0 && MIGRATE_SQLITE.equals(args[0])) {
            int status = migrateSqlite(args);
            if (status != 0) {
                System.exit(status);
            }
            return;
        }
        var parameters = appParameters(args);
        LOGGER.info("Starting SpotBot v{} with {} storage",
                VERSION, null == parameters.databaseUrl() ? "in-memory" : "HSQLDB");

        int exitStatus = 0;
        try {
            run(parameters);
        } catch (Exception e) {
            LOGGER.error("Application error", e);
            exitStatus = EXIT_APP_ERROR;
        } finally {
            LogManager.shutdown();
        }
        if (exitStatus != 0) {
            System.exit(exitStatus);
        }
    }

    private static int migrateSqlite(String[] args) {
        if (args.length != 3) {
            System.err.println("Usage: " + MIGRATE_SQLITE + " SQLITE_FILE NEW_HSQLDB_PREFIX");
            return EXIT_BAD_PARAMETERS;
        }
        try {
            var counts = LegacySqliteImport.migrate(Path.of(args[1]), Path.of(args[2]));
            System.out.printf("Imported %d user settings, %d server settings, %d alerts, %d candle checkpoints and %d notifications.%n",
                    counts.users(), counts.servers(), counts.alerts(), counts.checkpoints(), counts.notifications());
            return 0;
        } catch (IOException | SQLException | IllegalArgumentException e) {
            System.err.println("SQLite migration failed: " + e.getMessage());
            return EXIT_APP_ERROR;
        }
    }

    private static void run(Parameters parameters) {
        Thread mainThread = Thread.currentThread();
        Thread shutdown = new Thread(() -> {
            mainThread.interrupt();
            try {
                mainThread.join(TimeUnit.SECONDS.toMillis(30));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "SpotBot shutdown");
        Runtime.getRuntime().addShutdownHook(shutdown);
        try (var repository = parameters.databaseUrl() == null ? null : new JDBIRepository(parameters.databaseUrl())) {
            Context context = Context.of(Clock.systemUTC(), parameters, repository,
                    ctx -> new Discord(ctx, SPOTBOT_COMMANDS, SPOTBOT_INTERACTIONS));
            try (var discord = context.discord();
                 var notifications = context.notificationService();
                 var streaming = context.streamingService()) {
                discord.startListening(context);
                notifications.start();
                spotBotThread(context).run();
                // The interrupt stops scheduling. Cleanup still needs to wait for I/O to finish.
                Thread.interrupted();
            }
        } finally {
            if (!shutdown.isAlive()) {
                try {
                    Runtime.getRuntime().removeShutdownHook(shutdown);
                } catch (IllegalStateException ignored) {
                    // The JVM started shutting down before the hook could be removed.
                }
            }
        }
    }

    @NotNull
    public static Runnable spotBotThread(@NotNull Context context) {
        requireNonNull(context);
        return () -> {
            var parameters = context.parameters();
            int period = parameters.checkPeriodMin();
            int hourlyDelta = parameters.hourlySyncDeltaMin();
            LOGGER.info("Alert check schedule (UTC): {}", schedulingPlan(nowUtc(context.clock()), period, hourlyDelta));

            while (!Thread.currentThread().isInterrupted()) {
                try {
                    context.alertsWatcher().checkAlerts();
                } catch (RuntimeException e) {
                    LOGGER.error("Alert check failed; will retry on schedule", e);
                }
                long remaining = nextCheckDelayNanos(nowUtc(context.clock()), period, hourlyDelta);
                long deadline = System.nanoTime() + remaining;
                while (remaining > 0 && !Thread.currentThread().isInterrupted()) {
                    LockSupport.parkNanos(remaining);
                    remaining = deadline - System.nanoTime();
                }
            }
        };
    }

    static long checkAlerts(@NotNull Context context) {
        context.alertsWatcher().checkAlerts();
        return minutesUntilNextCheck(nowUtc(context.clock()),
                context.parameters().checkPeriodMin(),
                context.parameters().hourlySyncDeltaMin());
    }

    @NotNull
    static Parameters getParameters(@NotNull List<String> params) {
        String propDatabaseUrl = appProperties.getOr(DATABASE_URL_PROPERTY, null);
        String propDiscordTokenFile = appProperties.getOr(DISCORD_BOT_TOKEN_FILE_PROPERTY, null);
        int propCheckPeriodMin = appProperties.getIntOr(ALERTS_CHECK_PERIOD_MINUTES_PROPERTY, DEFAULT_CHECK_PERIOD_MINUTES);
        int propHourlySyncDeltaMin = appProperties.getIntOr(ALERTS_HOURLY_SYNC_DELTA_MINUTES_PROPERTY, DEFAULT_HOURLY_SYNC_DELTA_MINUTES);

        params = new ArrayList<>(params);
        boolean memoryDao = params.removeIf("-memory"::equals);
        String databaseUrl = memoryDao ? null : consumeParameter(params, DATABASE_URL_PROPERTY, propDatabaseUrl, identity());
        String discordTokenFile = consumeParameter(params, DISCORD_BOT_TOKEN_FILE_PROPERTY, propDiscordTokenFile, identity());
        int checkPeriodMin = consumeParameter(params, ALERTS_CHECK_PERIOD_MINUTES_PROPERTY, propCheckPeriodMin, Integer::parseInt);
        int hourlySyncDeltaMin = consumeParameter(params, ALERTS_HOURLY_SYNC_DELTA_MINUTES_PROPERTY, propHourlySyncDeltaMin, Integer::parseInt);

        if(!params.isEmpty()) {
            throw new IllegalArgumentException("Too many arguments\n" + help(false));
        }
        return Parameters.of(databaseUrl, discordTokenFile, checkPeriodMin, hourlySyncDeltaMin);
    }

    static <T> T consumeParameter(@NotNull List<String> mutatedArgs, @NotNull String name, T defaultValue, @NotNull Function<String, T> mapper) {
        requireNonNull(mapper);
        int index = mutatedArgs.indexOf('-' + requireNonNull(name)) + 1;
        if(index > 0) {
            if(index < mutatedArgs.size()) {
                String value = mutatedArgs.get(index);
                if(value.startsWith("-")) { // this reject missing expected values or negative numbers
                    throw new IllegalArgumentException(value + " is not a valid value for " + name);
                }
                defaultValue = mapper.apply(value);
                mutatedArgs.remove(index);
            } else {
                throw new IllegalArgumentException("Missing value for parameter " + name);
            }
            mutatedArgs.remove(index - 1);
        }
        LOGGER.info("parameter : {} = {}", name, defaultValue);
        return defaultValue;
    }

    @NotNull
    static String help(boolean header) {
        var help = header ? "SpotBot v" + VERSION + '\n' : "";
        help += "command line arguments (override spotbot.properties) :\n";
        help += "\t-memory" + " : use internal memory storage (data is lost on shutdown)\n";
        help += "\t-" + DATABASE_URL_PROPERTY + " 'url' : use HSQLDB JDBC URL\n";
        help += "\t-" + DISCORD_BOT_TOKEN_FILE_PROPERTY + " 'file path' : use discord token file path\n";
        help += "\t-" + ALERTS_CHECK_PERIOD_MINUTES_PROPERTY + " 'positive number' : set the period between two check of the alerts (minutes, " + MAX_CHECK_PERIOD + " max)\n";
        help += "\t-" + ALERTS_HOURLY_SYNC_DELTA_MINUTES_PROPERTY + " 'positive number' : set the hourly sync delta for checks (minutes, " + MAX_HOURLY_SYNC_DELTA + " max, must be <= " + ALERTS_CHECK_PERIOD_MINUTES_PROPERTY + ")\n";
        help += "\t" + MIGRATE_SQLITE + " SQLITE_FILE NEW_HSQLDB_PREFIX : import a legacy SQLite database offline";
        return help;
    }

    @NotNull
    static CharSequence schedulingPlan(@NotNull ZonedDateTime now, int checkPeriodMin, int hourlySyncDeltaMin) {
        ZonedDateTime[] date = {now};
        StringBuilder plan = new StringBuilder("First hour : now");
        IntConsumer fillHours = hour -> {
            while(hour == (date[0] = date[0].plusNanos(nextCheckDelayNanos(date[0], checkPeriodMin, hourlySyncDeltaMin))).getHour())
                plan.append(", ").append(date[0].format(SCHEDULE_FORMAT));
        };
        fillHours.accept(now.getHour());
        plan.append(". Following hour : ").append(date[0].format(SCHEDULE_FORMAT));
        fillHours.accept(date[0].getHour());
        return plan;
    }

    static long minutesUntilNextCheck(@NotNull ZonedDateTime now, int checkPeriodMin, int hourlySyncDeltaMin) {
        return Math.ceilDiv(nextCheckDelayNanos(now, checkPeriodMin, hourlySyncDeltaMin), TimeUnit.MINUTES.toNanos(1));
    }

    static long nextCheckDelayNanos(@NotNull ZonedDateTime now, int checkPeriodMin, int hourlySyncDeltaMin) {
        ZonedDateTime hour = now.truncatedTo(HOURS);
        int delta = requirePositive(hourlySyncDeltaMin);
        ZonedDateTime hourlyCheck = hour.plusMinutes(delta);
        if (now.isBefore(hourlyCheck)) {
            return Duration.between(now, hourlyCheck).toNanos();
        }
        ZonedDateTime periodicCheck = now.plusMinutes(requireStrictlyPositive(checkPeriodMin));
        ZonedDateTime nextHour = hour.plusHours(1);
        ZonedDateTime nextCheck = periodicCheck.isBefore(nextHour) ? periodicCheck : nextHour.plusMinutes(delta);
        return Duration.between(now, nextCheck).toNanos();
    }
}
