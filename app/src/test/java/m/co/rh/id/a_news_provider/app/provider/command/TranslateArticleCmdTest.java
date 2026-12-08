package m.co.rh.id.a_news_provider.app.provider.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;

import android.content.Context;

import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.subscribers.TestSubscriber;
import m.co.rh.id.a_news_provider.app.provider.component.notifier.RssChangeNotifier;
import m.co.rh.id.a_news_provider.base.entity.ArticleContent;
import m.co.rh.id.a_news_provider.base.entity.ArticleTranslation;
import m.co.rh.id.a_news_provider.base.entity.RssItem;
import m.co.rh.id.a_news_provider.base.provider.component.AppSharedPreferences;
import m.co.rh.id.a_news_provider.base.provider.component.dao.ArticleContentDao;
import m.co.rh.id.a_news_provider.base.provider.component.dao.ArticleTranslationDao;
import m.co.rh.id.a_news_provider.component.network.ArticleParagraphExtractor;
import m.co.rh.id.a_news_provider.component.translate.TranslationEngine;
import m.co.rh.id.a_news_provider.component.translate.UnsupportedTranslationPairException;
import m.co.rh.id.a_news_provider.component.translate.provider.UnmeteredNetworkRequiredException;
import m.co.rh.id.a_news_provider.test.util.DirectExecutorService;
import m.co.rh.id.alogger.ILogger;
import m.co.rh.id.aprovider.Provider;

/**
 * Unit tests for {@link TranslateArticleCmd} covering the cache short-circuit,
 * the reader-content/description source fallback, the long-paragraph chunking,
 * the failure paths (no upsert) and the change event - with a hand-written
 * fake engine and a {@link DirectExecutorService} so everything runs
 * synchronously (the module's no-blocking-waits convention).
 */
public class TranslateArticleCmdTest {

    private static final String LINK = "http://test.com/article";
    private static final String SOURCE_LANG = "en";
    private static final String TARGET_LANG = "de";

    private Provider mMockProvider;
    private ArticleContentDao mMockArticleContentDao;
    private ArticleTranslationDao mMockArticleTranslationDao;
    private FakeTranslationEngine mFakeEngine;
    private RssChangeNotifier mRssChangeNotifier;
    private AppSharedPreferences mMockAppSharedPreferences;
    private ILogger mMockLogger;
    private TranslateArticleCmd mTranslateArticleCmd;

    /**
     * Hand-rolled engine double (no Mockito - the existing command test style):
     * records every requested chunk in order, guards the engine's
     * chunk-size contract and translates by lookup with a "[T] " prefix so the
     * joined result can be asserted exactly. The command consumes the
     * blocking Sync surface (audit P1-1), so {@link #translateSync} is the
     * recording path; the Rx methods delegate to it, matching the real
     * engine's one-implementation-path contract.
     */
    private static final class FakeTranslationEngine implements TranslationEngine {
        final List<String> requestedChunks = new ArrayList<>();
        final Map<String, String> translations = new HashMap<>();
        RuntimeException failure;
        String unsupportedPairFor;

        @Override
        public Single<String> translate(String text, String sourceBcp47, String targetBcp47) {
            return Single.defer(() -> {
                try {
                    return Single.just(translateSync(text, sourceBcp47, targetBcp47));
                } catch (RuntimeException e) {
                    return Single.error(e);
                }
            });
        }

        @Override
        public String translateSync(String text, String sourceBcp47, String targetBcp47) {
            requestedChunks.add(text);
            if (text.length() > MAX_TRANSLATION_INPUT_CHARS) {
                throw new IllegalArgumentException(
                        "chunk exceeds the engine cap: " + text.length());
            }
            if (failure != null) {
                throw failure;
            }
            if (unsupportedPairFor != null) {
                throw new UnsupportedTranslationPairException(
                        "no pair for " + unsupportedPairFor);
            }
            return translations.getOrDefault(text, "[T] " + text);
        }

        @Override
        public Single<Boolean> isPairAvailable(String sourceBcp47, String targetBcp47) {
            return Single.just(isPairAvailableSync(sourceBcp47, targetBcp47));
        }

        @Override
        public boolean isPairAvailableSync(String sourceBcp47, String targetBcp47) {
            return unsupportedPairFor == null;
        }

        @Override
        public Flowable<Integer> modelDownloadProgress() {
            return Flowable.never();
        }
    }

