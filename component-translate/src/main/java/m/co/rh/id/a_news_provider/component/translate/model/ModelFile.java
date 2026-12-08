package m.co.rh.id.a_news_provider.component.translate.model;

import java.util.Locale;

/**
 * One downloadable registry file (model / lexical shortlist / vocab).
 * <p>
 * Mirrors one entry under {@code files.*} in the Mozilla model registry JSON.
 * Only the model file reliably carries {@code uncompressedSize} /
 * {@code uncompressedHash} in the registry; shortlist and vocab entries
 * currently ship only the {@code path}, so integrity verification of those
 * two is limited to successful gunzip (see TranslationModelManager).
 * Populated reflectively by Gson — keep the public fields.
 */
public final class ModelFile {

    /** Registry-relative path, e.g.
     * {@code models/en-de/retrain_…/exported/model.ende.intgemm.alphas.bin.gz}. */
    public String path;

    /** Size in bytes AFTER gunzip; null when the registry omits it. */
    public Long uncompressedSize;

    /** sha256 (lowercase hex) of the content AFTER gunzip; null when omitted. */
    public String uncompressedHash;

    public String getPath() {
        return path;
    }

    public Long getUncompressedSize() {
        return uncompressedSize;
    }

    public String getUncompressedHash() {
        return uncompressedHash;
    }

    /** Download name: last path segment, with a {@code .gz} suffix stripped. */
    public String getLocalFileName() {
        String name = path;
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        if (name.endsWith(".gz")) {
            name = name.substring(0, name.length() - 3);
        }
        return name;
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "ModelFile{%s, size=%s}", path, uncompressedSize);
    }
}
