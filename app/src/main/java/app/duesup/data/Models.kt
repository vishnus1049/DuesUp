package app.duesup.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * A two-person ledger. Slots "a" (creator) and "b" (the friend, null until they join).
 * [net] is what b owes a, in paise. Every entry moves money from its giver to the other slot.
 */
data class Ledger(
    val id: String,
    val a: String,
    val b: String?,
    val members: List<String>,
    val aName: String,
    val bName: String,
    val bEmail: String?,
    val currency: String,
    val net: Long,
    val updatedMs: Long,
) {
    fun slotOf(uid: String): String = if (uid == a) "a" else "b"
    fun otherSlot(uid: String): String = if (uid == a) "b" else "a"
    fun otherName(uid: String): String = (if (uid == a) bName else aName).ifBlank { "Friend" }

    /** Positive: the other person owes me. Negative: I owe them. */
    fun myNet(uid: String): Long = if (uid == a) net else -net

    val otherJoined: Boolean get() = b != null && members.size > 1

    fun status(uid: String): String = when {
        otherJoined -> "On DuesUp"
        b != null -> "Left DuesUp"
        uid != a -> "On DuesUp"
        bEmail != null -> "Invite pending · $bEmail"
        else -> "Only you can see this"
    }
}

data class Entry(
    val id: String,
    val giver: String,
    val amount: Long,
    val kind: String, // "money", "split", "settle"
    val note: String,
    val total: Long?,
    val dateMs: Long,
    val createdBy: String,
    val pending: Boolean,
)

object Balance {
    /** Change in "b owes a" caused by an entry. */
    fun effect(giver: String, amount: Long): Long = if (giver == "a") amount else -amount
}

object Money {
    fun format(paise: Long, currency: String = "INR"): String {
        val locale = if (currency == "INR") Locale("en", "IN") else Locale.US
        val nf = NumberFormat.getCurrencyInstance(locale)
        runCatching { nf.currency = Currency.getInstance(currency) }
        if (paise % 100 == 0L) nf.maximumFractionDigits = 0
        return nf.format(paise / 100.0)
    }

    /** "1,234.50" -> 123450. Returns null for blank, invalid or non-positive amounts. */
    fun parse(text: String): Long? {
        val clean = text.replace(",", "").replace("₹", "").trim()
        if (clean.isEmpty()) return null
        val bd = clean.toBigDecimalOrNull() ?: return null
        if (bd.signum() <= 0 || bd.scale() > 2) return null
        return runCatching { bd.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact() }.getOrNull()
    }

    /** 123450 -> "1234.5" for pre-filling text fields. */
    fun plain(paise: Long): String = BigDecimal(paise).movePointLeft(2).stripTrailingZeros().toPlainString()

    /** The non-payer's equal share of a bill split between two people. */
    fun half(total: Long): Long = total / 2
}

val EMAIL_RE = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
