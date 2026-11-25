# Proguard rules for llama-diagnostic
# Keep JNI native methods exposed by NativeBridge (top-level external funs
# are compiled as static methods on this facade class).
-keep class com.minis.llama.diagnostic.NativeBridge { *; }
-keepclassmembers class com.minis.llama.diagnostic.NativeBridge {
    native <methods>;
}

# Keep llama.cpp native library symbols
-keep class com.minis.llama.diagnostic.InferenceEngineImpl { *; }

# Keep ViewModel
-keep class com.minis.llama.diagnostic.DiagnosticViewModel { *; }
