# ===== KaraNavi Release R8 / ProGuard Rules =====

# Keep kotlinx.serialization @Serializable classes and generated serializers
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.karanavi.app.**$$serializer { *; }
-keepclassmembers class com.karanavi.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.karanavi.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Retrofit service interfaces and Bilibili/OpenAI/Backup DTOs
-keep interface com.karanavi.app.data.api.BilibiliApi { *; }
-keep class com.karanavi.app.data.api.model.** { *; }
-keep class com.karanavi.app.data.api.ai.** { *; }
-keep class com.karanavi.app.domain.sync.** { *; }
-keep class com.karanavi.app.data.repository.KaraNaviBackupBundle { *; }
-keep class com.karanavi.app.data.repository.Backup** { *; }

# Keep Room entities, DAOs and projection models
-keep class com.karanavi.app.data.db.entity.** { *; }
-keep class com.karanavi.app.data.db.model.** { *; }
-keep class com.karanavi.app.data.db.dao.** { *; }

# Suppress harmless optional platform references in OkHttp / Conscrypt / Retrofit
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn retrofit2.Platform$Java8
