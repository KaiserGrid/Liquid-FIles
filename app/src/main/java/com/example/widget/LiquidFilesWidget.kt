package com.example.widget

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.MainActivity
import java.util.Locale

class LiquidFilesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LiquidFilesWidget()
}

/**
 * Jetpack Glance home screen widget displaying live device storage usage
 * and quick-launch buttons for Search, Files, and Safe Vault.
 */
class LiquidFilesWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (usedGb, totalGb, ratio) = runCatching {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            val total = stat.totalBytes.toDouble().coerceAtLeast(1.0)
            val avail = stat.availableBytes.toDouble()
            val used = (total - avail).coerceAtLeast(0.0)
            val gb = 1024.0 * 1024.0 * 1024.0
            Triple(used / gb, total / gb, (used / total).toFloat().coerceIn(0f, 1f))
        }.getOrDefault(Triple(0.0, 0.0, 0f))

        provideContent {
            GlanceTheme {
                WidgetBody(context, usedGb, totalGb, ratio)
            }
        }
    }

    @Composable
    private fun WidgetBody(context: Context, usedGb: Double, totalGb: Double, ratio: Float) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.surface)
                .padding(14.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Vertical.CenterVertically
            ) {
                Text(
                    text = "Liquid Files",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = GlanceModifier.defaultWeight())
                Text(
                    text = String.format(Locale.US, "%.1f / %.0f GB", usedGb, totalGb),
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
            }
            Spacer(modifier = GlanceModifier.height(8.dp))
            LinearProgressIndicator(
                progress = ratio,
                modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                color = GlanceTheme.colors.primary,
                backgroundColor = GlanceTheme.colors.surfaceVariant
            )
            Spacer(modifier = GlanceModifier.height(10.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                ShortcutChip(context, "Search", "search", GlanceModifier.defaultWeight())
                Spacer(modifier = GlanceModifier.width(8.dp))
                ShortcutChip(context, "Vault", "vault", GlanceModifier.defaultWeight())
                Spacer(modifier = GlanceModifier.width(8.dp))
                ShortcutChip(context, "Wireless", "wireless", GlanceModifier.defaultWeight())
            }
        }
    }

    @Composable
    private fun ShortcutChip(
        context: Context,
        label: String,
        target: String,
        modifier: GlanceModifier
    ) {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_OPEN_SHORTCUT
            putExtra(MainActivity.EXTRA_SHORTCUT_TARGET, target)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        Column(
            modifier = modifier
                .background(GlanceTheme.colors.secondaryContainer)
                .padding(vertical = 8.dp, horizontal = 6.dp)
                .clickable(actionStartActivity(intent)),
            horizontalAlignment = Alignment.Horizontal.CenterHorizontally
        ) {
            Text(
                text = label,
                style = TextStyle(
                    color = GlanceTheme.colors.onSecondaryContainer,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            )
        }
    }
}
