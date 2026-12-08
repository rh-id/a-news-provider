package m.co.rh.id.a_news_provider.app.ui.page;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isCompletelyDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import m.co.rh.id.a_news_provider.R;
import m.co.rh.id.a_news_provider.app.MainActivity;
import m.co.rh.id.a_news_provider.app.constants.Routes;
import m.co.rh.id.a_news_provider.app.util.TargetLanguagePolicy;
import m.co.rh.id.a_news_provider.base.provider.component.AppSharedPreferences;
import m.co.rh.id.a_news_provider.base.provider.component.dao.ArticleTranslationDao;
import m.co.rh.id.a_news_provider.base.provider.component.dao.RssDao;
import m.co.rh.id.a_news_provider.base.entity.ArticleTranslation;
import m.co.rh.id.a_news_provider.base.entity.RssChannel;
import m.co.rh.id.a_news_provider.base.entity.RssItem;
import m.co.rh.id.a_news_provider.component.translate.TranslationLocales;
import m.co.rh.id.a_news_provider.provider.IntegrationTestAppProviderModule;
import m.co.rh.id.a_news_provider.test.TestApplication;
import m.co.rh.id.anavigator.NavConfiguration;
import m.co.rh.id.anavigator.Navigator;
import m.co.rh.id.anavigator.StatefulView;
import m.co.rh.id.anavigator.component.INavigator;
import m.co.rh.id.anavigator.component.StatefulViewFactory;
import m.co.rh.id.anavigator.extension.dialog.ui.NavExtDialogConfig;
import m.co.rh.id.aprovider.Provider;
import m.co.rh.id.aprovider.ProviderRegistry;

/**
 * Instrumented tests for the translate offer/toggle banner on the article
 * detail page (issue #72 stage C), wired through the app's real Provider
 * (real Room, real optimaize detector, real bundled model registry - no
 * network: the tests only exercise DETECTION and the CACHE, never a model
 * download or a native translation).
 * <p>
 * Like {@code AppPageTest}, the real {@link RssItemDetailPage} cannot be the
 * navigator's initial route (no initial-route args → null mRssItem), so an
 * empty host page is pushed first and the detail route is pushed onto it with
 * its arguments.
 * <p>
 * The banner tests run against an ENGLISH emulator UI locale (assumed via
 * JUnit Assume): an Estonian fixture description is then a foreign language
 * with the hub pair et→en available in the bundled registry, so the offer
 * resolves to target en and a seeded article_translation row for en matches
 * the current target (cached-on-open path - deterministic, no consent, no
 * network).
 * <p>
 * The accessibility audit mirrors {@code AccessibilityAuditTest}: the banner
 * must be one actionable view whose content description always reads its
 * CURRENT action (offer / show original / show translation), and it must
 * meet the 48dp minimum touch target (the ExtendedFAB's Material default
 * height).
 */
@RunWith(AndroidJUnit4.class)
public class RssItemDetailTranslateBannerTest {

    /**
     * Route of the empty host page the detail test pushes onto. Not a Routes
     * constant: it exists only inside each test's navigator configuration.
     */
    private static final String DETAIL_HOST_PAGE = "/translate_banner_host";

    private static final long AWAIT_TIMEOUT_MILLIS = 20000;
    private static final long AWAIT_POLL_MILLIS = 100;

    /**
     * Estonian fixture body: long enough for a reliable optimaize et detection
     * (well above the 0.80 threshold on a 4-sentence paragraph).
     */
    private static final String ESTONIAN_DESCRIPTION =
            "Eestimaa on väike maa Põhja-Euroopas, mille pealinn on Tallinn. "
                    + "Eesti keel kuulub soome-ugri keelte hulka ja selles on kolmteist käänet. "
                    + "Suvel käivad eestlased maal majas, korjavad marju ja seeni ning ujuvad rannas. "
                    + "Talvel jäätub järv, luiged lendavad lõunasse ja mets on vaikne.";

    private static final String TRANSLATED_BODY =
            "This is the cached translated body for the accessibility audit.";

    private String mDbName;
    private Context mTargetContext;
    private TestApplication mTestApplication;
    private Provider mTestProvider;
    private Navigator mNavigator;
    private ActivityScenario<MainActivity> mMainActivityScenario;
    private RssChannel mRssChannel;
    private RssItem mRssItem;

