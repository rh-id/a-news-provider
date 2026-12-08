package m.co.rh.id.a_news_provider.component.translate.provider;

/**
 * Thrown by {@link TranslationModelManager#obtainModelSync(String, String)}
 * when a model file still needs DOWNLOADING but the device is not on an
 * unmetered network (the consent dialog promises unmetered Wi-Fi only —
 * audit P1-2). Files already on disk and hash-verified never trigger this:
 * translating from cached models stays fully offline.
 * <p>
 * The command layer rethrows this type (instead of collapsing it into a
 * {@code false} result) so the UI can show the Wi-Fi guidance toast.
 */
public class UnmeteredNetworkRequiredException extends RuntimeException {

    public UnmeteredNetworkRequiredException(String message) {
        super(message);
    }
}
