package com.openfield.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.openfield.app.MainActivity
import com.openfield.app.R

/**
 * Compact 4x1 home-screen widget providing 1-tap offline shortcuts to core CRUX workspaces.
 */
class CruxQuickActionsWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_crux_quick_actions)
            views.setOnClickPendingIntent(R.id.widget_btn_chat, launchIntent(context, "com.openfield.app.ACTION_CHAT", 101))
            views.setOnClickPendingIntent(R.id.widget_btn_image, launchIntent(context, "com.openfield.app.ACTION_IMAGE", 102))
            views.setOnClickPendingIntent(R.id.widget_btn_doc, launchIntent(context, "com.openfield.app.ACTION_DOCUMENT", 103))
            views.setOnClickPendingIntent(R.id.widget_btn_solve, launchIntent(context, "com.openfield.app.ACTION_PROBLEM", 104))
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun launchIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            this.action = action
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
