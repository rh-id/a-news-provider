package m.co.rh.id.a_news_provider.component.translate;

/**
 * Thrown (via Single.error) when no release-grade direct translation pair
 * exists for the requested language combination in the bundled registry.
 */
public class UnsupportedTranslationPairException extends RuntimeException {

    public UnsupportedTranslationPairException(String message) {
        super(message);
    }
}
