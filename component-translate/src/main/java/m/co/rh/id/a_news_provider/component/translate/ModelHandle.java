package m.co.rh.id.a_news_provider.component.translate;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import m.co.rh.id.a_news_provider.component.translate.model.ModelVariant;

/**
 * A live bergamot model instance opened through {@link NativeBergamot}.
 * <p>
 * Created by {@link TranslationModelManager#obtainModel(String, String)}
 * (blocking, executor thread); lifecycle is owned by the caller —
 * {@link BergamotTranslationEngine} caches open handles per pair+tier and
 * closes them in {@link BergamotTranslationEngine#closeAll()}.
 * <p>
 * {@link #translate(String)} is BLOCKING and must be called from an executor
 * thread. It is safe against concurrent {@link #close()}: the native layer
 * keeps the model alive while a translation on a just-closed handle is still
 * in flight, and a translate on an already-closed handle throws
 * RuntimeException (surfaced as an RxJava error, never a crash).
 */
public final class ModelHandle implements AutoCloseable {

    private final long mNativeHandle;
    private final String mPairKey;
    private final String mArchitecture;
    private final AtomicBoolean mClosed = new AtomicBoolean(false);

    ModelHandle(long nativeHandle, String pairKey, String architecture) {
        mNativeHandle = nativeHandle;
        mPairKey = pairKey;
        mArchitecture = architecture;
    }

    public String getPairKey() {
        return mPairKey;
    }

    public String getArchitecture() {
        return mArchitecture;
    }

    public boolean isClosed() {
        return mClosed.get();
    }

    /**
     * Translates one text block (single paragraph-sized chunk, see
     * {@link BergamotTranslationEngine#MAX_TRANSLATION_INPUT_CHARS}).
     * BLOCKING — executor thread only.
     * <p>
     * The text crosses the JNI bridge as raw UTF-8 bytes (audit P1-3): JNI's
     * modified UTF-8 string codec corrupts supplementary characters (emoji,
     * rare CJK) — the byte[] form carries every UTF-8 sequence through
     * verbatim.
     *
     * @return the translated text (never null; may be empty for empty input).
     * @throws IllegalStateException    when the handle was already closed.
     * @throws RuntimeException         when the native translation fails.
     * @throws IllegalArgumentException when text is null.
     */
    public synchronized String translate(String text) {
        if (mClosed.get()) {
            throw new IllegalStateException("ModelHandle for " + mPairKey + "/" + mArchitecture
                    + " was already closed");
        }
        byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
        byte[] result = NativeBergamot.translate(mNativeHandle, encoded);
        return result == null ? "" : new String(result, StandardCharsets.UTF_8);
    }

    @Override
    public synchronized void close() {
        if (mClosed.compareAndSet(false, true)) {
            NativeBergamot.closeModel(mNativeHandle);
        }
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "ModelHandle{pair=%s, arch=%s, closed=%s}",
                mPairKey, mArchitecture, mClosed.get());
    }

    /**
     * Cache key helper for the engine: {@code <pairKey>|<architecture>}.
     */
    static String cacheKey(String pairKey, String architecture) {
        return pairKey + "|" + architecture;
    }

    /**
     * Factory hook used by {@link TranslationModelManager} (different
     * subpackage) — keeps the raw JNI handle out of the manager's API. Not
     * intended for other callers.
     */
    public static ModelHandle open(String pairKey, ModelVariant variant, String configPath) {
        long handle = NativeBergamot.openModel(configPath);
        if (handle <= 0) {
            throw new IllegalStateException("openModel returned an invalid handle for "
                    + pairKey + "/" + variant.getArchitecture());
        }
        return new ModelHandle(handle, pairKey, variant.getArchitecture());
    }
}
