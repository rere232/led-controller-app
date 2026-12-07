package fr.ledlibre.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class HexTest {

    private fun ok(vararg b: Int) = Hex.Result.Ok(ByteArray(b.size) { b[it].toByte() })

    @Test fun spaced() = assertEquals(ok(0x69, 0x96, 0x02, 0x01, 0x01), Hex.parse("69 96 02 01 01"))

    @Test fun compact() = assertEquals(ok(0x69, 0x96, 0x02, 0x01, 0x01), Hex.parse("6996020101"))

    @Test fun prefixed_and_mixed_separators() =
        assertEquals(ok(0x69, 0x96, 0xAB), Hex.parse(" 0x69,0X96 : ab "))

    @Test fun lowercase() = assertEquals(ok(0xFF, 0xEE), Hex.parse("ff ee"))

    @Test fun parsed_power_frame_equals_protocol() =
        assertEquals(Hex.Result.Ok(BjProtocol.power(true)), Hex.parse("69 96 02 01 01"))

    @Test fun empty() {
        assertEquals(Hex.Result.Empty, Hex.parse(""))
        assertEquals(Hex.Result.Empty, Hex.parse("  , : "))
        assertEquals(Hex.Result.Empty, Hex.parse("0x"))
    }

    @Test fun invalid_character() = assertEquals(Hex.Result.InvalidCharacter, Hex.parse("69 9G"))

    @Test fun odd_length() {
        assertEquals(Hex.Result.OddLength, Hex.parse("699"))
        assertEquals(Hex.Result.OddLength, Hex.parse("69 9 02"))
    }

    @Test fun too_long() {
        assertEquals(Hex.Result.TooLong, Hex.parse("00".repeat(21)))
        assertEquals(Hex.Result.Ok(ByteArray(20)), Hex.parse("00".repeat(20)))
    }

    @Test fun format() = assertEquals("69 96 05 02 FF 80 00 FF", Hex.format(BjProtocol.color(255, 128, 0)))
}
