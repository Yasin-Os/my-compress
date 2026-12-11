# Keep app classes & JNI entry points so Room DAOs, unit tests, and CrashReporter stack traces stay 100% intact
# while R8 tree-shakes ~7.5 MB of unused AndroidX / Compose / Media3 / WorkManager / Kotlin library classes.
-keep class com.yasin.mycompress.** { *; }
-keep class com.github.luben.zstd.** { *; }

# Keep Media3 Transformer reflective video-effect factory
-keep class androidx.media3.effect.DefaultVideoFrameProcessor$Factory$Builder { *; }

# Keep WorkManager ListenableWorker constructors
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Keep human-readable class names & line numbers for clear on-device CrashReporter logs
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
