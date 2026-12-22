package m.co.rh.id.a_news_provider.base.provider.component;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.concurrent.ExecutorService;

import co.rh.id.lib.rx3_utils.subject.SerialBehaviorSubject;
import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import m.co.rh.id.aprovider.Provider;

public class AppSharedPreferences {
    private static final String SHARED_PREFERENCES_NAME = "RssSharedPreferences";

    /**
     * "Open links in" mode (issue #35): open article and feed links in the
     * device default browser via a raw {@code ACTION_VIEW} intent. This is the
     * default so existing users keep the exact behavior they always had.
     */
    public static final int MODE_DEFAULT_BROWSER = 0;
    /**
     * "Open links in" mode (issue #35): open links in a Custom Tabs session of a
     * browser that declares Custom Tabs support. When no such browser is
     * installed the launcher falls back to {@link #MODE_DEFAULT_BROWSER} at click
     * time (see app/util/OpenLinkPolicy).
     */
    public static final int MODE_CUSTOM_TABS = 1;

    /**
     * "List layout" choice (issue #58): the standard multi-line rows every list
     * showed before the layout variants existed - date, bold title, favorite star
     * and the category chip strip. This is the default so existing users keep the
     * exact rows they always had.
     */
    public static final int LIST_LAYOUT_STANDARD = 0;
    /**
     * "List layout" choice (issue #58): compact single-line rows - ellipsized
     * title with a leading unread dot, no date/chips/description. The densest
     * layout for scanning many headlines.
     */
    public static final int LIST_LAYOUT_COMPACT = 1;
    /**
     * "List layout" choice (issue #58): card (magazine) rows - article thumbnail
     * from {@code RssItem.mediaImage}, feed icon/name, two-line title, date and
     * favorite star. The thumbnail is deliberately independent of the
     * {@code downloadImage} preference (that gates the article detail page's
     * media, issue #36).
     */
    public static final int LIST_LAYOUT_CARD = 2;

    /**
     * Quiet hours window defaults (issue #52), minutes of day: the window
     * starts at 22:00 ({@value #DEFAULT_QUIET_HOURS_START_MINUTES}) and ends
     * at 07:00 ({@value #DEFAULT_QUIET_HOURS_END_MINUTES}), wrapping past
     * midnight (see app/util/QuietHoursPolicy for the window semantics).
     */
    public static final int DEFAULT_QUIET_HOURS_START_MINUTES = 22 * 60;
    public static final int DEFAULT_QUIET_HOURS_END_MINUTES = 7 * 60;

    private ExecutorService mExecutorService;
    private SharedPreferences mSharedPreferences;

    private SerialBehaviorSubject<Boolean> mPeriodicSyncInit;
    private String mPeriodicSyncInitKey;

    private SerialBehaviorSubject<Boolean> mEnablePeriodicSync;
    private String mEnablePeriodicSyncKey;

    private SerialBehaviorSubject<Integer> mPeriodicSyncRssHour;
    private String mPeriodicSyncRssHourKey;

    private SerialBehaviorSubject<Integer> mAutoMarkReadDays;
    private String mAutoMarkReadDaysKey;

    private SerialBehaviorSubject<Integer> mKeepReadItemsDays;
    private String mKeepReadItemsDaysKey;

    private SerialBehaviorSubject<Integer> mSelectedTheme;
    private String mSelectedThemeKey;

    private SerialBehaviorSubject<Integer> mListLayout;
    private String mListLayoutKey;

    private SerialBehaviorSubject<Boolean> mOneHandMode;
    private String mOneHandModeKey;

    private SerialBehaviorSubject<Boolean> mDynamicColorsEnabled;
    private String mDynamicColorsEnabledKey;

    private SerialBehaviorSubject<Boolean> mMarkReadOnScroll;
    private String mMarkReadOnScrollKey;

    private SerialBehaviorSubject<Boolean> mCollapseDuplicateStories;
    private String mCollapseDuplicateStoriesKey;

    private SerialBehaviorSubject<Boolean> mStripTrackingParams;
    private String mStripTrackingParamsKey;

    private SerialBehaviorSubject<Boolean> mSwipeArticleNavigationEnabled;
    private String mSwipeArticleNavigationEnabledKey;

    private SerialBehaviorSubject<Boolean> mVolumeKeyNavigationEnabled;
    private String mVolumeKeyNavigationEnabledKey;

    private SerialBehaviorSubject<Boolean> mSwipeRowActionsEnabled;
    private String mSwipeRowActionsEnabledKey;

    private SerialBehaviorSubject<Integer> mReadingFontSize;
    private String mReadingFontSizeKey;

    private SerialBehaviorSubject<Integer> mReadingFontFamily;
    private String mReadingFontFamilyKey;

    private SerialBehaviorSubject<Integer> mReadingLineSpacing;
    private String mReadingLineSpacingKey;

    private SerialBehaviorSubject<Boolean> mReadingJustification;
    private String mReadingJustificationKey;

    private SerialBehaviorSubject<Integer> mOpenLinksMode;
    private String mOpenLinksModeKey;

    private SerialBehaviorSubject<Boolean> mFetchFullTextAutomatically;
    private String mFetchFullTextAutomaticallyKey;

    private SerialBehaviorSubject<Boolean> mSyncOnAppOpen;
    private String mSyncOnAppOpenKey;

    private SerialBehaviorSubject<Boolean> mTranslateArticlesEnabled;
    private String mTranslateArticlesEnabledKey;

    private SerialBehaviorSubject<Boolean> mEnableQuietHours;
    private String mEnableQuietHoursKey;

    private SerialBehaviorSubject<Integer> mQuietHoursStartMinutes;
    private String mQuietHoursStartMinutesKey;

    private SerialBehaviorSubject<Integer> mQuietHoursEndMinutes;
    private String mQuietHoursEndMinutesKey;

