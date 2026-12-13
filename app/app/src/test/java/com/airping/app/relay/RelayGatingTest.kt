package com.airping.app.relay

import com.airping.app.data.UserIdentity
import com.airping.app.network.PermissionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class RelayGatingTest {
    private val me = UserIdentity(UUID.fromString("00776655-4433-2211-8899-aabbccddeeff"), "Ana")
    private val granted = listOf(PermissionStatus("scan", "Bluetooth scan", true), PermissionStatus("connect", "Bluetooth connect", true))
    private val missing = listOf(PermissionStatus("scan", "Bluetooth scan", true), PermissionStatus("connect", "Bluetooth connect", false))

    @Test
    fun meshRunsWhileVisibleOrRelayingAndNeverWithoutPermissions() {
        assertTrue(meshEnabled(visible = true, relaying = false, grants = granted))
        assertTrue(meshEnabled(visible = false, relaying = true, grants = granted))
        assertTrue(meshEnabled(visible = true, relaying = true, grants = granted))
        assertFalse(meshEnabled(visible = false, relaying = false, grants = granted))
        assertFalse(meshEnabled(visible = true, relaying = true, grants = missing))
        // Before the first permission check there is no list at all: stay off.
        assertFalse(meshEnabled(visible = true, relaying = true, grants = emptyList()))
    }

    @Test
    fun relayStartsOnlyFromAVisibleScreenWithANameAndEveryPermission() {
        fun start(
            enabled: Boolean = true, visible: Boolean = true, stopped: Boolean = false, failed: Boolean = false,
            identity: UserIdentity? = me, grants: List<PermissionStatus> = granted
        ) = shouldStartRelay(enabled, visible, stopped, failed, identity, grants)

        assertTrue(start())
        assertFalse("kill switch", start(enabled = false))
        assertFalse("Android 12+ refuses background starts", start(visible = false))
        assertFalse("the person tapped Stop", start(stopped = true))
        assertFalse("Android refused it already", start(failed = true))
        assertFalse("no profile yet", start(identity = null))
        assertFalse("onboarding: no name yet", start(identity = me.copy(username = "")))
        assertFalse("a Nearby permission is missing", start(grants = missing))
        assertFalse("permissions not read yet", start(grants = emptyList()))
    }

    @Test
    fun stopHoldsUntilAirPingIsOpenedAgain() {
        val gate = RelayGate()
        gate.setVisible(true)
        gate.serviceStarted()
        assertTrue(gate.relaying.value)

        gate.stopByUser()
        assertFalse(gate.relaying.value)
        assertTrue(gate.stoppedByUser.value)
        // Still on screen (the shade was pulled over AirPing): Stop is respected.
        gate.setVisible(true)
        assertTrue(gate.stoppedByUser.value)

        gate.setVisible(false)
        assertTrue(gate.stoppedByUser.value)
        gate.setVisible(true)
        assertFalse("opening AirPing again resumes relaying", gate.stoppedByUser.value)
    }

    @Test
    fun aRefusedServiceFallsBackToForegroundOnlyAndRetriesOnTheNextOpen() {
        val gate = RelayGate()
        gate.setVisible(true)
        gate.serviceFailed()
        assertTrue(gate.failed.value)
        assertFalse(gate.relaying.value)
        assertTrue("the screen stays on, as in the foreground-only build", keepScreenOn(gate.relaying.value, false, false))

        gate.setVisible(false)
        gate.setVisible(true)
        assertFalse(gate.failed.value)
        gate.serviceStarted()
        assertTrue(gate.relaying.value)
        gate.serviceStopped()
        assertFalse(gate.relaying.value)
    }

    @Test
    fun leavingTheAppDoesNotStopTheRelay() {
        val gate = RelayGate()
        gate.setVisible(true)
        gate.serviceStarted()
        gate.setVisible(false)
        assertTrue(gate.relaying.value)
        assertTrue(meshEnabled(gate.visible.value, gate.relaying.value, granted))
    }

    @Test
    fun theScreenStaysOnOnlyWhereItStillMatters() {
        assertTrue("no relay: the mesh lives with the screen", keepScreenOn(relaying = false, sosLive = false, organizer = false))
        assertFalse("relaying: the phone can sleep in a pocket", keepScreenOn(relaying = true, sosLive = false, organizer = false))
        assertTrue("a live SOS keeps its progress readable", keepScreenOn(relaying = true, sosLive = true, organizer = false))
        assertTrue("Festival HQ sits on stage", keepScreenOn(relaying = true, sosLive = false, organizer = true))
    }

    @Test
    fun statusLineCountsLinkedPhones() {
        assertEquals("Looking for phones nearby", relayStatusText(0))
        assertEquals("Relaying for 1 phone nearby", relayStatusText(1))
        assertEquals("Relaying for 3 phones nearby", relayStatusText(3))
    }
}