    @Before
    public void setUp() {
        mMockProvider = mock(Provider.class);
        mMockArticleContentDao = mock(ArticleContentDao.class);
        mMockArticleTranslationDao = mock(ArticleTranslationDao.class);
        mFakeEngine = new FakeTranslationEngine();
        mRssChangeNotifier = new RssChangeNotifier();
        mMockAppSharedPreferences = mock(AppSharedPreferences.class);
        mMockLogger = mock(ILogger.class);
        Context mockContext = mock(Context.class);
        when(mMockProvider.getContext()).thenReturn(mockContext);
        when(mockContext.getApplicationContext()).thenReturn(mockContext);
        when(mockContext.getString(anyInt())).thenReturn("Failed to translate article");
        when(mMockProvider.get(ExecutorService.class)).thenReturn(new DirectExecutorService());
        when(mMockProvider.get(ArticleContentDao.class)).thenReturn(mMockArticleContentDao);
        when(mMockProvider.get(ArticleTranslationDao.class)).thenReturn(mMockArticleTranslationDao);
        when(mMockProvider.get(TranslationEngine.class)).thenReturn(mFakeEngine);
        when(mMockProvider.get(ArticleParagraphExtractor.class))
                .thenReturn(new ArticleParagraphExtractor());
        when(mMockProvider.get(RssChangeNotifier.class)).thenReturn(mRssChangeNotifier);
        when(mMockProvider.get(AppSharedPreferences.class)).thenReturn(mMockAppSharedPreferences);
        when(mMockAppSharedPreferences.isTranslateConsentConfirmed()).thenReturn(true);
        when(mMockProvider.get(ILogger.class)).thenReturn(mMockLogger);
        mTranslateArticleCmd = new TranslateArticleCmd(mMockProvider);
    }

    private static RssItem rssItem(String link, String description) {
        RssItem rssItem = new RssItem();
        rssItem.link = link;
        rssItem.description = description;
        return rssItem;
    }

    /**
     * Builds one paragraph of {@code word.} sentences (sentence boundaries
     * every 6 chars) with the given character length.
     */
    private static String longParagraph(int length) {
        StringBuilder builder = new StringBuilder();
        while (builder.length() < length) {
            builder.append("word. ");
        }
        return builder.substring(0, length);
    }

    @Test
    public void execute_translatesReaderContentAndUpserts() {
        RssItem item = rssItem(LINK, "<p>stale description</p>");
        when(mMockArticleContentDao.findArticleContentByLink(LINK))
                .thenReturn(new ArticleContent(LINK, "<p>Hello world</p><p>Second paragraph</p>",
                        1L));

        TestSubscriber<String> eventSubscriber =
                mRssChangeNotifier.getArticleTranslationUpdated().test();

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, TARGET_LANG)
                .blockingGet();

