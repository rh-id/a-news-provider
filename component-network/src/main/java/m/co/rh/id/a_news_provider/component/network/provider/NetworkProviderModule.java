package m.co.rh.id.a_news_provider.component.network.provider;

import com.android.volley.Cache;
import com.android.volley.Network;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.BaseHttpStack;
import com.android.volley.toolbox.BasicNetwork;
import com.android.volley.toolbox.DiskBasedCache;
import com.android.volley.toolbox.ImageLoader;

import java.io.File;

import m.co.rh.id.a_news_provider.component.network.ArticleExtractor;
import m.co.rh.id.a_news_provider.component.network.ArticleParagraphExtractor;
import m.co.rh.id.a_news_provider.component.network.RssRequestFactory;
import m.co.rh.id.a_news_provider.component.network.parser.RssFeedParser;
import m.co.rh.id.a_news_provider.component.network.provider.cache.DiskLruBitmapCache;
import m.co.rh.id.a_news_provider.component.network.provider.volley.DisposableRequestQueue;
import m.co.rh.id.a_news_provider.component.network.provider.volley.RedirectRecordingHurlStack;
import m.co.rh.id.a_news_provider.component.network.ssl.ExtendedTrustManager;
import m.co.rh.id.aprovider.Provider;
import m.co.rh.id.aprovider.ProviderModule;
import m.co.rh.id.aprovider.ProviderRegistry;

/**
 * Provider module for network configuration
 * <p>
 * The base HTTP stack is a {@link RedirectRecordingHurlStack} instead of the
 * stock HurlStack (issue #50): it follows redirects manually and
 * records the final url / permanent-redirect decision of every attempt so
 * RssRequest can transport the redirect outcome to the sync worker (which
 * rewrites permanently moved feed urls, guarded against duplicates).
 * ArticleHtmlRequest now also gets the manual-follow semantics - it receives
 * the FINAL hop's content exactly as before (status/headers/body all come
 * from the last hop), so its parsing behavior is unchanged.
 */
public class NetworkProviderModule implements ProviderModule {

    @Override
    public void provides(ProviderRegistry providerRegistry, Provider provider) {
        providerRegistry.registerLazy(BaseHttpStack.class, () ->
                new RedirectRecordingHurlStack(ExtendedTrustManager.createSslSocketFactory(provider.getContext())));
        providerRegistry.registerLazy(Network.class, () -> new BasicNetwork(provider.get(BaseHttpStack.class)));
        providerRegistry.registerLazy(Cache.class, () -> new DiskBasedCache(new File(provider.getContext().getCacheDir(), "volley"),
                1024 * 20480));
        providerRegistry.registerLazy(RequestQueue.class, () -> {
            Cache cache = provider.get(Cache.class);
            Network network = provider.get(Network.class);
            RequestQueue requestQueue = new DisposableRequestQueue(cache, network);
            requestQueue.start();
            return requestQueue;
        });
        // registered on its own so pages (e.g. the image viewer dialog) can get()
        // the same instance the ImageLoader was built with: isOnDisk/decodeFullResolution
        // then read exactly the files Volley writes
        providerRegistry.registerLazy(DiskLruBitmapCache.class, () ->
                new DiskLruBitmapCache(provider));
        providerRegistry.registerAsync(ImageLoader.class, () ->
                new ImageLoader(provider.get(RequestQueue.class),
                        provider.get(DiskLruBitmapCache.class)));
        providerRegistry.registerLazy(RssRequestFactory.class, () -> new RssRequestFactory(provider));
        providerRegistry.registerLazy(RssFeedParser.class, () -> new RssFeedParser(provider));
        // stateless extractor singleton: no deps, no construction cost, so lazy
        // registration keeps even the single instance out of memory until first use
        providerRegistry.registerLazy(ArticleExtractor.class, ArticleExtractor::new);
        // stateless paragraph extractor for the translation pipeline (issue #72),
        // same shape as ArticleExtractor: no deps, zero mutable state
        providerRegistry.registerLazy(ArticleParagraphExtractor.class,
                ArticleParagraphExtractor::new);
    }
}
