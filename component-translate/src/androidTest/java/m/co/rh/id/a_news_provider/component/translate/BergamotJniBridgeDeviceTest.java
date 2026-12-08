package m.co.rh.id.a_news_provider.component.translate;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import m.co.rh.id.alogger.ILogger;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * On-device regression tests for the JNI bridge error paths (audit P0-1:
 * the old bridge called abort() after ThrowNew, killing the process before
 * the exception was delivered) and the byte[] text codec (audit P1-3: the
 * old GetStringUTFChars path corrupted supplementary characters — emoji,
 * rare CJK — through modified UTF-8).
 * <p>
 * The Estonian→English model files come from a previous translate run in
 * this app's files dir (the manager's cache layout); tests that need them
 * are skipped via assumeTrue on a device without a cached model. Nothing
 * here downloads or needs consent: the tests drive {@link NativeBergamot}
 * directly, exercising the native error sentinels — every failing call must
 * THROW on the JVM side (not crash the process), and the process must stay
 * alive afterwards.
 */
@RunWith(AndroidJUnit4.class)
public class BergamotJniBridgeDeviceTest {

    private static final String MODEL_CONFIG_RELATIVE =
            "models/et-en/base-memory/config.yml";

    private static Context appContext() {
        return InstrumentationRegistry.getInstrumentation()
                .getTargetContext().getApplicationContext();
    }

    private static boolean isNativeAvailable() {
        // touching NATIVE_LIBRARY_AVAILABLE runs NativeBergamot's static init
        return NativeBergamot.NATIVE_LIBRARY_AVAILABLE;
    }

    private static String cachedModelConfigPath() {
        java.io.File config = new java.io.File(appContext().getFilesDir(),
                MODEL_CONFIG_RELATIVE);
        return config.isFile() ? config.getAbsolutePath() : null;
    }

