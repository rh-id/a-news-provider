package m.co.rh.id.a_news_provider.component.translate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;

import java.io.File;

import com.google.common.util.concurrent.MoreExecutors;

import m.co.rh.id.alogger.ILogger;
import m.co.rh.id.a_news_provider.component.translate.model.BergamotModelRegistry;
import m.co.rh.id.a_news_provider.component.translate.model.ModelFile;
import m.co.rh.id.a_news_provider.component.translate.model.ModelVariant;
import m.co.rh.id.a_news_provider.component.translate.provider.TranslationModelManager;
import m.co.rh.id.aprovider.Provider;

/**
 * JVM unit tests for the pure decision logic of the engine (variant selection,
 * input validation, pair availability) against the bundled registry snapshot.
 * Anything touching the native library is exercised by the device tests.
 */
public class BergamotTranslationEngineTest {

    private static ExecutorService directExecutor() {
        return MoreExecutors.newDirectExecutorService();
    }

    // ------------------------------------------------ variant selection ----

    @Test
    public void resolveVariant_prefersBaseMemoryOverSmallerTiny() {
        List<ModelVariant> variants = new ArrayList<>();
        variants.add(variant("en-de", "tiny", "Release", 10_000_000));
        variants.add(variant("en-de", "base-memory", "Release", 30_000_000));
        ModelVariant resolved = BergamotTranslationEngine.resolveVariant(variants);
        assertEquals("base-memory", resolved.getArchitecture());
    }

    @Test
    public void resolveVariant_prefersReleaseOverNightly() {
        List<ModelVariant> variants = new ArrayList<>();
        variants.add(variant("x-y", "tiny", "Nightly", 1_000));
        variants.add(variant("x-y", "base", "Release", 50_000_000));
        ModelVariant resolved = BergamotTranslationEngine.resolveVariant(variants);
        assertEquals("base", resolved.getArchitecture());
    }

    @Test
    public void resolveVariant_prefersSmallerWithinSameTier() {
        List<ModelVariant> variants = new ArrayList<>();
        variants.add(variant("x-y", "base-memory", "Release", 40_000_000));
        variants.add(variant("x-y", "base-memory", "Release Android", 30_000_000));
        ModelVariant resolved = BergamotTranslationEngine.resolveVariant(variants);
        assertEquals("Release Android", resolved.getReleaseStatus());
        assertEquals(30_000_000, resolved.getModelSizeBytes());
    }

    @Test
    public void resolveVariant_returnsNullWithoutReleaseVariants() {
        List<ModelVariant> variants = new ArrayList<>();
        variants.add(variant("nn-en", "tiny", "Nightly", 12_000_000));
        assertNull(BergamotTranslationEngine.resolveVariant(variants));
        assertNull(BergamotTranslationEngine.resolveVariant(new ArrayList<>()));
    }

    // ------------------------------------------- input validation / pairs ----

    @Test
    public void translate_rejectsBlankTextViaSingleError() {
        // audit P2-3: validation throws surface as Single.error at subscribe
        // time (Single.defer), never at assembly time
        BergamotTranslationEngine engine = newEngine();
        for (String bad : new String[]{null, "", "   "}) {
            engine.translate(bad, "en", "de")
                    .test()
                    .assertFailure(IllegalArgumentException.class);
        }
    }

    @Test
    public void translateSync_throwsOnBlankText() {
        BergamotTranslationEngine engine = newEngine();
        for (String bad : new String[]{null, "", "   "}) {
            try {
                engine.translateSync(bad, "en", "de");
                fail("expected IllegalArgumentException for: " + bad);
            } catch (IllegalArgumentException expected) {
                // ignored
            }
        }
    }

