package m.co.rh.id.a_news_provider.app.util;

/**
 * Pure-java decision policy for notification quiet hours (issue #52): while
 * "now" is inside a user-configured time-of-day window, notifications are
 * still POSTED but delivered silently (no sound or vibration). Contains no
 * android imports and reads no clock: every input is passed in as a plain
 * {@code int} minutes-of-day value, with "now" derived by the caller from the
 * device default timezone - so the whole policy runs on the JVM for unit
 * tests, the same pure-decision precedent as {@link SyncOnOpenPolicy} and
 * {@link NotificationPermissionPolicy}, whose callers stay thin shells around
 * a fully tested decision.
 * <p>
 * There is deliberately no scheduling involved: the decision is evaluated at
 * post time by AppNotificationHandler, so a notification posted during the
 * window is silenced and nothing is delayed, replayed or dropped - the
 * periodic sync schedule stays completely untouched.
 * <p>
 * Window semantics ({@code startMinuteOfDay} / {@code endMinuteOfDay} /
 * {@code nowMinuteOfDay} are minutes of day, 0..1439):
 * <ul>
 *     <li>{@code startMinuteOfDay == endMinuteOfDay} - the WHOLE day is quiet.
 *     A zero-length window would otherwise be permanently dead, so equal
 *     values are read as "always".</li>
 *     <li>{@code startMinuteOfDay < endMinuteOfDay} - a same-day window, end
 *     exclusive: quiet iff {@code now >= start && now < end}. The exclusive
 *     end lets a window ending at X and one starting at X tile the day
 *     without overlapping.</li>
 *     <li>{@code startMinuteOfDay > endMinuteOfDay} - the window wraps past
 *     midnight (e.g. the 22:00 - 07:00 default): quiet iff
 *     {@code now >= start || now < end}.</li>
 * </ul>
 */
public final class QuietHoursPolicy {

    private QuietHoursPolicy() {
    }

    /**
     * Decides whether notifications posted at {@code nowMinuteOfDay} fall into
     * the quiet window and must be delivered silently. Pure - the caller reads
     * the pref values and derives "now" from the device default timezone
     * ({@code Calendar.getInstance()} {@code HOUR_OF_DAY * 60 + MINUTE}); this
     * class never touches storage or a clock.
     *
     * @param startMinuteOfDay quiet window start in minutes of day (0..1439)
     * @param endMinuteOfDay   quiet window end in minutes of day (0..1439)
     * @param nowMinuteOfDay   the decision time in minutes of day (0..1439)
     * @return true when notifications posted "now" must be silent
     */
    public static boolean isQuiet(int startMinuteOfDay, int endMinuteOfDay, int nowMinuteOfDay) {
        if (startMinuteOfDay == endMinuteOfDay) {
            // equal values: the whole day is quiet (an empty window is useless)
            return true;
        }
        if (startMinuteOfDay < endMinuteOfDay) {
            // same-day window, end exclusive
            return nowMinuteOfDay >= startMinuteOfDay && nowMinuteOfDay < endMinuteOfDay;
        }
        // window wraps past midnight (e.g. 22:00 - 07:00)
        return nowMinuteOfDay >= startMinuteOfDay || nowMinuteOfDay < endMinuteOfDay;
    }
}
