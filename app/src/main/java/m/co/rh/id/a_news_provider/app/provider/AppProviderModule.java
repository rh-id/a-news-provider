package m.co.rh.id.a_news_provider.app.provider;

import android.app.Activity;
import android.app.Application;
import android.os.Handler;
import android.view.LayoutInflater;

import androidx.collection.ArrayMap;
import androidx.work.WorkManager;

import java.util.Map;

import m.co.rh.id.a_news_provider.R;
import m.co.rh.id.a_news_provider.app.MainActivity;
import m.co.rh.id.a_news_provider.app.constants.Routes;
import m.co.rh.id.a_news_provider.app.provider.command.RedirectDuplicateChecker;
import m.co.rh.id.a_news_provider.app.provider.component.AppNotificationHandler;
import m.co.rh.id.a_news_provider.app.provider.component.LinkOpener;
import m.co.rh.id.a_news_provider.app.provider.component.event.AppSharedPreferencesEventHandler;
import m.co.rh.id.a_news_provider.app.provider.component.notifier.RssChangeNotifier;
import m.co.rh.id.a_news_provider.app.provider.component.notifier.RssChannelStateNotifier;
import m.co.rh.id.a_news_provider.app.provider.component.parser.OpmlParser;
import m.co.rh.id.a_news_provider.app.provider.component.playback.MiniPlayerBarController;
import m.co.rh.id.a_news_provider.app.provider.component.playback.PlaybackManager;
import m.co.rh.id.a_news_provider.app.provider.component.repository.PermanentRedirectGuard;
import m.co.rh.id.a_news_provider.app.provider.component.repository.RssRepository;
import m.co.rh.id.a_news_provider.app.provider.component.service.RssService;
import m.co.rh.id.a_news_provider.app.ui.page.DonationsPage;
import m.co.rh.id.a_news_provider.app.ui.page.FeedHealthPage;
import m.co.rh.id.a_news_provider.app.ui.page.HomePage;
import m.co.rh.id.a_news_provider.app.ui.page.RssItemDetailPage;
import m.co.rh.id.a_news_provider.app.ui.page.SearchRssPage;
import m.co.rh.id.a_news_provider.app.ui.page.SettingsPage;
import m.co.rh.id.a_news_provider.app.ui.page.SplashPage;
import m.co.rh.id.a_news_provider.app.util.VideoUrlPolicy;
import m.co.rh.id.a_news_provider.base.util.RssTitleNormalizer;
import m.co.rh.id.a_news_provider.base.util.UrlNormalizer;
import m.co.rh.id.a_news_provider.base.util.UrlSanitizer;
import m.co.rh.id.a_news_provider.base.provider.BaseProviderModule;
import m.co.rh.id.a_news_provider.base.provider.DatabaseProviderModule;
import m.co.rh.id.a_news_provider.component.network.provider.NetworkProviderModule;
import m.co.rh.id.a_news_provider.component.translate.provider.TranslateProviderModule;
import m.co.rh.id.anavigator.NavConfiguration;
import m.co.rh.id.anavigator.Navigator;
import m.co.rh.id.anavigator.StatefulView;
import m.co.rh.id.anavigator.component.INavigator;
import m.co.rh.id.anavigator.component.StatefulViewFactory;
import m.co.rh.id.anavigator.extension.dialog.ui.NavExtDialogConfig;
import m.co.rh.id.aprovider.Provider;
import m.co.rh.id.aprovider.ProviderModule;
import m.co.rh.id.aprovider.ProviderRegistry;

public class AppProviderModule implements ProviderModule {

    private Application mApplication;
    private Navigator mNavigator;

    public AppProviderModule(Application application) {
        mApplication = application;
    }

