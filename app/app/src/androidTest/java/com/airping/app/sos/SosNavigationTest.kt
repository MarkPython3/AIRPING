package com.airping.app.sos

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airping.app.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses the real activity, ViewModel and saved state without creating or changing incidents. */
@RunWith(AndroidJUnit4::class)
class SosNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun emergencyIsReachableAndBackReturnsToTheApplication() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Nearby").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Emergency SOS").fetchSemanticsNodes().isNotEmpty()
        }
        val onboarding = compose.onAllNodesWithText("Nearby").fetchSemanticsNodes().isEmpty()
        compose.onNodeWithText(if (onboarding) "Emergency SOS" else "SOS").performClick()
        compose.onNodeWithTag("sos-screen").assertIsDisplayed()
        compose.onNodeWithText("Emergency SOS").assertIsDisplayed()
        pressBack()
        compose.onNodeWithTag("sos-screen").assertDoesNotExist()
        if (!onboarding) {
            compose.onNodeWithText("Settings").performClick()
            compose.onNodeWithText("Open SOS and gateway settings").performScrollTo().performClick()
            compose.onNodeWithTag("sos-screen").assertIsDisplayed()
        }
    }
}
