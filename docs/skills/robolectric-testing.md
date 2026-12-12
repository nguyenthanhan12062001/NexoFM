---
name: "robolectric-testing"
description: >-
  Expert assistant for Robolectric testing in Android.
  Provides patterns for fast, local JVM tests for Critical User Journeys (CUJs)
  and application logic without requiring an emulator.
---

## Robolectric Testing

This skill outlines the steps and best practices for writing and running fast
local tests using Robolectric.

### Mandates (ALWAYS/NEVER)

-   **ALWAYS** use **Robolectric** for fast, local JVM tests and Critical User
    Journeys (CUJs).
-   **ALWAYS** wait for UI to be idle using `composeTestRule.waitForIdle()`
    before capturing or asserting state in Compose UI tests.
-   **NEVER** attempt to write or run traditional instrumented tests that
    require an Android Emulator or ADB.

### When Tests are Required

Tests are not required for initial prototypes or exploratory work. However, when
tests are needed (e.g., user request, complex logic, regression prevention):

-   Use **Robolectric** for local JVM tests and CUJs.

### Setup Checklist

> [!NOTE]
>
> In the default AI Studio Android template, Robolectric is **pre-configured**
> in `libs.versions.toml` and `app/build.gradle.kts`. You can likely skip setup
> and jump to **Core Components**.

1.  **Dependencies**:
    -   `testImplementation(libs.robolectric)`
    -   `testImplementation(libs.androidx.compose.ui.test.junit4)`

### Core Components

#### Standard Robolectric Test (CUJ Testing)

Use `RobolectricTestRunner` to simulate Android environment on the JVM.

```kotlin
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Keep pinned to 36; Robolectric 4.16.1 does not support API 37
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("helloworld", appName)
    }
}
```

### Running Tests via Gradle

Use the following command to run unit and Robolectric tests:

-   `./gradlew :app:testDebugUnitTest`

### Best Practices for Deterministic Testing

-   **Stabilize UI**: Always wait for animations to finish and data to load. Use
    `waitForIdle()`.
-   **Control Randomness**: Use fakes or dependency injection to provide static
    data.
-   **Consistent Environment**: Always keep `@Config(sdk = [36])` pinned on
    Robolectric test classes. Even when `compileSdk` and `targetSdk` are 37,
    Robolectric 4.16.1 does not support API 37 and throws
    `IllegalArgumentException` if `@Config(sdk = [36])` is omitted or raised to
    `[37]`.
-   **Use TestTags**: Target elements reliably using
    `Modifier.testTag("tag_name")`.
