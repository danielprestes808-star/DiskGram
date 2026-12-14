package com.drdisagree.diskgram

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import android.widget.RemoteViews
import com.drdisagree.diskgram.presentation.MainActivity

class DiskGramWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = render(context)

    companion object {
        fun render(context: Context, progress: String = "Abrir DiskGram") {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, DiskGramWidget::class.java))
            if (ids.isEmpty()) return
            val free = Formatter.formatFileSize(context, context.filesDir.usableSpace)
            val views = RemoteViews(context.packageName, R.layout.diskgram_widget)
            views.setTextViewText(R.id.diskgram_status, "DiskGram  ·  $free livres no aparelho\n$progress")
            views.setOnClickPendingIntent(R.id.diskgram_status, PendingIntent.getActivity(context, 0,
                Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            manager.updateAppWidget(ids, views)
        }
    }
}
