package m.co.rh.id.a_news_provider.component.translate.model;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * In-memory snapshot of the Mozilla bergamot model registry
 * (<a href="https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data/db/models.json">models.json</a>).
 * <p>
 * The registry JSON is bundled as a classpath resource
 * ({@code /bergamot/models.json}, snapshot fetched 2026-12-07) — dependency
 * JAR resources are stripped by AGP, so it lives in this module's OWN
 * {@code src/main/resources}. Parsing is pure Java (Gson), so it works
 * unchanged in JVM unit tests and on-device.
 * <p>
 * Registry top-level layout: {@code { generated, baseUrl,
 * models: { "en-de": [ {architecture, releaseStatus, files{model,
 * lexicalShortlist, vocab}, … }, … ], … } }}. Both translation directions are
 * separate pair keys ({@code en-de} and {@code de-en}).
 */
public final class BergamotModelRegistry {

    private static final String SNAPSHOT_RESOURCE = "/bergamot/models.json";

    /** Root DTO — populated reflectively by Gson. */
    private static final class RegistryDto {
        String generated;
        String baseUrl;
        Map<String, List<VariantDto>> models;
    }

    /** Per-variant DTO — populated reflectively by Gson. */
    private static final class VariantDto {
        String architecture;
        String releaseStatus;
        @SerializedName("sourceLanguage")
        String sourceLanguage;
        @SerializedName("targetLanguage")
        String targetLanguage;
        FilesDto files;
    }

    private static final class FilesDto {
        ModelFile model;
        ModelFile lexicalShortlist;
        ModelFile vocab;
    }

    private final RegistryDto mDto;
    private final Map<String, List<ModelVariant>> mVariantsByPair;

    private BergamotModelRegistry(RegistryDto dto) {
        mDto = dto;
        Map<String, List<ModelVariant>> variants = new LinkedHashMap<>();
        if (dto.models != null) {
            for (Map.Entry<String, List<VariantDto>> entry : dto.models.entrySet()) {
                List<ModelVariant> list = new ArrayList<>();
                if (entry.getValue() != null) {
                    for (VariantDto variantDto : entry.getValue()) {
                        if (variantDto == null || variantDto.files == null) {
                            continue;
                        }
                        FilesDto files = variantDto.files;
                        if (files.model == null || files.lexicalShortlist == null
                                || files.vocab == null) {
                            // a variant without all three files is unusable
                            continue;
                        }
                        list.add(new ModelVariant(entry.getKey(), variantDto.architecture,
                                variantDto.releaseStatus, files.model, files.lexicalShortlist,
                                files.vocab));
                    }
                }
                variants.put(entry.getKey(), Collections.unmodifiableList(list));
            }
        }
        mVariantsByPair = Collections.unmodifiableMap(variants);
    }

    /** Parses the bundled snapshot from the classpath. */
    public static BergamotModelRegistry fromBundledSnapshot() {
        InputStream stream = BergamotModelRegistry.class.getResourceAsStream(SNAPSHOT_RESOURCE);
        if (stream == null) {
            throw new IllegalStateException("Bundled model registry not found on classpath: "
                    + SNAPSHOT_RESOURCE);
        }
        try (Reader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            return fromJson(reader);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read bundled model registry", e);
        }
    }

    public static BergamotModelRegistry fromJson(Reader reader) {
        RegistryDto dto = new Gson().fromJson(reader, RegistryDto.class);
        if (dto == null || dto.models == null || dto.baseUrl == null) {
            throw new IllegalArgumentException("Not a valid bergamot model registry JSON");
        }
        return new BergamotModelRegistry(dto);
    }

    public static BergamotModelRegistry fromJson(String json) {
        RegistryDto dto = new Gson().fromJson(json, RegistryDto.class);
        if (dto == null || dto.models == null || dto.baseUrl == null) {
            throw new IllegalArgumentException("Not a valid bergamot model registry JSON");
        }
        return new BergamotModelRegistry(dto);
    }

    /** Snapshot generation timestamp from the JSON root (informational). */
    public String getGenerated() {
        return mDto.generated;
    }

    /** Download root: every file path is appended to this base url. */
    public String getBaseUrl() {
        return mDto.baseUrl;
    }

    /** All pair keys present in the snapshot, e.g. {@code en-de}. */
    public Set<String> getPairKeys() {
        return mVariantsByPair.keySet();
    }

    public boolean hasPair(String pairKey) {
        List<ModelVariant> variants = mVariantsByPair.get(pairKey);
        return variants != null && !variants.isEmpty();
    }

    /** All variants of a pair (any release status); empty list for unknown pairs. */
    public List<ModelVariant> getVariants(String pairKey) {
        List<ModelVariant> variants = mVariantsByPair.get(pairKey);
        return variants == null ? Collections.emptyList() : variants;
    }

    /** Release-grade variants only ({@link ModelVariant#isRelease()}). */
    public List<ModelVariant> getReleaseVariants(String pairKey) {
        List<ModelVariant> result = new ArrayList<>();
        for (ModelVariant variant : getVariants(pairKey)) {
            if (variant.isRelease()) {
                result.add(variant);
            }
        }
        return result;
    }

    /** Build a pair key from two normalized language codes, e.g. {@code en-de}. */
    public static String pairKey(String sourceCode, String targetCode) {
        return String.format(Locale.US, "%s-%s", sourceCode, targetCode);
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "BergamotModelRegistry{generated=%s, pairs=%d}",
                mDto.generated, mVariantsByPair.size());
    }
}
