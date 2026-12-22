package m.co.rh.id.a_news_provider.app.provider.command;

import android.app.Application;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Optional;
import java.util.concurrent.ExecutorService;

import io.reactivex.rxjava3.subscribers.TestSubscriber;
import m.co.rh.id.a_news_provider.app.provider.component.notifier.RssChangeNotifier;
import m.co.rh.id.a_news_provider.base.provider.component.dao.RssDao;
import m.co.rh.id.a_news_provider.base.entity.RssChannel;
import m.co.rh.id.a_news_provider.provider.IntegrationTestAppProviderModule;
import m.co.rh.id.a_news_provider.test.TestApplication;
import m.co.rh.id.a_news_provider.test.util.DirectExecutorService;
import m.co.rh.id.a_news_provider.test.util.ProviderDbRule;
import m.co.rh.id.aprovider.Provider;
import m.co.rh.id.aprovider.ProviderModule;
import m.co.rh.id.aprovider.ProviderRegistry;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Instrumented tests for {@link ToggleNotifyRssChannelCmd} against a real Room
 * database (no mocking framework - Mockito is unreliable on ART), following
 * {@link PauseRssChannelCmdTest}. Asserts that opting out/opts back in persists
 * the notify_enabled state (issue #52) and that the RssChangeNotifier emits the
 * updated channel so the UI refreshes. Opting back in round-trips to true. A
 * fresh entity defaults to notifyEnabled = true, so an unknown channel id is
 * the only silent path (the command logs record_not_found instead).
 * <p>
 * The {@link SyncExecutorOverrideProviderModule} below registers a direct
 * executor FIRST, so command execution is fully synchronous: execute() returns
 * only after the DAO write and the notifier emission, and assertions need no
 * waiting.
 */
@RunWith(AndroidJUnit4.class)
public class ToggleNotifyRssChannelCmdTest {

    @Rule
    public final ProviderDbRule mDbRule = new ProviderDbRule();

    private TestApplication mTestApplication;
    private Provider mTestProvider;

    @Before
    public void setUp() {
        mTestApplication = (TestApplication) InstrumentationRegistry.getInstrumentation()
                .getTargetContext().getApplicationContext();
    }

    private void createProvider(String dbName) {
        // the direct-executor override module makes command execution fully synchronous
        mTestProvider = mDbRule.create(mTestApplication,
                new SyncExecutorOverrideProviderModule(mTestApplication, dbName), dbName);
    }

    @Test
    public void testExecuteOptOutPersistsAndNotifies() {
        createProvider("toggleNotifyCmdPersistsAndNotifies");
        RssDao rssDao = mTestProvider.get(RssDao.class);
        RssChannel existingChannel = new RssChannel();
        existingChannel.url = "https://example.com/feed";
        existingChannel.feedName = "Example feed";
        rssDao.insertRssChannel(existingChannel);
        // a fresh entity must default to notifying until the user opts out
        assertTrue(existingChannel.notifyEnabled);

        TestSubscriber<Optional<RssChannel>> subscriber = mTestProvider
                .get(RssChangeNotifier.class).updatedRssChannel().test();
        mTestProvider.get(ToggleNotifyRssChannelCmd.class)
                .execute(existingChannel.id, false);

        subscriber.assertValueCount(1);
        Optional<RssChannel> emitted = subscriber.values().get(0);
        assertTrue("The emitted event must carry the updated channel",
                emitted.isPresent());
        assertFalse("The emitted channel must be notify-disabled",
                emitted.get().notifyEnabled);
        // the DAO write happens before the notifier emission - already persisted
        RssChannel stored = rssDao.findRssChannelById(existingChannel.id);
        assertNotNull(stored);
        assertFalse("Opting out must persist the notify_enabled state",
                stored.notifyEnabled);
    }

    @Test
    public void testExecuteOptInRestoresNotifying() {
        createProvider("toggleNotifyCmdOptInRestores");
        RssDao rssDao = mTestProvider.get(RssDao.class);
        RssChannel existingChannel = new RssChannel();
        existingChannel.url = "https://example.com/feed";
        existingChannel.feedName = "Example feed";
        rssDao.insertRssChannel(existingChannel);

        ToggleNotifyRssChannelCmd cmd = mTestProvider.get(ToggleNotifyRssChannelCmd.class);
        TestSubscriber<Optional<RssChannel>> subscriber = mTestProvider
                .get(RssChangeNotifier.class).updatedRssChannel().test();
        cmd.execute(existingChannel.id, false);
        cmd.execute(existingChannel.id, true);
        subscriber.assertValueCount(2);
        Optional<RssChannel> emitted = subscriber.values().get(1);
        assertTrue(emitted.isPresent());
        assertTrue("The second emission must carry the re-enabled channel",
                emitted.get().notifyEnabled);
        RssChannel stored = rssDao.findRssChannelById(existingChannel.id);
        assertNotNull(stored);
        assertTrue("Opting back in must restore the notifying state",
                stored.notifyEnabled);
    }

    @Test
    public void testExecuteUnknownChannelIdDoesNotNotifyOrCrash() {
        createProvider("toggleNotifyCmdUnknownChannelId");
        RssDao rssDao = mTestProvider.get(RssDao.class);

        TestSubscriber<Optional<RssChannel>> subscriber = mTestProvider
                .get(RssChangeNotifier.class).updatedRssChannel().test();
        mTestProvider.get(ToggleNotifyRssChannelCmd.class).execute(999, false);

        // no record exists - the command logs record_not_found and must stay silent.
        // execute() runs inline, so by the time it returns any emission would
        // already be visible
        subscriber.assertValueCount(0);
        assertNull(rssDao.findRssChannelById(999));
    }

    /**
     * Wraps {@link IntegrationTestAppProviderModule} and registers the direct
     * executor FIRST: DefaultProvider throws on duplicate registrations, and with
     * setSkipSameType(true) it keeps the FIRST registration - so the direct
     * executor wins and the wrapped module's real threaded executor registration
     * is skipped. Commands then run inline on the test thread: execute() returns
     * only after the DAO write and the notifier emission, so assertions need no
     * waiting.
     */
    private static class SyncExecutorOverrideProviderModule implements ProviderModule {
        private final Application mApplication;
        private final String mDbName;

        SyncExecutorOverrideProviderModule(Application application, String dbName) {
            mApplication = application;
            mDbName = dbName;
        }

        @Override
        public void provides(ProviderRegistry providerRegistry, Provider provider) {
            providerRegistry.register(ExecutorService.class, DirectExecutorService::new);
            providerRegistry.setSkipSameType(true);
            providerRegistry.registerModule(new IntegrationTestAppProviderModule(mApplication, mDbName));
        }

        @Override
        public void dispose(Provider provider) {
        }
    }
}
