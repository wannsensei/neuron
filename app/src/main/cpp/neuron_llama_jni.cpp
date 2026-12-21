#include <jni.h>
#include <string>
#include <atomic>
#include "llama.h"

namespace {
struct NeuronLlamaHandle {
    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
    std::atomic<bool> cancel_requested{false};
};
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_example_integrations_llama_LlamaNativeBridge_nativeLoadModel(
    JNIEnv* env,
    jobject /* this */,
    jstring path,
    jint context_length,
    jint threads
) {
    const char* model_path = env->GetStringUTFChars(path, nullptr);
    llama_backend_init();

    llama_model_params mparams = llama_model_default_params();
    llama_model* model = llama_load_model_from_file(model_path, mparams);
    env->ReleaseStringUTFChars(path, model_path);
    if (!model) return 0L;

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(context_length);
    cparams.n_threads = threads;
    cparams.n_threads_batch = threads;

    llama_context* ctx = llama_new_context_with_model(model, cparams);
    if (!ctx) {
        llama_free_model(model);
        return 0L;
    }

    auto* handle = new NeuronLlamaHandle{model, ctx, false};
    return reinterpret_cast<jlong>(handle);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_integrations_llama_LlamaNativeBridge_nativeUnloadModel(
    JNIEnv* /* env */,
    jobject /* this */,
    jlong handle_ptr
) {
    auto* handle = reinterpret_cast<NeuronLlamaHandle*>(handle_ptr);
    if (!handle) return;
    if (handle->ctx) llama_free(handle->ctx);
    if (handle->model) llama_free_model(handle->model);
    delete handle;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_integrations_llama_LlamaNativeBridge_nativeCancel(
    JNIEnv* /* env */,
    jobject /* this */,
    jlong handle_ptr
) {
    auto* handle = reinterpret_cast<NeuronLlamaHandle*>(handle_ptr);
    if (handle) handle->cancel_requested.store(true);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_integrations_llama_LlamaNativeBridge_nativeGenerate(
    JNIEnv* env,
    jobject /* this */,
    jlong handle_ptr,
    jstring prompt,
    jint max_tokens,
    jfloat /* temperature */,
    jobject on_token_callback
) {
    auto* handle = reinterpret_cast<NeuronLlamaHandle*>(handle_ptr);
    if (!handle || !handle->ctx || !handle->model) return 0;
    handle->cancel_requested.store(false);

    const char* prompt_c = env->GetStringUTFChars(prompt, nullptr);
    std::string prompt_str(prompt_c);
    env->ReleaseStringUTFChars(prompt, prompt_c);

    jclass fn_class = env->GetObjectClass(on_token_callback);
    jmethodID invoke_id = env->GetMethodID(fn_class, "invoke", "(Ljava/lang/Object;)Ljava/lang/Object;");

    std::vector<llama_token> tokens(prompt_str.size() + 32);
    int n_tokens = llama_tokenize(
        handle->model, prompt_str.c_str(), static_cast<int>(prompt_str.size()),
        tokens.data(), static_cast<int>(tokens.size()), true, false
    );
    if (n_tokens < 0) return 0;
    tokens.resize(n_tokens);

    llama_batch batch = llama_batch_get_one(tokens.data(), static_cast<int32_t>(tokens.size()), 0, 0);
    if (llama_decode(handle->ctx, batch) != 0) return 0;

    int generated = 0;
    int n_cur = static_cast<int>(tokens.size());
    char piece_buf[128];

    while (generated < max_tokens && !handle->cancel_requested.load()) {
        float* logits = llama_get_logits_ith(handle->ctx, batch.n_tokens - 1);
        int n_vocab = llama_n_vocab(handle->model);
        llama_token next_tok = 0;
        float best = logits[0];
        for (int v = 1; v < n_vocab; ++v) {
            if (logits[v] > best) {
                best = logits[v];
                next_tok = v;
            }
        }
        if (next_tok == llama_token_eos(handle->model)) break;

        int piece_len = llama_token_to_piece(handle->model, next_tok, piece_buf, sizeof(piece_buf) - 1, 0, false);
        if (piece_len > 0) {
            piece_buf[piece_len] = '\0';
            jstring piece_str = env->NewStringUTF(piece_buf);
            env->CallObjectMethod(on_token_callback, invoke_id, piece_str);
            env->DeleteLocalRef(piece_str);
        }

        batch = llama_batch_get_one(&next_tok, 1, n_cur, 0);
        if (llama_decode(handle->ctx, batch) != 0) break;
        n_cur++;
        generated++;
    }
    return generated;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_integrations_llama_LlamaNativeBridge_nativeGetSystemInfo(
    JNIEnv* env,
    jobject /* this */
) {
    return env->NewStringUTF(llama_print_system_info());
}
