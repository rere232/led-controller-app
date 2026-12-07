package fr.ledlibre.protocol

/** Lecture et écriture de trames en hexadécimal (écran Diagnostic). Pur Kotlin. */
object Hex {
    /** Charge utile maximale d'une écriture BLE sans négociation de MTU (23 - 3 octets d'en-tête). */
    const val MAX_FRAME_BYTES = 20

    sealed interface Result {
        data class Ok(val bytes: ByteArray) : Result {
            override fun equals(other: Any?) = other is Ok && bytes.contentEquals(other.bytes)
            override fun hashCode() = bytes.contentHashCode()
        }
        data object Empty : Result
        data object InvalidCharacter : Result
        data object OddLength : Result
        data object TooLong : Result
    }

    /**
     * Accepte « 69 96 02 01 01 », « 6996020101 », « 0x69,0x96 », « 69:96-02 »…
     * Chaque groupe séparé doit compter un nombre pair de chiffres.
     */
    fun parse(input: String): Result {
        val groups = input.trim().split(' ', ',', ':', '-', '\n', '\t').filter { it.isNotEmpty() }
            .map { if (it.startsWith("0x") || it.startsWith("0X")) it.substring(2) else it }
        if (groups.isEmpty() || groups.all { it.isEmpty() }) return Result.Empty
        val out = ArrayList<Byte>()
        for (g in groups) {
            if (g.any { it.digitToIntOrNull(16) == null }) return Result.InvalidCharacter
            if (g.length % 2 != 0) return Result.OddLength
            g.chunked(2).forEach { out += it.toInt(16).toByte() }
        }
        if (out.size > MAX_FRAME_BYTES) return Result.TooLong
        return Result.Ok(out.toByteArray())
    }

    /** « 69 96 02 01 01 » */
    fun format(bytes: ByteArray): String = bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}
