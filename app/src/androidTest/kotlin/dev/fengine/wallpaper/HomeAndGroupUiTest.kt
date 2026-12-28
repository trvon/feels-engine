package dev.fengine.wallpaper

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.TimeoutException
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UI regression checks for Home, Group creation/recreation, and Settings wallpaper-canvas controls
 * using platform accessibility (no extra test dependencies). Run on a disposable emulator:
 * instrumentation force-stops the target, which can detach live wallpaper.
 */
@RunWith(AndroidJUnit4::class)
class HomeAndGroupUiTest {
    private val automation
        get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    @Test
    fun homeDisplaysHeaderAndGroupsSection() {
        ActivityScenario.launch(MainActivity::class.java).use {
            assertVisible("FEELS ENGINE")
            assertVisible("GROUPS")
            assertVisible("New group")
        }
    }

    @Test
    fun newGroupOpensSurvivesRecreationAndDoneReturnsHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertVisible("FEELS ENGINE")
            clickText("New group")
            assertVisible("Add photos")
            scenario.recreate()
            assertVisible("Add photos")
            clickText("Done")
            assertVisible("FEELS ENGINE")
        }
    }

    @Test
    fun settingsShowsPrimarySectionsAndReturnsHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertVisible("FEELS ENGINE")
            clickText("Settings")
            assertVisible("Rotation, wallpaper and the way the app looks.")
            assertVisible("ROTATION")
            assertVisible("Shuffle photos")
            assertVisible("LOOK")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            assertVisible("FEELS ENGINE")
        }
    }

    private fun assertVisible(text: String) {
        awaitText(text)
    }

    // Await asynchronous composition/accessibility updates, not just main-thread idleness.
    private fun awaitText(text: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 5_000
        do {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            try {
                automation.waitForIdle(100, 1_000)
            } catch (_: TimeoutException) {
                // Check during animation too.
            }
            findText(text)?.let {
                return it
            }
        } while (SystemClock.uptimeMillis() < deadline)
        error("Missing text: $text; active window: ${automation.rootInActiveWindow}")
    }

    private fun clickText(text: String) {
        var node = awaitText(text)
        while (!node.isClickable) node = node.parent ?: error("No clickable ancestor for: $text")
        assertTrue("Click failed: $text", node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    private fun findText(text: String): AccessibilityNodeInfo? =
        findText(automation.rootInActiveWindow, text)

    // Traverse virtual Compose nodes, as uiautomator does; provider text-search is not universal.
    private fun findText(
        node: AccessibilityNodeInfo?,
        text: String,
    ): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString() == text) return node
        for (index in 0 until node.childCount) {
            findText(node.getChild(index), text)?.let {
                return it
            }
        }
        return null
    }
}
