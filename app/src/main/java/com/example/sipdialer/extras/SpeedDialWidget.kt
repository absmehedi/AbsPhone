package com.example.sipdialer.extras

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.example.sipdialer.MainActivity
import com.example.sipdialer.R
import com.example.sipdialer.data.preferences.AppPreferences
import com.example.sipdialer.premium.PremiumManager

/**
 * Home-screen speed-dial widget (Premium). Shows the first four speed-dial entries; a tap starts
 * the call through the app. Free users see a prompt that opens the Premium screen.
 */
class SpeedDialWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, build(context)) }
    }

    companion object {
        private val ITEMS = intArrayOf(R.id.widget_item1, R.id.widget_item2, R.id.widget_item3, R.id.widget_item4)

        /** Redraws every placed widget (after speed dial or Premium changes). */
        fun refresh(context: Context) {
            val mgr = AppWidgetManager.getInstance(context) ?: return
            val ids = runCatching { mgr.getAppWidgetIds(ComponentName(context, SpeedDialWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            val views = build(context)
            ids.forEach { runCatching { mgr.updateAppWidget(it, views) } }
        }

        private fun build(context: Context): RemoteViews {
            AppPreferences.init(context)
            PremiumManager.init(context)
            val v = RemoteViews(context.packageName, R.layout.widget_speed_dial)
            val open = PendingIntent.getActivity(
                context, 100, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            v.setOnClickPendingIntent(R.id.widget_title, open)
            ITEMS.forEach { v.setViewVisibility(it, View.GONE) }
            if (!PremiumManager.isPremium) {
                val premium = PendingIntent.getActivity(
                    context, 101, Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_PREMIUM),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                v.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                v.setTextViewText(R.id.widget_empty, "Speed dial widget is a Premium feature.\nTap to unlock.")
                v.setOnClickPendingIntent(R.id.widget_empty, premium)
                return v
            }
            val entries = AppPreferences.settings.value.speedDial.toSortedMap().entries.take(ITEMS.size)
            if (entries.isEmpty()) {
                v.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                v.setTextViewText(R.id.widget_empty, "No speed dial yet.\nAdd one in Settings › Speed dial.")
                v.setOnClickPendingIntent(R.id.widget_empty, open)
                return v
            }
            v.setViewVisibility(R.id.widget_empty, View.GONE)
            entries.forEachIndexed { i, (key, raw) ->
                val name = raw.substringBefore('|')
                val number = raw.substringAfter('|')
                val id = ITEMS[i]
                v.setViewVisibility(id, View.VISIBLE)
                v.setTextViewText(id, "$key  ·  ${name.ifBlank { number }}")
                val call = Intent(context, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_WIDGET_CALL)
                    .setData(Uri.fromParts("absphone", number, null))
                v.setOnClickPendingIntent(
                    id, PendingIntent.getActivity(context, 200 + i, call, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                )
            }
            return v
        }
    }
}
