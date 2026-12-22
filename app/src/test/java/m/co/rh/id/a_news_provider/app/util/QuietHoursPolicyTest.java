package m.co.rh.id.a_news_provider.app.util;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for QuietHoursPolicy covering the same-day window, the
 * wrap-past-midnight window, the whole-day case (start == end) and the
 * minute 0 / 1439 edge values.
 */
public class QuietHoursPolicyTest {

    private static final int MINUTE_OF_DAY_MIN = 0;
    private static final int MINUTE_OF_DAY_MAX = 1439;

    private static final int SEVEN_AM = 7 * 60;
    private static final int NOON = 12 * 60;
    private static final int TEN_PM = 22 * 60;
    private static final int ELEVEN_PM = 23 * 60;

    @Test
    public void testSameDayWindowInside() {
        // normal window 12:00-18:00: strictly inside is quiet
        assertTrue(QuietHoursPolicy.isQuiet(NOON, 18 * 60, NOON + 1));
        assertTrue(QuietHoursPolicy.isQuiet(NOON, 18 * 60, 17 * 60 + 59));
    }

    @Test
    public void testSameDayWindowOutside() {
        // normal window 12:00-18:00: outside (before and after) is not quiet
        assertFalse(QuietHoursPolicy.isQuiet(NOON, 18 * 60, NOON - 1));
        assertFalse(QuietHoursPolicy.isQuiet(NOON, 18 * 60, 18 * 60 + 1));
    }

    @Test
    public void testSameDayWindowBoundaries() {
        // now == start is quiet, now == end (exclusive) is not
        assertTrue(QuietHoursPolicy.isQuiet(NOON, 18 * 60, NOON));
        assertFalse(QuietHoursPolicy.isQuiet(NOON, 18 * 60, 18 * 60));
    }

    @Test
    public void testWrapPastMidnightWindowInside() {
        // window 22:00-07:00 (the app default): late night and early morning
        assertTrue(QuietHoursPolicy.isQuiet(TEN_PM, SEVEN_AM, ELEVEN_PM));
        assertTrue(QuietHoursPolicy.isQuiet(TEN_PM, SEVEN_AM, 3 * 60));
    }

    @Test
    public void testWrapPastMidnightWindowOutside() {
        // window 22:00-07:00: midday is not quiet
        assertFalse(QuietHoursPolicy.isQuiet(TEN_PM, SEVEN_AM, NOON));
    }

    @Test
    public void testWrapPastMidnightWindowBoundaries() {
        // now == start is quiet, now == end (exclusive) is not
        assertTrue(QuietHoursPolicy.isQuiet(TEN_PM, SEVEN_AM, TEN_PM));
        assertFalse(QuietHoursPolicy.isQuiet(TEN_PM, SEVEN_AM, SEVEN_AM));
    }

    @Test
    public void testWholeDayWindow() {
        // start == end means the whole day is quiet, any time of day
        assertTrue(QuietHoursPolicy.isQuiet(NOON, NOON, 0));
        assertTrue(QuietHoursPolicy.isQuiet(NOON, NOON, NOON));
        assertTrue(QuietHoursPolicy.isQuiet(NOON, NOON, MINUTE_OF_DAY_MAX));
    }

    @Test
    public void testMinuteOfDayMinEdge() {
        // minute 0: inside a wrap window ending at 07:00, outside a same-day
        // window starting at noon, quiet at the start of a whole-day window
        assertTrue(QuietHoursPolicy.isQuiet(TEN_PM, SEVEN_AM, MINUTE_OF_DAY_MIN));
        assertFalse(QuietHoursPolicy.isQuiet(NOON, 18 * 60, MINUTE_OF_DAY_MIN));
        assertTrue(QuietHoursPolicy.isQuiet(SEVEN_AM, SEVEN_AM, MINUTE_OF_DAY_MIN));
    }

    @Test
    public void testMinuteOfDayMaxEdge() {
        // minute 1439 (23:59): inside a wrap window starting at 22:00,
        // outside a same-day window ending at 18:00, quiet at the end of a
        // whole-day window
        assertTrue(QuietHoursPolicy.isQuiet(TEN_PM, SEVEN_AM, MINUTE_OF_DAY_MAX));
        assertFalse(QuietHoursPolicy.isQuiet(NOON, 18 * 60, MINUTE_OF_DAY_MAX));
        assertTrue(QuietHoursPolicy.isQuiet(SEVEN_AM, SEVEN_AM, MINUTE_OF_DAY_MAX));
    }
}