    @Before
    public void setUp() {
        mTargetContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mDbName = "translateBannerTest_" + System.nanoTime();
        mTestApplication = (TestApplication) mTargetContext.getApplicationContext();
        mTestProvider = Provider.createProvider(mTestApplication,
                new IntegrationTestAppProviderModule(mTestApplication, mDbName));
        // deterministic pref state: feature on, consent NOT given (the consent
        // path must never auto-download in a test)
        AppSharedPreferences prefs = mTestProvider.get(AppSharedPreferences.class);
        prefs.setTranslateArticlesEnabled(true);
        prefs.setTranslateConsentConfirmed(false);
        // the decision matrix these tests pin needs the hub-shaped registry
        // with an English UI locale (CI emulators are en; local runs on other
        // locales skip instead of failing misleadingly)
        String uiPair = TranslationLocales.normalizeToPairCode(
                Locale.getDefault().toLanguageTag());
        assumeTrue("These tests need an English UI locale",
                "en".equals(uiPair));
    }

    @After
    public void tearDown() {
        if (mMainActivityScenario != null) {
            mMainActivityScenario.close();
        }
        if (mTestProvider != null) {
            mTestProvider.dispose();
        }
        if (mNavigator != null && mTestApplication != null) {
            mTestApplication.unregisterActivityLifecycleCallbacks(mNavigator);
            mTestApplication.unregisterComponentCallbacks(mNavigator);
        }
        if (mTargetContext != null) {
            mTargetContext.deleteDatabase(mDbName);
        }
    }

    @Test
    public void cachedTranslation_bannerShown_a11yAuditPasses_andToggleWorks() {
        seedChannelAndItem();
        // cached-on-open path: a translation into the resolved target (en)
        // already exists - the banner flips straight into its toggle state,
        // deterministically, without consent and without network
        mTestProvider.get(ArticleTranslationDao.class).upsertArticleTranslation(
                new ArticleTranslation(mRssItem.link, "en", TRANSLATED_BODY,
                        System.currentTimeMillis()));
        launchDetailPage();

        // banner appears once the offer evaluation completes (detection runs
        // on the executor), labeled with the show-translation action
        String showTranslationLabel = mTargetContext
                .getString(R.string.translate_banner_show_translation);
        awaitBannerReady(showTranslationLabel);

        ExtendedFloatingActionButton fab = getTranslateFab();
        assertBannerAccessibility(fab, showTranslationLabel);

        // toggle ON: the translated body replaces the original and the banner
        // re-labels to the show-original action (the page push transition may
        // still be settling: Espresso's click needs the view at least 90%
        // covered, so wait for it to be completely displayed first)
        awaitFabDisplayed();
        onView(withId(R.id.fab_translate)).perform(click());
        String showOriginalLabel = mTargetContext
                .getString(R.string.translate_banner_show_original);
        awaitFabLabel(showOriginalLabel);
        onView(withId(R.id.text_content)).check(matches(withText(TRANSLATED_BODY)));
        assertBannerAccessibility(getTranslateFab(), showOriginalLabel);

        // toggle OFF: the original Estonian description comes back
        awaitFabDisplayed();
        onView(withId(R.id.fab_translate)).perform(click());
        awaitFabLabel(showTranslationLabel);
        onView(withId(R.id.text_content))
                .check(matches(withText(ESTONIAN_DESCRIPTION)));
        assertBannerAccessibility(getTranslateFab(), showTranslationLabel);
    }

    @Test
    public void detectionOffer_firstTapShowsConsentDialog_cancelKeepsOfferAndFlag() {
        seedChannelAndItem();
        launchDetailPage();

        // offer path: no cached translation - the reliable et detection offers
        // "Translate from Estonian" (target en via the hub pair)
        String expectedLanguageName = TargetLanguagePolicy.toDisplayLocale("et")
                .getDisplayName(Locale.getDefault());
        String offerLabel = mTargetContext.getString(
                R.string.translate_banner_offer, expectedLanguageName);
        awaitBannerReady(offerLabel);
        assertBannerAccessibility(getTranslateFab(), offerLabel);

        // first tap: the consent disclosure must precede ANY translation
        awaitFabDisplayed();
        onView(withId(R.id.fab_translate)).perform(click());
        awaitDialogVisible();

        // cancel (back): the dialog pops without a result - the offer stays
        // pending and the one-shot consent flag stays false (no download)
        pressBack();
        awaitDialogGone();
        awaitUntil("Translate banner disappeared after the consent dialog closed",
                () -> {
                    AtomicBoolean visible = new AtomicBoolean(false);
                    runOnMain(() -> visible.set(
                            getTranslateFab().getVisibility() == View.VISIBLE));
                    return visible.get();
                });
        AppSharedPreferences prefs = mTestProvider.get(AppSharedPreferences.class);
        assertFalse("Canceling the consent dialog must not set the consent flag",
                prefs.isTranslateConsentConfirmed());
    }

