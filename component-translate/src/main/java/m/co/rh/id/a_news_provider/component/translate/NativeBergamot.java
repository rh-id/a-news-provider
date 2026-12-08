package m.co.rh.id.a_news_provider.component.translate;

/**
 * Raw JNI bridge to the bergamot native engine (libbergamot_jni.so).
 * <p>
 * The native method names in the C++ side
 * (component-translate/native/jni/bergamot_jni.cpp) resolve against THIS class
 * name and package — do not rename or move it without updating the bridge.
 * <p>
 * The library is loaded once in the static initializer; if it is missing or
 * cannot be loaded (e.g. an unsupported ABI), {@link #NATIVE_LIBRARY_AVAILABLE}
 * is false and callers must degrade gracefully — invoking the native methods
 * would throw {@link UnsatisfiedLinkError}. The library only ships
 * arm64-v8a/x86_64 (armeabi-v7a is best-effort), so the flag is the
 * feature-degradation signal for unsupported devices.
 * <p>
 * All methods are blocking and must be called from an executor thread (see
 * {@link BergamotTranslationEngine}); none of them may be called with
 * {@link #NATIVE_LIBRARY_AVAILABLE} == false.
 */
public final class NativeBergamot {

    /**
     * True when libbergamot_jni.so was loaded successfully in this process.
     * Set once in the static initializer; never mutated afterwards.
     */
    public static final boolean NATIVE_LIBRARY_AVAILABLE;

    static {
        boolean available;
        try {
            System.loadLibrary("bergamot_jni");
            available = true;
        } catch (UnsatisfiedLinkError e) {
            available = false;
        }
        NATIVE_LIBRARY_AVAILABLE = available;
    }

    private NativeBergamot() {
    }

    /**
     * Parses the bergamot YAML config at {@code modelConfigPath} and loads the
     * model (vocabs + shortlist; the neural graph loads lazily on first
     * translate). BLOCKING — seconds on first use.
     *
     * @return a positive handle for {@link #translate(long, byte[])} and
     * {@link #closeModel(long)}, or throws RuntimeException on failure.
     * @throws RuntimeException when the config is missing/invalid or the model
     *                          fails to load (message from the C++ side).
     */
    public static native long openModel(String modelConfigPath);

    /**
     * Closes a model opened by {@link #openModel(String)}. Idempotent and
     * never throws; invalid or already-closed handles are ignored.
     */
    public static native void closeModel(long handle);

    /**
     * Translates one text block with the model behind {@code handle}.
     * BLOCKING — must be called from an executor thread.
     * <p>
     * Text crosses the bridge as raw UTF-8 bytes (audit P1-3): JNI's
     * modified UTF-8 string codec corrupts supplementary characters (emoji,
     * rare CJK) — the byte[] form carries every UTF-8 sequence through
     * verbatim, so callers encode/decode with {@link java.nio.charset.StandardCharsets#UTF_8}.
     *
     * @param handle a positive handle from {@link #openModel(String)}
     * @param text   the input text, UTF-8-encoded; never null
     * @return the translated text as UTF-8 bytes, or null on failure
     * (a pending RuntimeException is thrown by the JVM on return in that
     * case — the null sentinel is defensive).
     * @throws IllegalArgumentException for a non-positive handle or null array.
     * @throws RuntimeException         for a stale (closed) handle or any
     *                                  native-side failure.
     */
    public static native byte[] translate(long handle, byte[] text);
}
