// Diagnostic JNI bridge for llama.cpp v1.0.0 (MIT license).
//
// Adapted from ggml-org/llama.cpp examples/llama.android (v1.0.0).
// API verified against the exact v1.0.0 tag:
//   - llama_init_from_model(model, llama_context_params)
//   - common_batch::get() -> llama_batch_ext*  (llama_process signature)
//   - common_batch::add(id, pos, seq_id, output)
//   - common_sampler_init(const llama_model*, common_params_sampling&)  [non-const ref]
//   - common_tokenize(ctx, text, add_special, parse_special)
//   - common_token_to_piece(ctx, token, special=true)
//
// JNI symbol names must match the Kotlin package/class/method exactly:
//   package com.minis.llama.diagnostic  ->  com_minis_llama_diagnostic
//   class NativeBridge                   ->  NativeBridge
//   Kotlin `nativeInit`                  ->  nativeInit
// => Java_com_minis_llama_diagnostic_NativeBridge_nativeInit

#include <android/log.h>
#include <jni.h>

#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <iomanip>
#include <mutex>
#include <sstream>
#include <string>
#include <unistd.h>
#include <vector>

#include "logging.h"
#include "common.h"
#include "sampling.h"
#include "llama.h"

// --------------------------------------------------------------------------
// Diagnostic metrics (atomic: read from JNI thread, written from worker)
// --------------------------------------------------------------------------
static std::atomic<double>      g_load_time_ms{0.0};
static std::atomic<double>      g_ttft_ms{-1.0};
static std::atomic<int64_t>     g_tokens_generated{0};
static std::atomic<double>      g_speed_tps{0.0};
static std::atomic<bool>        g_cancel{false};
static std::atomic<bool>        g_generation_active{false};
static std::atomic<bool>        g_ready{false};
static std::atomic<int>         g_n_predict{0};

// --------------------------------------------------------------------------
// llama.cpp state. Guarded by g_state_mutex: every native entry point that
// touches the model/context/sampler/batch takes this lock.
// --------------------------------------------------------------------------
static std::mutex       g_state_mutex;
static llama_model *    g_model      = nullptr;
static llama_context *  g_context    = nullptr;
static common_batch     g_batch;
static common_sampler * g_sampler    = nullptr;
static int              g_current_position = 0;
static std::string      g_cached_token_chars;

// Generation timing (guarded by g_state_mutex)
static std::chrono::steady_clock::time_point g_generation_start{};
static bool                                   g_have_first_token = false;

static std::chrono::steady_clock::time_point now() {
    return std::chrono::steady_clock::now();
}

static double ms_between(std::chrono::steady_clock::time_point a,
                         std::chrono::steady_clock::time_point b) {
    return std::chrono::duration<double, std::milli>(b - a).count();
}

// Generation speed in tokens/second, measured after the first token
// (the TTFT is excluded: it covers prompt processing, not decoding).
// Must be called with g_state_mutex held.
static double compute_speed() {
    if (!g_have_first_token) { return 0.0; }
    const int64_t tokens = g_tokens_generated.load();
    if (tokens <= 0) { return 0.0; }
    const double ttft_ms = g_ttft_ms.load();
    const double total_ms = ms_between(g_generation_start, now());
    const double gen_ms = total_ms - ttft_ms;
    if (gen_ms <= 0.0) { return 0.0; }
    return double(tokens) / gen_ms * 1000.0;
}

// Convert standard UTF-8 (as returned by common_token_to_piece) to a UTF-16
// jchar array suitable for env->NewString(). JNI's NewStringUTF() expects
// Modified UTF-8, which differs from standard UTF-8:
//   - U+0000 is encoded as 0xC0 0x80 (NewStringUTF treats raw 0x00 as terminator)
//   - U+10000..U+10FFFF are encoded as surrogate pairs (6 bytes, not 4)
// Invalid or incomplete sequences are skipped so partial token pieces at
// the end of g_cached_token_chars do not corrupt the output.
static std::vector<jchar> utf8ToUtf16(const std::string & utf8) {
    std::vector<jchar> utf16;
    if (utf8.empty()) { return utf16; }

    const unsigned char * p = (const unsigned char *) utf8.c_str();
    const unsigned char * end = p + utf8.size();

    while (p < end) {
        unsigned int cp = 0;
        int extra = 0;
        unsigned char c = *p;

        if (c < 0x80) {
            cp = c;
            extra = 0;
        } else if ((c & 0xE0) == 0xC0) {
            cp = c & 0x1F;
            extra = 1;
        } else if ((c & 0xF0) == 0xE0) {
            cp = c & 0x0F;
            extra = 2;
        } else if ((c & 0xF8) == 0xF0) {
            cp = c & 0x07;
            extra = 3;
        } else {
            // Invalid start byte — skip
            p++;
            continue;
        }

        // Validate continuation bytes
        bool valid = true;
        for (int i = 0; i < extra; i++) {
            p++;
            if (p >= end || (*p & 0xC0) != 0x80) {
                valid = false;
                break;
            }
            cp = (cp << 6) | (*p & 0x3F);
        }
        if (!valid) {
            p++;
            continue;
        }

        // Reject overlong, surrogates, out of range
        if (cp > 0x10FFFF || (cp >= 0xD800 && cp <= 0xDFFF)) {
            p++;
            continue;
        }
        if (extra == 1 && cp < 0x80)    { p++; continue; } // overlong
        if (extra == 2 && cp < 0x800)   { p++; continue; } // overlong
        if (extra == 3 && cp < 0x10000) { p++; continue; } // overlong

        p++; // advance past last continuation byte

        // Encode as UTF-16
        if (cp < 0x10000) {
            utf16.push_back(static_cast<jchar>(cp));
        } else {
            cp -= 0x10000;
            utf16.push_back(static_cast<jchar>(0xD800 | (cp >> 10)));
            utf16.push_back(static_cast<jchar>(0xDC00 | (cp & 0x3FF)));
        }
    }

    return utf16;
}

