package m.co.rh.id.a_news_provider.app.provider.command;

import android.content.Context;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;
import m.co.rh.id.a_news_provider.R;
import m.co.rh.id.a_news_provider.app.provider.component.notifier.RssChangeNotifier;
import m.co.rh.id.a_news_provider.base.provider.component.dao.ArticleContentDao;
import m.co.rh.id.a_news_provider.base.provider.component.dao.ArticleTranslationDao;
import m.co.rh.id.a_news_provider.base.entity.ArticleContent;
import m.co.rh.id.a_news_provider.base.entity.ArticleTranslation;
import m.co.rh.id.a_news_provider.base.entity.RssItem;
import m.co.rh.id.a_news_provider.base.provider.component.AppSharedPreferences;
import m.co.rh.id.a_news_provider.component.network.ArticleParagraphExtractor;
import m.co.rh.id.a_news_provider.component.translate.TranslationEngine;
import m.co.rh.id.a_news_provider.component.translate.TranslationLocales;
import m.co.rh.id.a_news_provider.component.translate.provider.UnmeteredNetworkRequiredException;
import m.co.rh.id.alogger.ILogger;
import m.co.rh.id.aprovider.Provider;

/**
 * Command to translate an RSS item's article body on-device with the offline
 * bergamot engine and cache the result (issue #72).
 * <p>
 * Flow: validate the item link and the language pair, short-circuit on an
 * already cached translation into the SAME target language (unless forced),
 * assemble the source text (the reader-mode full text from the
 * {@code article_content} cache when present, the feed-provided item
 * description as fallback), flatten the source HTML into plain-text paragraphs
 * with {@link ArticleParagraphExtractor}, split over-long paragraphs into
 * engine-sized chunks ({@link TranslationEngine#MAX_TRANSLATION_INPUT_CHARS}),
 * translate the chunks sequentially via the engine's blocking
 * {@code translateSync} (the command body blocks on each chunk - it already
 * runs on the command executor thread, never the main thread, so the Sync
 * surface is the only correct one: an Rx subscription there would nest a
 * pool task behind a blocked pool thread, see the issue #72 audit P1-1),
 * join the translated chunks with blank lines, upsert
 * the result into the link-keyed {@code article_translation} Room table and
 * emit an {@link RssChangeNotifier#articleTranslationUpdated(String)} event so
 * an open detail page can show the translation.
 * <p>
 * Language contract: BOTH language codes are REQUIRED here. The engine takes
 * a concrete source language (a null/blank code is rejected), so the caller
 * (Stage C UI) supplies the source from the LanguageDetector when the user did
 * not pick one explicitly. Codes may be BCP-47 or Java legacy forms - they are
 * normalized once via {@link TranslationLocales#normalizeToPairCode(String)}
 * and the normalized pair code is what gets cached and cache-compared, so
 * {@code de-DE} and {@code de} hit the same cache row.
 * <p>
 * Never crashes and degrades on devices without the native bergamot library:
 * the engine reports unavailability/pair-unsupported/download failures as
 * errors on its returned Singles ({@code UnsatisfiedLinkError} from the native
 * bridge included), which surface here as a caught Throwable, a logged
 * localized message and a {@code false} result - no upsert, no event.
 * The command is app-scoped (registered lazy in CommandProviderModule), so a
 * popped detail page just misses the event while the translation still lands
 * in the database for the next open.
 */
public class TranslateArticleCmd {
    private static final String TAG = TranslateArticleCmd.class.getName();

    /**
     * Separator between translated chunks in the cached body: chunks map
     * 1:1 to source paragraphs (or sentence-boundary pieces of an over-long
     * paragraph), so blank lines give the detail page the paragraph breaks.
     */
    private static final String CHUNK_SEPARATOR = "\n\n";

    private final Context mAppContext;
    private final ExecutorService mExecutorService;
    private final ArticleContentDao mArticleContentDao;
    private final ArticleTranslationDao mArticleTranslationDao;
    private final TranslationEngine mTranslationEngine;
    private final ArticleParagraphExtractor mParagraphExtractor;
    private final RssChangeNotifier mRssChangeNotifier;
    private final AppSharedPreferences mAppSharedPreferences;
    private final ILogger mLogger;

