package org.sbot.services.matching;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.sbot.exchanges.Exchange;
import org.sbot.exchanges.ExchangePair;
import org.sbot.services.context.Context;
import org.sbot.services.matching.KLinesStreamProcessor.KLineConsumer;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import static java.util.Objects.requireNonNull;

public final class StreamingService implements AutoCloseable {
    private static final Logger LOGGER = LogManager.getLogger(StreamingService.class);

    private final ReentrantLock lock = new ReentrantLock();
    private final Map<ExchangePair, KLinesStreamProcessor> streams = new HashMap<>();
    private final Set<Exchange> exchanges = new HashSet<>();
    private final Context context;
    private boolean closed;

    public StreamingService(@NotNull Context context) {
        this.context = requireNonNull(context);
    }

    public void renewConnection(@NotNull Exchange exchange, @NotNull Set<String> pairs) {
        lock.lock();
        try {
            if (!closed) {
                Map<String, KLineConsumer> consumers = new HashMap<>();
                for (String pair : pairs) {
                    var processor = streams.get(ExchangePair.of(exchange, pair));
                    if (processor != null) {
                        consumers.put(pair, processor::addKLine);
                    }
                }
                if (!consumers.isEmpty()) {
                    exchange.subscribeStreams(this, consumers);
                }
            }
        } finally {
            lock.unlock();
        }
    }

    public void subscribeStreams(@NotNull List<ExchangePair> exchangePairs) {
        lock.lock();
        try {
            if (!closed) {
                subscribe(exchangePairs);
            }
        } finally {
            lock.unlock();
        }
    }

    public void synchronizeStreams(@NotNull Supplier<Set<ExchangePair>> activePairs) {
        lock.lock();
        try {
            if (!closed) {
                var active = activePairs.get();
                var iterator = streams.entrySet().iterator();
                while (iterator.hasNext()) {
                    var entry = iterator.next();
                    if (!active.contains(entry.getKey())) {
                        var pair = entry.getKey();
                        entry.getValue().close();
                        iterator.remove();
                        try {
                            pair.exchange().unSubscribeStreams(this, List.of(pair.pair()));
                        } catch (RuntimeException e) {
                            LOGGER.warn("Could not unsubscribe {}", pair, e);
                        }
                    }
                }
                subscribe(active);
            }
        } finally {
            lock.unlock();
        }
    }

    private void subscribe(Collection<ExchangePair> exchangePairs) {
        Map<Exchange, Map<String, KLineConsumer>> consumersByExchange = new HashMap<>();
        Map<ExchangePair, KLinesStreamProcessor> starting = new HashMap<>();
        for (var pair : exchangePairs) {
            if (pair.exchange() != Exchange.VIRTUAL && !streams.containsKey(pair) && !starting.containsKey(pair)) {
                var processor = new KLinesStreamProcessor(pair, context.matchingService().streamProcessor);
                starting.put(pair, processor);
                consumersByExchange.computeIfAbsent(pair.exchange(), exchange -> new HashMap<>())
                        .put(pair.pair(), processor::addKLine);
            }
        }
        consumersByExchange.forEach((exchange, consumers) -> {
            exchanges.add(exchange);
            try {
                exchange.subscribeStreams(this, consumers);
                consumers.keySet().forEach(pair -> {
                    var exchangePair = ExchangePair.of(exchange, pair);
                    var processor = starting.get(exchangePair);
                    streams.put(exchangePair, processor);
                    processor.start();
                });
            } catch (RuntimeException e) {
                try {
                    exchange.unSubscribeStreams(this, List.copyOf(consumers.keySet()));
                } catch (RuntimeException cleanupFailure) {
                    e.addSuppressed(cleanupFailure);
                }
                LOGGER.warn("Could not subscribe to {} on {}; the next alert check will retry", consumers.keySet(), exchange, e);
            }
        });
    }

    @Override
    public void close() {
        lock.lock();
        try {
            if (!closed) {
                closed = true;
                streams.values().forEach(KLinesStreamProcessor::close);
                streams.clear();
                exchanges.forEach(Exchange::closeConnection);
                exchanges.clear();
            }
        } finally {
            lock.unlock();
        }
    }
}