// --------------------------------------------------------------------------
// Internal cleanup (NOT a JNI entry point) so that shutdown() never has to
// call a JNI export with a fabricated nullptr JNIEnv*.
// --------------------------------------------------------------------------
static void unload_model_locked() {
    g_cancel.store(true);
    g_generation_active.store(false);
    g_ready.store(false);

    if (g_sampler) {
        common_sampler_free(g_sampler);
        g_sampler = nullptr;
    }
    g_batch = common_batch();
    if (g_context) {
        llama_free(g_context);
        g_context = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    g_current_position = 0;
    g_cached_token_chars.clear();
    g_have_first_token = false;
    g_tokens_generated.store(0);
    g_ttft_ms.store(-1.0);
    g_speed_tps.store(0.0);
}

// --------------------------------------------------------------------------
// JNI: init native backends
// --------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_minis_llama_diagnostic_NativeBridge_nativeInit(JNIEnv * /*env*/, jobject /*unused*/, jstring /*nativeLibDir*/) {
    llama_log_set(nullptr, nullptr);
    llama_backend_init();
    LOGi("llama backend initialized");
}

// --------------------------------------------------------------------------
// JNI: load GGUF model from a file path inside app-private storage
// --------------------------------------------------------------------------
extern "C"
JNIEXPORT jint JNICALL
Java_com_minis_llama_diagnostic_NativeBridge_nativeLoad(JNIEnv *env, jobject /*unused*/, jstring jmodel_path) {
    if (!jmodel_path) { return 1; }

    const char * raw_path = env->GetStringUTFChars(jmodel_path, nullptr);
    if (!raw_path) { return 1; }
    // Copy immediately: the JNI string buffer is released below and must not
    // be used afterwards (use-after-free).
    const std::string model_path(raw_path);
    env->ReleaseStringUTFChars(jmodel_path, raw_path);

    std::lock_guard<std::mutex> lock(g_state_mutex);

    // Re-loading replaces the previous model: release old resources first.
    if (g_model || g_context || g_sampler) {
        unload_model_locked();
    }

    LOGd("Loading model from: %s", model_path.c_str());

    const auto t0 = now();
    llama_model * model = llama_model_load_from_file(model_path.c_str(), llama_model_default_params());
    const double load_ms = ms_between(t0, now());

    if (!model) {
        LOGe("Failed to load model from %s", model_path.c_str());
        return 1;
    }

    g_model = model;
    g_load_time_ms.store(load_ms);
    LOGi("Model loaded in %.1f ms (size: %.2f GiB, params: %.1f B)",
         load_ms,
         double(llama_model_size(g_model)) / 1024.0 / 1024.0 / 1024.0,
         double(llama_model_n_params(g_model)) / 1e9);
    return 0;
}

