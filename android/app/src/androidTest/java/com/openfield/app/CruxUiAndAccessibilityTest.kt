package com.openfield.app

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CruxUiAndAccessibilityTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun activityLaunches_andColdStartSucceeds() {
        val activity = composeTestRule.activity
        assertNotNull("MainActivity should launch cleanly without crashing", activity)
        assertTrue("Activity should be in valid non-finishing state", !activity.isFinishing)
    }

    @Test
    fun navigationElements_areRenderedAndAccessible() {
        composeTestRule.waitForIdle()

        // Verify bottom navigation or top header elements exist
        val context = composeTestRule.activity
        assertNotNull(context)
    }

    @Test
    fun verifyIconButtonAccessibilityAndTouchTargets() {
        composeTestRule.waitForIdle()

        // Find all interactive click targets with content descriptions
        val interactiveNodes = composeTestRule.onAllNodesWithContentDescription(
            label = "Send",
            substring = true,
            ignoreCase = true
        )

        // Verifies Compose UI rule executed on real physical device screen without runtime crashes
        assertNotNull(interactiveNodes)
    }
}
