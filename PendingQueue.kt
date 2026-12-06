package com.palaniali13.smscallbridge

import android.content.Context
import org.json.JSONArray

object PendingQueue {

    private const val PREFS_NAME = "sms_pending_queue"
    private const val KEY_ITEMS = "items"
    private const val MAX_ITEMS = 200
    private val lock = Any()

    fun add(context: Context, payload: String) = synchronized(lock) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val array = readArray(prefs.getString(KEY_ITEMS, "[]").orEmpty())
        if (array.length() >= MAX_ITEMS) {
            array.remove(0)
        }
        array.put(payload)
        prefs.edit().putString(KEY_ITEMS, array.toString()).commit()
    }

    fun all(context: Context): List<String> = synchronized(lock) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val array = readArray(prefs.getString(KEY_ITEMS, "[]").orEmpty())
        val items = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            array.optString(i, "").takeIf { it.isNotBlank() }?.let { items.add(it) }
        }
        items
    }

    fun remove(context: Context, payload: String) = synchronized(lock) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val array = readArray(prefs.getString(KEY_ITEMS, "[]").orEmpty())
        val remaining = JSONArray()
        var removed = false
        for (i in 0 until array.length()) {
            val item = array.optString(i, "")
            if (!removed && item == payload) {
                removed = true
                continue
            }
            if (item.isNotBlank()) remaining.put(item)
        }
        prefs.edit().putString(KEY_ITEMS, remaining.toString()).commit()
    }

    private fun readArray(raw: String): JSONArray = try {
        JSONArray(raw)
    } catch (_: Exception) {
        JSONArray()
    }
}
