package org.sbot.exchanges.binance;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.util.CharsetUtil;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;
import org.jetbrains.annotations.NotNull;
import org.sbot.entities.chart.KLine;
import org.sbot.utils.ByteBufferWrapper;
import org.sbot.utils.MutableDecimal;
import org.sbot.utils.MutableDecimalParser;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BinanceMapper {
    private static final ByteBuf EVENT = key("e");
    private static final ByteBuf SYMBOL = key("s");
    private static final ByteBuf OPEN_TIME = key("t");
    private static final ByteBuf CLOSE_TIME = key("T");
    private static final ByteBuf OPEN = key("o");
    private static final ByteBuf CLOSE = key("c");
    private static final ByteBuf HIGH = key("h");
    private static final ByteBuf LOW = key("l");
    private static final ByteBuf CLOSED = key("x");
    private static final ByteBuf KLINE_EVENT = ascii("\"kline\"");
    private static final ByteBuf TRUE = ascii("true");

    private BinanceMapper() {}

    static void historicalCandles(String json, List<KLine> output) {
        var rows = DataArray.fromJson(json);
        var price = MutableDecimal.empty();
        for (int i = 0; i < rows.length(); i++) {
            var row = rows.getArray(i);
            var candle = KLine.empty();
            candle.openTime(row.getLong(0));
            candle.closeTime(row.getLong(6));
            parsePrice(row.getString(1), price);
            candle.openValue(price.mantissa());
            candle.openScale(price.exp());
            parsePrice(row.getString(2), price);
            candle.highValue(price.mantissa());
            candle.highScale(price.exp());
            parsePrice(row.getString(3), price);
            candle.lowValue(price.mantissa());
            candle.lowScale(price.exp());
            parsePrice(row.getString(4), price);
            candle.closeValue(price.mantissa());
            candle.closeScale(price.exp());
            output.add(candle);
        }
    }

    static Map<String, String> tradingPairs(String json) {
        var symbols = DataObject.fromJson(json).getArray("symbols");
        var result = new HashMap<String, String>(symbols.length());
        for (int i = 0; i < symbols.length(); i++) {
            var symbol = symbols.getObject(i);
            if ("TRADING".equals(symbol.getString("status"))) {
                var base = symbol.getString("baseAsset");
                var quote = symbol.getString("quoteAsset");
                if ((base + quote).equals(symbol.getString("symbol"))) {
                    var pair = base + "/" + quote;
                    result.put(pair, pair);
                }
            }
        }
        return result;
    }

    static boolean isClosedCandle(ByteBuf buffer) {
        return matches(buffer, valueOffset(buffer, EVENT), KLINE_EVENT) && matches(buffer, valueOffset(buffer, CLOSED), TRUE);
    }

    static void readSymbol(@NotNull ByteBufferWrapper bytes, @NotNull StringBuilder output) {
        ByteBuf buffer = bytes.buffer();
        int start = valueOffset(buffer, SYMBOL) + 1;
        int end = stringEnd(buffer, start);
        output.setLength(0);
        output.append(bytes, start - buffer.readerIndex(), end - buffer.readerIndex());
    }

    static void readClosedCandle(@NotNull ByteBufferWrapper bytes, @NotNull KLine candle, @NotNull MutableDecimal price) {
        long start = readLong(bytes, OPEN_TIME);
        long end = readLong(bytes, CLOSE_TIME);
        if (start <= 0 || end < start) {
            throw new IllegalArgumentException("Invalid k-line times");
        }
        candle.openTime(start);
        candle.closeTime(end);
        readPrice(bytes, OPEN, price);
        candle.openValue(price.mantissa());
        candle.openScale(price.exp());
        readPrice(bytes, CLOSE, price);
        candle.closeValue(price.mantissa());
        candle.closeScale(price.exp());
        readPrice(bytes, HIGH, price);
        candle.highValue(price.mantissa());
        candle.highScale(price.exp());
        readPrice(bytes, LOW, price);
        candle.lowValue(price.mantissa());
        candle.lowScale(price.exp());
    }

    private static ByteBuf key(String name) {
        return ascii("\"" + name + "\"");
    }

    private static ByteBuf ascii(String text) {
        return Unpooled.unreleasableBuffer(Unpooled.copiedBuffer(text, CharsetUtil.US_ASCII)).asReadOnly();
    }

    private static int valueOffset(ByteBuf buffer, ByteBuf key) {
        int offset = ByteBufUtil.indexOf(key, buffer);
        if (offset >= 0) {
            int end = buffer.writerIndex();
            offset = skipSpace(buffer, offset + key.readableBytes(), end);
            if (offset < end && buffer.getByte(offset) == ':') {
                return skipSpace(buffer, offset + 1, end);
            }
        }
        return -1;
    }

    private static int skipSpace(ByteBuf buffer, int start, int end) {
        while (start < end && buffer.getByte(start) <= ' ') {
            start++;
        }
        return start;
    }

    private static boolean matches(ByteBuf buffer, int offset, ByteBuf expected) {
        int length = expected.readableBytes();
        return offset >= 0 && offset <= buffer.writerIndex() - length
                && ByteBufUtil.equals(buffer, offset, expected, 0, length);
    }

    private static int stringEnd(ByteBuf buffer, int start) {
        if (start <= buffer.readerIndex() || start >= buffer.writerIndex() || buffer.getByte(start - 1) != '"') {
            throw new IllegalArgumentException("Missing k-line string field");
        }
        int end = buffer.indexOf(start, buffer.writerIndex(), (byte) '"');
        if (end <= start) {
            throw new IllegalArgumentException("Empty k-line string field");
        }
        return end;
    }

    private static long readLong(ByteBufferWrapper bytes, ByteBuf key) {
        var buffer = bytes.buffer();
        int start = valueOffset(buffer, key);
        if (start < 0) {
            throw new IllegalArgumentException("Missing k-line numeric field");
        }
        int end = start;
        while (end < buffer.writerIndex()) {
            byte value = buffer.getByte(end);
            if (value < '0' || value > '9') {
                break;
            }
            end++;
        }
        return Long.parseLong(bytes, start - buffer.readerIndex(), end - buffer.readerIndex(), 10);
    }

    private static void readPrice(ByteBufferWrapper bytes, ByteBuf key, MutableDecimal price) {
        var buffer = bytes.buffer();
        int start = valueOffset(buffer, key) + 1;
        int end = stringEnd(buffer, start);
        MutableDecimalParser.parse(bytes, price, start - buffer.readerIndex(), end - start);
    }

    private static void parsePrice(String value, MutableDecimal price) {
        MutableDecimalParser.parse(value, price, 0, value.length());
    }
}
