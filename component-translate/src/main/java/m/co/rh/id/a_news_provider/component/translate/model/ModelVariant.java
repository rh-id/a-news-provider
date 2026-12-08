package m.co.rh.id.a_news_provider.component.translate.model;

import java.util.Locale;

/**
 * One translation model variant of a language pair (a "tier" in registry
 * terms: {@code base-memory}, {@code base}, {@code tiny}, …).
 * <p>
 * Read-only view over the Gson DTO of one registry entry — constructed only
 * by {@link BergamotModelRegistry}.
 */
public final class ModelVariant {

    private final String mPairKey;
    private final String mArchitecture;
    private final String mReleaseStatus;
    private final ModelFile mModel;
    private final ModelFile mLexicalShortlist;
    private final ModelFile mVocab;
    private final int mQualityRank;

    /** Public for tests: the registry is the production source of variants. */
    public ModelVariant(String pairKey, String architecture, String releaseStatus,
                        ModelFile model, ModelFile lexicalShortlist, ModelFile vocab) {
        mPairKey = pairKey;
        mArchitecture = architecture;
        mReleaseStatus = releaseStatus;
        mModel = model;
        mLexicalShortlist = lexicalShortlist;
        mVocab = vocab;
        mQualityRank = qualityRankOf(releaseStatus);
    }

    /** e.g. {@code en-de}. Lowercase, dash-separated. */
    public String getPairKey() {
        return mPairKey;
    }

    /** Registry tier, e.g. {@code base-memory}, {@code base}, {@code tiny}. */
    public String getArchitecture() {
        return mArchitecture;
    }

    /** Raw registry status: {@code Release}, {@code Release Android},
     * {@code Release Desktop}, {@code Nightly}, or null (unspecified). */
    public String getReleaseStatus() {
        return mReleaseStatus;
    }

    /**
     * Lower is better. 0 = {@code Release}; 1 = {@code Release Android};
     * 2 = {@code Release Desktop}; 3 = {@code Nightly}; 4 = unspecified.
     */
    public int getQualityRank() {
        return mQualityRank;
    }

    /** True for any release-grade status (see {@link #getQualityRank()} < 3). */
    public boolean isRelease() {
        return mQualityRank < 3;
    }

    public ModelFile getModel() {
        return mModel;
    }

    public ModelFile getLexicalShortlist() {
        return mLexicalShortlist;
    }

    public ModelFile getVocab() {
        return mVocab;
    }

    /** Uncompressed model size in bytes (registry {@code uncompressedSize},
     * -1 when unknown). */
    public long getModelSizeBytes() {
        return mModel != null && mModel.getUncompressedSize() != null
                ? mModel.getUncompressedSize() : -1L;
    }

    static int qualityRankOf(String releaseStatus) {
        if (releaseStatus == null) {
            return 4;
        }
        switch (releaseStatus) {
            case "Release":
                return 0;
            case "Release Android":
                return 1;
            case "Release Desktop":
                return 2;
            case "Nightly":
                return 3;
            default:
                return 4;
        }
    }

    /**
     * Tier preference for automatic selection; lower is better.
     * {@code base-memory} is the quality/size sweet spot, then {@code tiny},
     * then {@code base} (unknown tiers last, then by size).
     */
    public int architectureRank() {
        if (mArchitecture == null) {
            return 3;
        }
        switch (mArchitecture) {
            case "base-memory":
                return 0;
            case "tiny":
                return 1;
            case "base":
                return 2;
            default:
                return 3;
        }
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "ModelVariant{%s/%s, status=%s, modelBytes=%d}",
                mPairKey, mArchitecture, mReleaseStatus, getModelSizeBytes());
    }
}