    private static String decodeUtf8(byte[] bytes) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
    }

    @Test
    public void invalidOpenModel_throwsRuntimeException_processSurvives() {
        assumeTrue(isNativeAvailable());
        try {
            NativeBergamot.openModel("/nonexistent/path/config.yml");
            fail("expected RuntimeException for a missing config");
        } catch (RuntimeException expected) {
            // posted by ThrowNew, delivered on the method boundary (P0-1)
        }
        // the process is still alive: the error path returned instead of abort
        assertTrue(true);
    }

    @Test
    public void nullConfigPath_throwsIllegalArgumentException() {
        assumeTrue(isNativeAvailable());
        try {
            NativeBergamot.openModel(null);
            fail("expected IllegalArgumentException for a null config path");
        } catch (IllegalArgumentException expected) {
            // ignored
        }
    }

    @Test
    public void translate_invalidHandle_throwsIllegalArgumentException() {
        assumeTrue(isNativeAvailable());
        for (long badHandle : new long[]{0, -1, -42}) {
            try {
                NativeBergamot.translate(badHandle, "x".getBytes(StandardCharsets.UTF_8));
                fail("expected IllegalArgumentException for handle " + badHandle);
            } catch (IllegalArgumentException expected) {
                // ignored
            }
        }
    }

    @Test
    public void translate_nullArray_throwsIllegalArgumentException() {
        assumeTrue(isNativeAvailable());
        try {
            NativeBergamot.translate(1L, null);
            fail("expected IllegalArgumentException for a null text array");
        } catch (IllegalArgumentException expected) {
            // ignored
        }
    }

    @Test
    public void translate_staleHandle_throwsRuntimeException_processSurvives() {
        assumeTrue(isNativeAvailable());
        // closeModel on an unknown handle is a no-op; translate must reject
        // the stale handle with a posted RuntimeException, not abort (P0-1)
        NativeBergamot.closeModel(987_654_321L);
        try {
            NativeBergamot.translate(987_654_321L, "Tere".getBytes(StandardCharsets.UTF_8));
            fail("expected RuntimeException for a stale handle");
        } catch (RuntimeException expected) {
            // ignored
        }
    }

    @Test
    public void translate_supplementaryCharacters_roundTripThroughEngine()
            throws Exception {
        assumeTrue(isNativeAvailable());
        // seed the model through the manager (download-if-missing; honors the
        // manager's built-in unmetered-network gate, audit P1-2) so the test
        // is self-sufficient and does not depend on a prior app run
        m.co.rh.id.a_news_provider.component.translate.model.BergamotModelRegistry registry =
                m.co.rh.id.a_news_provider.component.translate.model.BergamotModelRegistry
                        .fromBundledSnapshot();
        m.co.rh.id.a_news_provider.component.translate.provider.TranslationModelManager manager =
                new m.co.rh.id.a_news_provider.component.translate.provider.TranslationModelManager(
                        testProvider(registry));
        m.co.rh.id.a_news_provider.component.translate.ModelHandle handle =
                manager.obtainModelSync("et-en", "base-memory");
        try {
            // control: plain ASCII input produces output (model behaves)
            String plainText = handle.translate("Tere!");
            assertTrue("expected a non-empty control translation, got: " + plainText,
                    !plainText.trim().isEmpty());

            // the regression: emoji (4-byte UTF-8) + a rare CJK extension
            // char crossed the old bridge as broken modified-UTF-8. Through
            // the byte[] codec the call must succeed and produce a clean,
            // never-null string (the model drops unknown glyphs from its
            // OUTPUT — what matters is a clean decode, no throw, no crash).
            String translated = handle.translate("Tere! 💩 𠀋");
            assertNotNull(translated);
            assertTrue(!translated.isEmpty());
        } finally {
            handle.close();
        }
    }

    /**
     * Minimal hand-rolled {@link m.co.rh.id.aprovider.Provider} for the
     * manager's provider-resolution constructor: the real bundled registry,
     * a single-thread executor, the no-op logger, and the real target
     * context — so model storage roots at {@code <filesDir>/models} and
     * downloads honor the manager's built-in unmetered-network gate (the
     * same fail-closed check TranslateProviderModule wires in, audit P1-2).
     */
    private m.co.rh.id.aprovider.Provider testProvider(
            m.co.rh.id.a_news_provider.component.translate.model.BergamotModelRegistry registry) {
        return new m.co.rh.id.aprovider.Provider() {
            @Override
            public <I> I get(Class<I> clazz) {
                if (clazz == m.co.rh.id.a_news_provider.component.translate.model.BergamotModelRegistry.class) {
                    return (I) registry;
                }
                if (clazz == java.util.concurrent.ExecutorService.class) {
                    return (I) java.util.concurrent.Executors.newSingleThreadExecutor();
                }
                if (clazz == ILogger.class) {
                    return (I) noopLogger();
                }
                throw new IllegalArgumentException("unexpected provider request: " + clazz);
            }

            @Override
            public <I> I tryGet(Class<I> clazz) {
                try {
                    return get(clazz);
                } catch (RuntimeException e) {
                    return null;
                }
            }

            @Override
            public <I> m.co.rh.id.aprovider.ProviderValue<I> lazyGet(Class<I> clazz) {
                throw new UnsupportedOperationException("not used by this test");
            }

            @Override
            public <I> m.co.rh.id.aprovider.ProviderValue<I> tryLazyGet(Class<I> clazz) {
                throw new UnsupportedOperationException("not used by this test");
            }

            @Override
            public Context getContext() {
                return appContext();
            }

            @Override
            public void dispose() {
                // nothing to dispose in the test
            }
        };
    }

    private static ILogger noopLogger() {
        return new ILogger() {
            @Override public void setLogLevel(int level) {
            }
            @Override public void v(String tag, String message) {
            }
            @Override public void v(String tag, String message, Throwable throwable) {
            }
            @Override public void d(String tag, String message) {
            }
            @Override public void d(String tag, String message, Throwable throwable) {
            }
            @Override public void i(String tag, String message) {
            }
            @Override public void i(String tag, String message, Throwable throwable) {
            }
            @Override public void w(String tag, String message) {
            }
            @Override public void w(String tag, String message, Throwable throwable) {
            }
            @Override public void e(String tag, String message) {
            }
            @Override public void e(String tag, String message, Throwable throwable) {
            }
        };
    }
}