    @Test
    public void translate_rejectsOverLongTextViaSingleError() {
        BergamotTranslationEngine engine = newEngine();
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i <= TranslationEngine.MAX_TRANSLATION_INPUT_CHARS; i++) {
            longText.append('a');
        }
        engine.translate(longText.toString(), "en", "de")
                .test()
                .assertFailure(IllegalArgumentException.class);
    }

    @Test
    public void translateSync_throwsOnOverLongText() {
        BergamotTranslationEngine engine = newEngine();
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i <= TranslationEngine.MAX_TRANSLATION_INPUT_CHARS; i++) {
            longText.append('a');
        }
        try {
            engine.translateSync(longText.toString(), "en", "de");
            fail("expected IllegalArgumentException for over-long text");
        } catch (IllegalArgumentException expected) {
            // ignored
        }
    }

    @Test
    public void translate_atLimit_isAcceptedUpToError() {
        // exactly at the limit must pass VALIDATION (it fails later at the
        // registry/native stage, which needs a device)
        BergamotTranslationEngine engine = newEngine();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < TranslationEngine.MAX_TRANSLATION_INPUT_CHARS; i++) {
            text.append('x');
        }
        try {
            engine.translate(text.toString(), "en", "zz").blockingGet();
            fail("expected UnsupportedTranslationPairException");
        } catch (UnsupportedTranslationPairException expected) {
            // validation passed, pair resolution correctly failed
        }
    }

    @Test
    public void unsupportedPair_yieldsUnsupportedTranslationPairException() {
        BergamotTranslationEngine engine = newEngine();
        try {
            engine.translate("hello", "en", "zz").blockingGet();
            fail("expected UnsupportedTranslationPairException");
        } catch (UnsupportedTranslationPairException expected) {
            // ignored
        }
    }

    @Test
    public void translateSync_throwsUnsupportedPairDirectly() {
        // the Sync surface THROWS instead of delivering via Single.error
        BergamotTranslationEngine engine = newEngine();
        try {
            engine.translateSync("hello", "en", "zz");
            fail("expected UnsupportedTranslationPairException");
        } catch (UnsupportedTranslationPairException expected) {
            // ignored
        }
    }

    @Test
    public void nightlyOnlyPair_isNotAvailable() {
        BergamotTranslationEngine engine = newEngine();
        // nn-en exists in the registry but only as a nightly model
        assertFalse(engine.isPairAvailable("en", "nn").blockingGet());
    }

    @Test
    public void nightlyOnlyPair_isNotAvailableSync() {
        // Sync surface parity with the Rx surface (audit P1-1)
        BergamotTranslationEngine engine = newEngine();
        assertFalse(engine.isPairAvailableSync("en", "nn"));
    }

    @Test
    public void releasePair_isAvailable() {
        BergamotTranslationEngine engine = newEngine();
        assertTrue(engine.isPairAvailable("en", "de").blockingGet());
        // legacy Java locale codes normalize: in -> id
        assertTrue(engine.isPairAvailable("in", "en").blockingGet());
        // optimaize Norwegian normalization: no -> nb
        assertTrue(engine.isPairAvailable("no", "en").blockingGet());
    }

    @Test
    public void releasePair_isAvailableSync() {
        BergamotTranslationEngine engine = newEngine();
        assertTrue(engine.isPairAvailableSync("en", "de"));
        assertTrue(engine.isPairAvailableSync("in", "en"));
        assertTrue(engine.isPairAvailableSync("no", "en"));
    }

    @Test
    public void chineseDirection_isAvailable() {
        BergamotTranslationEngine engine = newEngine();
        assertTrue(engine.isPairAvailable("zh-CN", "en").blockingGet());
    }

    private BergamotTranslationEngine newEngine() {
        // real registry + manager through the public Provider constructors so
        // the engine's subscribeOn(executor) wiring resolves; tests only
        // exercise paths that never touch the native library. Context is
        // mocked to a throwaway folder (no download ever runs here) — the
        // hand-written NoopLogger stays, matching this module's low-mock test
        // style; Provider/Context mocks come from mockito-core.
        Context context = mock(Context.class);
        when(context.getFilesDir()).thenReturn(new File("build/test-models"));
        Provider provider = mock(Provider.class);
        when(provider.getContext()).thenReturn(context);
        when(provider.get(BergamotModelRegistry.class))
                .thenReturn(BergamotModelRegistry.fromBundledSnapshot());
        when(provider.get(ExecutorService.class))
                .thenReturn(MoreExecutors.newDirectExecutorService());
        when(provider.get(ILogger.class)).thenReturn(new NoopLogger());
        TranslationModelManager manager = new TranslationModelManager(provider);
        return new BergamotTranslationEngine(manager,
                BergamotModelRegistry.fromBundledSnapshot());
    }

    /** Hand-written no-op logger (no Mockito in :component-translate tests). */
    private static final class NoopLogger implements ILogger {
        @Override public void setLogLevel(int i) {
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
    }

    private static ModelVariant variant(String pair, String architecture, String status,
                                        long sizeBytes) {
        ModelFile model = new ModelFile();
        model.path = "models/x/model.bin.gz";
        model.uncompressedSize = sizeBytes;
        ModelFile lex = new ModelFile();
        lex.path = "models/x/lex.bin.gz";
        ModelFile vocab = new ModelFile();
        vocab.path = "models/x/vocab.spm.gz";
        return new ModelVariant(pair, architecture, status, model, lex, vocab);
    }
}
