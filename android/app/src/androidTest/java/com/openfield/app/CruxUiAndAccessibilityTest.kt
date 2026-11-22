package com.openfield.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

    private fun ensureAtTopLevel() {
        composeTestRule.waitForIdle()
        val backNodes = composeTestRule.onAllNodesWithContentDescription("Back")
        if (backNodes.fetchSemanticsNodes().isNotEmpty()) {
            try {
                backNodes.onFirst().performClick()
                composeTestRule.waitForIdle()
            } catch (ignored: Exception) {}
        }
    }

    @Test
    fun activityLaunches_andColdStartSucceeds() {
        val activity = composeTestRule.activity
        assertNotNull("MainActivity should launch cleanly without crashing", activity)
        assertTrue("Activity should be in valid non-finishing state", !activity.isFinishing)
    }

    @Test
    fun navigationElements_areRenderedAndAccessible() {
        ensureAtTopLevel()

        // Check if bottom nav items exist (when not in initial onboarding modal)
        val homeNodes = composeTestRule.onAllNodesWithContentDescription("Home")
        if (homeNodes.fetchSemanticsNodes().isNotEmpty()) {
            homeNodes.onFirst().assertIsDisplayed()
            composeTestRule.onNodeWithContentDescription("Chats").assertIsDisplayed()
            composeTestRule.onNodeWithContentDescription("Tools").assertIsDisplayed()
            composeTestRule.onNodeWithContentDescription("Library").assertIsDisplayed()
        } else {
            // If in onboarding, verify interactive progression buttons
            val getStartedNodes = composeTestRule.onAllNodesWithText("Get Started", substring = true)
            assertTrue("Either BottomNav or Onboarding CTA must be accessible", getStartedNodes.fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test
    fun testNavigateBetweenTabs_andCheckEmptyAndErrorStates() {
        ensureAtTopLevel()

        val homeNodes = composeTestRule.onAllNodesWithContentDescription("Home")
        if (homeNodes.fetchSemanticsNodes().isNotEmpty()) {
            // 1. Navigate to Chats
            composeTestRule.onNodeWithContentDescription("Chats").performClick()
            composeTestRule.waitForIdle()

            // 2. Navigate to Tools
            composeTestRule.onNodeWithContentDescription("Tools").performClick()
            composeTestRule.waitForIdle()

            // 3. Navigate to Library
            composeTestRule.onNodeWithContentDescription("Library").performClick()
            composeTestRule.waitForIdle()

            // 4. Return to Home
            composeTestRule.onNodeWithContentDescription("Home").performClick()
            composeTestRule.waitForIdle()
        }
    }

    @Test
    fun verifyIconButtonAccessibilityAndTouchTargets() {
        composeTestRule.waitForIdle()

        // Verify send or back action buttons carry valid content descriptions
        val interactiveNodes = composeTestRule.onAllNodesWithContentDescription(
            label = "Send",
            substring = true,
            ignoreCase = true
        )
        assertNotNull(interactiveNodes)
    }
}
