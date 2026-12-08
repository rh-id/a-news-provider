package m.co.rh.id.a_news_provider.component.translate;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;
import m.co.rh.id.a_news_provider.component.translate.model.BergamotModelRegistry;
import m.co.rh.id.a_news_provider.component.translate.model.ModelVariant;
import m.co.rh.id.a_news_provider.component.translate.provider.TranslationModelManager;
import m.co.rh.id.aprovider.Provider;

/**
 * {@link TranslationEngine} over the bundled bergamot stack: registry →
 * release-grade variant selection → {@link TranslationModelManager}
 * (download/verify/config) → cached native {@link ModelHandle} per pair+tier
 * → blocking native translate on the shared executor.
 * <p>
 * Lifecycle: app-scoped singleton (registered lazy in
 * TranslateProviderModule). At most {@link #MAX_OPEN_MODELS} handles stay
 * open, evicting the least-recently-used one when a new pair/tier is opened
 * (a model is seconds of RAM — the cap bounds worst-case memory while repeat
 * translations of the same pair still skip model loading);
 * {@link #closeAll()} releases them all (safe to call on app shutdown;
 * handles reopen transparently afterwards).
 * <p>
 * Threading contract (issue #72 audit P1-1): every method has ONE
 * implementation path — the blocking {@code *Sync} core, which MUST be
 * called from a background/executor thread. The Rx methods are thin
 * adapters ({@code Single.defer} + {@code subscribeOn} on the shared
 * executor) for main-thread callers; code already running on the shared
 * pool MUST call the Sync methods directly — a nested Rx subscription would
 * queue a pool task behind a blocked pool thread.
 * <p>
 * Tier policy (per spike/issue #72): among release-grade variants pick
 * {@code base-memory} first (quality/size sweet spot), then {@code tiny},
 * then {@code base}; ties broken by smaller model size. Pairs with only
 * nightly models are NOT translated and {@link #isPairAvailableSync(String,
 * String)} reports false for them.
 */
public final class BergamotTranslationEngine implements TranslationEngine {

    private static final String TAG = "BergamotTranslateEngine";

    /**
     * Max concurrently open native model handles; the least-recently-used
     * one is closed when another pair/tier is opened (audit P2-1).
     * <p>
     * Worst-case native memory at 3 open models:
     * 3 x (model weights ~30–90 MB decompressed + up to 128 MB marian
     * workspace per model) ~= 330–650 MB. That is acceptable: the cap is
     * only reached when a session actively alternates three distinct
     * language pairs (each eviction closes a whole model, and a closed
     * model is lazily reopened on next use), translation is a
     * user-initiated foreground action, and a hard LRU bound keeps the
     * worst case predictable. The spike-era 2 (~220–440 MB worst case) was
     * conservative — chosen before the access pattern was known; 3 matches
     * the practical session shape (the offer resolves to the UI locale or
     * en, so reading a multilingual feed touches ~3 pairs: source→UI,
     * source→en, and one repeated pair) without throwing away a loaded
     * model (a reload costs seconds of disk + decompress per third
     * article).
     */
    private static final int MAX_OPEN_MODELS = 3;

    private final TranslationModelManager mModelManager;
    private final BergamotModelRegistry mRegistry;

    /** Open native handles, key {@code <pairKey>|<architecture>} (see
     * ModelHandle.cacheKey), capped at {@link #MAX_OPEN_MODELS} with LRU
     * eviction. Instance state — never static (project convention). */
    private final LruHandleCache mHandleCache =
            new LruHandleCache(MAX_OPEN_MODELS, ModelHandle::close);

    /**
     * Provider-resolution constructor (project convention for registered
     * components, mirrors {@code RssRequestFactory}/{@code RssFeedParser}):
     * resolves the model manager and registry from the provider. Registered
     * lazy in TranslateProviderModule; the explicit-deps constructor below
     * stays package-private as the test seam.
     */
    public BergamotTranslationEngine(Provider provider) {
        this(provider.get(TranslationModelManager.class),
                provider.get(BergamotModelRegistry.class));
    }

    /** Package-private explicit-deps constructor (tests, same package). */
    BergamotTranslationEngine(TranslationModelManager modelManager,
                              BergamotModelRegistry registry) {
        mModelManager = modelManager;
        mRegistry = registry;
    }

