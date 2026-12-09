# Keep Kotlin reflection / metadata annotations minimally required for serialization and DI
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# kotlinx.serialization
-keepclassmembers,includedescriptorclasses class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep @kotlinx.serialization.Serializable class ** {
    static final synthetic kotlinx.serialization.KSerializer $serializer;
}
-keepclassmembers class **$$serializer {
    public static final ** INSTANCE;
    public <init>(...);
}
-keepnames class kotlinx.serialization.json.**
-dontwarn kotlinx.serialization.**

# Google Tink & protobuf-lite
-keep class com.google.crypto.tink.** { *; }
-keep class com.google.protobuf.GeneratedMessageLite { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
    <methods>;
}
-dontwarn com.google.crypto.tink.**
-dontwarn com.google.protobuf.**

# BouncyCastle scrypt KDF
-keep class org.bouncycastle.crypto.generators.SCrypt { *; }
-keep class org.bouncycastle.crypto.params.SCryptParameters { *; }
-keep class org.bouncycastle.crypto.** { *; }
-dontwarn java.lang.ClassValue
-dontwarn java.awt.**
-dontwarn org.bouncycastle.**

# Room database, entities, and DAOs
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.**

# Hilt / Dagger
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-dontwarn dagger.hilt.**

# Google Play Services (Sleep API & Google Identity Services)
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**

# Strip verbose, debug, and info logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
