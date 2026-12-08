package m.co.rh.id.a_news_provider.component.translate;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TranslationLocalesTest {

    @Test
    public void legacyJavaCodes_mapToModern() {
        assertEquals("id", TranslationLocales.normalizeToPairCode("in"));
        assertEquals("he", TranslationLocales.normalizeToPairCode("iw"));
        assertEquals("yi", TranslationLocales.normalizeToPairCode("ji"));
    }

    @Test
    public void optimaizeNorwegian_mapsToBokmal() {
        assertEquals("nb", TranslationLocales.normalizeToPairCode("no"));
        // nb itself stays nb
        assertEquals("nb", TranslationLocales.normalizeToPairCode("nb"));
    }

    @Test
    public void chinese_variantsMapToRegistryScheme() {
        assertEquals("zh", TranslationLocales.normalizeToPairCode("zh"));
        assertEquals("zh", TranslationLocales.normalizeToPairCode("zh-CN"));
        assertEquals("zh", TranslationLocales.normalizeToPairCode("zh-cn"));
        assertEquals("zh", TranslationLocales.normalizeToPairCode("zh-Hans"));
        assertEquals("zh_hant", TranslationLocales.normalizeToPairCode("zh-TW"));
        assertEquals("zh_hant", TranslationLocales.normalizeToPairCode("zh-tw"));
        assertEquals("zh_hant", TranslationLocales.normalizeToPairCode("zh-Hant"));
        assertEquals("zh_hant", TranslationLocales.normalizeToPairCode("zh-HK"));
    }

    @Test
    public void detectorCodes_normalize() {
        assertEquals("en", TranslationLocales.fromDetectorCode("en"));
        assertEquals("nb", TranslationLocales.fromDetectorCode("no"));
        assertEquals("zh", TranslationLocales.fromDetectorCode("zh-CN"));
        assertEquals("zh_hant", TranslationLocales.fromDetectorCode("zh-TW"));
    }

    @Test
    public void plainCodes_passThroughLowercased() {
        assertEquals("de", TranslationLocales.normalizeToPairCode("de"));
        assertEquals("de", TranslationLocales.normalizeToPairCode("DE"));
        assertEquals("sr", TranslationLocales.normalizeToPairCode("sr"));
    }

    @Test
    public void primarySubtagIsExtracted() {
        assertEquals("en", TranslationLocales.normalizeToPairCode("en-US"));
        assertEquals("pt", TranslationLocales.normalizeToPairCode("pt_BR"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullCode_throws() {
        TranslationLocales.normalizeToPairCode(null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void blankCode_throws() {
        TranslationLocales.normalizeToPairCode("  ");
    }
}
