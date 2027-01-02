package dev.anilbeesetti.nextplayer.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import dev.anilbeesetti.nextplayer.MainActivity
import dev.anilbeesetti.nextplayer.R
import dev.anilbeesetti.nextplayer.feature.capture.CapturePermissionActivity

/**
 * Lightweight OLED Home Screen Widget with two one-tap shortcuts:
 * - Resume last video ("آخر فيديو")
 * - Start screen recording ("بدء التسجيل")
 */
class MoshaghelWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (widgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    companion object {
        private const val REQUEST_RESUME = 4101
        private const val REQUEST_RECORD = 4102

        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
        ) {
            val views = RemoteViews(context.packageName, R.layout.moshaghel_widget)

            val resumeIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val resumePendingIntent = PendingIntent.getActivity(
                context,
                REQUEST_RESUME,
                resumeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_btn_resume, resumePendingIntent)

            val recordIntent = Intent(context, CapturePermissionActivity::class.java).apply {
                putExtra(
                    CapturePermissionActivity.EXTRA_MODE,
                    CapturePermissionActivity.MODE_RECORD,
                )
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            }
            val recordPendingIntent = PendingIntent.getActivity(
                context,
                REQUEST_RECORD,
                recordIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_btn_record, recordPendingIntent)

            runCatching {
                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }
    }
}
