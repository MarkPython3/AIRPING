package com.airping.app.relay

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.airping.app.AirPingRuntime
import com.airping.app.R
import com.airping.app.diagnostics.logLine
import com.airping.app.network.LinkPhase
import com.airping.app.sos.SosDemo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Three channels, loudest last:
 * - relay: the quiet ongoing "AirPing mesh on" line with a Stop action.
 * - messages: chats that arrive while AirPing is off screen.
 * - sos: Festival HQ's reply to your SOS, and on Festival HQ an incoming SOS.
 *
 * Every post is a no-op when notifications are off: they are a courtesy, never a dependency.
 */
object AirPingNotifications {
    const val STATUS_ID = 1
    private const val SOS_RECEIPT_ID = 2
    private const val RELAY = "relay"
    private const val MESSAGES = "messages"
    private const val SOS = "sos"
    private const val SIGNAL = 0xFF4FD787.toInt()
    private const val DANGER = 0xFFFF453A.toInt()

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            manager.createNotificationChannels(listOf(
                NotificationChannel(RELAY, "Mesh relay", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows while AirPing keeps relaying with the screen off."
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                },
                NotificationChannel(MESSAGES, "Messages", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Chats that arrive over the mesh while AirPing is closed."
                },
                NotificationChannel(SOS, "SOS", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Replies from Festival HQ, and SOS alerts on the organizer phone."
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 400, 200, 400)
                }
            ))
        }
    }

    fun status(context: Context, connected: Int, organizer: Boolean): Notification {
        val stop = PendingIntent.getService(
            context, 1, Intent(context, AirPingService::class.java).setAction(AirPingService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, RELAY)
            .setSmallIcon(R.drawable.ic_stat_airping)
            .setColor(SIGNAL)
            .setContentTitle(if (organizer) "Festival HQ is listening" else "AirPing mesh on")
            .setContentText(relayStatusText(connected))
            .setContentIntent(open(context))
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    /** Keep the ongoing line current: how many phones this one is linked to. */
    fun watchStatus(context: Context, rt: AirPingRuntime): Job = rt.scope.launch {
        combine(
            rt.network.state.map { state -> state.links.count { it.phase == LinkPhase.CONNECTED } },
            rt.identity.map { it?.deviceId == SosDemo.adminId }
        ) { connected, organizer -> connected to organizer }
            .distinctUntilChanged()
            .collect { (connected, organizer) -> post(context, STATUS_ID, status(context, connected, organizer)) }
    }

    /**
     * Announce what arrives while AirPing is off screen. The in-app banners and sounds cover the
     * visible case, so nothing is doubled. Separate from Festival HQ's dashboard loop on purpose:
     * a notification can never delay or replace an SOS post.
     */
    fun watchIncoming(context: Context, rt: AirPingRuntime): List<Job> {
        val fresh = FreshMessages()
        val incoming = rt.scope.launch {
            rt.messages.recentIncoming().catch { emit(emptyList()) }.collect { rows ->
                val arrived = fresh.take(rows)
                if (rt.relay.visible.value) return@collect
                for (message in arrived) {
                    // A courtesy: a failed lookup or post must never take the relay down with it.
                    try {
                        val me = rt.identity.value?.deviceId
                        val sender = rt.messages.peerName(message.peerId) ?: "Someone nearby"
                        announce(context, classify(message, me), sender)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        rt.log?.invoke(logLine("notify_failed", "error" to error.javaClass.simpleName))
                    }
                }
            }
        }
        val receipt = rt.scope.launch {
            // Wait for the profile: after a sticky restart it loads a moment after the service.
            rt.identity.filterNotNull()
                .map { it.deviceId != SosDemo.adminId }
                .distinctUntilChanged()
                .collectLatest { participant ->
                    if (!participant) return@collectLatest
                    // A fresh baseline per profile, so an SOS that already arrived is not announced again.
                    val receipts = SosReceipts()
                    rt.messages.messages(SosDemo.ADMIN_ID, 5).catch { emit(emptyList()) }.collect { trail ->
                        if (receipts.take(trail) && !rt.relay.visible.value && rt.demoSos.value != null) {
                            post(context, SOS_RECEIPT_ID, buildAlert(context, MESSAGES, "Festival HQ", "The organizers have your SOS.", false))
                        }
                    }
                }
        }
        return listOf(incoming, receipt)
    }

    private fun announce(context: Context, alert: Alert, sender: String) {
        when (alert) {
            is Alert.SosReply -> post(
                context, SOS_RECEIPT_ID,
                buildAlert(context, if (alert.resolved) MESSAGES else SOS, "Festival HQ", alert.text, !alert.resolved)
            )
            is Alert.SosIncoming -> post(
                context, ("sos/" + alert.name).hashCode(),
                buildAlert(context, SOS, "SOS from ${alert.name}", "${alert.category} · battery ${alert.battery}", true)
            )
            is Alert.SosStopped -> post(
                context, ("sos/" + alert.name).hashCode(),
                buildAlert(context, MESSAGES, "${alert.name} stopped their SOS", "No longer asking for help.", false)
            )
            is Alert.Chat -> post(context, alert.peerId.hashCode(), buildAlert(context, MESSAGES, sender, alert.body, false))
        }
    }

    private fun buildAlert(context: Context, channel: String, title: String, text: String, urgent: Boolean) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_airping)
            .setColor(if (urgent) DANGER else SIGNAL)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open(context))
            .setAutoCancel(true)
            .setCategory(if (urgent) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .build()

    /** Brings the existing task forward, the way the launcher does. */
    private fun open(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(
            context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun cancelStatus(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(STATUS_ID) }
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

    private fun post(context: Context, id: Int, notification: Notification) {
        if (!canPost(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(id, notification) }.onFailure {
            AirPingRuntime.get(context).log?.invoke(logLine("notify_failed", "error" to it.javaClass.simpleName))
        }
    }
}
