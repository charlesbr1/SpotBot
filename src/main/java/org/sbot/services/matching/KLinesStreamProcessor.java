package org.sbot.services.matching;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.sbot.entities.chart.KLine;
import org.sbot.exchanges.ExchangePair;
import org.sbot.utils.MutableDecimal;

import java.time.Duration;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;

public final class KLinesStreamProcessor {
    @FunctionalInterface
    interface StreamProcessor {
        void process(@NotNull ExchangePair exchangePair, @NotNull List<KLine> kLines,
                     @NotNull MutableDecimal priceBuffer1, @NotNull MutableDecimal priceBuffer2);
    }

    @FunctionalInterface
    public interface KLineConsumer {
        void addKLine(@NotNull KLine kLine);
    }

    private static final Logger LOGGER = LogManager.getLogger(KLinesStreamProcessor.class);
    private static final long RETRY_NANOS = Duration.ofSeconds(5).toNanos();

    private final ReentrantLock lock = new ReentrantLock();
    private final ExchangePair exchangePair;
    private final StreamProcessor processor;
    private final Thread worker;
    private volatile boolean closed;
    private CandleBatch pending = new CandleBatch();

    KLinesStreamProcessor(@NotNull ExchangePair exchangePair, @NotNull StreamProcessor processor) {
        this.exchangePair = exchangePair;
        this.processor = processor;
        worker = Thread.ofVirtual().name("K-line processor " + exchangePair).unstarted(this::run);
    }

    void start() {
        worker.start();
    }

    void addKLine(@NotNull KLine kLine) {
        lock.lock();
        try {
            if (!closed) {
                boolean wasEmpty = pending.isEmpty();
                pending.append(kLine);
                if (wasEmpty) {
                    LockSupport.unpark(worker);
                }
            }
        } finally {
            lock.unlock();
        }
    }

    void close() {
        lock.lock();
        try {
            closed = true;
            worker.interrupt();
        } finally {
            lock.unlock();
        }
    }

    private void run() {
        var batch = new CandleBatch();
        var priceBuffer1 = MutableDecimal.empty();
        var priceBuffer2 = MutableDecimal.empty();

        while (!closed) {
            if (batch.isEmpty()) {
                lock.lock();
                try {
                    var reusable = batch;
                    batch = pending;
                    pending = reusable;
                } finally {
                    lock.unlock();
                }
                if (batch.isEmpty()) {
                    LockSupport.park();
                    continue;
                }
            }
            try {
                processor.process(exchangePair, batch, priceBuffer1, priceBuffer2);
                batch.reset();
            } catch (RuntimeException e) {
                if (!closed) {
                    LOGGER.warn("Could not process closed candles for {}; retrying the batch", exchangePair, e);
                    LockSupport.parkNanos(RETRY_NANOS);
                }
            }
        }
    }

    private static final class CandleBatch extends AbstractList<KLine> implements RandomAccess {
        private final ArrayList<KLine> entries = new ArrayList<>(16);
        private int count;

        private CandleBatch() {
            for (int i = 0; i < 16; i++) {
                entries.add(KLine.empty());
            }
        }

        private void append(KLine candle) {
            if (count == entries.size()) {
                entries.add(KLine.empty());
            }
            entries.get(count++).withValues(candle);
        }

        private void reset() {
            count = 0;
        }

        @Override
        public KLine get(int index) {
            return entries.get(Objects.checkIndex(index, count));
        }

        @Override
        public int size() {
            return count;
        }
    }
}
