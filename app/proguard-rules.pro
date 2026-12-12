# Keep JNI bridges, Room DB entities/DAOs, Android entry points, and Zstd native bindings
# while allowing R8 full mode to inline Compose lambdas, devirtualize methods, and strip dead code.
-keep class com.yasin.mycompress.engine.image.MozJpegNative { *; }
-keep class com.yasin.mycompress.data.db.** { *; }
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
