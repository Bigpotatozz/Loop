package com.oscar.orbimusic.data.preferences

import android.content.Context
import com.oscar.orbimusic.data.local.database.entities.PlaySource


class PlaybackPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class SavedPlayback(
        val queueIds: List<Long>,
        val index: Int,
        val positionMs: Long,
        val shuffle: Boolean,
        val repeatMode: Int,
        val source: String
    )

    fun save(queueIds: List<Long>, index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int) {
        prefs.edit()
            .putString(KEY_QUEUE, queueIds.joinToString(","))
            .putInt(KEY_INDEX, index)
            .putLong(KEY_POSITION, positionMs)
            .putBoolean(KEY_SHUFFLE, shuffle)
            .putInt(KEY_REPEAT, repeatMode)
            .apply()
    }

    //Version ligera para el guardado periodico: la cola no cambio
    fun savePosition(index: Int, positionMs: Long) {
        prefs.edit()
            .putInt(KEY_INDEX, index)
            .putLong(KEY_POSITION, positionMs)
            .apply()
    }

    fun saveSource(source: String) {
        prefs.edit().putString(KEY_SOURCE, source).apply()
    }

    //Null si nunca se guardo nada o si los datos no cuadran
    fun load(): SavedPlayback? {
        val ids = prefs.getString(KEY_QUEUE, null)
            ?.split(",")
            ?.mapNotNull { it.toLongOrNull() }
            .orEmpty()
        val index = prefs.getInt(KEY_INDEX, -1)
        if (ids.isEmpty() || index !in ids.indices) return null

        return SavedPlayback(
            queueIds = ids,
            index = index,
            positionMs = prefs.getLong(KEY_POSITION, 0L).coerceAtLeast(0L),
            shuffle = prefs.getBoolean(KEY_SHUFFLE, false),
            repeatMode = prefs.getInt(KEY_REPEAT, 0),
            source = prefs.getString(KEY_SOURCE, null) ?: PlaySource.LIBRARY
        )
    }

    private companion object {
        const val PREFS_NAME = "playback"
        const val KEY_QUEUE = "queue_ids"
        const val KEY_INDEX = "index"
        const val KEY_POSITION = "position_ms"
        const val KEY_SHUFFLE = "shuffle"
        const val KEY_REPEAT = "repeat_mode"
        const val KEY_SOURCE = "source"
    }
}