    @Test
    public void featureDisabled_noBannerEvenWithCachedTranslation() {
        seedChannelAndItem();
        mTestProvider.get(ArticleTranslationDao.class).upsertArticleTranslation(
                new ArticleTranslation(mRssItem.link, "en", TRANSLATED_BODY,
                        System.currentTimeMillis()));
        mTestProvider.get(AppSharedPreferences.class).setTranslateArticlesEnabled(false);
        launchDetailPage();

        // let any (suppressed) evaluation settle: the banner must never appear
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        runOnMain(() -> assertEquals("Feature off must keep the banner hidden",
                View.GONE, getTranslateFab().getVisibility()));
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private void seedChannelAndItem() {
        mRssChannel = new RssChannel();
        mRssChannel.url = "https://translate.test.com/feed";
        mRssChannel.title = "Translate Test Feed";
        mRssChannel.feedName = "Translate Test Feed";
        mRssItem = new RssItem();
        mRssItem.title = "Tõlke testimise artikkel";
        mRssItem.link = "https://translate.test.com/article";
        mRssItem.description = ESTONIAN_DESCRIPTION;
        mTestProvider.get(RssDao.class).insertRssChannel(mRssChannel, mRssItem);
    }

    /**
     * Launches MainActivity on a private navigator whose map holds the empty
     * host page, the real detail route AND the library dialog routes (the
     * consent dialog is one of them), then pushes the detail page with its
     * arguments - the same pattern AppPageTest uses.
     */
    // raw StatefulViewFactory: the library dialog navMap is typed
    // StatefulViewFactory<Activity, StatefulView<Activity>> and generics are
    // invariant, so the merge needs AppProviderModule.getNavigator's raw-map
    // pattern
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void launchDetailPage() {
        CountDownLatch hostPageCreated = new CountDownLatch(1);
        Map<String, StatefulViewFactory> navMap = new HashMap<>();
        navMap.put(DETAIL_HOST_PAGE, (args, activity) -> {
            hostPageCreated.countDown();
            return new DetailHostPage();
        });
        navMap.put(Routes.RSS_ITEM_DETAIL_PAGE, (args, activity) -> new RssItemDetailPage());
        // the consent dialog route comes from the library config (registered
        // in IntegrationTestAppProviderModule)
        navMap.putAll(mTestProvider.get(NavExtDialogConfig.class).getNavMap());
        // raw Builder + raw map: the library dialog navMap is typed
        // StatefulViewFactory<Activity, StatefulView<Activity>> and generics
        // are invariant, so the merge needs AppProviderModule.getNavigator's
        // raw pattern
        NavConfiguration.Builder navBuilder =
                new NavConfiguration.Builder(DETAIL_HOST_PAGE, navMap);
        navBuilder.setRequiredComponent(mTestProvider);
        NavConfiguration<Activity, StatefulView> navConfiguration = navBuilder.build();
        mNavigator = new Navigator(MainActivity.class, navConfiguration);
        mTestApplication.registerActivityLifecycleCallbacks(mNavigator);
        mTestApplication.registerComponentCallbacks(mNavigator);
        mTestApplication.setProvider(mTestProvider);
        mTestProvider.get(ProviderRegistry.class).register(INavigator.class, () -> mNavigator);

        mMainActivityScenario = ActivityScenario.launch(MainActivity.class);
        try {
            if (!hostPageCreated.await(AWAIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
                fail("Host page was not created");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Interrupted while waiting for the host page");
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                mNavigator.push(Routes.RSS_ITEM_DETAIL_PAGE,
                        RssItemDetailPage.Args.withRss(mRssItem, mRssChannel), null,
                        RssItemDetailPage.detailPageRouteOptions()));
        // wait for the detail page to render before asserting on the banner
        awaitUntil("Detail page body never rendered",
                () -> {
                    AtomicBoolean visible = new AtomicBoolean(false);
                    runOnMain(() -> {
                        View body = findView(R.id.text_content);
                        visible.set(body != null
                                && body.getVisibility() == View.VISIBLE
                                && body.getWidth() > 0);
                    });
                    return visible.get();
                });
    }

    private View findView(int viewId) {
        AtomicReference<View> ref = new AtomicReference<>();
        mMainActivityScenario.onActivity(activity ->
                ref.set(activity.findViewById(viewId)));
        return ref.get();
    }

    private ExtendedFloatingActionButton getTranslateFab() {
        View view = findView(R.id.fab_translate);
        assertNotNull("Translate FAB missing from the detail layout", view);
        return (ExtendedFloatingActionButton) view;
    }

    /**
     * Waits until the banner is visible AND carries the expected label - the
     * deterministic wait for the async offer evaluation (executor detection
     * + pair lookups).
     */
    private void awaitBannerReady(String expectedLabel) {
        awaitUntil("Translate banner never appeared with label '" + expectedLabel + "'",
                () -> {
                    AtomicBoolean ready = new AtomicBoolean(false);
                    runOnMain(() -> {
                        ExtendedFloatingActionButton fab = getTranslateFab();
                        ready.set(fab.getVisibility() == View.VISIBLE
                                && expectedLabel.equals(fab.getText().toString()));
                    });
                    return ready.get();
                });
    }

    private void awaitFabLabel(String expectedLabel) {
        awaitUntil("Translate banner never re-labeled to '" + expectedLabel + "'",
                () -> {
                    AtomicBoolean labeled = new AtomicBoolean(false);
                    runOnMain(() -> labeled.set(
                            expectedLabel.equals(getTranslateFab().getText().toString())));
                    return labeled.get();
                });
    }

    /**
     * Waits until the banner satisfies Espresso's click constraints (the
     * detail-route push transition still settles when the banner first
     * appears; isCompletelyDisplayed is stricter than the click's 90% rule).
     */
    private void awaitFabDisplayed() {
        awaitUntilEspresso("Translate banner never became completely displayed",
                () -> onView(withId(R.id.fab_translate))
                        .check(matches(isCompletelyDisplayed())));
    }

    /**
     * Waits until the consent dialog's title IS displayed - the dialog route
     * is created by the navigator on the main thread after a background load
     * (the same async push AppPageTest waits for), so a synchronous check
     * right after the tap races it. The poll retries the Espresso check until
     * the deadline.
     */
    private void awaitDialogVisible() {
        awaitUntilEspresso("Consent dialog never appeared",
                () -> onView(withText(R.string.translate_dialog_title))
                        .check(matches(isDisplayed())));
    }

    private void awaitUntilEspresso(String failureMessage, Runnable espressoCheck) {
        awaitUntil(failureMessage, () -> {
            try {
                espressoCheck.run();
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        });
    }

    /**
     * Waits until the consent dialog's title no longer resolves as a displayed
     * view. Espresso's doesNotExist check throws while the view is still
     * around, so the poll retries it until the deadline.
     */
    private void awaitDialogGone() {
        awaitUntil("Consent dialog did not close after back",
                () -> {
                    try {
                        onView(withText(R.string.translate_dialog_title))
                                .check(doesNotExist());
                        return true;
                    } catch (Throwable ignored) {
                        return false;
                    }
                });
    }

    /**
     * The TalkBack audit for the banner (mirrors AccessibilityAuditTest): one
     * actionable view, its content description must exist and equal the
     * visible label (the CURRENT action, re-set on every state change), and
     * the view must meet the 48dp minimum touch target.
     */
    private void assertBannerAccessibility(ExtendedFloatingActionButton fab,
                                           String expectedLabel) {
        assertEquals("Banner label must reflect the current state",
                expectedLabel, fab.getText().toString());
        assertNotNull("Banner must expose a content description",
                fab.getContentDescription());
        assertEquals("Content description must read the current action",
                expectedLabel, fab.getContentDescription().toString());
        assertTrue("Banner must be clickable", fab.isClickable());
        assertTrue("Banner must be focusable", fab.isFocusable());
        awaitUntil("Banner never got laid out",
                () -> fab.getWidth() > 0 && fab.getHeight() > 0);
        float minTouchSize = 48f * fab.getResources().getDisplayMetrics().density;
        assertTrue("fab_translate height must be at least 48dp (ExtendedFAB default)",
                fab.getHeight() >= minTouchSize);
        // the node TalkBack actually reads: the content description must be on
        // the accessibility node too
        AtomicReference<String> nodeDescription = new AtomicReference<>();
        runOnMain(() -> {
            AccessibilityNodeInfo nodeInfo = AccessibilityNodeInfo.obtain();
            fab.onInitializeAccessibilityNodeInfo(nodeInfo);
            CharSequence contentDescription = nodeInfo.getContentDescription();
            nodeDescription.set(contentDescription == null
                    ? null : contentDescription.toString());
        });
        assertEquals("Accessibility node must carry the banner's content description",
                expectedLabel, nodeDescription.get());
    }

    private void runOnMain(Runnable runnable) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(runnable);
    }

    private void awaitUntil(String failureMessage, Supplier<Boolean> condition) {
        long deadline = SystemClock.elapsedRealtime() + AWAIT_TIMEOUT_MILLIS;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (Boolean.TRUE.equals(condition.get())) {
                return;
            }
            SystemClock.sleep(AWAIT_POLL_MILLIS);
        }
        fail(failureMessage);
    }

    /**
     * Empty host page the detail route is pushed onto (AppPageTest pattern).
     */
    private static class DetailHostPage extends StatefulView<Activity> {

        @Override
        protected View createView(Activity activity, ViewGroup container) {
            FrameLayout frameLayout = new FrameLayout(activity);
            frameLayout.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            return frameLayout;
        }
    }
}