    @Override
    public Single<String> translate(String text, String sourceBcp47, String targetBcp47) {
        // defer so assembly-time throws (validation, unsupported pair)
        // surface as Single.error per the interface contract (audit P2-3)
        return Single.defer(() -> Single.fromCallable(
                        () -> translateSync(text, sourceBcp47, targetBcp47)))
                .subscribeOn(Schedulers.from(mModelManager.executor()));
    }

    @Override
    public String translateSync(String text, String sourceBcp47, String targetBcp47) {
        validateText(text);
        String source = TranslationLocales.normalizeToPairCode(sourceBcp47);
        String target = TranslationLocales.normalizeToPairCode(targetBcp47);
        String pairKey = BergamotModelRegistry.pairKey(source, target);
        ModelVariant variant = resolveVariant(mRegistry.getVariants(pairKey));
        if (variant == null) {
            throw new UnsupportedTranslationPairException(
                    "No release-grade translation pair for " + pairKey);
        }
        try {
            ModelHandle handle = obtainHandle(pairKey, variant);
            return handle.translate(text);
        } catch (IOException e) {
            // the interface contract surfaces download/integrity failures as
            // RuntimeException (UnmeteredNetworkRequiredException passes
            // through untouched — it is already a RuntimeException)
            throw new RuntimeException("Model preparation failed for " + pairKey, e);
        }
    }

    @Override
    public Single<Boolean> isPairAvailable(String sourceBcp47, String targetBcp47) {
        return Single.defer(() -> Single.fromCallable(
                        () -> isPairAvailableSync(sourceBcp47, targetBcp47)))
                .subscribeOn(Schedulers.from(mModelManager.executor()));
    }

    @Override
    public boolean isPairAvailableSync(String sourceBcp47, String targetBcp47) {
        String source = TranslationLocales.normalizeToPairCode(sourceBcp47);
        String target = TranslationLocales.normalizeToPairCode(targetBcp47);
        String pairKey = BergamotModelRegistry.pairKey(source, target);
        return resolveVariant(mRegistry.getVariants(pairKey)) != null;
    }

    @Override
    public Flowable<Integer> modelDownloadProgress() {
        return mModelManager.downloadProgress();
    }

    /**
     * Closes every open native handle and clears the cache. Safe to call
     * multiple times; next translate reopens models transparently.
     */
    public void closeAll() {
        mHandleCache.closeAll();
    }

    /**
     * Returns the cached handle for the pair/tier, opening (and possibly
     * downloading) it on first use and evicting the least-recently-used
     * handle when {@link #MAX_OPEN_MODELS} would be exceeded (audit P2-1).
     * The just-used handle is always touched (LRU = last USED, not last
     * opened).
     */
    private ModelHandle obtainHandle(String pairKey, ModelVariant variant) throws IOException {
        String cacheKey = ModelHandle.cacheKey(pairKey, variant.getArchitecture());
        ModelHandle cached = mHandleCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        ModelHandle created = mModelManager
                .obtainModelSync(pairKey, variant.getArchitecture());
        mHandleCache.put(cacheKey, created);
        return created;
    }

    private static void validateText(String text) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("Text to translate must be non-empty");
        }
        if (text.length() > MAX_TRANSLATION_INPUT_CHARS) {
            throw new IllegalArgumentException("Text exceeds "
                    + MAX_TRANSLATION_INPUT_CHARS
                    + " chars; split it into blocks before translating");
        }
    }

    /**
     * Variant selection: release-grade only; base-memory before tiny before
     * base; then smaller model size. Null when nothing qualifies.
     * Package-private static for unit testing.
     */
    static ModelVariant resolveVariant(List<ModelVariant> variants) {
        ModelVariant best = null;
        for (ModelVariant variant : variants) {
            if (!variant.isRelease()) {
                continue;
            }
            if (best == null || VARIANT_PREFERENCE.compare(variant, best) < 0) {
                best = variant;
            }
        }
        return best;
    }

    private static final Comparator<ModelVariant> VARIANT_PREFERENCE =
            Comparator.comparingInt(ModelVariant::architectureRank)
                    .thenComparingLong(ModelVariant::getModelSizeBytes);

    @Override
    public String toString() {
        return String.format(Locale.US, "BergamotTranslationEngine{openHandles=%d}",
                mHandleCache.size());
    }
}
