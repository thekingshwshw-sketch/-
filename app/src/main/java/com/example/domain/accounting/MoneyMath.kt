package com.example.domain.accounting

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Exact decimal monetary arithmetic utilities.
 * Never uses floating-point (Double/Float) arithmetic for accounting ledger values.
 *
 * Amounts in the database are stored in minor units (scale = 2):
 *   25,000.00 YER -> 2_500_000L
 *   52.00 USD     -> 5_200L
 *   81,224.00 YER -> 8_122_400L
 */
object MoneyMath {
    private const val MINOR_SCALE = 2
    private val HUNDRED = BigDecimal(100)

    fun toMinorUnits(decimalString: String): Long? {
        val cleaned = decimalString.trim()
            .replace(",", "")
            .replace("٫", ".")
            .replace("٬", "")
            .let(::normalizeDigits)
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd.signum() < 0) null
            else bd.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun toSignedMinorUnits(decimalString: String): Long? {
        val cleaned = decimalString.trim()
            .replace(",", "")
            .replace("٫", ".")
            .replace("٬", "")
            .let(::normalizeDigits)
        if (cleaned.isEmpty()) return null
        return try {
            BigDecimal(cleaned).multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun fromMinorUnits(minor: Long): BigDecimal =
        BigDecimal.valueOf(minor, MINOR_SCALE)

    fun majorToMinor(major: Long): Long = Math.multiplyExact(major, 100L)

    /**
     * Converts an amount in foreign currency minor units to YER minor units using an exact decimal rate string.
     */
    fun convertToYerMinor(amountMinor: Long, exchangeRateStr: String): Long {
        val rate = parseRate(exchangeRateStr)
        val major = fromMinorUnits(amountMinor)
        val yerMajor = major.multiply(rate)
        return yerMajor.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).longValueExact()
    }

    fun parseRate(rateStr: String): BigDecimal {
        val normalized = normalizeDigits(rateStr.trim().replace(",", ""))
        val bd = BigDecimal(normalized)
        require(bd.signum() > 0) { "سعر الصرف يجب أن يكون أكبر من صفر" }
        return bd
    }

    fun multiplyMinorByQty(unitMinor: Long, qty: Int): Long {
        require(qty >= 0) { "الكمية لا يمكن أن تكون سالبة" }
        return Math.multiplyExact(unitMinor, qty.toLong())
    }

    fun divideMinorByQty(totalMinor: Long, qty: Int): Long {
        require(qty > 0) { "الكمية يجب أن تكون أكبر من صفر" }
        return BigDecimal.valueOf(totalMinor)
            .divide(BigDecimal.valueOf(qty.toLong()), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    fun percentageOf(amountMinor: Long, percentInt: Int): Long {
        return BigDecimal.valueOf(amountMinor)
            .multiply(BigDecimal.valueOf(percentInt.toLong()))
            .divide(HUNDRED, 0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    fun formatMoney(minor: Long, currency: String = "YER", showDecimalsIfNeeded: Boolean = true): String {
        val bd = fromMinorUnits(minor)
        val symbols = DecimalFormatSymbols(Locale.US)
        val hasFraction = bd.remainder(BigDecimal.ONE).compareTo(BigDecimal.ZERO) != 0
        val pattern = if (showDecimalsIfNeeded && hasFraction) "#,##0.00" else "#,##0"
        val formatted = DecimalFormat(pattern, symbols).format(bd)
        return "$formatted ${currencyLabelAr(currency)}"
    }

    fun formatNumber(minor: Long): String {
        val bd = fromMinorUnits(minor)
        val symbols = DecimalFormatSymbols(Locale.US)
        val hasFraction = bd.remainder(BigDecimal.ONE).compareTo(BigDecimal.ZERO) != 0
        val pattern = if (hasFraction) "#,##0.00" else "#,##0"
        return DecimalFormat(pattern, symbols).format(bd)
    }

    fun formatPlainDecimal(minor: Long): String {
        val bd = fromMinorUnits(minor)
        return if (bd.remainder(BigDecimal.ONE).compareTo(BigDecimal.ZERO) == 0) {
            bd.toBigInteger().toString()
        } else {
            bd.setScale(2, RoundingMode.HALF_UP).toPlainString()
        }
    }

    fun currencyLabelAr(currency: String): String = when (currency.uppercase(Locale.US)) {
        "YER" -> "ر.ي"
        "USD" -> "دولار"
        "SAR" -> "ر.س"
        else -> currency.uppercase(Locale.US)
    }

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) {
            val mapped = when (c) {
                '٠' -> '0'
                '١' -> '1'
                '٢' -> '2'
                '٣' -> '3'
                '٤' -> '4'
                '٥' -> '5'
                '٦' -> '6'
                '٧' -> '7'
                '٨' -> '8'
                '٩' -> '9'
                else -> c
            }
            sb.append(mapped)
        }
        return sb.toString()
    }
}
