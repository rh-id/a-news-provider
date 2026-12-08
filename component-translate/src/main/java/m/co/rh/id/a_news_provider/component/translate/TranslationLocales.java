package m.co.rh.id.a_news_provider.component.translate;

import java.util.Locale;

/**
 * Normalizes language codes from the two "foreign" naming schemes into the
 * codes the bundled Mozilla model registry uses.
 * <p>
 * Mappings implemented (everything else passes through lowercased):
 * <ul>
 *   <li>Java/BCP-47 legacy ISO codes → modern: {@code in}→{@code id},
 *       {@code iw}→{@code he}, {@code ji}→{@code yi} (java.util.Locale on
 *       Android still emits the legacy forms for these).</li>
 *   <li>optimaize detector codes → registry: {@code no}→{@code nb}
 *       (optimaize's {@code no} profile is Norwegian Bokmål-dominant and the
 *       registry's {@code nb} pairs are release-grade),
 *       {@code zh-CN}→{@code zh} (registry "zh" = Simplified),
 *       {@code zh-TW}→{@code zh_hant} (registry Traditional).</li>
 * </ul>
 * Registry pair keys use the normalized lowercase codes joined by a dash
 * ({@code en-de}, {@code zh_hant-en}) — see
 * {@link #normalizeToPairCode(String)} and
 * {@link BergamotModelRegistry#pairKey(String, String)}.
 */
public final class TranslationLocales {

    private TranslationLocales() {
    }

    /**
     * Normalizes a user/Java/detector locale code to a registry pair language
     * code. Accepts BCP-47-ish input ({@code en}, {@code zh-CN}, {@code iw},
     * {@code nb_NO}); only the primary subtag is kept (except for the Chinese
     * script cases, where the region/script decides Simplified vs Traditional).
     *
     * @param bcp47OrLegacy non-empty language code
     * @return registry pair code (lowercase), e.g. {@code id}, {@code he},
     * {@code nb}, {@code zh}, {@code zh_hant}
     * @throws IllegalArgumentException for null/blank input
     */
    public static String normalizeToPairCode(String bcp47OrLegacy) {
        if (bcp47OrLegacy == null || bcp47OrLegacy.trim().isEmpty()) {
            throw new IllegalArgumentException("Language code must be non-empty");
        }
        String lower = bcp47OrLegacy.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("zh")) {
            // registry: "zh" = Simplified, "zh_hant" = Traditional
            if (lower.contains("hant") || lower.contains("tw") || lower.contains("hk")
                    || lower.contains("mo")) {
                return "zh_hant";
            }
            return "zh";
        }
        String primary = lower.split("[-_]", 2)[0];
        switch (primary) {
            case "in": // Java legacy Indonesian
                return "id";
            case "iw": // Java legacy Hebrew
                return "he";
            case "ji": // Java legacy Yiddish
                return "yi";
            case "no": // optimaize Norwegian (Bokmål-dominant profile)
                return "nb";
            default:
                return primary;
        }
    }

    /**
     * Convenience for detector results — identical to
     * {@link #normalizeToPairCode(String)} (optimaize reports modern codes
     * like {@code zh-CN} / {@code no}; the legacy mappings are harmless
     * passthroughs for them).
     */
    public static String fromDetectorCode(String optimaizeCode) {
        return normalizeToPairCode(optimaizeCode);
    }
}
