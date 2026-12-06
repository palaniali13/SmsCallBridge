package com.palaniali13.smscallbridge

import android.content.Context
import android.os.Build
import android.provider.CallLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CallLogStore {

    data class CallItem(
        val number: String,
        val name: String,
        val type: Int,
        val duration: Long,
        val date: Long,
        val account: String
    )

    data class CallExport(
        val content: String,
        val count: Int,
        val incoming: Int,
        val outgoing: Int,
        val missed: Int
    )

    private val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    private val timeFormat = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())

    fun formatDate(millis: Long): String = synchronized(dateFormat) {
        dateFormat.format(Date(millis))
    }

    fun formatTime(millis: Long): String = synchronized(timeFormat) {
        timeFormat.format(Date(millis))
    }

    fun read(context: Context, limit: Int = 50_000): List<CallItem> {
        val items = ArrayList<CallItem>()
        val baseProjection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DURATION,
            CallLog.Calls.DATE
        )
        val fullProjection = baseProjection + CallLog.Calls.PHONE_ACCOUNT_ID
        val sortOrder = CallLog.Calls.DATE + " DESC"
        val cursor = try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                fullProjection,
                null,
                null,
                sortOrder
            )
        } catch (_: Exception) {
            // Some OEM call-log providers reject PHONE_ACCOUNT_ID.
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                baseProjection,
                null,
                null,
                sortOrder
            )
        } ?: return items

        cursor.use { c ->
            val numberIndex = c.getColumnIndex(CallLog.Calls.NUMBER)
            val nameIndex = c.getColumnIndex(CallLog.Calls.CACHED_NAME)
            val typeIndex = c.getColumnIndex(CallLog.Calls.TYPE)
            val durationIndex = c.getColumnIndex(CallLog.Calls.DURATION)
            val dateIndex = c.getColumnIndex(CallLog.Calls.DATE)
            val accountIndex = c.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)

            while (c.moveToNext() && items.size < limit) {
                val number = if (numberIndex >= 0) c.getString(numberIndex) else null
                val name = if (nameIndex >= 0) c.getString(nameIndex) else null
                val type = if (typeIndex >= 0) c.getInt(typeIndex) else 0
                val duration = if (durationIndex >= 0) c.getLong(durationIndex) else 0L
                val date = if (dateIndex >= 0) c.getLong(dateIndex) else 0L
                val account = if (accountIndex >= 0) c.getString(accountIndex) else null
                items.add(
                    CallItem(
                        number = number ?: "Unknown",
                        name = name ?: "",
                        type = type,
                        duration = duration,
                        date = date,
                        account = account ?: ""
                    )
                )
            }
        }
        return items
    }

    fun typeLabel(type: Int): String = when (type) {
        CallLog.Calls.INCOMING_TYPE -> "Incoming"
        CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
        CallLog.Calls.MISSED_TYPE -> "Missed"
        CallLog.Calls.VOICEMAIL_TYPE -> "Voicemail"
        CallLog.Calls.REJECTED_TYPE -> "Rejected"
        CallLog.Calls.BLOCKED_TYPE -> "Blocked"
        else -> "Other"
    }

    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return "0s"
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return buildString {
            if (hours > 0) append(hours).append("h ")
            if (hours > 0 || minutes > 0) append(minutes).append("m ")
            append(secs).append("s")
        }
    }

    fun buildCsvExport(context: Context): CallExport {
        val items = read(context)
        val builder = StringBuilder()
        // UTF-8 BOM so Excel opens Hindi/regional names correctly.
        builder.append('\uFEFF')
        builder.append(
            "Date,Time,Type,Name,Number,Duration (seconds),Duration,SIM/Account\n"
        )
        var incoming = 0
        var outgoing = 0
        var missed = 0
        for (call in items) {
            when (call.type) {
                CallLog.Calls.INCOMING_TYPE -> incoming++
                CallLog.Calls.OUTGOING_TYPE -> outgoing++
                CallLog.Calls.MISSED_TYPE -> missed++
            }
            builder.append(csv(formatDate(call.date))).append(",")
                .append(csv(formatTime(call.date))).append(",")
                .append(csv(typeLabel(call.type))).append(",")
                .append(csv(call.name)).append(",")
                .append(csv(call.number)).append(",")
                .append(call.duration).append(",")
                .append(csv(formatDuration(call.duration))).append(",")
                .append(csv(call.account)).append("\n")
        }
        return CallExport(
            content = builder.toString(),
            count = items.size,
            incoming = incoming,
            outgoing = outgoing,
            missed = missed
        )
    }

    private fun csv(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""

    @Suppress("unused")
    private fun deviceName(): String = Build.MANUFACTURER + " " + Build.MODEL
}
