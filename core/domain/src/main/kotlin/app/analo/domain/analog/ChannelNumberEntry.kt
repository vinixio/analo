package app.analo.domain.analog

/** What a long press on OK does while watching live TV. A device preference chosen in Settings. */
enum class RemoteLongPress { ToggleFavorite, GoToChannel, PreviousChannel, Guide, Nothing }

/**
 * Digits being entered to jump to a channel by number (INTERACTION.md "Direct channel number").
 *
 * Two ways to fill it, both ending in the same lookup:
 *  - **typing** with the remote's number keys: each digit is appended and the number is committed as soon as it cannot
 *    grow into another existing channel number, or after a short pause;
 *  - **dialing** for remotes without number keys: UP/DOWN spin the last digit, RIGHT adds a digit, LEFT removes one,
 *    OK commits. There is no timeout while dialing.
 *
 * Pure and immutable. It never decides what is authorized: callers look numbers up in the already filtered catalog.
 */
data class NumberEntry(
    val digits: String = "",
    val dialing: Boolean = false,
    /** The committed number matched no channel; shown briefly, then cleared. */
    val notFound: Boolean = false,
) {
    /** The number entered so far, or null while empty (leading zeros carry no meaning). */
    val value: Int? get() = digits.trimStart('0').takeIf { it.isNotEmpty() }?.toIntOrNull()

    /** A digit from the number keys. Starts afresh after a failed lookup; extra digits beyond [MAX_DIGITS] are ignored. */
    fun typed(digit: Int): NumberEntry {
        require(digit in 0..9)
        val base = if (notFound) NumberEntry() else this
        if (base.value == null && digit == 0) return base.copy(digits = "", dialing = base.dialing)
        if (base.digits.length >= MAX_DIGITS) return base
        return base.copy(digits = base.digits + digit)
    }

    /** True when [value] exists and no other channel number starts with these digits, so waiting would only slow things. */
    fun isUnambiguous(numbers: Set<Int>): Boolean {
        val v = value ?: return false
        if (v !in numbers) return false
        val text = v.toString()
        return numbers.none { it != v && it.toString().startsWith(text) }
    }

    // ---- dialing -------------------------------------------------------------------------------

    fun spin(step: Int): NumberEntry {
        if (digits.isEmpty()) return copy(digits = ((step % 10) + 10).rem(10).toString())
        val last = digits.last() - '0'
        return copy(digits = digits.dropLast(1) + (((last + step) % 10) + 10) % 10)
    }

    fun moreDigits(): NumberEntry = if (digits.length >= MAX_DIGITS) this else copy(digits = digits + "0")

    /** Removes the last digit; null means nothing is left and the entry should close. */
    fun fewerDigits(): NumberEntry? = if (digits.length <= 1) null else copy(digits = digits.dropLast(1))

    companion object {
        const val MAX_DIGITS = 5
        fun dial() = NumberEntry(digits = "0", dialing = true)
    }
}
