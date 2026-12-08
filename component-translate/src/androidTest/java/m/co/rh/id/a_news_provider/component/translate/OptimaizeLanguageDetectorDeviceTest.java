package m.co.rh.id.a_news_provider.component.translate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import m.co.rh.id.alogger.ILogger;

/**
 * On-device guard for the vendored detection profiles: AGP strips dependency
 * JAR resources, so OptimaizeLanguageDetector reads its profiles from this
 * module's own src/main/resources/languages-subset/ (see the README there).
 * If packaging ever stops including them, constructing the detector fails —
 * this test catches that on a real APK.
 */
@RunWith(AndroidJUnit4.class)
public class OptimaizeLanguageDetectorDeviceTest {

    private static ExecutorService directExecutor() {
        return Executors.newSingleThreadExecutor();
    }

    private static ILogger noopLogger() {
        return new ILogger() {
            @Override
            public void setLogLevel(int level) {
            }

            @Override
            public void v(String tag, String message) {
            }

            @Override
            public void v(String tag, String message, Throwable throwable) {
            }

            @Override
            public void d(String tag, String message) {
            }

            @Override
            public void d(String tag, String message, Throwable throwable) {
            }

            @Override
            public void i(String tag, String message) {
            }

            @Override
            public void i(String tag, String message, Throwable throwable) {
            }

            @Override
            public void w(String tag, String message) {
            }

            @Override
            public void w(String tag, String message, Throwable throwable) {
            }

            @Override
            public void e(String tag, String message) {
            }

            @Override
            public void e(String tag, String message, Throwable throwable) {
            }
        };
    }

    @Test
    public void profilesLoadFromApkResources_andDetectEnglish() throws Exception {
        // ctor loads all 53 vendored profiles via classpath resources — fails
        // here (not silently) if AGP stops packaging them
        OptimaizeLanguageDetector detector =
                new OptimaizeLanguageDetector(directExecutor(), noopLogger());
        DetectionResult result = detector
                .detect("Hello, how are you today? The weather is nice and the sun is shining.")
                .blockingGet();
        assertNotNull(result);
        assertEquals("en", result.getLocale());
        assertEquals("en", result.getRawDetectorCode());
        assertTrue(result.getProbability() > 0.5);
        assertTrue(result.isReliable());
    }

    @Test
    public void undeterminedText_yieldsNullLocale_notError() throws Exception {
        OptimaizeLanguageDetector detector =
                new OptimaizeLanguageDetector(directExecutor(), noopLogger());
        // digits/punctuation only — nothing language-like
        DetectionResult result = detector.detect("1234567890 !? ... 42").blockingGet();
        assertNotNull(result);
        assertNull(result.getLocale());
        assertFalse(result.isReliable());
        assertEquals(0.0, result.getProbability(), 0.0001);
    }

    @Test
    public void blankText_yieldsIllegalArgument() throws Exception {
        OptimaizeLanguageDetector detector =
                new OptimaizeLanguageDetector(directExecutor(), noopLogger());
        try {
            detector.detect("   ").blockingGet();
            throw new AssertionError("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ignored
        }
    }
}
