package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.onboarding.OnboardingScreen
import com.nexo.filemanager.designsystem.theme.NexoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Nexo File", appName)
    }

    @Test
    fun `onboarding displays hero and start actions`() {
        composeRule.setContent {
            NexoTheme(dynamicColor = false) {
                OnboardingScreen(
                    hasStoragePermission = false,
                    onGrantPermission = {},
                    onComplete = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_skip_button").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_grant_button").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_start_button").assertIsDisplayed()
    }
}
