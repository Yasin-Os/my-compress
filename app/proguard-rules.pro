# Keep JNI entry points for MozJPEG and Zstandard
-keep class com.github.luben.zstd.** { *; }
-keep class com.yasin.mycompress.engine.image.MozJpegNative { *; }

# Keep WorkManager CoroutineWorker constructors
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Keep human-readable class names & line numbers for clear crash diagnostics while allowing full R8 dead-code elimination
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