    // deliberately a plain pref (no SerialBehaviorSubject): nothing observes it
    // reactively, it is only polled by the sync-on-open debounce gate, so a
    // subject would just add a pointless emission on every sync request
    private long mLastSyncRequestMillis;
    private String mLastSyncRequestMillisKey;

    private boolean mShowCaseRssChannelList;
    private String mShowCaseRssChannelListKey;

    private boolean mShowCaseRssItemList;
    private String mShowCaseRssItemListKey;

    // one-shot consent flag for on-device translation model downloads
    // (issue #72), the same plain-pref pattern as the show-case flags: polled
    // before the only flow that can download a model, never observed
    // reactively
    private boolean mTranslateConsentConfirmed;
    private String mTranslateConsentConfirmedKey;

    private boolean mDownloadImage;
    private String mDownloadImageKey;

    private int mNotificationPermissionRequestCount;
    private String mNotificationPermissionRequestCountKey;

    private boolean mNotificationPermissionDeniedBefore;
    private String mNotificationPermissionDeniedBeforeKey;

    public AppSharedPreferences(Provider provider) {
        mExecutorService = provider.get(ExecutorService.class);
        mSharedPreferences = provider.getContext().getSharedPreferences(
                SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);
        mPeriodicSyncInit = new SerialBehaviorSubject<>();
        mEnablePeriodicSync = new SerialBehaviorSubject<>();
        mPeriodicSyncRssHour = new SerialBehaviorSubject<>();
        mAutoMarkReadDays = new SerialBehaviorSubject<>();
        mKeepReadItemsDays = new SerialBehaviorSubject<>();
        mSelectedTheme = new SerialBehaviorSubject<>();
        mListLayout = new SerialBehaviorSubject<>();
        mOneHandMode = new SerialBehaviorSubject<>();
        mDynamicColorsEnabled = new SerialBehaviorSubject<>();
        mMarkReadOnScroll = new SerialBehaviorSubject<>();
        mCollapseDuplicateStories = new SerialBehaviorSubject<>();
        mStripTrackingParams = new SerialBehaviorSubject<>();
        mSwipeArticleNavigationEnabled = new SerialBehaviorSubject<>();
        mVolumeKeyNavigationEnabled = new SerialBehaviorSubject<>();
        mSwipeRowActionsEnabled = new SerialBehaviorSubject<>();
        mReadingFontSize = new SerialBehaviorSubject<>();
        mReadingFontFamily = new SerialBehaviorSubject<>();
        mReadingLineSpacing = new SerialBehaviorSubject<>();
        mReadingJustification = new SerialBehaviorSubject<>();
        mOpenLinksMode = new SerialBehaviorSubject<>();
        mFetchFullTextAutomatically = new SerialBehaviorSubject<>();
        mSyncOnAppOpen = new SerialBehaviorSubject<>();
        mTranslateArticlesEnabled = new SerialBehaviorSubject<>();
        mEnableQuietHours = new SerialBehaviorSubject<>();
        mQuietHoursStartMinutes = new SerialBehaviorSubject<>();
        mQuietHoursEndMinutes = new SerialBehaviorSubject<>();
        initValue();
    }

