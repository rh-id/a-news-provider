package m.co.rh.id.a_news_provider.component.translate;

import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;

/**
 * Offline translation facade. Implementations are thread-safe; every Rx
 * method returns RxJava primitives that do their work on a background
 * executor — never subscribe on the main thread. Callers ALREADY running on
 * an executor thread must use the {@code *Sync} methods instead: subscribing
 * to the Rx methods from a task on the same shared pool nests a pool task
 * inside another and starves the worker (issue #72 audit P1-1).
 * <p>
 * v1 scope: DIRECT registry pairs only ({@code en-de}, {@code de-en}, …) —
 * no pivoting (translating en→xx via en may be a later decision).
 */
public interface TranslationEngine {

    /** Hard cap for one translate call — a paragraph-sized text block.
     * Longer inputs must be split by the caller (chunking lives in the
     * app-layer Command in a later stage). */
    int MAX_TRANSLATION_INPUT_CHARS = 3000;

    /**
     * Translates one text block from {@code sourceBcp47} to
     * {@code targetBcp47}. Downloads the model on first use for the pair
     * (see {@link #modelDownloadProgress()}); opens + caches the native model
     * per pair/tier.
     *
     * @param text        non-empty text block, at most
     *                    {@link #MAX_TRANSLATION_INPUT_CHARS} characters.
     * @param sourceBcp47 source language code (BCP-47 or Java legacy —
     *                    normalized internally).
     * @param targetBcp47 target language code (same rules).
     * @return the translated text.
     * @throws IllegalArgumentException (delivered via Single.error) for
     *                                  null/blank text, over-long text, or
     *                                  null/blank language codes.
     * @throws UnsupportedTranslationPairException (via Single.error) when no
     *                                  release-grade direct pair exists.
     * @throws RuntimeException         (via Single.error) for download,
     *                                  integrity or native failures.
     */
    Single<String> translate(String text, String sourceBcp47, String targetBcp47);

    /**
     * Blocking, non-Rx surface of {@link #translate(String, String, String)}
     * — same work, same failure semantics, but the exceptions are THROWN
     * instead of delivered via {@code Single.error}.
     * <p>
     * MUST be called from a background/executor thread (blocking; may
     * download the model and open the native one); never from the main
     * thread, and never nested inside another task submitted to the same
     * shared pool — callers already on the pool call this directly.
     *
     * @param text        non-empty text block, at most
     *                    {@link #MAX_TRANSLATION_INPUT_CHARS} characters.
     * @param sourceBcp47 source language code (BCP-47 or Java legacy —
     *                    normalized internally).
     * @param targetBcp47 target language code (same rules).
     * @return the translated text (never null).
     * @throws IllegalArgumentException            for null/blank text,
     *                                             over-long text, or
     *                                             null/blank language codes.
     * @throws UnsupportedTranslationPairException when no release-grade
     *                                             direct pair exists.
     * @throws RuntimeException                    for download, integrity or
     *                                             native failures.
     */
    String translateSync(String text, String sourceBcp47, String targetBcp47);

    /**
     * True when a release-grade direct pair for the two languages exists in
     * the bundled registry (the model files may still need downloading).
     */
    Single<Boolean> isPairAvailable(String sourceBcp47, String targetBcp47);

    /**
     * Blocking, non-Rx surface of
     * {@link #isPairAvailable(String, String)}.
     * <p>
     * MUST be called from a background/executor thread; blocking (registry
     * lookup — fast, but part of the executor-only contract so callers never
     * depend on the calling thread).
     */
    boolean isPairAvailableSync(String sourceBcp47, String targetBcp47);

    /**
     * 0..100 percent of the current (or last) model download. Completes never;
     * UI consumers dispose/track at page scope.
     */
    Flowable<Integer> modelDownloadProgress();
}
