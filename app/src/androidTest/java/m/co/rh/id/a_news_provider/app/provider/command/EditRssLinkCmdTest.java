package m.co.rh.id.a_news_provider.app.provider.command;

import android.app.Application;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.WorkManager;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.ExecutorService;

import io.reactivex.rxjava3.observers.TestObserver;
import io.reactivex.rxjava3.subscribers.TestSubscriber;
import m.co.rh.id.a_news_provider.R;
import m.co.rh.id.a_news_provider.base.provider.component.dao.RssDao;
import m.co.rh.id.a_news_provider.base.entity.RssChannel;
import m.co.rh.id.a_news_provider.base.entity.RssItem;
import m.co.rh.id.a_news_provider.provider.IntegrationTestAppProviderModule;
import m.co.rh.id.a_news_provider.test.FakeWorkManager;
import m.co.rh.id.a_news_provider.test.TestApplication;
import m.co.rh.id.a_news_provider.test.util.DirectExecutorService;
import m.co.rh.id.a_news_provider.test.util.ProviderDbRule;
import m.co.rh.id.aprovider.Provider;
import m.co.rh.id.aprovider.ProviderModule;
import m.co.rh.id.aprovider.ProviderRegistry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Instrumented tests for {@link EditRssLinkCmd}: keystroke validation and the
 * edit path's URL storage, against a real Room database (no mocking framework -
 * Mockito is unreliable on ART). The edit path had zero coverage before this
 * test (only the add path's NewRssChannelCmdTest existed).
 * <p>
 * Module pattern from NewRssChannelCmdTest: the direct (same-thread)
 * {@code ExecutorService} and a {@link FakeWorkManager} are registered BEFORE
 * the wrapped test module, so with setSkipSameType(true) the doubles win over
 * the wrapped module's real registrations. The WorkManager double is required
 * because EditRssLinkCmd resolves {@link m.co.rh.id.a_news_provider.app.provider.component.service.RssService}
 * whose constructor resolves WorkManager eagerly; the edit path itself never
 * enqueues workers nor runs the redirect probe, so no RedirectDuplicateChecker
 * override is needed. The direct executor makes execute() complete
 * synchronously inside .test().
 */
@RunWith(AndroidJUnit4.class)
public class EditRssLinkCmdTest {
    @Rule
    public final ProviderDbRule mDbRule = new ProviderDbRule();

    private TestApplication mTestApplication;
    private Provider mTestProvider;
    private FakeWorkManager mFakeWorkManager;
    private String mDbName;

    @Before
    public void setUp() {
        mTestApplication = (TestApplication) InstrumentationRegistry.getInstrumentation()
                .getTargetContext().getApplicationContext();
    }

    private void createProvider(String dbName) {
        mDbName = dbName;
        mFakeWorkManager = new FakeWorkManager();
        mTestProvider = mDbRule.create(mTestApplication,
                new EditOverrideProviderModule(mTestApplication, dbName, mFakeWorkManager), dbName);
    }

    @Test
    public void testValidUrlNullOrEmptyPushesUrlIsRequiredAndReturnsFalse() {
        createProvider("editCmdNullEmptyUrl");
        EditRssLinkCmd cmd = mTestProvider.get(EditRssLinkCmd.class);
        String expectedMessage = mTestApplication.getString(R.string.url_is_required);
        TestSubscriber<String> validationSubscriber = cmd.getUrlValidation().test();

        assertFalse("null URL must be invalid", cmd.validUrl(null));
        assertFalse("empty URL must be invalid", cmd.validUrl(""));

        validationSubscriber.assertValueCount(2);
        validationSubscriber.assertValueAt(0, expectedMessage);
        validationSubscriber.assertValueAt(1, expectedMessage);
        assertEquals("Last validation value must be the url-is-required message",
                expectedMessage, cmd.getValidationError());
    }

    @Test
    public void testValidUrlMalformedPushesInvalidUrlAndReturnsFalse() {
        createProvider("editCmdMalformedUrl");
        EditRssLinkCmd cmd = mTestProvider.get(EditRssLinkCmd.class);
        String expectedMessage = mTestApplication.getString(R.string.invalid_url);
        TestSubscriber<String> validationSubscriber = cmd.getUrlValidation().test();

        assertFalse("Malformed URL must be invalid", cmd.validUrl("invalid url"));

        validationSubscriber.assertValueCount(1);
        validationSubscriber.assertValueAt(0, expectedMessage);
        assertEquals(expectedMessage, cmd.getValidationError());
    }

    @Test
    public void testValidUrlHttpSchemePushesHttpNotAllowedAndReturnsFalse() {
        createProvider("editCmdHttpUrl");
        EditRssLinkCmd cmd = mTestProvider.get(EditRssLinkCmd.class);
        String expectedMessage = mTestApplication.getString(R.string.http_not_allowed);
        TestSubscriber<String> validationSubscriber = cmd.getUrlValidation().test();

        assertFalse("Plain-http URL must be invalid", cmd.validUrl("http://example.com/feed"));

        validationSubscriber.assertValueCount(1);
        validationSubscriber.assertValueAt(0, expectedMessage);
        assertEquals(expectedMessage, cmd.getValidationError());
    }

    @Test
    public void testValidUrlHttpsPushesEmptyAndReturnsTrue() {
        createProvider("editCmdHttpsUrl");
        EditRssLinkCmd cmd = mTestProvider.get(EditRssLinkCmd.class);
        TestSubscriber<String> validationSubscriber = cmd.getUrlValidation().test();

        assertTrue("Https URL must be valid", cmd.validUrl("https://example.com/feed"));

        validationSubscriber.assertValueCount(1);
        validationSubscriber.assertValueAt(0, "");
        assertEquals("Valid URL must clear the validation message", "", cmd.getValidationError());
    }

    @Test
    public void testExecuteStoresPrependOnlyUnNormalizedUrl() {
        // pins the deliberate divergence from RssService.buildRequestUrl (commit
        // 9accb4a): the edit path only PREPENDS the scheme, it never normalizes -
        // host case and trailing slash of the caller's spelling must survive
        createProvider("editCmdPrependOnly");
        RssDao rssDao = mTestProvider.get(RssDao.class);
        RssChannel channel = new RssChannel();
        channel.url = "https://example.com/feed";
        channel.feedName = "Example feed";
        RssItem rssItem = new RssItem();
        rssItem.title = "Article";
        rssItem.link = "https://example.com/feed/article-1";
        rssDao.insertRssChannel(channel, rssItem);

        EditRssLinkCmd cmd = mTestProvider.get(EditRssLinkCmd.class);
        TestSubscriber<String> validationSubscriber = cmd.getUrlValidation().test();

        TestObserver<String> observer = cmd.execute(rssItem.id, "Example.com/Feed/")
                .test();

        observer.assertComplete();
        observer.assertValue("https://Example.com/Feed/");
        assertEquals("Stored link must be the prepend-only UN-normalized URL",
                "https://Example.com/Feed/",
                rssDao.findRssItemById(rssItem.id).link);
        validationSubscriber.assertValueCount(1);
        validationSubscriber.assertValueAt(0, "");
        assertTrue("Edit path must not enqueue any fetch worker",
                mFakeWorkManager.getEnqueuedWorkRequests().isEmpty());
    }

    /**
     * Wraps {@link IntegrationTestAppProviderModule} and registers the doubles
     * FIRST: DefaultProvider throws on duplicate registrations, and with
     * setSkipSameType(true) it keeps the FIRST registration - so the direct
     * (same-thread) ExecutorService and the {@link FakeWorkManager} win over the
     * wrapped module's real registrations.
     */
    private static class EditOverrideProviderModule implements ProviderModule {
        private final Application mApplication;
        private final String mDbName;
        private final WorkManager mWorkManager;

        EditOverrideProviderModule(Application application, String dbName,
                                   WorkManager workManager) {
            mApplication = application;
            mDbName = dbName;
            mWorkManager = workManager;
        }

        @Override
        public void provides(ProviderRegistry providerRegistry, Provider provider) {
            providerRegistry.register(ExecutorService.class, DirectExecutorService::new);
            providerRegistry.registerLazy(WorkManager.class, () -> mWorkManager);
            providerRegistry.setSkipSameType(true);
            providerRegistry.registerModule(new IntegrationTestAppProviderModule(
                    mApplication, mDbName));
        }

        @Override
        public void dispose(Provider provider) {
        }
    }
}
