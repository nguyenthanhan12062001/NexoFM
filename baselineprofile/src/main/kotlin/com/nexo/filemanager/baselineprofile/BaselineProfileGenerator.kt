package com.nexo.filemanager.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates a Baseline Profile and Startup Profile covering Nexo File's critical user journeys:
 * 1. Cold app launch & Home dashboard settle (`includeInStartupProfile = true`)
 * 2. Browse tab list/grid scrolling & folder navigation
 * 3. Archive / ZIP inspection & preview dialog code paths
 * 4. Search tab query typing & category filtering
 *
 * Run on a connected API 33+ device or Gradle Managed Device:
 *   ./gradlew :app:generateReleaseBaselineProfile
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generateStartupAndCoreJourneys() {
        rule.collect(
            packageName = TARGET_PACKAGE,
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()
            device.waitForIdle()

            // Dismiss first-launch onboarding if visible so core tabs are exercised.
            device.findObject(By.res("onboarding_start_button"))?.let { startBtn ->
                startBtn.click()
                device.waitForIdle()
            }

            // 1. Scroll Home dashboard slightly to warm up overview cards & recent list.
            device.findObject(By.scrollable(true))?.let { homeScroller ->
                homeScroller.scroll(Direction.DOWN, 0.5f)
                device.waitForIdle()
            }

            // 2. Navigate to Browse tab and scroll through files/folders.
            val browseTab = device.findObject(By.descContains("Browse"))
                ?: device.findObject(By.text("Browse"))
            browseTab?.click()
            device.waitForIdle()

            device.wait(Until.hasObject(By.scrollable(true)), 3_000)
            device.findObject(By.scrollable(true))?.let { browseList ->
                browseList.setGestureMargin(device.displayWidth / 5)
                repeat(3) {
                    browseList.fling(Direction.DOWN)
                    device.waitForIdle()
                }
                repeat(2) {
                    browseList.fling(Direction.UP)
                    device.waitForIdle()
                }
                device.findObject(By.res("browse_scroll_to_top"))?.let { topBtn ->
                    topBtn.click()
                    device.waitForIdle()
                }
            }

            // 3. Exercise ZIP / Archive browsing or view-mode dialogs if present on device.
            device.findObject(By.res("browse_view_mode_button"))?.let {
                it.click()
                device.waitForIdle()
                device.pressBack()
            }
            val zipEntry = device.findObject(By.textEndsWith(".zip"))
                ?: device.findObject(By.textEndsWith(".apk"))
            zipEntry?.let { archiveRow ->
                archiveRow.click()
                device.waitForIdle()
                device.findObject(By.textContains("Browse"))?.let { browseBtn ->
                    browseBtn.click()
                    device.wait(Until.hasObject(By.res("zip_extract_all_button")), 3_000)
                    device.findObject(By.scrollable(true))?.let { zipList ->
                        zipList.fling(Direction.DOWN)
                        device.waitForIdle()
                    }
                    device.pressBack()
                }
            }

            // 4. Navigate to Search tab and run a lightweight query.
            val searchTab = device.findObject(By.descContains("Search"))
                ?: device.findObject(By.text("Search"))
            searchTab?.click()
            device.waitForIdle()

            device.findObject(By.res("search_query_field"))?.let { queryField ->
                queryField.click()
                queryField.text = "zip"
                device.waitForIdle()
            }
        }
    }

    private companion object {
        const val TARGET_PACKAGE = "com.nexo.filemanager.an"
    }
}
