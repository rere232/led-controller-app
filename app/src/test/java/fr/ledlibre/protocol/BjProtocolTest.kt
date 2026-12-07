package fr.ledlibre.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class BjProtocolTest {

    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test fun power_on() = assertArrayEquals(hex("69 96 02 01 01"), BjProtocol.power(true))

    @Test fun power_off() = assertArrayEquals(hex("69 96 02 01 00"), BjProtocol.power(false))

    @Test fun color() = assertArrayEquals(hex("69 96 05 02 FF 80 00 FF"), BjProtocol.color(255, 128, 0))

    @Test fun color_is_clamped() =
        assertArrayEquals(hex("69 96 05 02 00 FF 00 FF"), BjProtocol.color(-20, 300, 0))

    @Test fun effect() = assertArrayEquals(hex("69 96 03 03 0B 05"), BjProtocol.effect(11, 5))

    @Test fun effect_first_and_last_ids() {
        assertArrayEquals(hex("69 96 03 03 00 01"), BjProtocol.effect(0, 1))
        assertArrayEquals(hex("69 96 03 03 15 0A"), BjProtocol.effect(21, 10))
    }

    @Test fun effect_id_and_speed_are_clamped() {
        assertArrayEquals(hex("69 96 03 03 15 0A"), BjProtocol.effect(99, 99))
        assertArrayEquals(hex("69 96 03 03 00 01"), BjProtocol.effect(-1, 0))
    }

    @Test fun ui_speed_maps_to_controller_speed() {
        assertEquals(0x0A, BjProtocol.speedByteFor(1)) // lent
        assertEquals(0x01, BjProtocol.speedByteFor(10)) // rapide
        assertEquals(0x06, BjProtocol.speedByteFor(5))
    }

    @Test fun constants() {
        assertEquals("BJ_LED", BjProtocol.DEVICE_NAME)
        assertEquals("0000ee01-0000-1000-8000-00805f9b34fb", BjProtocol.WRITE_UUID.toString())
        assertEquals(22, BjProtocol.EFFECT_COUNT)
    }
}
