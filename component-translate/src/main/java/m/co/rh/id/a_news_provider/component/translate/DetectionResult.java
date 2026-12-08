package m.co.rh.id.a_news_provider.component.translate;

import java.util.Locale;

/**
 * Outcome of {@link LanguageDetector#detect(String)}.
 * <p>
 * {@link #getLocale()} is already normalized to the registry pair code
 * (see {@link TranslationLocales}): modern codes, optimaize's {@code no}
 * mapped to {@code nb}, {@code zh-CN} → {@code zh}, {@code zh-TW} →
 * {@code zh_hant}. Null locale = language undetermined.
 */
public final class DetectionResult {

    private final String mLocale;
    private final String mRawDetectorCode;
    private final double mProbability;
    private final boolean mReliable;

    DetectionResult(String locale, String rawDetectorCode, double probability, boolean reliable) {
        mLocale = locale;
        mRawDetectorCode = rawDetectorCode;
        mProbability = probability;
        mReliable = reliable;
    }

    /** Normalized registry pair code (e.g. {@code en}, {@code nb},
     * {@code zh_hant}) or null when the language could not be determined. */
    public String getLocale() {
        return mLocale;
    }

    /** Raw detector code as reported by optimaize (e.g. {@code zh-CN}) or
     * null when undetermined. Useful for debugging/metrics. */
    public String getRawDetectorCode() {
        return mRawDetectorCode;
    }

    /** Detection probability, 0.0..1.0. */
    public double getProbability() {
        return mProbability;
    }

    /** Heuristic confidence flag: probability at/above the reliable
     * threshold. Always false when the locale is null. */
    public boolean isReliable() {
        return mReliable;
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "DetectionResult{locale=%s, raw=%s, p=%.3f, reliable=%s}",
                mLocale, mRawDetectorCode, mProbability, mReliable);
    }
}
