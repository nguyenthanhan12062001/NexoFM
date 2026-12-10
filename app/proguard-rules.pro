# Keep line numbers & source file labels cleaner while retaining diagnostics
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# Kotlinx Serialization (Nav routes, GitHubAutoUpdater DTOs, PowerFeatureModels, UpdateModels)
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keep,includedescriptorclasses class com.nexo.filemanager.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-keepclassmembers class com.nexo.filemanager.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}

# Shizuku IPC & Binder
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# AndroidX SQLite Bundled & Native JNI
-keep class androidx.sqlite.driver.bundled.** { *; }
-keep class com.nexo.filemanager.nativecore.** { *; }

# Archive, SMB, SSH/SFTP, FTP, & BouncyCastle runtime providers/reflection
-keep class net.lingala.zip4j.** { *; }
-keep class com.github.junrar.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keep class com.hierynomus.** { *; }
-keep class com.jcraft.jsch.** { *; }
-keep class org.apache.commons.net.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.apache.commons.net.**
-dontwarn com.hierynomus.**
-dontwarn com.jcraft.jsch.**
-dontwarn com.github.junrar.**
-dontwarn net.lingala.zip4j.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn javax.naming.**
-dontwarn java.lang.management.**
-dontwarn javax.el.**
-dontwarn net.engio.mbassy.**
-keep class net.engio.mbassy.** { *; }
