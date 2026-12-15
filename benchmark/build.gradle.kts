plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.nexo.filemanager.benchmark"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { testTask ->
                val localRoboDir = file("/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7")
                if (localRoboDir.exists()) {
                    testTask.systemProperty("robolectric.offline", "true")
                    testTask.systemProperty("robolectric.dependency.dir", localRoboDir.absolutePath)
                }
            }
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":index"))
    implementation(project(":native"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.sqlite)
    testImplementation(libs.androidx.sqlite.framework)
    testImplementation(libs.robolectric)
}
