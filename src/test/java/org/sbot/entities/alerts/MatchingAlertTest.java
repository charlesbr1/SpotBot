package org.sbot.entities.alerts;

import org.junit.jupiter.api.Test;
import org.sbot.entities.chart.KLine;
import org.sbot.entities.chart.KLineTest;
import org.sbot.services.matching.MatchingService.MatchingAlert;

import static org.junit.jupiter.api.Assertions.*;
import static org.sbot.entities.alerts.AlertTest.createTestAlert;
import static org.sbot.services.matching.MatchingService.MatchingAlert.MatchingStatus.*;
import static org.sbot.utils.Dates.minusMinutes;
import static org.sbot.utils.DatesTest.nowUtc;

class MatchingAlertTest {

    @Test
    void hasMatch() {
        assertTrue(new MatchingAlert(createTestAlert(), MATCHED, null).hasMatch());
        assertTrue(new MatchingAlert(createTestAlert(), MARGIN, null).hasMatch());
        assertFalse(new MatchingAlert(createTestAlert(), NOT_MATCHING, null).hasMatch());
    }

    @Test
    void withAlert() {
        Alert alert = createTestAlert();
        Alert otherAlert = alert.withId(() -> 1L);
        MatchingAlert matchingAlert = new MatchingAlert(alert, MATCHED, null);
        assertNotEquals(alert, matchingAlert.withAlert(otherAlert).alert());
        assertEquals(otherAlert, matchingAlert.withAlert(otherAlert).alert());
    }

    @Test
    void status() {
        assertEquals(MATCHED, new MatchingAlert(createTestAlert(), MATCHED, null).status());
        assertEquals(MARGIN, new MatchingAlert(createTestAlert(), MARGIN, null).status());
        assertEquals(NOT_MATCHING, new MatchingAlert(createTestAlert(), NOT_MATCHING, null).status());
    }

    @Test
    void matchingKLine() {
        KLine kLine = KLineTest.of(minusMinutes(nowUtc(), 1L), nowUtc(),
                2L, 2L, 10L, 1L);
        assertEquals(kLine, new MatchingAlert(createTestAlert(), MATCHED, kLine).matchingKLine());
    }

    @Test
    void matchingStatus() {
        assertTrue(MATCHED.isMatched());
        assertTrue(MARGIN.isMargin());
        assertTrue(NOT_MATCHING.notMatching());
    }
}