    public TranslateArticleCmd(Provider provider) {
        mAppContext = provider.getContext().getApplicationContext();
        mExecutorService = provider.get(ExecutorService.class);
        mArticleContentDao = provider.get(ArticleContentDao.class);
        mArticleTranslationDao = provider.get(ArticleTranslationDao.class);
        mTranslationEngine = provider.get(TranslationEngine.class);
        mParagraphExtractor = provider.get(ArticleParagraphExtractor.class);
        mRssChangeNotifier = provider.get(RssChangeNotifier.class);
        mAppSharedPreferences = provider.get(AppSharedPreferences.class);
        mLogger = provider.get(ILogger.class);
    }

    /**
     * Translates the article of the given item into the given target language
     * unless a translation into that language is already cached (the cache
     * path: it only wants the translation to EXIST). A re-translate of cached
     * content needs {@link #executeForce(RssItem, String, String)}.
     *
     * @param rssItem        the item whose article should be translated
     * @param sourceLanguage required source language code (BCP-47 or Java
     *                       legacy; normally from the LanguageDetector) - the
     *                       engine needs a concrete pair
     * @param targetLanguage required target language code (BCP-47 or Java
     *                       legacy)
     * @return Single emitting true when a translation into the target language
     * is (now) available for the link, false on any failure
     */
    public Single<Boolean> execute(RssItem rssItem, String sourceLanguage,
                                   String targetLanguage) {
        return execute(rssItem, sourceLanguage, targetLanguage, false);
    }

    /**
     * Translates the article of the given item into the given target language
     * ALWAYS (the manual re-translate action), even when a translation into
     * that language is already cached - the translation refreshes the cached
     * row.
     *
     * @param rssItem        the item whose article should be re-translated
     * @param sourceLanguage required source language code (see
     *                       {@link #execute(RssItem, String, String)})
     * @param targetLanguage required target language code
     * @return Single emitting true when a translation into the target language
     * is (now) available for the link, false on any failure
     */
    public Single<Boolean> executeForce(RssItem rssItem, String sourceLanguage,
                                        String targetLanguage) {
        return execute(rssItem, sourceLanguage, targetLanguage, true);
    }

    private Single<Boolean> execute(RssItem rssItem, String sourceLanguage,
                                    String targetLanguage, boolean force) {
        return Single.fromCallable(() ->
                        executeInternal(rssItem, sourceLanguage, targetLanguage, force))
                .subscribeOn(Schedulers.from(mExecutorService));
    }

