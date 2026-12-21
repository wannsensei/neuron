# NEURON R8 / ProGuard keep rules

# Preserve WorkManager workers referenced by reflection
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.example.NeuronApplication

# Preserve JNI native bridge methods and callbacks
-keepclasseswithmembers class com.example.integrations.llama.LlamaNativeBridge {
    native <methods>;
}
-keepclasseswithmembers class com.example.integrations.rust.NeuronRustBridge {
    native <methods>;
}

# Preserve Moshi generated adapters & Room generated implementations
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keep class * extends androidx.room.RoomDatabase
-keep class * extends androidx.room.RoomDatabase$Migration

# Preserve Kotlin metadata for Moshi / Coroutines
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class kotlin.Metadata { *; }

# Suppress optional OkHttp / JVM platform provider notices during R8
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