    @Override
    public void provides(ProviderRegistry providerRegistry, Provider provider) {
        providerRegistry.registerModule(new BaseProviderModule());
        providerRegistry.registerModule(new DatabaseProviderModule());
        providerRegistry.registerModule(new NetworkProviderModule());
        providerRegistry.registerModule(new TranslateProviderModule());
        providerRegistry.registerModule(new CommandProviderModule());

        providerRegistry.registerLazy(AppNotificationHandler.class, () -> new AppNotificationHandler(provider));
        providerRegistry.registerAsync(WorkManager.class, () -> WorkManager.getInstance(provider.getContext()));
        providerRegistry.registerAsync(AppSharedPreferencesEventHandler.class, () -> new AppSharedPreferencesEventHandler(provider));
        // for rss
        providerRegistry.registerLazy(RssChangeNotifier.class, RssChangeNotifier::new);
        providerRegistry.registerAsync(RssChannelStateNotifier.class, () -> new RssChannelStateNotifier(provider));
        providerRegistry.registerLazy(OpmlParser.class, () -> new OpmlParser(provider));
        providerRegistry.registerLazy(RssRepository.class, () -> new RssRepository(provider));
        // shared sync+add duplicate guard for the permanent-redirect url rewrite
        // (issue #50) - one decision for both persist call sites
        providerRegistry.registerLazy(PermanentRedirectGuard.class, () -> new PermanentRedirectGuard(provider));
        providerRegistry.registerLazy(RssService.class, () -> new RssService(provider));
        providerRegistry.registerLazy(UrlNormalizer.class, UrlNormalizer::new);
        providerRegistry.registerLazy(RssTitleNormalizer.class, RssTitleNormalizer::new);
        providerRegistry.registerLazy(UrlSanitizer.class, UrlSanitizer::new);
        providerRegistry.registerLazy(LinkOpener.class, () -> new LinkOpener(provider));
        providerRegistry.registerLazy(RedirectDuplicateChecker.class, () -> new RedirectDuplicateChecker(provider));

        providerRegistry.registerPool(StatefulViewProvider.class, () -> new StatefulViewProvider(provider));

        // podcast playback (issue #69 phase 2): app-scoped so it outlives every
        // page. MiniPlayerBarController depends on BOTH the manager and the
        // navigator, and is registered BEFORE INavigator for the same reason
        // every other component is: lazy - nothing instantiates until first get
        providerRegistry.registerLazy(PlaybackManager.class, () -> new PlaybackManager(provider));
        providerRegistry.registerLazy(MiniPlayerBarController.class, () -> new MiniPlayerBarController(provider));
        // stateless inline-video decision policy (issue #69): no dependencies,
        // resolved by MainActivity PiP + RssItemDetailPage video slot
        providerRegistry.registerLazy(VideoUrlPolicy.class, VideoUrlPolicy::new);
        // library extension dialogs (confirm/message/pickers/progress) from
        // a-navigator-extension-dialog, resolved by pages that push its routes
        providerRegistry.registerLazy(NavExtDialogConfig.class, () -> new NavExtDialogConfig(provider.getContext()));

        // it is safer to register navigator last in case it needs dependency from all above, provider can be passed here
        providerRegistry.register(INavigator.class, () -> getNavigator(provider));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Navigator getNavigator(Provider provider) {
        Map<String, StatefulViewFactory> navMap = new ArrayMap<>();
        navMap.put(Routes.SPLASH_PAGE, (args, activity) -> new SplashPage(Routes.HOME_PAGE));
        navMap.put(Routes.HOME_PAGE, (args, activity) -> new HomePage());
        navMap.put(Routes.SETTINGS_PAGE, (args, activity) -> new SettingsPage());
        navMap.put(Routes.DONATIONS_PAGE, (args, activity) -> new DonationsPage());
        navMap.put(Routes.RSS_ITEM_DETAIL_PAGE, (args, activity) -> new RssItemDetailPage());
        navMap.put(Routes.SEARCH_RSS_PAGE, (args, activity) -> new SearchRssPage(args));
        navMap.put(Routes.FEED_HEALTH_PAGE, (args, activity) -> new FeedHealthPage());
        // library extension dialogs (confirm/message/pickers/progress) from a-navigator-extension-dialog
        navMap.putAll(provider.get(NavExtDialogConfig.class).getNavMap());
        NavConfiguration.Builder navBuilder =
                new NavConfiguration.Builder(Routes.SPLASH_PAGE, navMap);
        navBuilder.setRequiredComponent(provider);
        navBuilder.setMainHandler(provider.get(Handler.class));
        navBuilder.setLoadingView(
                LayoutInflater.from(provider.getContext()).inflate(R.layout.page_splash,
                        null)
        );
        NavConfiguration<Activity, StatefulView> navConfiguration = navBuilder.build();
        Navigator navigator = new Navigator(MainActivity.class, navConfiguration);
        mNavigator = navigator;
        mApplication.registerActivityLifecycleCallbacks(navigator);
        mApplication.registerComponentCallbacks(navigator);
        return navigator;
    }

    @Override
    public void dispose(Provider provider) {
        mApplication.unregisterActivityLifecycleCallbacks(mNavigator);
        mApplication.unregisterComponentCallbacks(mNavigator);
        mNavigator = null;
        mApplication = null;
    }
}
