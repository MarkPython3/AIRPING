package com.airping.app.relay

import com.airping.app.data.UserIdentity
import com.airping.app.network.PermissionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

/**
 * Who keeps the mesh alive: a visible AirPing screen, the background relay service, or nobody.
 *
 * Pure state, so the start and stop rules can be tested on the JVM. [AirPingRuntime] owns one.
 */
class RelayGate {
    private val visibleState = MutableStateFlow(false)
    private val relayingState = MutableStateFlow(false)
    private val stoppedState = MutableStateFlow(false)
    private val failedState = MutableStateFlow(false)

    /** An AirPing activity is started (on screen). */
    val visible: StateFlow<Boolean> = visibleState.asStateFlow()

    /** The relay service is running in the foreground, so the mesh survives the screen going off. */
    val relaying: StateFlow<Boolean> = relayingState.asStateFlow()

    /** The person tapped Stop on the notification. Cleared the next time AirPing comes on screen. */
    val stoppedByUser: StateFlow<Boolean> = stoppedState.asStateFlow()

    /** Android refused the foreground service. AirPing falls back to relaying only while on screen. */
    val failed: StateFlow<Boolean> = failedState.asStateFlow()

    fun setVisible(visible: Boolean) {
        if (visible && !visibleState.value) {
            // Opening AirPing again is the way back from Stop, and a fresh chance after a refusal.
            stoppedState.value = false
            failedState.value = false
        }
        visibleState.value = visible
    }

    fun serviceStarted() {
        failedState.value = false
        relayingState.value = true
    }

    fun serviceFailed() {
        relayingState.value = false
        failedState.value = true
    }

    fun serviceStopped() {
        relayingState.value = false
    }

    fun stopByUser() {
        stoppedState.value = true
        relayingState.value = false
    }
}

internal fun allGranted(grants: List<PermissionStatus>) = grants.isNotEmpty() && grants.all { it.granted }

/** Nearby runs while someone needs it: the screen, or the relay service. Never without permissions. */
fun meshEnabled(visible: Boolean, relaying: Boolean, grants: List<PermissionStatus>): Boolean =
    (visible || relaying) && allGranted(grants)

/** The (profile, enabled) pairs the runtime hands to NetworkController.configure. */
fun meshSwitch(
    identity: Flow<UserIdentity?>, gate: RelayGate, grants: Flow<List<PermissionStatus>>
): Flow<Pair<UserIdentity?, Boolean>> =
    combine(identity, gate.visible, gate.relaying, grants) { me, visible, relaying, granted ->
        me to meshEnabled(visible, relaying, granted)
    }

/**
 * Start the relay service only from a visible screen (Android 12+ refuses background starts),
 * only once the person has a name and every Nearby permission, and never against their Stop.
 */
fun shouldStartRelay(
    backgroundEnabled: Boolean,
    visible: Boolean,
    stoppedByUser: Boolean,
    failed: Boolean,
    me: UserIdentity?,
    grants: List<PermissionStatus>
): Boolean = backgroundEnabled && visible && !stoppedByUser && !failed &&
    me?.username?.isNotEmpty() == true && allGranted(grants)

/**
 * Hold the screen on only where it still matters. Without a running relay the mesh lives and dies
 * with the screen, so keep it on exactly as the foreground-only build did. With the relay running,
 * keep it on only for a live SOS (the person in trouble watches the progress) and on Festival HQ
 * (the organizer phone sits on stage).
 */
fun keepScreenOn(relaying: Boolean, sosLive: Boolean, organizer: Boolean): Boolean =
    !relaying || sosLive || organizer

/** The ongoing notification's line. */
fun relayStatusText(connected: Int): String = when (connected) {
    0 -> "Looking for phones nearby"
    1 -> "Relaying for 1 phone nearby"
    else -> "Relaying for $connected phones nearby"
}
