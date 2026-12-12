# Keep rules for the shrunk (R8) release. The libraries the app uses (Media3, Room, WorkManager, OkHttp, Coil,
# kotlinx.serialization, Google sign-in) bring their own rules; this file only adds what is specific to the app.

# Readable stack traces in crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization: keep the generated serializers of the app's own @Serializable classes (library.json,
# release info, saved settings), so their field names in JSON never change.
-keepclassmembers @kotlinx.serialization.Serializable class no.highres.audiobook.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class no.highres.audiobook.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class no.highres.audiobook.**$$serializer { *; }

# Enums stored by name in Room and DataStore.
-keepclassmembers enum no.highres.audiobook.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
