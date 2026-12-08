package m.co.rh.id.a_news_provider.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Locale;

/**
 * JVM unit tests for the translation target-language decision matrix
 * (issue #72 Stage C): given the detected article language, the UI locale and
 * the two pair-availability answers, resolveTarget must offer exactly the
 * sensible direction and hide the banner in every dead-end case.
 */
public class TargetLanguagePolicyTest {

    // ---- no offer cases ----------------------------------------------------

    @Test
    public void undeterminedLocaleOffersNothing() {
        assertNull(TargetLanguagePolicy.resolveTarget(null, "en", true, true));
        assertNull(TargetLanguagePolicy.resolveTarget("", "en", true, true));
        assertNull(TargetLanguagePolicy.resolveTarget("   ", "en", true, true));
    }

    @Test
    public void blankUiLocaleOffersNothing() {
        assertNull(TargetLanguagePolicy.resolveTarget("de", null, true, true));
        assertNull(TargetLanguagePolicy.resolveTarget("de", "", true, true));
    }

    @Test
    public void articleAlreadyInUiLanguageOffersNothing() {
        assertNull(TargetLanguagePolicy.resolveTarget("en", "en", true, true));
        assertNull(TargetLanguagePolicy.resolveTarget("de", "de", true, true));
        // even when no pair "exists" (which cannot happen for equal codes,
        // asserted here to pin the guard order: equality wins first)
        assertNull(TargetLanguagePolicy.resolveTarget("de", "de", false, false));
    }

    @Test
    public void noAvailableDirectionOffersNothing() {
        assertNull(TargetLanguagePolicy.resolveTarget("de", "et", false, false));
    }

    @Test
    public void englishArticleWithoutPairToUiOffersNothing() {
        // en → nn does not exist in the bundled registry and the en fallback
        // is degenerate for an English article: the banner must stay hidden
        assertNull(TargetLanguagePolicy.resolveTarget("en", "nn", false, false));
        // pairToEnAvailable is irrelevant for an English article (en → en)
        assertNull(TargetLanguagePolicy.resolveTarget("en", "nn", false, true));
    }

    // ---- offer cases -------------------------------------------------------

    @Test
    public void pairToUiLocaleWins() {
        assertEquals("et", TargetLanguagePolicy.resolveTarget("en", "et", true, true));
        // pair to UI wins even when the en fallback would also be available
        assertEquals("de", TargetLanguagePolicy.resolveTarget("fr", "de", true, true));
        // pair-to-en answer must be irrelevant when the UI pair exists
        assertEquals("en", TargetLanguagePolicy.resolveTarget("de", "en", true, false));
    }

    @Test
    public void englishFallbackForNonEnglishArticleWithoutPairToUi() {
        // de → et does not exist; de → en does: offer translation into English
        assertEquals("en", TargetLanguagePolicy.resolveTarget("de", "et", false, true));
    }

    @Test
    public void englishFallbackSuppressedWithoutPairToEn() {
        assertNull(TargetLanguagePolicy.resolveTarget("de", "et", false, false));
    }

    // ---- display locale mapping -------------------------------------------

    @Test
    public void displayLocaleMapsSimplePairCodes() {
        assertEquals("de", TargetLanguagePolicy.toDisplayLocale("de").getLanguage());
        assertEquals("nb", TargetLanguagePolicy.toDisplayLocale("nb").getLanguage());
    }

    @Test
    public void displayLocaleSplitsChineseScriptVariants() {
        Locale traditional = TargetLanguagePolicy.toDisplayLocale("zh_hant");
        assertEquals("zh", traditional.getLanguage());
        assertEquals("Hant", traditional.getScript());
        Locale simplified = TargetLanguagePolicy.toDisplayLocale("zh");
        assertEquals("zh", simplified.getLanguage());
    }

    @Test
    public void displayLocaleFallsBackToDefaultOnBlankInput() {
        Locale fallback = TargetLanguagePolicy.toDisplayLocale(null);
        assertNotNull(fallback);
        assertEquals(Locale.getDefault(), TargetLanguagePolicy.toDisplayLocale(""));
    }
}