// --------------------------------------------------------------------------
// JNI: prepare context and sampler
// --------------------------------------------------------------------------
extern "C"
JNIEXPORT jint JNICALL
Java_com_minis_llama_diagnostic_NativeBridge_nativePrepare(JNIEnv * /*env*/, jobject /*unused*/) {
    std::lock_guard<std::mutex> lock(g_state_mutex);

    if (!g_model) {
        LOGe("Model not loaded before prepare()");
        return 1;
    }
    // Context preparation is idempotent: local chat prepares the model once,
    // then starts each turn by clearing the KV cache and resetting the sampler.
    if (g_context && g_sampler && g_ready.load()) {
        return 0;
    }
    // A partially initialized pair is an invalid state; do not hide it.
    if (g_context || g_sampler) {
        LOGe("prepare() called with a partially initialized context/sampler");
        return 3;
    }

    const int n_ctx = 2048;
    const int n_batch = 512;
    const int n_threads = std::max(2, (int) sysconf(_SC_NPROCESSORS_ONLN) - 2);

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx      = n_ctx;
    ctx_params.n_batch    = n_batch;
    ctx_params.n_ubatch   = n_batch;
    ctx_params.n_threads  = n_threads;
    ctx_params.n_threads_batch = n_threads;

    llama_context * ctx = llama_init_from_model(g_model, ctx_params);
    if (!ctx) {
        LOGe("llama_init_from_model() returned null");
        return 2;
    }

    // common_sampler_init() takes a non-const reference: a temporary cannot be
    // bound to it, and common_sampler_default_params() does not exist in v1.0.0.
    common_params_sampling sparams;
    sparams.temp = 0.8f;
    common_sampler * sampler = common_sampler_init(g_model, sparams);
    if (!sampler) {
        LOGe("common_sampler_init() returned null");
        llama_free(ctx);
        return 2;
    }

    g_context = ctx;
    g_sampler = sampler;
    g_batch   = common_batch(ctx);
    g_current_position = 0;
    g_ready.store(true);

    LOGi("Context prepared: n_ctx=%d, n_batch=%d, n_threads=%d", n_ctx, n_batch, n_threads);
    return 0;
}

// --------------------------------------------------------------------------
// JNI: process fixed system prompt
// --------------------------------------------------------------------------
extern "C"
JNIEXPORT jint JNICALL
Java_com_minis_llama_diagnostic_NativeBridge_nativeProcessSystemPrompt(
        JNIEnv *env, jobject /*unused*/, jstring jsystem_prompt) {
    if (!jsystem_prompt) { return 3; }

    const char * raw = env->GetStringUTFChars(jsystem_prompt, nullptr);
    if (!raw) { return 3; }
    const std::string prompt(raw);
    env->ReleaseStringUTFChars(jsystem_prompt, raw);

    std::lock_guard<std::mutex> lock(g_state_mutex);

    if (!g_ready.load() || !g_context) { return 3; }

    // Start from a clean context so repeated diagnostic runs and chat turns
    // do not inherit the previous turn's KV cache or sampler repetition history.
    llama_memory_clear(llama_get_memory(g_context), false);
    g_current_position = 0;
    if (g_sampler) {
        common_sampler_free(g_sampler);
        g_sampler = nullptr;
    }
    common_params_sampling sparams;
    sparams.temp = 0.8f;
    g_sampler = common_sampler_init(g_model, sparams);
    if (!g_sampler) {
        LOGe("common_sampler_init() failed while resetting chat turn; releasing context for recovery");
        g_ready.store(false);
        g_batch = common_batch();
        if (g_context) {
            llama_free(g_context);
            g_context = nullptr;
        }
        g_current_position = 0;
        return 4;
    }

    // add_special=true for the first prompt (adds BOS for most GGUFs).
    auto tokens = common_tokenize(g_context, prompt, true, false);
    if (tokens.empty()) { return 0; }

    g_batch.clear();
    for (size_t i = 0; i < tokens.size(); i++) {
        g_batch.add(tokens[i], (llama_pos) i, 0, true);
    }

    if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, g_batch.get()) != 0) {
        LOGe("llama_process() failed for system prompt");
        return 4;
    }

    g_current_position = (int) tokens.size();
    return 0;
}

// --------------------------------------------------------------------------
// JNI: process user prompt and set up generation
// --------------------------------------------------------------------------
extern "C"
JNIEXPORT jint JNICALL
Java_com_minis_llama_diagnostic_NativeBridge_nativeProcessUserPrompt(
        JNIEnv *env, jobject /*unused*/, jstring juser_prompt, jint n_predict) {
    if (!juser_prompt) { return 3; }

    const char * raw = env->GetStringUTFChars(juser_prompt, nullptr);
    if (!raw) { return 3; }
    const std::string prompt(raw);
    env->ReleaseStringUTFChars(juser_prompt, raw);

    std::lock_guard<std::mutex> lock(g_state_mutex);

    if (!g_ready.load() || !g_context) { return 3; }

    // add_special=false: BOS was already added with the system prompt.
    auto tokens = common_tokenize(g_context, prompt, false, false);
    const int user_tokens = (int) tokens.size();
    if (user_tokens <= 0) { return 5; }

    g_batch.clear();
    for (int i = 0; i < user_tokens; i++) {
        g_batch.add(tokens[i], (llama_pos) (g_current_position + i), 0, true);
    }

    if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, g_batch.get()) != 0) {
        LOGe("llama_process() failed for user prompt");
        return 5;
    }
    g_current_position += user_tokens;

    // Generation state
    g_tokens_generated.store(0);
    g_ttft_ms.store(-1.0);
    g_speed_tps.store(0.0);
    g_cancel.store(false);
    g_have_first_token = false;
    g_cached_token_chars.clear();
    g_generation_start = now();
    g_generation_active.store(true);

    // Store token generation limit (n_predict <= 0 means no new tokens will be generated).
    // This prevents infinite generation from zero or negative values.
    g_n_predict.store(n_predict > 0 ? n_predict : 0);

    LOGd("User prompt: %d tokens, current_position=%d, n_predict=%d", user_tokens, g_current_position, n_predict);
    return user_tokens;
}

