/*
 * Production JNI bridge between :component-translate and bergamot-translator.
 *
 * Formalized from the spike (issue #72, Stage A). The Java counterpart is
 * m.co.rh.id.a_news_provider.component.translate.NativeBergamot — the method
 * names below MUST match that class exactly. NOTE the JNI symbol escaping:
 * underscores in the Java package name become _1 in the exported symbol
 * (a_news_provider → a_1news_1provider). The unescaped form never binds —
 * found live: every native call failed with UnsatisfiedLinkError, so the
 * translation feature had NEVER actually run in the app (the spike did not
 * hit it because com.spike.bergamot contains no underscores).
 *
 * Contract:
 *  - openModel returns a positive handle, or returns 0 on failure (a pending
 *    RuntimeException is posted via ThrowNew and thrown by the JVM on
 *    return).
 *  - closeModel is idempotent and never throws; unknown/already-closed
 *    handles are logged and ignored.
 *  - translate is BLOCKING (model load on first use + full translation) and
 *    must be called from an executor thread; on failure it returns a null
 *    byte[] with a pending RuntimeException (audit P1-3: text crosses the
 *    bridge as UTF-8 byte[] — GetStringUTFChars' modified UTF-8 corrupted
 *    supplementary characters such as emoji).
 *  - Handles of 0 / negative values are always rejected with
 *    IllegalArgumentException; stale (closed) handles are rejected with
 *    RuntimeException.
 *
 * Error-path discipline (audit P0-1): ThrowNew only POSTS a pending
 * exception — control RETURNS to the native code immediately. This bridge
 * therefore never aborts: every failure path posts the exception and returns
 * the documented sentinel (0 / nullptr / null array), letting the JVM throw
 * on the method boundary. Errors raised inside a try block throw the plain
 * C++ BridgeError so the catch converts them into the posted Java exception.
 *
 * Threading model: one BlockingService shared by all models (bergamot's
 * BlockingService is not thread-safe for concurrent translateMultiple calls,
 * so translation calls are serialized with a dedicated mutex); models are
 * referenced by handle under a separate state mutex. The service and its
 * mutex are function-local statics — initialized exactly once, without the
 * unsynchronized pre-check the previous double-checked pattern had (audit
 * P2-7).
 *
 * MPL-2.0-compatible glue; bergamot itself stays unmodified except for the
 * Android portability patches applied by native/build-android.sh.
 */
#include <jni.h>
#include <android/log.h>

#include <cstdio>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <unordered_map>
#include <vector>

#include "translator/parser.h"
#include "translator/response.h"
#include "translator/response_options.h"
#include "translator/service.h"
#include "translator/translation_model.h"

namespace {

constexpr const char *kTag = "BergamotTranslate";

struct NativeModel {
    std::shared_ptr<marian::bergamot::TranslationModel> model;
};

std::mutex gStateMutex;                                // guards gModels and gNextHandle
std::unordered_map<jlong, NativeModel *> gModels;
jlong gNextHandle = 1;

// Serialization of BlockingService::translateMultiple (not thread-safe for
// concurrent calls). Function-local statics: no unsynchronized reads (P2-7).
std::mutex &serviceMutex() {
    static std::mutex mutex;
    return mutex;
}

marian::bergamot::BlockingService &sharedService() {
    // C++11 magic static: initialized exactly once, thread-safe by guarantee
    static marian::bergamot::BlockingService service(
            marian::bergamot::BlockingService::Config{});
    return service;
}

jclass gRuntimeExceptionClass = nullptr;               // cached in JNI_OnLoad
jclass gIllegalArgumentExceptionClass = nullptr;

// Posts a pending Java exception. ThrowNew does NOT unwind native code —
// the caller MUST return the documented sentinel right after this.
void throwNew(JNIEnv *env, jclass clazz, const std::string &message) {
    __android_log_print(ANDROID_LOG_ERROR, kTag, "%s", message.c_str());
    env->ThrowNew(clazz, message.c_str());
}

void throwRuntime(JNIEnv *env, const std::string &message) {
    throwNew(env, gRuntimeExceptionClass, message);
}

void throwIllegalArgument(JNIEnv *env, const std::string &message) {
    throwNew(env, gIllegalArgumentExceptionClass, message);
}

// Error paths inside a try block throw this plain C++ exception; the catch
// converts it into the posted Java exception and returns the sentinel.
class BridgeError : public std::runtime_error {
 public:
    explicit BridgeError(const std::string &message)
        : std::runtime_error(message) {}
};

// Null-terminated modified-UTF-8 string guard (config PATHS only — article
// text crosses the bridge as byte[], see P1-3).
class UtfString {
 public:
    UtfString(JNIEnv *env, jstring str)
        : env_(env), str_(str), chars_(env->GetStringUTFChars(str, nullptr)) {
        if (chars_ == nullptr) {
            // plain C++ exception: the enclosing catch converts it (throwing
            // JNI-side here would leave chars_ null and keep unwinding broken)
            throw std::runtime_error(
                    "GetStringUTFChars returned null (out of memory)");
        }
    }
    ~UtfString() { env_->ReleaseStringUTFChars(str_, chars_); }
    const char *get() const { return chars_; }

