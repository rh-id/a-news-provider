package m.co.rh.id.a_news_provider.provider;

import android.app.Application;

import androidx.work.WorkManager;

import m.co.rh.id.a_news_provider.app.provider.CommandProviderModule;
import m.co.rh.id.a_news_provider.app.provider.StatefulViewProvider;
import m.co.rh.id.a_news_provider.app.provider.command.RedirectDuplicateChecker;
import m.co.rh.id.a_news_provider.app.provider.component.AppNotificationHandler;
import m.co.rh.id.a_news_provider.app.provider.component.LinkOpener;
import m.co.rh.id.a_news_provider.app.provider.component.event.AppSharedPreferencesEventHandler;
import m.co.rh.id.a_news_provider.app.provider.component.notifier.RssChangeNotifier;
import m.co.rh.id.a_news_provider.app.provider.component.notifier.RssChannelStateNotifier;
import m.co.rh.id.a_news_provider.app.provider.component.parser.OpmlParser;
import m.co.rh.id.a_news_provider.app.provider.component.playback.MiniPlayerBarController;
import m.co.rh.id.a_news_provider.app.provider.component.playback.PlaybackManager;
import m.co.rh.id.a_news_provider.app.provider.component.repository.RssRepository;
import m.co.rh.id.a_news_provider.app.provider.component.service.RssService;
import m.co.rh.id.a_news_provider.app.util.VideoUrlPolicy;
import m.co.rh.id.a_news_provider.base.util.RssTitleNormalizer;
import m.co.rh.id.a_news_provider.base.util.UrlNormalizer;
import m.co.rh.id.a_news_provider.base.util.UrlSanitizer;
import m.co.rh.id.a_news_provider.base.provider.BaseProviderModule;
import m.co.rh.id.a_news_provider.base.provider.DatabaseProviderModule;
import m.co.rh.id.a_news_provider.component.network.provider.NetworkProviderModule;
import m.co.rh.id.a_news_provider.component.translate.provider.TranslateProviderModule;
import m.co.rh.id.anavigator.extension.dialog.ui.NavExtDialogConfig;
import m.co.rh.id.aprovider.Provider;
import m.co.rh.id.aprovider.ProviderModule;
import m.co.rh.id.aprovider.ProviderRegistry;

/**
 * ProviderModule that is the exact same as AppProviderModule except Navigator,
 * and some components are set to registerLazy
 */
public class IntegrationTestAppProviderModule implements ProviderModule {

    private Application mApplication;
    private String mDbName;

    public IntegrationTestAppProviderModule(Application application, String dbName) {
        mApplication = application;
        mDbName = dbName;
    }

    @Override
    public void provides(ProviderRegistry providerRegistry, Provider provider) {
        providerRegistry.registerModule(new BaseProviderModule());
        providerRegistry.registerModule(new DatabaseProviderModule(
                mDbName));
        providerRegistry.registerModule(new NetworkProviderModule());
        // on-device translation (issue #72): the RssItemDetailPage resolves the
        // detector/engine/command from the provider in provideComponent - the
        // same ProviderNullPointerException trap as PlaybackManager (see below)
        // if left unregistered
        providerRegistry.registerModule(new TranslateProviderModule());
        providerRegistry.registerModule(new CommandProviderModule());

        providerRegistry.registerLazy(AppNotificationHandler.class, () -> new AppNotificationHandler(provider));
        providerRegistry.registerLazy(WorkManager.class, () -> WorkManager.getInstance(provider.getContext()));
        providerRegistry.registerLazy(AppSharedPreferencesEventHandler.class, () -> new AppSharedPreferencesEventHandler(provider));
        // for rss
        providerRegistry.registerLazy(RssChangeNotifier.class, () -> new RssChangeNotifier());
        providerRegistry.registerLazy(RssChannelStateNotifier.class, () -> new RssChannelStateNotifier(provider));
        providerRegistry.registerLazy(RssRepository.class, () -> new RssRepository(provider));
        providerRegistry.registerLazy(RssService.class, () -> new RssService(provider));
        providerRegistry.registerLazy(UrlNormalizer.class, UrlNormalizer::new);
        providerRegistry.registerLazy(RssTitleNormalizer.class, RssTitleNormalizer::new);
        providerRegistry.registerLazy(UrlSanitizer.class, UrlSanitizer::new);
        providerRegistry.registerLazy(LinkOpener.class, () -> new LinkOpener(provider));
        providerRegistry.registerLazy(RedirectDuplicateChecker.class, () -> new RedirectDuplicateChecker(provider));
        providerRegistry.registerLazy(OpmlParser.class, () -> new OpmlParser(provider));

        // podcast playback (issue #69 phase 2): registered here too (R2) - the
        // RssItemDetailPage resolves PlaybackManager and VideoUrlPolicy from
        // the provider and MainActivity resolves all three playback
        // components; without these registrations EVERY detail-page
        // instrumented test would crash.
        // INavigator is registered per-test by the tests themselves (see
        // AppPageTest) BEFORE MainActivity launches, which is when
        // MiniPlayerBarController resolves it.
        providerRegistry.registerLazy(PlaybackManager.class, () -> new PlaybackManager(provider));
        providerRegistry.registerLazy(MiniPlayerBarController.class, () -> new MiniPlayerBarController(provider));
        providerRegistry.registerLazy(VideoUrlPolicy.class, VideoUrlPolicy::new);

        // library extension dialogs (confirm/message/pickers/progress) from
        // a-navigator-extension-dialog, resolved by pages that push its routes
        providerRegistry.registerLazy(NavExtDialogConfig.class, () -> new NavExtDialogConfig(provider.getContext()));

        providerRegistry.registerPool(StatefulViewProvider.class, () -> new StatefulViewProvider(provider));
    }

    @Override
    public void dispose(Provider provider) {
        mApplication = null;
    }
}
