package com.sangam.util

import kotlin.math.abs
import kotlin.math.roundToLong

private val FOREIGN = listOf("NASDAQ:", "NYSE:")

/** "₹1,04,250.50": Indian grouping, or "$" with western grouping for US stocks. An index has no currency. */
fun money(value: Double, symbol: String = ""): String {
    val foreign = FOREIGN.any { symbol.startsWith(it) }
    val cents = (abs(value) * 100).roundToLong()
    val whole = group((cents / 100).toString(), if (foreign) 3 else 2)
    val sign = if (value < 0) "-" else ""
    val currency = if (foreign) "$" else if (symbol.startsWith("INDEX:")) "" else "₹"
    return "$sign$currency$whole.${(cents % 100).toString().padStart(2, '0')}"
}

private fun group(digits: String, size: Int): String {
    if (digits.length <= 3) return digits
    val head = digits.dropLast(3)
    return head.reversed().chunked(size).joinToString(",").reversed() + "," + digits.takeLast(3)
}

/** "2.9%" without a sign; pair it with an arrow or a word. */
fun percent(value: Double): String {
    val tenths = (abs(value) * 10).roundToLong()
    return "${group((tenths / 10).toString(), 2)}.${tenths % 10}%"
}

fun percentChange(from: Double, to: Double): Double? = if (from == 0.0) null else (to - from) / from * 100

/** "1 video", "3 videos". */
fun count(n: Int, noun: String): String = "$n $noun${if (n == 1) "" else "s"}"

private val LEGAL_SUFFIX = Regex("[ ,]+(limited|ltd\\.?)$", RegexOption.IGNORE_CASE)

/** "Polycab India Limited" -> "Polycab India". */
fun shortCompanyName(registered: String): String =
    registered.trim().replace(LEGAL_SUFFIX, "")

/** "BSE:531406" -> "531406, BSE"; "RRKABEL" -> "RRKABEL, NSE". */
fun tickerLabel(symbol: String): String =
    if (":" in symbol) "${symbol.substringAfter(":")}, ${symbol.substringBefore(":")}" else "$symbol, NSE"

/** "₹14,840", keeping paise only when there are any: "₹21.07". */
fun rupees(value: Double): String = money(value).removeSuffix(".00")

/** "2,544.1" */
fun oneDecimal(value: Double): String = percent(value).removeSuffix("%")