    private void initValue() {
        mPeriodicSyncInitKey = SHARED_PREFERENCES_NAME
                + ".periodicSyncInit";
        mEnablePeriodicSyncKey = SHARED_PREFERENCES_NAME
                + ".enablePeriodicSync";
        mPeriodicSyncRssHourKey = SHARED_PREFERENCES_NAME
                + ".periodicSyncRssHour";
        mAutoMarkReadDaysKey = SHARED_PREFERENCES_NAME
                + ".autoMarkReadDays";
        mKeepReadItemsDaysKey = SHARED_PREFERENCES_NAME
                + ".keepReadItemsDays";
        mSelectedThemeKey = SHARED_PREFERENCES_NAME
                + ".selectedTheme";
        mListLayoutKey = SHARED_PREFERENCES_NAME
                + ".listLayout";
        mOneHandModeKey = SHARED_PREFERENCES_NAME
                + ".oneHandMode";
        mDynamicColorsEnabledKey = SHARED_PREFERENCES_NAME
                + ".dynamicColorsEnabled";
        mMarkReadOnScrollKey = SHARED_PREFERENCES_NAME
                + ".markReadOnScroll";
        mCollapseDuplicateStoriesKey = SHARED_PREFERENCES_NAME
                + ".collapseDuplicateStories";
        mStripTrackingParamsKey = SHARED_PREFERENCES_NAME
                + ".stripTrackingParams";
        mSwipeArticleNavigationEnabledKey = SHARED_PREFERENCES_NAME
                + ".swipeArticleNavigationEnabled";
        mVolumeKeyNavigationEnabledKey = SHARED_PREFERENCES_NAME
                + ".volumeKeyNavigationEnabled";
        mSwipeRowActionsEnabledKey = SHARED_PREFERENCES_NAME
                + ".swipeRowActionsEnabled";
        mReadingFontSizeKey = SHARED_PREFERENCES_NAME
                + ".readingFontSize";
        mReadingFontFamilyKey = SHARED_PREFERENCES_NAME
                + ".readingFontFamily";
        mReadingLineSpacingKey = SHARED_PREFERENCES_NAME
                + ".readingLineSpacing";
        mReadingJustificationKey = SHARED_PREFERENCES_NAME
                + ".readingJustification";
        mOpenLinksModeKey = SHARED_PREFERENCES_NAME
                + ".openLinksMode";
        mFetchFullTextAutomaticallyKey = SHARED_PREFERENCES_NAME
                + ".fetchFullTextAutomatically";
        mSyncOnAppOpenKey = SHARED_PREFERENCES_NAME
                + ".syncOnAppOpen";
        mTranslateArticlesEnabledKey = SHARED_PREFERENCES_NAME
                + ".translateArticlesEnabled";
        mEnableQuietHoursKey = SHARED_PREFERENCES_NAME
                + ".enableQuietHours";
        mQuietHoursStartMinutesKey = SHARED_PREFERENCES_NAME
                + ".quietHoursStartMinutes";
        mQuietHoursEndMinutesKey = SHARED_PREFERENCES_NAME
                + ".quietHoursEndMinutes";
        mTranslateConsentConfirmedKey = SHARED_PREFERENCES_NAME
                + ".translateConsentConfirmed";
        mLastSyncRequestMillisKey = SHARED_PREFERENCES_NAME
                + ".lastSyncRequestMillis";
        mShowCaseRssChannelListKey = SHARED_PREFERENCES_NAME
                + ".showCaseRssChannelList";
        mShowCaseRssItemListKey = SHARED_PREFERENCES_NAME
                + ".showCaseRssItemList";
        mDownloadImageKey = SHARED_PREFERENCES_NAME
                + ".downloadImage";
        mNotificationPermissionRequestCountKey = SHARED_PREFERENCES_NAME
                + ".notificationPermissionRequestCount";
        mNotificationPermissionDeniedBeforeKey = SHARED_PREFERENCES_NAME
                + ".notificationPermissionDeniedBefore";

        boolean enablePeriodicSync = mSharedPreferences.getBoolean(mEnablePeriodicSyncKey, true);
        enablePeriodicSync(enablePeriodicSync);
        int periodicSyncRssHour = mSharedPreferences.getInt(
                mPeriodicSyncRssHourKey, 6);
        periodicSyncRssHour(periodicSyncRssHour);
        int autoMarkReadDays = mSharedPreferences.getInt(
                mAutoMarkReadDaysKey, 0);
        autoMarkReadDays(autoMarkReadDays);
        int keepReadItemsDays = mSharedPreferences.getInt(
                mKeepReadItemsDaysKey, 0);
        keepReadItemsDays(keepReadItemsDays);
        boolean periodicSyncInit = mSharedPreferences.getBoolean(mPeriodicSyncInitKey, false);
        setPeriodicSyncInit(periodicSyncInit);

        int selectedTheme = mSharedPreferences.getInt(
                mSelectedThemeKey,
                -1);
        setSelectedTheme(selectedTheme);
        // list layout defaults to the standard rows (issue #58): existing users
        // keep the exact list they always had; the facade adapter observes the
        // flow below and switches all row view types live on change
        int listLayout = mSharedPreferences.getInt(
                mListLayoutKey,
                LIST_LAYOUT_STANDARD);
        listLayout(listLayout);
        boolean oneHandMode = mSharedPreferences.getBoolean(mOneHandModeKey, false);
        oneHandMode(oneHandMode);
        boolean dynamicColorsEnabled = mSharedPreferences.getBoolean(mDynamicColorsEnabledKey, true);
        dynamicColorsEnabled(dynamicColorsEnabled);
        boolean markReadOnScroll = mSharedPreferences.getBoolean(mMarkReadOnScrollKey, false);
        markReadOnScroll(markReadOnScroll);
        // collapse duplicate stories defaults to ON (issue #45): the same story
        // syndicated by several feeds used to repeat once per feed in the
        // all-channels list, and collapsing is the expected news-reader behavior;
        // users who prefer the raw per-feed rows can switch it off in settings
        boolean collapseDuplicateStories = mSharedPreferences.getBoolean(
                mCollapseDuplicateStoriesKey, true);
        collapseDuplicateStories(collapseDuplicateStories);
        // strip tracking params defaults to ON (issue #76): utm_*/fbclid-style
        // parameters only serve advertising attribution and pollute links the
        // user opens or copies; the stored link is never modified (display-time
        // only), so users with edge-case feeds can switch it off in settings
        boolean stripTrackingParams = mSharedPreferences.getBoolean(
                mStripTrackingParamsKey, true);
        stripTrackingParams(stripTrackingParams);
        // swipe article navigation defaults to ON: the left-edge swipe-right
        // (back) gesture has always been there, so the mirrored swipe-left
        // (next) starts enabled and users can turn the pair off in settings
        boolean swipeArticleNavigationEnabled = mSharedPreferences.getBoolean(
                mSwipeArticleNavigationEnabledKey, true);
        swipeArticleNavigationEnabled(swipeArticleNavigationEnabled);
        // volume key navigation defaults to ON (issue #60): a default-OFF toggle
        // would effectively hide the feature from users, so it starts enabled for
        // discoverability (same default-ON precedent as swipe-article-navigation
        // above); it only takes over the volume keys on the article detail page
        // and can be switched off in settings
        boolean volumeKeyNavigationEnabled = mSharedPreferences.getBoolean(
                mVolumeKeyNavigationEnabledKey, true);
        volumeKeyNavigationEnabled(volumeKeyNavigationEnabled);
        // swipe row actions default to ON (issue #32): a default-OFF toggle would
        // effectively hide the feature from users (same discoverability precedent as
        // swipe-article-navigation/volume-key-navigation above); it only acts on
        // explicit list-row swipes (never taps/scrolls) and can be switched off in
        // settings
        boolean swipeRowActionsEnabled = mSharedPreferences.getBoolean(
                mSwipeRowActionsEnabledKey, true);
        swipeRowActionsEnabled(swipeRowActionsEnabled);
        // reading typography: all four store an INDEX into the arrays on
        // app/util/ReadingTypography (never a raw sp/px/multiplier value), so one
        // array stays the single source of truth. :base cannot reference the :app
        // constants, so the defaults are repeated as literals here and must be kept
        // in sync with DEFAULT_FONT_SIZE_INDEX / DEFAULT_LINE_SPACING_INDEX.
        readingFontSize(mSharedPreferences.getInt(mReadingFontSizeKey, 2));
        readingFontFamily(mSharedPreferences.getInt(mReadingFontFamilyKey, 0));
        readingLineSpacing(mSharedPreferences.getInt(mReadingLineSpacingKey, 1));
        readingJustification(mSharedPreferences.getBoolean(mReadingJustificationKey, false));
        // "Open links in" defaults to the raw ACTION_VIEW behavior (0); existing
        // users therefore see no change when upgrading (issue #35)
        openLinksMode(mSharedPreferences.getInt(mOpenLinksModeKey, MODE_DEFAULT_BROWSER));
        // auto-fetch full text defaults to OFF (issue #28): it fetches whole web
        // pages in the background on every article open, which users must opt
        // into (bandwidth/privacy); the manual toolbar action works regardless
        boolean fetchFullTextAutomatically = mSharedPreferences.getBoolean(
                mFetchFullTextAutomaticallyKey, false);
        fetchFullTextAutomatically(fetchFullTextAutomatically);
        // sync-on-app-open defaults to ON (issue #50): the user asked for
        // fresher content without sub-hourly wakeups, and the 15-minute debounce
        // already bounds the cost to at most one extra sync per opening session;
        // users who prefer syncing only by hand can switch it off in settings
        boolean syncOnAppOpen = mSharedPreferences.getBoolean(mSyncOnAppOpenKey, true);
        syncOnAppOpen(syncOnAppOpen);
        // translate articles defaults to ON (issue #72): the feature only
        // OFFERS a translation after a reliable on-device language detection
        // and never translates (or downloads a model) without the user's
        // explicit consent, so a default-ON toggle carries no automatic cost;
        // users who never want the offer can switch it off in settings
        boolean translateArticlesEnabled = mSharedPreferences.getBoolean(
                mTranslateArticlesEnabledKey, true);
        translateArticlesEnabled(translateArticlesEnabled);
        // quiet hours defaults to OFF (issue #52): silencing alerts changes
        // user-visible notification behavior, so it must be opted into; the
        // window defaults to 22:00 - 07:00 (wrapping past midnight), the
        // conventional overnight span, evaluated at post time against the
        // device default timezone by app/util/QuietHoursPolicy
        boolean enableQuietHours = mSharedPreferences.getBoolean(
                mEnableQuietHoursKey, false);
        enableQuietHours(enableQuietHours);
        int quietHoursStartMinutes = mSharedPreferences.getInt(
                mQuietHoursStartMinutesKey, DEFAULT_QUIET_HOURS_START_MINUTES);
        quietHoursStartMinutes(quietHoursStartMinutes);
        int quietHoursEndMinutes = mSharedPreferences.getInt(
                mQuietHoursEndMinutesKey, DEFAULT_QUIET_HOURS_END_MINUTES);
        quietHoursEndMinutes(quietHoursEndMinutes);
        // plain pref, read straight into the field (see the field javadoc for why
        // there is no subject): 0 means "never requested" and always lets the
        // first app-open sync through the debounce gate
        mLastSyncRequestMillis = mSharedPreferences.getLong(mLastSyncRequestMillisKey, 0);
        boolean showCaseRssChannelList = mSharedPreferences.getBoolean(mShowCaseRssChannelListKey, false);
        setShowCaseRssChannelList(showCaseRssChannelList);
        boolean showCaseRssItemList = mSharedPreferences.getBoolean(mShowCaseRssItemListKey, false);
        setShowCaseRssItemList(showCaseRssItemList);
        // one-shot translation consent, read through the persisting setter like
        // the show-case flags above (false until the first accepted consent dialog)
        boolean translateConsentConfirmed = mSharedPreferences.getBoolean(
                mTranslateConsentConfirmedKey, false);
        setTranslateConsentConfirmed(translateConsentConfirmed);
        boolean downloadImage = mSharedPreferences.getBoolean(mDownloadImageKey, false);
        setDownloadImage(downloadImage);
        // assign directly (do NOT use the persisting setters) — a cold start must not
        // write these keys back to disk; they should only ever be written by an
        // actual permission ask/denial
        mNotificationPermissionRequestCount = mSharedPreferences.getInt(
                mNotificationPermissionRequestCountKey, 0);
        mNotificationPermissionDeniedBefore = mSharedPreferences.getBoolean(
                mNotificationPermissionDeniedBeforeKey, false);
    }

