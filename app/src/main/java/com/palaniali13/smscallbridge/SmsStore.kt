package com.palaniali13.smscallbridge

import android.content.Context
import android.net.Uri
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SmsStore {

    data class SmsItem(
        val address: String,
        val body: String,
        val date: Long,
        val type: Int
    )

    private val dateFormat = SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault())

    fun formatDate(millis: Long): String = synchronized(dateFormat) {
        dateFormat.format(Date(millis))
    }

    fun read(context: Context, limit: Int = 50_000): List<SmsItem> {
        val items = ArrayList<SmsItem>()
        val projection = arrayOf("address", "body", "date", "type")
        val cursor = context.contentResolver.query(
            Uri.parse("content://sms"),
            projection,
            null,
            null,
            "date DESC"
        ) ?: return items

        cursor.use { c ->
            val addressIndex = c.getColumnIndex("address")
            val bodyIndex = c.getColumnIndex("body")
            val dateIndex = c.getColumnIndex("date")
            val typeIndex = c.getColumnIndex("type")
            while (c.moveToNext() && items.size < limit) {
                val address = if (addressIndex >= 0) c.getString(addressIndex) else null
                val body = if (bodyIndex >= 0) c.getString(bodyIndex) else null
                val date = if (dateIndex >= 0) c.getLong(dateIndex) else 0L
                val type = if (typeIndex >= 0) c.getInt(typeIndex) else 0
                items.add(
                    SmsItem(
                        address = address ?: "Unknown",
                        body = body ?: "",
                        date = date,
                        type = type
                    )
                )
            }
        }
        return items
    }

    fun typeLabel(type: Int): String = when (type) {
        1 -> "Inbox"
        2 -> "Sent"
        3 -> "Draft"
        4 -> "Outbox"
        5 -> "Failed"
        6 -> "Queued"
        else -> "Other"
    }

    fun buildTextExport(context: Context): Pair<String, Int> {
        val items = read(context)
        val builder = StringBuilder()
        builder.append("SMS Call Bridge - SMS Export\n")
        builder.append("Generated: ").append(formatDate(System.currentTimeMillis())).append("\n")
        builder.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n")
        builder.append("Total SMS: ").append(items.size).append("\n")
        builder.append("=".repeat(60)).append("\n\n")

        items.forEachIndexed { index, sms ->
            builder.append("#").append(index + 1).append("\n")
            builder.append("Date: ").append(formatDate(sms.date)).append("\n")
            builder.append("Type: ").append(typeLabel(sms.type)).append("\n")
            builder.append(if (sms.type == 2) "To: " else "From: ")
                .append(sms.address).append("\n")
            builder.append("Message:\n").append(sms.body).append("\n")
            builder.append("-".repeat(60)).append("\n\n")
        }
        return builder.toString() to items.size
    }
}
