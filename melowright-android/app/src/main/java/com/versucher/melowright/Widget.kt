package com.versucher.melowright

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        try { c.startForegroundService(Intent(c, StripService::class.java).putExtra("act", "renote")) }
        catch (e: Exception) { android.util.Log.e("SStrip", "widget: $e") }
    }
}