 private:
    JNIEnv *env_;
    jstring str_;
    const char *chars_;
};

NativeModel *lookupModel(jlong handle) {
    auto it = gModels.find(handle);
    return it == gModels.end() ? nullptr : it->second;
}

} // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void * /*reserved*/) {
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }
    jclass runtime = env->FindClass("java/lang/RuntimeException");
    jclass illegal = env->FindClass("java/lang/IllegalArgumentException");
    if (runtime == nullptr || illegal == nullptr) {
        return JNI_ERR;
    }
    gRuntimeExceptionClass = static_cast<jclass>(env->NewGlobalRef(runtime));
    gIllegalArgumentExceptionClass = static_cast<jclass>(env->NewGlobalRef(illegal));
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT void JNICALL JNI_OnUnload(JavaVM *vm, void * /*reserved*/) {
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) == JNI_OK) {
        if (gRuntimeExceptionClass != nullptr) {
            env->DeleteGlobalRef(gRuntimeExceptionClass);
            gRuntimeExceptionClass = nullptr;
        }
        if (gIllegalArgumentExceptionClass != nullptr) {
            env->DeleteGlobalRef(gIllegalArgumentExceptionClass);
            gIllegalArgumentExceptionClass = nullptr;
        }
    }
}

extern "C" JNIEXPORT jlong JNICALL
Java_m_co_rh_id_a_1news_1provider_component_translate_NativeBergamot_openModel(
        JNIEnv *env, jclass /*clazz*/, jstring jConfigPath) {
    if (jConfigPath == nullptr) {
        throwIllegalArgument(env, "openModel: config path must be non-null");
        return 0;
    }
    try {
        UtfString configPath(env, jConfigPath);
        // existence pre-check: a missing/unreadable config must fail as a
        // posted RuntimeException, and marian's ConfigValidator ABORTS the
        // process on invalid options (found live in the audit device test —
        // upstream abort, outside any catch). Our configs are generated by
        // TranslationModelManager with fixed known-good values, so skip the
        // validator; real parse/model errors stay as catchable C++
        // exceptions converted by the catch below.
        std::FILE *configFile = std::fopen(configPath.get(), "rb");
        if (configFile == nullptr) {
            throw BridgeError(std::string("config file missing or unreadable: ")
                              + configPath.get());
        }
        std::fclose(configFile);
        auto options = marian::bergamot::parseOptionsFromFilePath(configPath.get(),
                                                                  /*validate=*/false);
        auto model = std::make_shared<marian::bergamot::TranslationModel>(options, /*replicas=*/1);

        std::lock_guard<std::mutex> lock(gStateMutex);
        auto *nativeModel = new NativeModel{std::move(model)};
        jlong handle = gNextHandle++;
        gModels.emplace(handle, nativeModel);
        __android_log_print(ANDROID_LOG_INFO, kTag, "bergamot model opened (handle=%lld) from %s",
                            static_cast<long long>(handle), configPath.get());
        return handle;
    } catch (const std::exception &e) {
        throwRuntime(env, std::string("openModel failed: ") + e.what());
        return 0;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_m_co_rh_id_a_1news_1provider_component_translate_NativeBergamot_closeModel(
        JNIEnv *env, jclass /*clazz*/, jlong handle) {
    if (handle <= 0) {
        // closing an invalid/cleared handle is a no-op, never an error
        return;
    }
    std::lock_guard<std::mutex> lock(gStateMutex);
    auto it = gModels.find(handle);
    if (it == gModels.end()) {
        __android_log_print(ANDROID_LOG_WARN, kTag,
                            "closeModel: unknown or already-closed handle %lld (ignored)",
                            static_cast<long long>(handle));
        return;
    }
    delete it->second;
    gModels.erase(it);
    __android_log_print(ANDROID_LOG_INFO, kTag, "bergamot model closed (handle=%lld)",
                        static_cast<long long>(handle));
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_m_co_rh_id_a_1news_1provider_component_translate_NativeBergamot_translate(
        JNIEnv *env, jclass /*clazz*/, jlong handle, jbyteArray jText) {
    if (handle <= 0) {
        throwIllegalArgument(env, "translate: invalid model handle (closed or never opened)");
        return nullptr;
    }
    if (jText == nullptr) {
        throwIllegalArgument(env, "translate: text must be non-null");
        return nullptr;
    }
    try {
        // byte[] transfer (audit P1-3): the text arrives as raw UTF-8 — no
        // GetStringUTFChars (modified UTF-8 mangles supplementary chars)
        jsize length = env->GetArrayLength(jText);
        std::vector<std::string> sources;
        sources.emplace_back();
        std::string &text = sources.back();
        text.resize(static_cast<size_t>(length));
        if (length > 0) {
            env->GetByteArrayRegion(jText, 0, length,
                                    reinterpret_cast<jbyte *>(&text[0]));
        }

        std::shared_ptr<marian::bergamot::TranslationModel> model;
        {
            std::lock_guard<std::mutex> lock(gStateMutex);
            NativeModel *nativeModel = lookupModel(handle);
            if (nativeModel == nullptr) {
                throw BridgeError("translate: stale model handle (model was closed)");
            }
            model = nativeModel->model;
        }

        std::vector<marian::bergamot::ResponseOptions> responseOptions(/*n=*/1);

        // BlockingService is not safe for concurrent translateMultiple calls —
        // serialize all translations through one mutex.
        std::lock_guard<std::mutex> serviceLock(serviceMutex());
        std::vector<marian::bergamot::Response> responses =
                sharedService().translateMultiple(model, std::move(sources), responseOptions);
        const std::string &translated = responses.at(0).target.text;

        jbyteArray result = env->NewByteArray(static_cast<jsize>(translated.size()));
        if (result == nullptr) {
            throw BridgeError("NewByteArray returned null (out of memory)");
        }
        if (!translated.empty()) {
            env->SetByteArrayRegion(result, 0, static_cast<jsize>(translated.size()),
                                    reinterpret_cast<const jbyte *>(translated.data()));
        }
        return result;
    } catch (const std::exception &e) {
        throwRuntime(env, std::string("translate failed: ") + e.what());
        return nullptr;
    }
}
