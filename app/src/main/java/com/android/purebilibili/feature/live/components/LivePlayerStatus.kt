package com.android.purebilibili.feature.live.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.android.purebilibili.core.ui.components.AppText

/** 全屏控制栏的时间、电量只观察系统广播，不参与播放器状态与流切换。 */
@Composable
internal fun LivePlayerStatus(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var battery by remember(context) { mutableStateOf<Int?>(null) }
    var time by remember(context) { mutableStateOf(DateFormat.format("HH:mm", System.currentTimeMillis()).toString()) }
    DisposableEffect(context) {
        fun update(intent: Intent?) {
            time = DateFormat.format("HH:mm", System.currentTimeMillis()).toString()
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (level >= 0 && scale > 0) battery = (level * 100 / scale).coerceIn(0, 100)
            }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) = update(intent)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        update(ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED))
        onDispose { context.unregisterReceiver(receiver) }
    }
    val statusColor = Color.White.copy(alpha = 0.85f)
    val statusStyle = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppText(
            text = battery?.let { "$it%" } ?: "—%",
            color = statusColor,
            style = statusStyle,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.widthIn(min = 30.dp),
        )
        AppText(
            text = time,
            color = statusColor,
            style = statusStyle,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.widthIn(min = 36.dp),
        )
    }
}
