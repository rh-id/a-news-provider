package m.co.rh.id.a_news_provider.component.translate;

import com.optimaize.langdetect.DetectedLanguage;
import com.optimaize.langdetect.LanguageDetectorBuilder;
import com.optimaize.langdetect.i18n.LdLocale;
import com.optimaize.langdetect.ngram.NgramExtractor;
import com.optimaize.langdetect.profiles.LanguageProfile;
import com.optimaize.langdetect.profiles.LanguageProfileReader;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;

import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;
import m.co.rh.id.alogger.ILogger;
import m.co.rh.id.aprovider.Provider;

/**
 * {@link LanguageDetector} backed by optimaize language-detector 0.6.
 * <p>
 * Detection profiles are NOT loaded from the dependency jar — AGP strips
 * dependency-JAR resources from the APK — but from the subset vendored into
 * {@code src/main/resources/languages-subset/} (see the README there; loaded
 * via {@link LanguageProfileReader#read(String, Iterable) read(folder,
 * languages)}, which reads {@code languages-subset/<code>} from the classpath).
 * The separate folder ALSO avoids a java-resource merge clash with the
 * dependency jar's own {@code languages/} entries at APK packaging time.
 * <p>
 * The profile set (53 languages) is the union of all registry pair languages
 * that optimaize also ships — see {@link #PROFILE_LANGUAGES}. The optimaize
 * detector instance is immutable after construction and safe for concurrent
 * detection; work runs on the shared executor via the returned {@link Single}.
 */
public final class OptimaizeLanguageDetector implements LanguageDetector {

    private static final String TAG = "OptimaizeLangDetect";

    /** Classpath folder holding the vendored profiles (distinct from the
     * dependency jar's {@code languages/} to avoid APK resource-merge
     * clashes). */
    public static final String PROFILE_FOLDER = "languages-subset";

    /**
     * The vendored profile subset (must match
     * {@code src/main/resources/languages-subset/} — kept in sync by
     * {@code tools/extract-optimaize-profiles.sh}).
     */
    public static final List<String> PROFILE_LANGUAGES = Collections.unmodifiableList(Arrays.asList(
            "af", "ar", "be", "bg", "bn", "ca", "cs", "da", "de", "el", "en", "es",
            "et", "eu", "fa", "fi", "fr", "gl", "gu", "he", "hi", "hr", "hu", "id",
            "is", "it", "ja", "kn", "ko", "lt", "lv", "ml", "mr", "ms", "nl", "no",
            "pl", "pt", "ro", "ru", "sk", "sl", "sq", "sr", "sv", "ta", "te", "th",
            "tl", "tr", "uk", "ur", "vi"));

    /** Probability at/above which a detection is considered reliable. */
    public static final double RELIABLE_THRESHOLD = 0.80;

    private final ExecutorService mExecutorService;
    private final ILogger mLogger;
    private final com.optimaize.langdetect.LanguageDetector mDetector;

    /**
     * Provider-resolution constructor (project convention for registered
     * components, mirrors {@code RssRequestFactory}/{@code RssFeedParser}):
     * resolves the executor and logger from the provider. Registered lazy in
     * TranslateProviderModule, which wraps the checked {@link IOException}
     * into {@link IllegalStateException} (a missing/unreadable vendored
     * profile set is a permanent packaging defect — see the resources
     * README).
     *
     * @param provider DI provider (executor + logger resolved from it)
     * @throws IOException when the vendored profiles cannot be read from the
     *                     classpath (e.g. not packaged — see the resources
     *                     README)
     */
    public OptimaizeLanguageDetector(Provider provider) throws IOException {
        this(provider.get(ExecutorService.class), provider.get(ILogger.class));
    }

    /**
     * Package-private explicit-deps constructor (tests, same package).
     *
     * @param executorService shared executor the detection runs on
     * @param logger          module logger
     * @throws IOException when the vendored profiles cannot be read from the
     *                     classpath (e.g. not packaged — see the resources
     *                     README)
     */
    OptimaizeLanguageDetector(ExecutorService executorService, ILogger logger)
            throws IOException {
        mExecutorService = executorService;
        mLogger = logger;
        // read(folder, ...) resolves "<folder>/<code>" from the classpath —
        // i.e. the vendored src/main/resources/languages-subset/ files, not
        // the (stripped AND clash-prone) dependency-jar profiles
        List<LanguageProfile> profiles =
                new LanguageProfileReader().read(PROFILE_FOLDER, PROFILE_LANGUAGES);
        mDetector = LanguageDetectorBuilder.create(NgramExtractor.gramLengths(1, 2, 3))
                .withProfiles(profiles)
                .build();
    }

    @Override
    public Single<DetectionResult> detect(String text) {
        return Single.defer(() -> {
            try {
                return Single.just(detectSync(text));
            } catch (IllegalArgumentException e) {
                return Single.error(e);
            }
        }).subscribeOn(Schedulers.from(mExecutorService));
    }

    @Override
    public DetectionResult detectSync(String text) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("Text to detect must be non-empty");
        }
        return detectInternal(text);
    }

    private DetectionResult detectInternal(String text) {
        // guava Optional — optimaize's return type
        com.google.common.base.Optional<LdLocale> detected = mDetector.detect(text);
        if (!detected.isPresent()) {
            mLogger.d(TAG, "Language could not be determined");
            return new DetectionResult(null, null, 0.0, false);
        }
        LdLocale locale = detected.get();
        String rawCode = locale.toString();
        String normalized = TranslationLocales.fromDetectorCode(rawCode);
        double probability = 0.0;
        // the top-1 probability of detect() equals the highest entry of
        // getProbabilities(); fetch it for the confidence surface
        List<DetectedLanguage> probabilities = mDetector.getProbabilities(text);
        for (DetectedLanguage detectedLanguage : probabilities) {
            probability = detectedLanguage.getProbability();
            break; // sorted by probability, best first
        }
        DetectionResult result = new DetectionResult(normalized, rawCode, probability,
                probability >= RELIABLE_THRESHOLD);
        mLogger.d(TAG, "Detected " + result);
        return result;
    }
}
