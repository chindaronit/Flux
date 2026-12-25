package com.flux.widgets.habits

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

internal val HabitWidgetRevisionKey = longPreferencesKey("habit_data_revision")

/** Invalidates the data subscription even when a Glance session is already active. */
class HabitWidgetUpdater @Inject constructor(@ApplicationContext private val context: Context) {
    suspend fun refreshAll() {
        refreshInstances(HabitWidget())
        refreshInstances(SingleHabitAnalytics())
    }

    private suspend fun refreshInstances(widget: GlanceAppWidget) {
        try {
            val ids = GlanceAppWidgetManager(context).getGlanceIds(widget.javaClass)
            for (id in ids) refreshWidget(context, widget, id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("HabitWidgetUpdater", "Could not refresh habit widgets", e)
        }
    }
}

internal suspend fun refreshWidget(context: Context, widget: GlanceAppWidget, id: GlanceId) {
    updateAppWidgetState(context, id) { preferences ->
        preferences[HabitWidgetRevisionKey] = (preferences[HabitWidgetRevisionKey] ?: 0L) + 1L
    }
    widget.update(context, id)
}
