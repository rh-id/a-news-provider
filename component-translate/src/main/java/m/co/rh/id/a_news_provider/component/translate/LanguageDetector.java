package m.co.rh.id.a_news_provider.component.translate;

import io.reactivex.rxjava3.core.Single;

/**
 * Detects the human language of a text block.
 * <p>
 * Implementations must be thread-safe and must run their work on a
 * background executor (returned {@link Single}s must not complete work on the
 * calling thread).
 */
public interface LanguageDetector {

    /**
     * Detects the language of {@code text}.
     *
     * @return a {@link DetectionResult}; for undetermined input the result has
     * a null {@link DetectionResult#getLocale()} with probability 0 and
     * {@code reliable == false} (no error — "unknown" is a normal outcome).
     * @throws IllegalArgumentException when text is null or blank.
     */
    Single<DetectionResult> detect(String text);

    /**
     * Blocking, non-Rx surface of {@link #detect(String)} — same work, same
     * "undetermined is a normal outcome" contract, but the work runs on the
     * CALLING thread.
     * <p>
     * MUST be called from a background/executor thread; blocking (profile
     * N-gram scoring). Callers already on the shared executor call this
     * directly — a nested Rx subscription would queue a pool task behind a
     * blocked pool thread (issue #72 audit P1-1).
     *
     * @return a {@link DetectionResult}; for undetermined input the result
     * has a null {@link DetectionResult#getLocale()} with probability 0 and
     * {@code reliable == false} (no error).
     * @throws IllegalArgumentException when text is null or blank.
     */
    DetectionResult detectSync(String text);
}
