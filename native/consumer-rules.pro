# Keep JNI entrypoints called from C++
-keepclasseswithmembernames class * {
    native <methods>;
}