    private void enablePeriodicSync(boolean b) {
        mEnablePeriodicSync.onNext(b);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mEnablePeriodicSyncKey, b)
                        .commit());
    }

    public Boolean isEnablePeriodicSync() {
        return mEnablePeriodicSync.getValue();
    }

    private void periodicSyncRssHour(int hour) {
        mPeriodicSyncRssHour.onNext(hour);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mPeriodicSyncRssHourKey, hour)
                        .commit());
    }

    public Integer getPeriodicSyncRssHour() {
        return mPeriodicSyncRssHour.getValue();
    }

    public void setPeriodicSyncRssHour(int hour) {
        periodicSyncRssHour(hour);
    }

    public Flowable<Integer> getPeriodicSyncRssHourFlow() {
        return Flowable.fromObservable(mPeriodicSyncRssHour.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Unread retention window in days: unread items older than this are automatically
     * marked as read at the end of each sync. 0 (default) turns the feature off.
     */
    private void autoMarkReadDays(int days) {
        mAutoMarkReadDays.onNext(days);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mAutoMarkReadDaysKey, days)
                        .commit());
    }

    public Integer getAutoMarkReadDays() {
        return mAutoMarkReadDays.getValue();
    }

    public void setAutoMarkReadDays(int days) {
        autoMarkReadDays(days);
    }

    public Flowable<Integer> getAutoMarkReadDaysFlow() {
        return Flowable.fromObservable(mAutoMarkReadDays.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Read-item retention window in days (issue #37): read, non-favorite items that
     * no longer appear in their feed are deleted at the end of a sync once their
     * last-seen stamp is older than this. 0 (default) turns the feature off - with
     * upsert retention on, the archive would otherwise grow forever. Unread items
     * and favorites are never deleted; paused feeds age under the same window.
     */
    private void keepReadItemsDays(int days) {
        mKeepReadItemsDays.onNext(days);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mKeepReadItemsDaysKey, days)
                        .commit());
    }

    public Integer getKeepReadItemsDays() {
        return mKeepReadItemsDays.getValue();
    }

    public void setKeepReadItemsDays(int days) {
        keepReadItemsDays(days);
    }

    public Flowable<Integer> getKeepReadItemsDaysFlow() {
        return Flowable.fromObservable(mKeepReadItemsDays.getSubject(), BackpressureStrategy.BUFFER);
    }

    public boolean isPeriodicSyncInit() {
        Boolean value = mPeriodicSyncInit.getValue();
        return value != null && value;
    }

    public Flowable<Boolean> isPeriodicSyncInitFlow() {
        return Flowable.fromObservable(mPeriodicSyncInit.getSubject(), BackpressureStrategy.BUFFER);
    }

    public void setPeriodicSyncInit(boolean b) {
        mPeriodicSyncInit.onNext(b);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mPeriodicSyncInitKey, b)
                        .commit());
    }

    public void setEnablePeriodicSync(boolean checked) {
        enablePeriodicSync(checked);
    }

    public Flowable<Boolean> getIsEnablePeriodicSyncFlow() {
        return Flowable.fromObservable(mEnablePeriodicSync.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * "Sync when app opens" (issue #50), default ON: when enabled,
     * returning to the home page enqueues the manual sync - but only when the
     * last sync request is at least 15 minutes old (the debounce gate lives in
     * app/util/SyncOnOpenPolicy). This resolves the spirit of the declined
     * issue #19 ("sync on app open, at most every X") with fresh content on
     * ordinary usage while never adding sub-hourly background wakeups: the
     * periodic sync schedule is completely unaffected. Default ON because the
     * debounce already bounds the cost (at most one extra sync per opening
     * session) and fresh content is the expected news-reader behavior.
     */
    private void syncOnAppOpen(boolean enabled) {
        mSyncOnAppOpen.onNext(enabled);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mSyncOnAppOpenKey, enabled)
                        .commit());
    }

    public boolean isSyncOnAppOpen() {
        Boolean value = mSyncOnAppOpen.getValue();
        return value == null || value;
    }

    public void setSyncOnAppOpen(boolean enabled) {
        syncOnAppOpen(enabled);
    }

    public Flowable<Boolean> getIsSyncOnAppOpenFlow() {
        return Flowable.fromObservable(mSyncOnAppOpen.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Timestamp of the last sync REQUEST (epoch millis), stamped by
     * SyncRssCmd.execute() right before it enqueues the unique work - 0 means
     * never requested. Deliberately a plain pref (no SerialBehaviorSubject,
     * nothing observes it): it is polled only by the sync-on-open debounce gate
     * and a subject would emit a pointless value on every sync request.
     * <p>
     * Accepted trade-off: the stamp is written even when WorkManager's KEEP
     * policy dedupes the enqueue (an identical sync already pending/running) -
     * stamping after the dedupe outcome would need the enqueue result, and the
     * debounce gate is the real rate limiter anyway: a deduped request means a
     * sync is imminent or in flight, so treating it as "content was refreshed"
     * is exactly the intent of the 15-minute window.
     *
     * @param millis the request time in epoch millis
     */
    public void setLastSyncRequestMillis(long millis) {
        mLastSyncRequestMillis = millis;
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putLong(mLastSyncRequestMillisKey, millis)
                        .commit());
    }

    public long getLastSyncRequestMillis() {
        return mLastSyncRequestMillis;
    }

    private void selectedTheme(int setting) {
        mSelectedTheme.onNext(setting);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mSelectedThemeKey, setting)
                        .commit());
    }

    public void setSelectedTheme(int setting) {
        selectedTheme(setting);
    }

    public int getSelectedTheme() {
        Integer value = mSelectedTheme.getValue();
        return value == null ? -1 : value;
    }

    public Flowable<Integer> getSelectedThemeFlow() {
        return Flowable.fromObservable(mSelectedTheme.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * "List layout" preference (issue #58): an index into the row variants of the
     * rss item lists ({@link #LIST_LAYOUT_STANDARD}, {@link #LIST_LAYOUT_COMPACT},
     * {@link #LIST_LAYOUT_CARD}). Default {@link #LIST_LAYOUT_STANDARD} so existing
     * users see no change. Read once by the item list adapters at construction and
     * observed live through {@link #getListLayoutFlow()} - a change switches every
     * row's view type via {@code notifyDataSetChanged} (the ConcatAdapter forwards
     * child notifies, and the swipe directions are re-queried per drag, so no
     * further wiring is needed).
     */
    private void listLayout(int layout) {
        mListLayout.onNext(layout);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mListLayoutKey, layout)
                        .commit());
    }

    public int getListLayout() {
        Integer value = mListLayout.getValue();
        return value == null ? LIST_LAYOUT_STANDARD : value;
    }

    public void setListLayout(int layout) {
        listLayout(layout);
    }

    public Flowable<Integer> getListLayoutFlow() {
        return Flowable.fromObservable(mListLayout.getSubject(), BackpressureStrategy.BUFFER);
    }

    private void oneHandMode(boolean oneHandMode) {
        mOneHandMode.onNext(oneHandMode);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mOneHandModeKey, oneHandMode)
                        .commit());
    }

    public boolean isOneHandMode() {
        Boolean value = mOneHandMode.getValue();
        return value != null && value;
    }

    public void setOneHandMode(boolean oneHandMode) {
        oneHandMode(oneHandMode);
    }

    public Flowable<Boolean> getIsOneHandModeFlow() {
        return Flowable.fromObservable(mOneHandMode.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Material You dynamic colors preference. Default ON, applied only on
     * Android 12 (S) and up where the system supports dynamic color.
     */
    private void dynamicColorsEnabled(boolean enabled) {
        mDynamicColorsEnabled.onNext(enabled);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mDynamicColorsEnabledKey, enabled)
                        .commit());
    }

    public boolean isDynamicColorsEnabled() {
        Boolean value = mDynamicColorsEnabled.getValue();
        return value != null && value;
    }

    public void setDynamicColorsEnabled(boolean enabled) {
        dynamicColorsEnabled(enabled);
    }

    public Flowable<Boolean> getIsDynamicColorsEnabledFlow() {
        return Flowable.fromObservable(mDynamicColorsEnabled.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Opt-in setting (default off): when enabled, rss items in the main list are
     * marked as read once they are scrolled fully above the viewport.
     */
    private void markReadOnScroll(boolean markReadOnScroll) {
        mMarkReadOnScroll.onNext(markReadOnScroll);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mMarkReadOnScrollKey, markReadOnScroll)
                        .commit());
    }

    public boolean isMarkReadOnScroll() {
        Boolean value = mMarkReadOnScroll.getValue();
        return value != null && value;
    }

    public void setMarkReadOnScroll(boolean markReadOnScroll) {
        markReadOnScroll(markReadOnScroll);
    }

    public Flowable<Boolean> getIsMarkReadOnScrollFlow() {
        return Flowable.fromObservable(mMarkReadOnScroll.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Cross-feed duplicate story collapsing (issue #45): when on, the all-channels
     * home list groups rss items sharing a link into ONE row (the newest copy,
     * badged with the total copy count) instead of repeating the story once per
     * feed. Default ON. Deliberately re-read at every list load instead of
     * observed reactively: the grouped and flat queries produce different keyset
     * cursors, so switching modes mid-window requires a fresh load, which the next
     * list load (or a REFRESH) provides naturally.
     */
    private void collapseDuplicateStories(boolean collapse) {
        mCollapseDuplicateStories.onNext(collapse);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mCollapseDuplicateStoriesKey, collapse)
                        .commit());
    }

    public boolean isCollapseDuplicateStories() {
        Boolean value = mCollapseDuplicateStories.getValue();
        return value == null || value;
    }

    public void setCollapseDuplicateStories(boolean collapse) {
        collapseDuplicateStories(collapse);
    }

    public Flowable<Boolean> getIsCollapseDuplicateStoriesFlow() {
        return Flowable.fromObservable(mCollapseDuplicateStories.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Strip tracking parameters (issue #76): when on, tracking query parameters
     * (utm_* / fbclid-style click ids) are removed from an item link at open/copy
     * time. Default ON. Pure display-time: {@code RssItem.link} itself is never
     * mutated - it is the cross-channel read/favorite/dedup key - so this only
     * affects the string handed to the browser/clipboard.
     */
    private void stripTrackingParams(boolean enabled) {
        mStripTrackingParams.onNext(enabled);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mStripTrackingParamsKey, enabled)
                        .commit());
    }

    public boolean isStripTrackingParamsEnabled() {
        Boolean value = mStripTrackingParams.getValue();
        return value == null || value;
    }

    public void setStripTrackingParamsEnabled(boolean enabled) {
        stripTrackingParams(enabled);
    }

    public Flowable<Boolean> getIsStripTrackingParamsEnabledFlow() {
        return Flowable.fromObservable(mStripTrackingParams.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * On by default: when enabled, the item detail page supports navigating to
     * the next/previous article of the home list by swiping from the screen
     * edges (swipe left = next article, swipe right = back). When disabled,
     * both swipe gestures are off and only the toolbar buttons navigate.
     */
    private void swipeArticleNavigationEnabled(boolean enabled) {
        mSwipeArticleNavigationEnabled.onNext(enabled);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mSwipeArticleNavigationEnabledKey, enabled)
                        .commit());
    }

    public boolean isSwipeArticleNavigationEnabled() {
        Boolean value = mSwipeArticleNavigationEnabled.getValue();
        return value != null && value;
    }

    public void setSwipeArticleNavigationEnabled(boolean enabled) {
        swipeArticleNavigationEnabled(enabled);
    }

    public Flowable<Boolean> getIsSwipeArticleNavigationEnabledFlow() {
        return Flowable.fromObservable(mSwipeArticleNavigationEnabled.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Volume-key article navigation (issue #60), default ON: when enabled, the
     * item detail page navigates to the next/previous article with the volume
     * keys (volume down = next article, volume up = previous). On by default for
     * discoverability (a default-OFF toggle would effectively hide the feature),
     * mirroring the swipe-article-navigation default ON; it only takes over the
     * volume keys on the article detail page and can be switched off in settings.
     */
    private void volumeKeyNavigationEnabled(boolean enabled) {
        mVolumeKeyNavigationEnabled.onNext(enabled);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mVolumeKeyNavigationEnabledKey, enabled)
                        .commit());
    }

    public boolean isVolumeKeyNavigationEnabled() {
        Boolean value = mVolumeKeyNavigationEnabled.getValue();
        return value != null && value;
    }

    public void setVolumeKeyNavigationEnabled(boolean enabled) {
        volumeKeyNavigationEnabled(enabled);
    }

    public Flowable<Boolean> getIsVolumeKeyNavigationEnabledFlow() {
        return Flowable.fromObservable(mVolumeKeyNavigationEnabled.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Swipe row actions (issue #32), default ON: when enabled, rss item list rows
     * support ItemTouchHelper swipe gestures (swipe right = toggle read/unread,
     * swipe left = toggle favorite). On by default for discoverability (a default-OFF
     * toggle would effectively hide the feature), mirroring the swipe-article-navigation
     * and volume-key-navigation defaults; it only acts on explicit row swipes and can
     * be switched off in settings.
     */
    private void swipeRowActionsEnabled(boolean enabled) {
        mSwipeRowActionsEnabled.onNext(enabled);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mSwipeRowActionsEnabledKey, enabled)
                        .commit());
    }

    public boolean isSwipeRowActionsEnabled() {
        Boolean value = mSwipeRowActionsEnabled.getValue();
        return value != null && value;
    }

    public void setSwipeRowActionsEnabled(boolean enabled) {
        swipeRowActionsEnabled(enabled);
    }

    public Flowable<Boolean> getIsSwipeRowActionsEnabledFlow() {
        return Flowable.fromObservable(mSwipeRowActionsEnabled.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Article body text size, as an index into the app's font-size steps. Default
     * 2 (the 18sp the detail layouts already ship with).
     */
    private void readingFontSize(int index) {
        mReadingFontSize.onNext(index);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mReadingFontSizeKey, index)
                        .commit());
    }

    public Integer getReadingFontSize() {
        return mReadingFontSize.getValue();
    }

    public void setReadingFontSize(int index) {
        readingFontSize(index);
    }

    public Flowable<Integer> getReadingFontSizeFlow() {
        return Flowable.fromObservable(mReadingFontSize.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Article body font family, as an index into the app's family list. Default 0
     * (the platform sans the detail layouts already ship with).
     */
    private void readingFontFamily(int index) {
        mReadingFontFamily.onNext(index);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mReadingFontFamilyKey, index)
                        .commit());
    }

    public Integer getReadingFontFamily() {
        return mReadingFontFamily.getValue();
    }

    public void setReadingFontFamily(int index) {
        readingFontFamily(index);
    }

    public Flowable<Integer> getReadingFontFamilyFlow() {
        return Flowable.fromObservable(mReadingFontFamily.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Article body line spacing, as an index into the app's line-spacing steps.
     * Default 1 (a 1.0 multiplier, i.e. untouched leading).
     */
    private void readingLineSpacing(int index) {
        mReadingLineSpacing.onNext(index);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mReadingLineSpacingKey, index)
                        .commit());
    }

    public Integer getReadingLineSpacing() {
        return mReadingLineSpacing.getValue();
    }

    public void setReadingLineSpacing(int index) {
        readingLineSpacing(index);
    }

    public Flowable<Integer> getReadingLineSpacingFlow() {
        return Flowable.fromObservable(mReadingLineSpacing.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Whether the article body is justified (both edges flush). Opt-in: default
     * false, because a narrow column without hyphenation opens whitespace rivers.
     * Only takes effect on API 26+, where justification exists at all; the pref is
     * still persisted on older devices so a later upgrade activates it.
     */
    private void readingJustification(boolean enabled) {
        mReadingJustification.onNext(enabled);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mReadingJustificationKey, enabled)
                        .commit());
    }

    public boolean isReadingJustification() {
        Boolean value = mReadingJustification.getValue();
        return value != null && value;
    }

    public void setReadingJustification(boolean enabled) {
        readingJustification(enabled);
    }

    public Flowable<Boolean> getIsReadingJustificationFlow() {
        return Flowable.fromObservable(mReadingJustification.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * "Open links in" preference (issue #35): {@link #MODE_DEFAULT_BROWSER} (the
     * pre-existing raw ACTION_VIEW behavior, default) or {@link #MODE_CUSTOM_TABS}.
     * Read at CLICK time by the link launcher, never cached while binding views.
     */
    private void openLinksMode(int mode) {
        mOpenLinksMode.onNext(mode);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mOpenLinksModeKey, mode)
                        .commit());
    }

    public int getOpenLinksMode() {
        Integer value = mOpenLinksMode.getValue();
        return value == null ? MODE_DEFAULT_BROWSER : value;
    }

    public void setOpenLinksMode(int mode) {
        openLinksMode(mode);
    }

    public Flowable<Integer> getOpenLinksModeFlow() {
        return Flowable.fromObservable(mOpenLinksMode.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Auto-fetch full text on article open (issue #28, default OFF): when
     * enabled, opening an article whose feed only carries a teaser fetches the
     * full page text (extracted, text-only) in the background. Off by default
     * because it downloads whole web pages without an explicit per-article ask;
     * the manual "Read full article" toolbar action is unaffected by this
     * setting.
     */
    private void fetchFullTextAutomatically(boolean enabled) {
        mFetchFullTextAutomatically.onNext(enabled);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mFetchFullTextAutomaticallyKey, enabled)
                        .commit());
    }

    public boolean isFetchFullTextAutomatically() {
        Boolean value = mFetchFullTextAutomatically.getValue();
        return value != null && value;
    }

    public void setFetchFullTextAutomatically(boolean enabled) {
        fetchFullTextAutomatically(enabled);
    }

    public Flowable<Boolean> getIsFetchFullTextAutomaticallyFlow() {
        return Flowable.fromObservable(mFetchFullTextAutomatically.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Translate-article feature toggle (issue #72, default ON): when enabled,
     * the article detail page may OFFER an on-device translation of a reliably
     * detected foreign-language article. On by default because the feature is
     * fully user-initiated - detection only decides whether to offer, the
     * translation (and the one-time language-model download) happens only
     * after the user accepts the consent dialog - so the toggle carries no
     * automatic bandwidth or privacy cost; users who never want the offer can
     * switch it off in settings (no menu entry, no detection, no banner).
     */
    private void translateArticlesEnabled(boolean enabled) {
        mTranslateArticlesEnabled.onNext(enabled);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mTranslateArticlesEnabledKey, enabled)
                        .commit());
    }

    public boolean isTranslateArticlesEnabled() {
        Boolean value = mTranslateArticlesEnabled.getValue();
        return value == null || value;
    }

    public void setTranslateArticlesEnabled(boolean enabled) {
        translateArticlesEnabled(enabled);
    }

    public Flowable<Boolean> getIsTranslateArticlesEnabledFlow() {
        return Flowable.fromObservable(mTranslateArticlesEnabled.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Notification quiet hours (issue #52), default OFF: when enabled,
     * notifications posted while "now" is inside the start/end window are
     * delivered silently (no sound or vibration) - they are still posted and
     * visible, never delayed or dropped. The decision is made at post time by
     * AppNotificationHandler via app/util/QuietHoursPolicy; default OFF
     * because silencing alerts changes user-visible behavior users must opt
     * into.
     */
    private void enableQuietHours(boolean enabled) {
        mEnableQuietHours.onNext(enabled);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mEnableQuietHoursKey, enabled)
                        .commit());
    }

    public boolean isEnableQuietHours() {
        Boolean value = mEnableQuietHours.getValue();
        return value != null && value;
    }

    public void setEnableQuietHours(boolean enabled) {
        enableQuietHours(enabled);
    }

    public Flowable<Boolean> getIsEnableQuietHoursFlow() {
        return Flowable.fromObservable(mEnableQuietHours.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Quiet hours window start in minutes of day (0..1439, issue #52),
     * default {@link #DEFAULT_QUIET_HOURS_START_MINUTES} (22:00). Stored as a
     * raw minutes-of-day int; hour/minute conversion happens at the UI
     * boundary (QuietHoursMenuSV).
     */
    private void quietHoursStartMinutes(int minutes) {
        mQuietHoursStartMinutes.onNext(minutes);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mQuietHoursStartMinutesKey, minutes)
                        .commit());
    }

    public int getQuietHoursStartMinutes() {
        Integer value = mQuietHoursStartMinutes.getValue();
        return value == null ? DEFAULT_QUIET_HOURS_START_MINUTES : value;
    }

    public void setQuietHoursStartMinutes(int minutes) {
        quietHoursStartMinutes(minutes);
    }

    public Flowable<Integer> getQuietHoursStartMinutesFlow() {
        return Flowable.fromObservable(mQuietHoursStartMinutes.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * Quiet hours window end in minutes of day (0..1439, issue #52), default
     * {@link #DEFAULT_QUIET_HOURS_END_MINUTES} (07:00). Exclusive end (see
     * app/util/QuietHoursPolicy); stored as a raw minutes-of-day int,
     * hour/minute conversion happens at the UI boundary (QuietHoursMenuSV).
     */
    private void quietHoursEndMinutes(int minutes) {
        mQuietHoursEndMinutes.onNext(minutes);
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mQuietHoursEndMinutesKey, minutes)
                        .commit());
    }

    public int getQuietHoursEndMinutes() {
        Integer value = mQuietHoursEndMinutes.getValue();
        return value == null ? DEFAULT_QUIET_HOURS_END_MINUTES : value;
    }

    public void setQuietHoursEndMinutes(int minutes) {
        quietHoursEndMinutes(minutes);
    }

    public Flowable<Integer> getQuietHoursEndMinutesFlow() {
        return Flowable.fromObservable(mQuietHoursEndMinutes.getSubject(), BackpressureStrategy.BUFFER);
    }

    /**
     * One-shot consent flag for on-device translation (issue #72): set true the
     * first time the user accepts the disclosure dialog (language model
     * download size/network/privacy) and never reset. The dialog must precede
     * ANY model download - a model is never fetched without this flag.
     */
    public void setTranslateConsentConfirmed(boolean confirmed) {
        mTranslateConsentConfirmed = confirmed;
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mTranslateConsentConfirmedKey, confirmed)
                        .commit());
    }

    public boolean isTranslateConsentConfirmed() {
        return mTranslateConsentConfirmed;
    }

    public void setShowCaseRssChannelList(boolean show) {
        mShowCaseRssChannelList = show;
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mShowCaseRssChannelListKey, show)
                        .commit());
    }

    public boolean isShowCaseRssChannelList() {
        return mShowCaseRssChannelList;
    }

    public void setShowCaseRssItemList(boolean show) {
        mShowCaseRssItemList = show;
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mShowCaseRssItemListKey, show)
                        .commit());
    }

    public boolean isShowCaseRssItemList() {
        return mShowCaseRssItemList;
    }

    public void setDownloadImage(boolean download) {
        mDownloadImage = download;
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mDownloadImageKey, download)
                        .commit());
    }

    public boolean isDownloadImage() {
        return mDownloadImage;
    }

    /**
     * Number of times the {@code POST_NOTIFICATIONS} system dialog was ACTUALLY shown.
     * Both the passive homepage prompt and the explicit settings-toggle path increment
     * it right before showing the dialog. Used by NotificationPermissionPolicy as the
     * passive anti-nag budget.
     *
     * @param count the new request count
     */
    public void setNotificationPermissionRequestCount(int count) {
        mNotificationPermissionRequestCount = count;
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putInt(mNotificationPermissionRequestCountKey, count)
                        .commit());
    }

    public int getNotificationPermissionRequestCount() {
        return mNotificationPermissionRequestCount;
    }

    /**
     * True ONLY when a shown {@code POST_NOTIFICATIONS} system dialog was answered
     * with deny. Never inferred from the request count (the OS rationale flag cannot
     * distinguish permanent denial from a grant-then-revoke-in-settings state).
     *
     * @param denied true if a dialog was denied
     */
    public void setNotificationPermissionDeniedBefore(boolean denied) {
        mNotificationPermissionDeniedBefore = denied;
        mExecutorService.execute(() ->
                mSharedPreferences.edit().putBoolean(mNotificationPermissionDeniedBeforeKey, denied)
                        .commit());
    }

    public boolean isNotificationPermissionDeniedBefore() {
        return mNotificationPermissionDeniedBefore;
    }
}
