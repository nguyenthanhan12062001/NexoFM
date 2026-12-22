# Keep line numbers & source file labels cleaner while retaining diagnostics
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# Android components: Services, ContentProviders, Activities, Applications
-keep public class * extends android.app.Service { *; }
-keep public class * extends android.content.ContentProvider { *; }
-keep public class * extends android.app.Application { *; }
-keep public class * extends android.app.Activity { *; }

# Kotlinx Serialization & DTOs
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,AnnotationDefault
-keep,includedescriptorclasses class com.nexo.filemanager.**$$serializer { *; }
-keep class com.nexo.filemanager.** { *; }
-keep @kotlinx.serialization.Serializable class * { *; }
-keepclassmembers @kotlinx.serialization.Serializable class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
    @kotlinx.serialization.SerialName <fields>;
}

# Shizuku IPC & Binder
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# AndroidX SQLite Bundled & Native JNI & Indexing Database
-keep class androidx.sqlite.** { *; }
-keep class com.nexo.filemanager.nativecore.** { *; }
-keepclassmembers class com.nexo.filemanager.nativecore.NativeCore {
    native <methods>;
}
-keep class com.nexo.filemanager.index.** { *; }

# Archive, SMB, SSH/SFTP, FTP, & BouncyCastle runtime providers/reflection
-keep class net.lingala.zip4j.** { *; }
-keep class com.github.junrar.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keep class org.tukaani.xz.** { *; }
-keep class com.hierynomus.** { *; }
-keep class com.jcraft.jsch.** { *; }
-keep class org.apache.commons.net.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn org.brotli.dec.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.apache.commons.net.**
-dontwarn com.hierynomus.**
-dontwarn com.jcraft.jsch.**
-dontwarn com.jcraft.jzlib.**
-dontwarn net.i2p.crypto.eddsa.**
-dontwarn org.ietf.jgss.**
-dontwarn org.slf4j.**
-dontwarn java.beans.**
-dontwarn javax.security.auth.**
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
