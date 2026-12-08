package m.co.rh.id.a_news_provider.app.util;

import java.util.Locale;

/**
 * Pure decision table resolving the target language of an on-device article
 * translation offer (issue #72 Stage C), given the detected article language
 * and the device UI locale. Deliberately static with no dependencies - the
 * same deliberately-pure precedent as {@link NotificationPermissionPolicy} and
 * {@link OpenLinkPolicy} - so the whole matrix is unit-testable on the JVM
 * while the page only feeds it the two {@code isPairAvailable} answers.
 * <p>
 * Decision matrix (codes are registry pair codes, already normalized via
 * {@code TranslationLocales.normalizeToPairCode}):
 * <ol>
 * <li>detected undetermined (null) → no offer: detection never decides to
 * translate, it only decides whether to offer (nothing is ever auto
 * translated).</li>
 * <li>detected == UI → no offer: the article is already in the language the
 * user reads.</li>
 * <li>pair(detected → UI) available → target = UI locale: translate into the
 * language the user reads (the common case, e.g. en → et).</li>
 * <li>no pair to the UI locale, detected ≠ en, pair(detected → en) available →
 * target = en: the bundled registry is hub-shaped (every source has X → en),
 * so the English fallback covers the X → Y holes between two non-English
 * locales.</li>
 * <li>detected == en and no pair(en → UI) → no offer: the English fallback is
 * degenerate for an English article (en → en), and without an en → UI pair
 * there is simply no direction to offer; the banner stays hidden instead of
 * promising a translation the engine cannot produce.</li>
 * <li>anything else (no pair at all) → no offer.</li>
 * </ol>
 */
public final class TargetLanguagePolicy {

    /**
     * The hub language of the bundled model registry: every registry pair is
     * either X → en or en → X.
     */
    public static final String ENGLISH_PAIR_CODE = "en";

    private TargetLanguagePolicy() {
    }

    /**
     * Resolves the translation target for the given detected language and UI
     * locale.
     *
     * @param detectedPairCode  the detected article language (normalized pair
     *                          code) or null when the language is undetermined
     * @param uiPairCode        the device UI locale (normalized pair code),
     *                          never blank in practice
     * @param pairToUiAvailable result of
     *                          {@code engine.isPairAvailable(detected, ui)}
     * @param pairToEnAvailable result of
     *                          {@code engine.isPairAvailable(detected, en)}
     * @return the target pair code to offer, or null when NO offer should be
     * shown (undetermined/same-language input, or no available direction)
     */
    public static String resolveTarget(String detectedPairCode, String uiPairCode,
                                       boolean pairToUiAvailable,
                                       boolean pairToEnAvailable) {
        if (detectedPairCode == null || detectedPairCode.trim().isEmpty()) {
            return null;
        }
        if (uiPairCode == null || uiPairCode.trim().isEmpty()) {
            return null;
        }
        if (detectedPairCode.equals(uiPairCode)) {
            return null;
        }
        if (pairToUiAvailable) {
            return uiPairCode;
        }
        // the en fallback only applies to a NON-English article: for
        // detected == en it would resolve to the degenerate en → en pair
        if (!ENGLISH_PAIR_CODE.equals(detectedPairCode) && pairToEnAvailable) {
            return ENGLISH_PAIR_CODE;
        }
        return null;
    }

    /**
     * Builds the {@link Locale} used to render a registry pair code as a
     * human-readable language name (the banner's "Translate from X" label
     * calls {@code Locale#getDisplayName(uiLocale)} on it).
     *
     * @param pairCode a normalized registry pair code (e.g. {@code en},
     *                 {@code zh_hant}) - null-safe, falls back to the default
     *                 locale
     * @return the display locale for the code
     */
    public static Locale toDisplayLocale(String pairCode) {
        if (pairCode == null || pairCode.trim().isEmpty()) {
            return Locale.getDefault();
        }
        // registry codes are lowercase with "_" joining the script subtag of
        // the Traditional/Simplified Chinese entries (zh_hant): rebuild a
        // BCP-47 tag for them so the display name carries the script variant
        if (pairCode.startsWith("zh_")) {
            String script = pairCode.substring("zh_".length());
            if (!script.isEmpty()) {
                return Locale.forLanguageTag("zh-" + script);
            }
            return new Locale("zh");
        }
        return new Locale(pairCode);
    }
}
