package com.example.data

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class NormalizedPhone(
    val key: String,       // digits only, e.g. "998901234567"
    val formatted: String, // E.164 style, e.g. "+998901234567"
    val display: String    // human readable, e.g. "+998 90 123 45 67"
)

object PhoneUtils {
    private val uzRegex = Regex("^998(\\d{2})(\\d{3})(\\d{2})(\\d{2})$")

    fun normalize(raw: String): NormalizedPhone? {
        val digits = raw.filter { it.isDigit() }
        val normalizedDigits = when {
            digits.length == 9 -> "998$digits"
            digits.length in 10..15 -> digits
            else -> return null
        }
        val formatted = "+$normalizedDigits"
        val display = formatForDisplay(normalizedDigits)
        return NormalizedPhone(
            key = normalizedDigits,
            formatted = formatted,
            display = display
        )
    }

    fun formatForDisplay(rawOrDigits: String): String {
        val digits = rawOrDigits.filter { it.isDigit() }
        val uzMatch = uzRegex.matchEntire(digits)
        if (uzMatch != null) {
            val (code, p1, p2, p3) = uzMatch.destructured
            return "+998 $code $p1 $p2 $p3"
        }
        return if (digits.isNotEmpty()) "+$digits" else rawOrDigits
    }

    fun localInputValue(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.startsWith("998") && digits.length == 12) {
            digits.removePrefix("998")
        } else {
            digits
        }
    }

    fun initials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase(Locale.getDefault())
            parts.size == 1 -> parts[0].take(2).uppercase(Locale.getDefault())
            else -> "D"
        }
    }
}

object DateFormatUtils {
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dayMonthFormat = SimpleDateFormat("d MMM", Locale.forLanguageTag("uz"))

    fun formatTime(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return ""
        return timeFormat.format(date)
    }

    fun formatChatListTime(
        timestamp: Timestamp?,
        yesterdayLabel: String
    ): String {
        val date = timestamp?.toDate() ?: return ""
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { time = date }
        return when {
            isSameDay(now, target) -> timeFormat.format(date)
            isYesterday(now, target) -> yesterdayLabel
            else -> dayMonthFormat.format(date)
        }
    }

    fun formatDayHeader(
        timestamp: Timestamp?,
        todayLabel: String,
        yesterdayLabel: String
    ): String {
        val date = timestamp?.toDate() ?: Date()
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { time = date }
        return when {
            isSameDay(now, target) -> todayLabel
            isYesterday(now, target) -> yesterdayLabel
            else -> dayMonthFormat.format(date)
        }
    }

    fun dayBucketKey(timestamp: Timestamp?): Int {
        val cal = Calendar.getInstance().apply { time = timestamp?.toDate() ?: Date() }
        return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
    }

    private fun isSameDay(a: Calendar, b: Calendar): Boolean =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    private fun isYesterday(now: Calendar, target: Calendar): Boolean {
        val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        return isSameDay(yesterday, target)
    }
}
