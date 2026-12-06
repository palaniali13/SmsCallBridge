package com.palaniali13.smscallbridge

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportManager {

    fun sendSms(context: Context, api: TelegramApi, chatId: String): TgResult {
        return try {
            val (content, count) = SmsStore.buildTextExport(context)
            if (count == 0) {
                api.sendMessage(chatId, "Is device par koi SMS nahi mila.")
            } else {
                val filename = "sms_export_${fileStamp()}.txt"
                api.sendDocument(
                    chatId = chatId,
                    filename = filename,
                    content = content,
                    caption = "SMS export: $count messages",
                    mime = "text/plain; charset=utf-8"
                )
            }
        } catch (e: Exception) {
            TgResult(false, e.message ?: e.javaClass.simpleName)
        }
    }

    fun sendCalls(context: Context, api: TelegramApi, chatId: String): TgResult {
        return try {
            val export = CallLogStore.buildCsvExport(context)
            if (export.count == 0) {
                api.sendMessage(chatId, "Is device par koi call history nahi mili.")
            } else {
                val filename = "call_history_${fileStamp()}.csv"
                val caption = "Call history: ${export.count} calls " +
                    "(${export.incoming} incoming, ${export.outgoing} outgoing, " +
                    "${export.missed} missed)"
                api.sendDocument(
                    chatId = chatId,
                    filename = filename,
                    content = export.content,
                    caption = caption,
                    mime = "text/csv; charset=utf-8"
                )
            }
        } catch (e: Exception) {
            TgResult(false, e.message ?: e.javaClass.simpleName)
        }
    }

    private fun fileStamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
}
