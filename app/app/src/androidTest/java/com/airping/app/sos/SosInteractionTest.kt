package com.airping.app.sos

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airping.app.ui.HoldSosButton
import com.airping.app.ui.theme.AirPingTheme
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SosInteractionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun accessibleConfirmationKeepsTheDelayInTheDarkTheme() {
        val activations = AtomicInteger()
        compose.setContent {
            AirPingTheme(dark = true) { HoldSosButton(enabled = true) { activations.incrementAndGet() } }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("SOS").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Send SOS").assertIsNotEnabled()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithText("Send SOS").assertIsNotEnabled()
        assertEquals(0, activations.get())
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithText("Send SOS").assertIsEnabled().performClick()
        assertEquals(1, activations.get())
    }

    @Test
    fun shortTapDoesNotActivateAndAContinuousHoldActivatesOnce() {
        val activations = AtomicInteger()
        compose.setContent { AirPingTheme { HoldSosButton(enabled = true) { activations.incrementAndGet() } } }
        val sos = compose.onNodeWithText("SOS")
        sos.performTouchInput { click() }
        assertEquals(0, activations.get())

        compose.mainClock.autoAdvance = false
        sos.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_500)
        assertEquals(0, activations.get())
        compose.mainClock.advanceTimeBy(800)
        assertEquals(1, activations.get())
        compose.mainClock.advanceTimeBy(1_000)
        sos.performTouchInput { up() }
        assertEquals(1, activations.get())
    }
}
