# Keep the JNI bridge class + its native method names: the C++ side resolves
# Java_m_co_rh_id_a_news_provider_component_translate_NativeBergamot_* by name.
-keep class m.co.rh.id.a_news_provider.component.translate.NativeBergamot {
    native <methods>;
}
# The registry snapshot is parsed reflectively (fields via Gson).
-keep class m.co.rh.id.a_news_provider.component.translate.model.** {
    <fields>;
}