// --------------------------------------------------------------------------
// JNI: generate next token (called repeatedly from Kotlin)
// --------------------------------------------------------------------------
extern "C"
JNIEXPORT jstring JNICALL
Java_com_minis_llama_diagnostic_NativeBridge_nativeGenerateNextToken(
        JNIEnv *env, jobject /*unused*/) {
    std::lock_guard<std::mutex> lock(g_state_mutex);

    if (!g_ready.load() || !g_generation_active.load() || g_cancel.load()) {
        return nullptr;
    }
    if (!g_context || !g_sampler) { return nullptr; }

    // Enforce token generation limit: stop when the requested number of new tokens
    // has been produced. This prevents generating beyond n_predict and also guards
    // against n_predict <= 0 (zero tokens means immediate stop).
    if (g_tokens_generated.load() >= g_n_predict.load()) {
        g_generation_active.store(false);
        return nullptr;
    }

    // Sample next token
    const llama_token new_token_id = common_sampler_sample(g_sampler, g_context, -1);
    common_sampler_accept(g_sampler, new_token_id, true);

    // TTFT: measured from the start of generation to the first token
    if (!g_have_first_token) {
        g_have_first_token = true;
        g_ttft_ms.store(ms_between(g_generation_start, now()));
    }

    // Decode the new token at the current context position
    g_batch.clear();
    g_batch.add(new_token_id, (llama_pos) g_current_position, 0, true);
    if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, g_batch.get()) != 0) {
        LOGe("llama_process() failed for generated token");
        g_generation_active.store(false);
        return nullptr;
    }
    g_current_position++;

    g_tokens_generated.fetch_add(1);

    // Check EOG
    if (llama_vocab_is_eog(llama_model_get_vocab(g_model), new_token_id)) {
        g_generation_active.store(false);
        g_speed_tps.store(compute_speed());
        return nullptr;
    }

    // Convert to text. Each common_token_to_piece() result is complete UTF-8,
    // so accumulating and transcoding to UTF-16 for JNI NewString() is always
    // well-formed (Modified UTF-8-safe via NewString).
    g_cached_token_chars += common_token_to_piece(g_context, new_token_id);

    auto utf16 = utf8ToUtf16(g_cached_token_chars);
    g_cached_token_chars.clear();
    g_speed_tps.store(compute_speed());
    return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
}

// --------------------------------------------------------------------------
// JNI: cancel generation
//
// The flag is checked between token generations. A single long native call
// (llama_process) is NOT interrupted by this flag.
// --------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_minis_llama_diagnostic_NativeBridge_nativeCancel(JNIEnv * /*env*/, jobject /*unused*/) {
    g_cancel.store(true);
    g_generation_active.store(false);
    LOGi("Generation cancelled");
}

// --------------------------------------------------------------------------
// JNI: get metrics
// --------------------------------------------------------------------------
extern "C"
JNIEXPORT jstring JNICALL
Java_com_minis_llama_diagnostic_NativeBridge_nativeGetMetrics(JNIEnv *env, jobject /*unused*/) {
    std::lock_guard<std::mutex> lock(g_state_mutex);

    std::stringstream ss;
    ss << std::fixed << std::setprecision(3);
    ss << "load_time_ms=" << g_load_time_ms.load() << ";";
    ss << "ttft_ms=" << g_ttft_ms.load() << ";";
    ss << "tokens=" << g_tokens_generated.load() << ";";
    ss << "speed_tps=" << g_speed_tps.load() << ";";
    ss << "active=" << (g_generation_active.load() ? "true" : "false");
    return env->NewStringUTF(ss.str().c_str());
}

// --------------------------------------------------------------------------
// JNI: unload model and free native resources
// --------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_minis_llama_diagnostic_NativeBridge_nativeUnload(JNIEnv * /*env*/, jobject /*unused*/) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    unload_model_locked();
    LOGi("Model unloaded");
}

// --------------------------------------------------------------------------
// JNI: shutdown backends completely
// --------------------------------------------------------------------------
extern "C"
JNIEXPORT void JNICALL
Java_com_minis_llama_diagnostic_NativeBridge_nativeShutdown(JNIEnv * /*env*/, jobject /*unused*/) {
    {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        unload_model_locked();
    }
    llama_backend_free();
    LOGi("llama backend shut down");
}
