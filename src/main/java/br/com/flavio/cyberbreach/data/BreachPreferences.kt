package br.com.flavio.cyberbreach.data

import android.content.Context

class BreachPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("cyberbreach_prefs", Context.MODE_PRIVATE)

    var bufferSize: Int
        get() = prefs.getInt(KEY_BUFFER_SIZE, 6).coerceIn(4, 9)
        set(value) {
            prefs.edit().putInt(KEY_BUFFER_SIZE, value.coerceIn(4, 9)).apply()
        }

    companion object {
        private const val KEY_BUFFER_SIZE = "buffer_size"
    }
}
