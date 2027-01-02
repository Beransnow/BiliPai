package com.android.purebilibili.app

import android.app.NotificationManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppNotificationChannelsTest {
    @Test
    fun messageChannelAllowsAlertsAndBadges() {
        val channel = resolveAppNotificationChannels().single { it.id == MESSAGE_NOTIFICATION_CHANNEL_ID }
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, channel.importance)
        assertTrue(channel.showBadge)
        assertFalse(channel.silent)
    }

    @Test
    fun residentServiceDoesNotSoundOrCountAsUnreadMessage() {
        val channel = resolveAppNotificationChannels().single { it.id == MESSAGE_NOTIFICATION_SERVICE_CHANNEL_ID }
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertFalse(channel.showBadge)
        assertTrue(channel.silent)
    }

    @Test
    fun downloadAndLiveUpdateChannelsResolveByIdForOnDemandCreation() {
        val download = resolveAppNotificationChannelSpec(DOWNLOAD_NOTIFICATION_CHANNEL_ID)
        val liveUpdate = resolveAppNotificationChannelSpec(LIVE_UPDATE_NOTIFICATION_CHANNEL_ID)
        val liveReserve = resolveAppNotificationChannelSpec(LIVE_RESERVE_NOTIFICATION_CHANNEL_ID)

        assertEquals(DOWNLOAD_NOTIFICATION_CHANNEL_ID, download?.id)
        assertEquals(NotificationManager.IMPORTANCE_LOW, download?.importance)
        assertEquals(LIVE_UPDATE_NOTIFICATION_CHANNEL_ID, liveUpdate?.id)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, liveUpdate?.importance)
        assertEquals(LIVE_RESERVE_NOTIFICATION_CHANNEL_ID, liveReserve?.id)
    }
}
