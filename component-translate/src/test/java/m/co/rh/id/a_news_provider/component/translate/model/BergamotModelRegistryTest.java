package m.co.rh.id.a_news_provider.component.translate.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/**
 * Parses the bundled registry snapshot (2026-12-07) and checks the values the
 * engine relies on. Values asserted here are facts about the snapshot; if the
 * snapshot is ever re-fetched, update them deliberately.
 */
public class BergamotModelRegistryTest {

    @Test
    public void fromBundledSnapshot_parsesStructure() {
        BergamotModelRegistry registry = BergamotModelRegistry.fromBundledSnapshot();
        assertNotNull(registry.getGenerated());
        assertEquals("https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data",
                registry.getBaseUrl());
        assertEquals(118, registry.getPairKeys().size());
    }

    @Test
    public void enDe_isBaseMemoryReleaseWithVerifiedModel() {
        BergamotModelRegistry registry = BergamotModelRegistry.fromBundledSnapshot();
        assertTrue(registry.hasPair("en-de"));
        List<ModelVariant> variants = registry.getVariants("en-de");
        assertEquals(1, variants.size());
        ModelVariant variant = variants.get(0);
        assertEquals("base-memory", variant.getArchitecture());
        assertEquals("Release", variant.getReleaseStatus());
        assertTrue(variant.isRelease());
        assertEquals(0, variant.getQualityRank());
        assertEquals(31561787L, variant.getModelSizeBytes());
        assertEquals("8df29d9494d19f47fd5d97c6a73474c6f657e9f81c1a607c431d02befdf3810f",
                variant.getModel().getUncompressedHash());
        assertNotNull(variant.getLexicalShortlist());
        assertNotNull(variant.getVocab());
    }

    @Test
    public void fileNames_stripGzSuffix() {
        BergamotModelRegistry registry = BergamotModelRegistry.fromBundledSnapshot();
        ModelVariant variant = registry.getVariants("en-de").get(0);
        assertEquals("model.ende.intgemm.alphas.bin", variant.getModel().getLocalFileName());
        assertEquals("lex.50.50.ende.s2t.bin", variant.getLexicalShortlist().getLocalFileName());
        assertEquals("vocab.ende.spm", variant.getVocab().getLocalFileName());
    }

    @Test
    public void noEn_isTinyRelease() {
        BergamotModelRegistry registry = BergamotModelRegistry.fromBundledSnapshot();
        assertTrue(registry.hasPair("no-en"));
        ModelVariant variant = registry.getVariants("no-en").get(0);
        assertEquals("tiny", variant.getArchitecture());
        assertEquals("Release", variant.getReleaseStatus());
    }

    @Test
    public void nnEn_isNightlyOnly() {
        BergamotModelRegistry registry = BergamotModelRegistry.fromBundledSnapshot();
        List<ModelVariant> releaseVariants = registry.getReleaseVariants("nn-en");
        assertTrue(releaseVariants.isEmpty());
        assertFalse(registry.getVariants("nn-en").isEmpty());
    }

    @Test
    public void unknownPair_hasNoVariants() {
        BergamotModelRegistry registry = BergamotModelRegistry.fromBundledSnapshot();
        assertFalse(registry.hasPair("zz-en"));
        assertTrue(registry.getVariants("zz-en").isEmpty());
        assertTrue(registry.getReleaseVariants("zz-en").isEmpty());
    }

    @Test
    public void pairKey_joinsNormalizedCodes() {
        assertEquals("en-de", BergamotModelRegistry.pairKey("en", "de"));
        assertEquals("zh_hant-en", BergamotModelRegistry.pairKey("zh_hant", "en"));
    }

    @Test
    public void fromJson_rejectsGarbage() {
        try {
            BergamotModelRegistry.fromJson("{not json}");
            throw new AssertionError("expected RuntimeException for malformed JSON");
        } catch (RuntimeException expected) {
            // JsonSyntaxException (parse failure) or IllegalArgumentException
            // (schema validation) — both acceptable rejections
        }
    }
}