        assertTrue(result);
        // the reader content wins over the description: only its two
        // paragraphs are requested, in document order
        assertEquals(2, mFakeEngine.requestedChunks.size());
        assertEquals("Hello world", mFakeEngine.requestedChunks.get(0));
        assertEquals("Second paragraph", mFakeEngine.requestedChunks.get(1));
        ArgumentCaptor<ArticleTranslation> captor = ArgumentCaptor
                .forClass(ArticleTranslation.class);
        verify(mMockArticleTranslationDao).upsertArticleTranslation(captor.capture());
        ArticleTranslation stored = captor.getValue();
        assertEquals(LINK, stored.link);
        assertEquals("de", stored.targetLanguage);
        assertEquals("[T] Hello world\n\n[T] Second paragraph", stored.translatedText);
        eventSubscriber.assertValueCount(1);
        eventSubscriber.assertValue(LINK);
    }

    @Test
    public void execute_fallsBackToDescription_whenNoReaderContent() {
        RssItem item = rssItem(LINK, "<p>Guten Morgen</p>plain tail");
        when(mMockArticleContentDao.findArticleContentByLink(LINK)).thenReturn(null);

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, TARGET_LANG)
                .blockingGet();

        assertTrue(result);
        assertEquals(2, mFakeEngine.requestedChunks.size());
        assertEquals("Guten Morgen", mFakeEngine.requestedChunks.get(0));
        assertEquals("plain tail", mFakeEngine.requestedChunks.get(1));
        verify(mMockArticleTranslationDao).upsertArticleTranslation(any(ArticleTranslation.class));
    }

    @Test
    public void execute_shortCircuitsOnCachedTranslationForSameTarget() {
        RssItem item = rssItem(LINK, "<p>description</p>");
        when(mMockArticleTranslationDao.findArticleTranslationByLink(LINK))
                .thenReturn(new ArticleTranslation(LINK, "de", "[T] cached", 1L));
        when(mMockArticleContentDao.findArticleContentByLink(LINK))
                .thenReturn(new ArticleContent(LINK, "<p>full text</p>", 1L));

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, TARGET_LANG)
                .blockingGet();

        assertTrue(result);
        assertTrue("the engine must not be called on a cache hit",
                mFakeEngine.requestedChunks.isEmpty());
        verify(mMockArticleTranslationDao, never())
                .upsertArticleTranslation(any(ArticleTranslation.class));
    }

    @Test
    public void execute_retranslates_whenCachedTargetLanguageDiffers() {
        RssItem item = rssItem(LINK, "<p>description</p>");
        // cached row is a FRENCH translation - a German request must re-translate
        when(mMockArticleTranslationDao.findArticleTranslationByLink(LINK))
                .thenReturn(new ArticleTranslation(LINK, "fr", "[T] cached", 1L));
        when(mMockArticleContentDao.findArticleContentByLink(LINK))
                .thenReturn(new ArticleContent(LINK, "<p>full text</p>", 1L));

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, TARGET_LANG)
                .blockingGet();

        assertTrue(result);
        assertEquals(1, mFakeEngine.requestedChunks.size());
        ArgumentCaptor<ArticleTranslation> captor = ArgumentCaptor
                .forClass(ArticleTranslation.class);
        verify(mMockArticleTranslationDao).upsertArticleTranslation(captor.capture());
        assertEquals("de", captor.getValue().targetLanguage);
    }

    @Test
    public void execute_matchesCacheRowForRegionSpelledTargetCode() {
        // "de-DE" normalizes to the same pair code ("de") as the cached row,
        // so a region-spelled request hits the same cache entry
        RssItem item = rssItem(LINK, "<p>description</p>");
        when(mMockArticleTranslationDao.findArticleTranslationByLink(LINK))
                .thenReturn(new ArticleTranslation(LINK, "de", "[T] cached", 1L));
        when(mMockArticleContentDao.findArticleContentByLink(LINK))
                .thenReturn(new ArticleContent(LINK, "<p>full text</p>", 1L));

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, "de-DE")
                .blockingGet();

        assertTrue(result);
        assertTrue(mFakeEngine.requestedChunks.isEmpty());
        verify(mMockArticleTranslationDao, never())
                .upsertArticleTranslation(any(ArticleTranslation.class));
    }

    @Test
    public void executeForce_retranslates_despiteMatchingCache() {
        RssItem item = rssItem(LINK, "<p>description</p>");
        when(mMockArticleTranslationDao.findArticleTranslationByLink(LINK))
                .thenReturn(new ArticleTranslation(LINK, "de", "[T] cached", 1L));
        when(mMockArticleContentDao.findArticleContentByLink(LINK))
                .thenReturn(new ArticleContent(LINK, "<p>full text</p>", 1L));

        Boolean result = mTranslateArticleCmd
                .executeForce(item, SOURCE_LANG, TARGET_LANG)
                .blockingGet();

        assertTrue(result);
        assertEquals(1, mFakeEngine.requestedChunks.size());
        assertEquals("full text", mFakeEngine.requestedChunks.get(0));
        ArgumentCaptor<ArticleTranslation> captor = ArgumentCaptor
                .forClass(ArticleTranslation.class);
        verify(mMockArticleTranslationDao).upsertArticleTranslation(captor.capture());
        assertEquals("[T] full text", captor.getValue().translatedText);
    }

    @Test
    public void execute_splitsLongParagraphIntoThreeChunksJoinedWithBlankLines() {
        RssItem item = rssItem(LINK, null);
        // 7000 chars of "word. " sentences -> more than two engine-sized chunks
        String paragraph = longParagraph(7000);
        item.description = "<p>" + paragraph + "</p>";
        when(mMockArticleContentDao.findArticleContentByLink(LINK)).thenReturn(null);

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, TARGET_LANG)
                .blockingGet();

        assertTrue(result);
        assertEquals(3, mFakeEngine.requestedChunks.size());
        String translated1 = mFakeEngine.requestedChunks.get(0);
        String translated2 = mFakeEngine.requestedChunks.get(1);
        String translated3 = mFakeEngine.requestedChunks.get(2);
        // every chunk respects the engine cap; the boundary chunks end on the
        // sentence period, while the truncated final chunk may end mid-sentence
        // (the paragraph simply stops there)
        assertTrue(translated1.length() <= TranslationEngine.MAX_TRANSLATION_INPUT_CHARS);
        assertTrue(translated2.length() <= TranslationEngine.MAX_TRANSLATION_INPUT_CHARS);
        assertTrue(translated3.length() <= TranslationEngine.MAX_TRANSLATION_INPUT_CHARS);
        assertTrue(translated1.endsWith("."));
        assertTrue(translated2.endsWith("."));
        // no source text lost: the chunks reassemble into the source paragraph
        // (each boundary consumed exactly one whitespace char, trimmed away)
        assertEquals(paragraph, translated1 + " " + translated2 + " " + translated3);
        ArgumentCaptor<ArticleTranslation> captor = ArgumentCaptor
                .forClass(ArticleTranslation.class);
        verify(mMockArticleTranslationDao).upsertArticleTranslation(captor.capture());
        assertEquals("[T] " + translated1 + "\n\n[T] " + translated2
                        + "\n\n[T] " + translated3,
                captor.getValue().translatedText);
    }

    @Test
    public void execute_returnsFalseAndSkipsUpsert_whenEngineFails() {
        RssItem item = rssItem(LINK, "<p>description</p>");
        when(mMockArticleContentDao.findArticleContentByLink(LINK)).thenReturn(null);
        mFakeEngine.failure = new RuntimeException("engine down");

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, TARGET_LANG)
                .blockingGet();

        assertFalse(result);
        verify(mMockArticleTranslationDao, never())
                .upsertArticleTranslation(any(ArticleTranslation.class));
        verify(mMockLogger).e(anyString(), anyString(), any(Throwable.class));
    }

    @Test
    public void execute_returnsFalse_whenPairUnsupported() {
        RssItem item = rssItem(LINK, "<p>description</p>");
        when(mMockArticleContentDao.findArticleContentByLink(LINK)).thenReturn(null);
        mFakeEngine.unsupportedPairFor = "en-zz";

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, "zz")
                .blockingGet();

        assertFalse(result);
        verify(mMockArticleTranslationDao, never())
                .upsertArticleTranslation(any(ArticleTranslation.class));
    }

    @Test
    public void execute_returnsFalse_withoutDaoInteraction_whenLinkInvalid() {
        RssItem nullLinkItem = rssItem(null, "<p>description</p>");
        assertFalse(mTranslateArticleCmd
                .execute(nullLinkItem, SOURCE_LANG, TARGET_LANG).blockingGet());
        RssItem nonHttpItem = rssItem("mailto:someone@example.com", "<p>description</p>");
        assertFalse(mTranslateArticleCmd
                .execute(nonHttpItem, SOURCE_LANG, TARGET_LANG).blockingGet());
        assertFalse(mTranslateArticleCmd
                .execute(null, SOURCE_LANG, TARGET_LANG).blockingGet());
        verifyNoDaoOrEngineInteraction();
    }

    @Test
    public void execute_returnsFalse_whenLanguageCodesMissing() {
        RssItem item = rssItem(LINK, "<p>description</p>");
        assertFalse(mTranslateArticleCmd
                .execute(item, null, TARGET_LANG).blockingGet());
        assertFalse(mTranslateArticleCmd
                .execute(item, SOURCE_LANG, "  ").blockingGet());
        verifyNoDaoOrEngineInteraction();
    }

    @Test
    public void execute_returnsFalse_whenNoSourceText() {
        RssItem item = rssItem(LINK, null);
        when(mMockArticleContentDao.findArticleContentByLink(LINK)).thenReturn(null);

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, TARGET_LANG)
                .blockingGet();

        assertFalse(result);
        assertTrue(mFakeEngine.requestedChunks.isEmpty());
        verify(mMockArticleTranslationDao, never())
                .upsertArticleTranslation(any(ArticleTranslation.class));
    }

    @Test
    public void execute_returnsFalse_whenSourceHasNoText() {
        RssItem item = rssItem(LINK, "<p>   </p><img src=\"x.png\"/>");
        when(mMockArticleContentDao.findArticleContentByLink(LINK)).thenReturn(null);

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, TARGET_LANG)
                .blockingGet();

        assertFalse(result);
        assertTrue(mFakeEngine.requestedChunks.isEmpty());
        verify(mMockArticleTranslationDao, never())
                .upsertArticleTranslation(any(ArticleTranslation.class));
    }

    @Test
    public void execute_failsClosed_whenConsentNotConfirmed() {
        // defense-in-depth consent gate (audit P2-8): consent is one-tap and
        // permanent; a missing consent must fail BEFORE any source is read or
        // the engine is reached
        RssItem item = rssItem(LINK, "<p>description</p>");
        when(mMockAppSharedPreferences.isTranslateConsentConfirmed()).thenReturn(false);

        Boolean result = mTranslateArticleCmd
                .execute(item, SOURCE_LANG, TARGET_LANG)
                .blockingGet();

        assertFalse(result);
        verify(mMockArticleContentDao, never()).findArticleContentByLink(anyString());
        verify(mMockArticleTranslationDao, never())
                .upsertArticleTranslation(any(ArticleTranslation.class));
        assertTrue(mFakeEngine.requestedChunks.isEmpty());
        verify(mMockLogger).e(anyString(),
                eq("Translation refused: download consent not confirmed"));
    }

    @Test
    public void execute_propagatesUnmeteredNetworkError() {
        // audit P1-2: the metered-network refusal must surface as an error
        // (so the UI can show the Wi-Fi toast), NOT collapse into false
        RssItem item = rssItem(LINK, "<p>description</p>");
        when(mMockArticleContentDao.findArticleContentByLink(LINK)).thenReturn(null);
        mFakeEngine.failure = new UnmeteredNetworkRequiredException(
                "Model download requires an unmetered (Wi-Fi) network");

        mTranslateArticleCmd
                .execute(item, SOURCE_LANG, TARGET_LANG)
                .test()
                .assertError(UnmeteredNetworkRequiredException.class);
        verify(mMockArticleTranslationDao, never())
                .upsertArticleTranslation(any(ArticleTranslation.class));
    }

    @Test
    public void splitIntoChunks_prefersSentenceBoundariesAndRespectsCap() {
        // sentence boundaries every 6 chars: chunk 1/2 fill up to the last
        // boundary before the cap (and end on the period), chunk 3 is the
        // truncated remainder (may end mid-sentence)
        List<String> chunks = TranslateArticleCmd.splitIntoChunks(longParagraph(7000));
        assertEquals(3, chunks.size());
        assertTrue(chunks.get(0).length() <= TranslationEngine.MAX_TRANSLATION_INPUT_CHARS);
        assertTrue(chunks.get(1).length() <= TranslationEngine.MAX_TRANSLATION_INPUT_CHARS);
        assertTrue(chunks.get(2).length() <= TranslationEngine.MAX_TRANSLATION_INPUT_CHARS);
        assertTrue(chunks.get(0).endsWith("."));
        assertTrue(chunks.get(1).endsWith("."));
    }

    @Test
    public void splitIntoChunks_hardSplitsBoundaryLessBlob() {
        // a single 5000-char word: no sentence, no word boundary inside
        StringBuilder blob = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            blob.append("x");
        }
        List<String> chunks = TranslateArticleCmd.splitIntoChunks(blob.toString());
        assertEquals(2, chunks.size());
        assertEquals(TranslationEngine.MAX_TRANSLATION_INPUT_CHARS, chunks.get(0).length());
        assertEquals(5000 - TranslationEngine.MAX_TRANSLATION_INPUT_CHARS,
                chunks.get(1).length());
    }

    @Test
    public void splitIntoChunks_keepsShortParagraphWhole() {
        List<String> chunks = TranslateArticleCmd.splitIntoChunks("Hello world.");
        assertEquals(1, chunks.size());
        assertEquals("Hello world.", chunks.get(0));
    }

    private void verifyNoDaoOrEngineInteraction() {
        verify(mMockArticleContentDao, never()).findArticleContentByLink(anyString());
        verify(mMockArticleTranslationDao, never()).findArticleTranslationByLink(anyString());
        verify(mMockArticleTranslationDao, never())
                .upsertArticleTranslation(any(ArticleTranslation.class));
        assertTrue(mFakeEngine.requestedChunks.isEmpty());
    }
}