    /**
     * The command body, run on the executor thread (never the main thread:
     * the engine call blocks per chunk and the Room writes are synchronous).
     * <p>
     * Failure contract: every failure degrades to {@code false} EXCEPT
     * {@link UnmeteredNetworkRequiredException}, which is rethrown so it
     * surfaces as {@code Single.error} and the UI can show the Wi-Fi
     * guidance toast instead of the generic failure one (audit P1-2).
     */
    private Boolean executeInternal(RssItem rssItem, String sourceLanguage,
                                    String targetLanguage, boolean force) {
        String link = rssItem != null ? rssItem.link : null;
        if (!hasValidLink(link)) {
            mLogger.d(TAG, "Translation failed: invalid url");
            return false;
        }
        if (!isValidLanguageCode(sourceLanguage) || !isValidLanguageCode(targetLanguage)) {
            mLogger.d(TAG, "Translation failed: missing language code");
            return false;
        }
        // defense-in-depth consent gate (audit P2-8): the UI asks for the
        // one-shot consent BEFORE starting any translation, so this should
        // always hold; a false here means a caller bypassed the dialog -
        // consent is one-tap and permanent once given, so fail closed
        if (!mAppSharedPreferences.isTranslateConsentConfirmed()) {
            mLogger.e(TAG, "Translation refused: download consent not confirmed");
            return false;
        }
        // normalized once here: the cache compare, the engine call and the
        // stored row all use the same pair code, so "de-DE" and "de" share rows
        String sourcePairCode = TranslationLocales.normalizeToPairCode(sourceLanguage);
        String targetPairCode = TranslationLocales.normalizeToPairCode(targetLanguage);
        try {
            if (!force) {
                ArticleTranslation cachedTranslation =
                        mArticleTranslationDao.findArticleTranslationByLink(link);
                if (cachedTranslation != null
                        && targetPairCode.equals(cachedTranslation.targetLanguage)
                        && cachedTranslation.translatedText != null
                        && !cachedTranslation.translatedText.isEmpty()) {
                    return true;
                }
            }
            String sourceHtml = resolveSourceHtml(link, rssItem);
            if (sourceHtml == null) {
                mLogger.d(TAG, "Translation failed: no source text for " + link);
                return false;
            }
            List<String> paragraphs = mParagraphExtractor.extractParagraphs(sourceHtml);
            if (paragraphs.isEmpty()) {
                mLogger.d(TAG, "Translation failed: no paragraphs extracted for " + link);
                return false;
            }
            String translatedText = translateParagraphs(paragraphs,
                    sourcePairCode, targetPairCode);
            if (translatedText.isEmpty()) {
                mLogger.d(TAG, "Translation failed: engine produced no text for " + link);
                return false;
            }
            mArticleTranslationDao.upsertArticleTranslation(new ArticleTranslation(link,
                    targetPairCode, translatedText, new Date().getTime()));
            mRssChangeNotifier.articleTranslationUpdated(link);
            return true;
        } catch (UnmeteredNetworkRequiredException e) {
            // propagate distinctly: the UI shows the unmetered-network
            // guidance instead of the generic failure toast (audit P1-2)
            throw e;
        } catch (Throwable throwable) {
            // covers UnsupportedTranslationPairException, download/native
            // failures and UnsatisfiedLinkError on devices without the
            // bergamot library (the engine reports all of them as errors)
            mLogger.e(TAG, mAppContext.getString(R.string.translation_failed),
                    throwable);
            return false;
        }
    }

    /**
     * Assembles the source HTML to translate: the reader-mode full text from
     * the article_content cache when the item was fetched before (the
     * preferred, complete body), otherwise the feed-provided item description
     * (which may be a summary, or null when the feed omits it).
     *
     * @param link   the validated item link
     * @param rssItem the item carrying the description fallback
     * @return the source HTML, or null when neither source has any text
     */
    @Nullable
    private String resolveSourceHtml(String link, RssItem rssItem) {
        ArticleContent cachedContent = mArticleContentDao.findArticleContentByLink(link);
        if (cachedContent != null
                && cachedContent.content != null
                && !cachedContent.content.isEmpty()) {
            return cachedContent.content;
        }
        if (rssItem.description != null && !rssItem.description.trim().isEmpty()) {
            return rssItem.description;
        }
        return null;
    }

    /**
     * Translates every paragraph sequentially (in-flight order preserved:
     * each chunk is awaited before the next is requested, and the engine
     * serializes native calls anyway), splitting over-long paragraphs into
     * engine-sized chunks first, and joins the translated chunks with blank
     * lines. Calls the engine's BLOCKING {@link TranslationEngine#translateSync}
     * directly — this body already runs on an executor thread, so a nested
     * Rx subscription (the old {@code translate(...).blockingGet()}) would
     * queue a pool task behind a blocked pool thread (audit P1-1). Throws
     * whatever the engine throws - the caller's catch-all turns any failure
     * into a logged {@code false} with NO upsert, so a half-translated
     * article is never cached.
     *
     * @param paragraphs     the plain-text source paragraphs
     * @param sourcePairCode normalized source pair code
     * @param targetPairCode normalized target pair code
     * @return the joined translated body (empty string when the engine
     * returned no usable text at all)
     */
    private String translateParagraphs(List<String> paragraphs, String sourcePairCode,
                                       String targetPairCode) {
        StringBuilder joined = new StringBuilder();
        for (String paragraph : paragraphs) {
            for (String chunk : splitIntoChunks(paragraph)) {
                String translatedChunk = mTranslationEngine
                        .translateSync(chunk, sourcePairCode, targetPairCode);
                if (translatedChunk != null && !translatedChunk.trim().isEmpty()) {
                    if (joined.length() > 0) {
                        joined.append(CHUNK_SEPARATOR);
                    }
                    joined.append(translatedChunk.trim());
                }
            }
        }
        return joined.toString();
    }

