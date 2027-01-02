@file:JvmName("NativeBridge")
package com.minis.llama.diagnostic

/**
 * JNI bindings for the llama.cpp diagnostic native library.
 *
 * Native methods map to functions in ai_chat.cpp (adapted from ggml-org/llama.cpp
 * official Android example, v1.0.0, MIT license).
 *
 * The C++ symbols are exported directly, so the mangled name must match this
 * file exactly:
 *   package com.minis.llama.diagnostic + class NativeBridge + method name
 *   => Java_com_minis_llama_diagnostic_NativeBridge_<method>
 *
 * NOTE: llama.cpp v1.0.0 does NOT expose llama_cancel via JNI. Cancellation is
 * implemented natively with an atomic flag that is checked between generated
 * tokens; a single long-running native call is not interrupted by it.
 */
external fun nativeInit(nativeLibDir: String)
external fun nativeLoad(modelPath: String): Int
external fun nativePrepare(): Int
external fun nativeProcessSystemPrompt(systemPrompt: String): Int
external fun nativeProcessUserPrompt(userPrompt: String, nPredict: Int): Int
external fun nativeGenerateNextToken(): String?
external fun nativeCancel()
external fun nativeGetMetrics(): String
external fun nativeUnload()
external fun nativeShutdown()
