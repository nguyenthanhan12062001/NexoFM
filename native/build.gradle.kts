plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.nexo.filemanager.nativecore"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++17", "-O3", "-fvisibility=hidden")
            }
        }
    }

    // Enable CMake native build automatically when NDK & CMake are installed in the SDK
    val hasNdkAndCmake = run {
        val sdkPath = System.getenv("ANDROID_SDK_ROOT") ?: System.getenv("ANDROID_HOME")
        if (sdkPath.isNullOrBlank()) false
        else {
            val ndkExists = file("$sdkPath/ndk").listFiles()?.isNotEmpty() == true
            val cmakeExists = file("$sdkPath/cmake").listFiles()?.isNotEmpty() == true
            ndkExists && cmakeExists
        }
    }
    if (hasNdkAndCmake || project.hasProperty("forceNativeBuild")) {
        // When compiling C++ from source, ignore prebuilt jniLibs to avoid duplicate .so packaging
        sourceSets.getByName("main").jniLibs.setSrcDirs(emptyList<String>())
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}