    /**
     * Splits one source paragraph into chunks of at most
     * {@link TranslationEngine#MAX_TRANSLATION_INPUT_CHARS} characters,
     * preferring sentence boundaries (a {@code . ! ?} followed by whitespace),
     * then word boundaries (never splits mid-word), and hard-splitting at the
     * cap only when a single "sentence" carries neither (a giant URL/code
     * blob). Package-private for unit testing.
     *
     * @param paragraph one source paragraph, never null or empty
     * @return the ordered chunks, each trimmed and non-empty
     */
    static List<String> splitIntoChunks(String paragraph) {
        ArrayList<String> chunks = new ArrayList<>();
        int maxChars = TranslationEngine.MAX_TRANSLATION_INPUT_CHARS;
        int length = paragraph.length();
        int start = 0;
        while (start < length) {
            if (length - start <= maxChars) {
                addChunkIfText(chunks, paragraph.substring(start));
                break;
            }
            int hardLimit = start + maxChars;
            int end = findSentenceBoundary(paragraph, hardLimit, start);
            if (end <= start) {
                end = findWordBoundary(paragraph, hardLimit, start);
            }
            if (end <= start) {
                // one over-long sentence/word with no boundary at all
                end = hardLimit;
            }
            addChunkIfText(chunks, paragraph.substring(start, end));
            start = end;
        }
        return chunks;
    }

    /**
     * Finds the position just after the last sentence-ending punctuation
     * ({@code . ! ?} followed by whitespace) within the chunk window. The
     * boundary sits BETWEEN the punctuation and its whitespace, so the chunk
     * always ends on the punctuation itself and never exceeds the window:
     * {@code end <= hardLimit} holds for every match.
     *
     * @return the exclusive chunk end (right after the punctuation), or
     * {@code <= start} when the window has no sentence boundary
     */
    private static int findSentenceBoundary(String paragraph, int hardLimit, int start) {
        for (int i = hardLimit - 1; i > start; i--) {
            char c = paragraph.charAt(i);
            if (c == '.' || c == '!' || c == '?') {
                int afterPunctuation = i + 1;
                if (afterPunctuation < paragraph.length()
                        && Character.isWhitespace(paragraph.charAt(afterPunctuation))) {
                    return afterPunctuation;
                }
            }
        }
        return start - 1;
    }

    /**
     * Finds the last whitespace within the chunk window so a chunk never ends
     * mid-word.
     *
     * @return the exclusive chunk end (at the whitespace), or {@code <= start}
     * when the window has no whitespace at all
     */
    private static int findWordBoundary(String paragraph, int hardLimit, int start) {
        for (int i = hardLimit; i > start; i--) {
            if (Character.isWhitespace(paragraph.charAt(i - 1))) {
                return i;
            }
        }
        return start - 1;
    }

    /**
     * Adds a chunk unless it is empty/whitespace (trailing-space remainders
     * after a boundary split); no source text is skipped - only the trimmed
     * whitespace edges are dropped.
     */
    private static void addChunkIfText(List<String> chunks, String chunk) {
        String trimmed = chunk.trim();
        if (!trimmed.isEmpty()) {
            chunks.add(trimmed);
        }
    }

    /**
     * A language code is usable when it is non-empty - the engine normalizes
     * and validates the pair itself.
     *
     * @param languageCode the code, may be null
     * @return true when non-blank
     */
    private static boolean isValidLanguageCode(@Nullable String languageCode) {
        return languageCode != null && !languageCode.trim().isEmpty();
    }

    /**
     * A link is translatable when it is a non-empty http(s) URL - the same
     * scheme guard FetchArticleContentCmd applies (mailto:, market: and
     * relative links have no article page to translate from).
     *
     * @param link the item link, may be null
     * @return true when the link is a usable http(s) URL
     */
    private static boolean hasValidLink(@Nullable String link) {
        if (link == null || link.trim().isEmpty()) {
            return false;
        }
        String lowerCaseLink = link.trim().toLowerCase(Locale.US);
        return lowerCaseLink.startsWith("http://")
                || lowerCaseLink.startsWith("https://");
    }
}
