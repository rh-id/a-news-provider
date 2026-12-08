package m.co.rh.id.a_news_provider.component.translate.provider;

import java.io.IOException;

import m.co.rh.id.a_news_provider.component.translate.BergamotTranslationEngine;
import m.co.rh.id.a_news_provider.component.translate.LanguageDetector;
import m.co.rh.id.a_news_provider.component.translate.OptimaizeLanguageDetector;
import m.co.rh.id.a_news_provider.component.translate.TranslationEngine;
import m.co.rh.id.a_news_provider.component.translate.model.BergamotModelRegistry;
import m.co.rh.id.aprovider.Provider;
import m.co.rh.id.aprovider.ProviderModule;
import m.co.rh.id.aprovider.ProviderRegistry;

/**
 * Provider module for the offline translation feature: bundled model registry,
 * model file manager, language detector and the bergamot translation engine.
 * Nested from the app's {@code AppProviderModule} (mirrors
 * {@code NetworkProviderModule}).
 * <p>
 * All components are registered lazy — nothing is constructed (native library
 * load, registry parse, detector profile load) until first use, and the whole
 * feature degrades to "unavailable" without crashing when the native library
 * is missing. Each component follows the project convention of ONE public
 * constructor that accepts {@link Provider} and resolves its own dependencies
 * (explicit-deps constructors stay package-private as test seams).
 */
public class TranslateProviderModule implements ProviderModule {

    @Override
    public void provides(ProviderRegistry providerRegistry, Provider provider) {
        providerRegistry.registerLazy(BergamotModelRegistry.class,
                BergamotModelRegistry::fromBundledSnapshot);
        providerRegistry.registerLazy(TranslationModelManager.class, () ->
                new TranslationModelManager(provider));
        providerRegistry.registerLazy(OptimaizeLanguageDetector.class, () -> {
            try {
                return new OptimaizeLanguageDetector(provider);
            } catch (IOException e) {
                // vendored profiles missing from the APK — see
                // src/main/resources/languages-subset/README.md
                throw new IllegalStateException("Language detection unavailable: profiles "
                        + "could not be loaded", e);
            }
        });
        providerRegistry.registerLazy(LanguageDetector.class, () ->
                provider.get(OptimaizeLanguageDetector.class));
        providerRegistry.registerLazy(BergamotTranslationEngine.class, () ->
                new BergamotTranslationEngine(provider));
        providerRegistry.registerLazy(TranslationEngine.class, () ->
                provider.get(BergamotTranslationEngine.class));
    }
}
