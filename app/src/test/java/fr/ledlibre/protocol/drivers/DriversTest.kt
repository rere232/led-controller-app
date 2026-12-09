package fr.ledlibre.protocol.drivers

import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.EffectFamily
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class DriversTest {
    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()
    private val eea0 = setOf(BjProtocol.SERVICE_UUID)

    // ----- Détection -----

    @Test fun detection_by_name() {
        assertSame(BjLedMDriver, Drivers.detect("BJ_LED_M"))
        assertSame(BjLedMDriver, Drivers.detect("bj_led_m2"))
        assertSame(BjLedClassicDriver, Drivers.detect("BJ_LED"))
        assertSame(BjLedClassicDriver, Drivers.detect("bj_led"))
        // Variante inconnue de la famille : trames vérifiées du BJ_LED_M.
        assertSame(BjLedMDriver, Drivers.detect("BJ_LED_X"))
    }

    @Test fun detection_by_advertised_service() {
        assertSame(BjLedMDriver, Drivers.detect(null, eea0))
        assertSame(BjLedMDriver, Drivers.detect("LEDnet", eea0))
    }

    @Test fun unknown_devices_are_not_detected() {
        assertNull(Drivers.detect("ELK-BLEDOM"))
        assertNull(Drivers.detect(null))
        assertNull(Drivers.detect("Casque", setOf(UUID.randomUUID())))
    }

    @Test fun resolve_prefers_manual_choice_then_detection_then_default() {
        assertSame(BjLedClassicDriver, Drivers.resolve(BjLedClassicDriver.id, "BJ_LED_M"))
        assertSame(BjLedMDriver, Drivers.resolve(null, "BJ_LED_M"))
        assertSame(Drivers.default, Drivers.resolve(null, null))
        assertSame(Drivers.default, Drivers.resolve("pilote-disparu", "inconnu"))
    }

    @Test fun ids_are_unique_and_stable() {
        assertEquals(Drivers.all.size, Drivers.all.map { it.id }.toSet().size)
        assertEquals(listOf("bj_led_m", "bj_led_classic"), Drivers.all.map { it.id })
    }

    // ----- Trames par pilote -----

    @Test fun m_driver_uses_captured_frames() {
        assertArrayEquals(hex("69 96 05 02 7F 1E 00 7F"), BjLedMDriver.color(0x7F, 0x1E, 0x00))
        assertArrayEquals(hex("69 96 03 04 06 03"), BjLedMDriver.effect(EffectFamily.B, 6, 3))
        assertArrayEquals(hex("69 96 06 07 6B 16 E7 24 01"), BjLedMDriver.setClock(0x6B16E724, 1))
        assertArrayEquals(hex("69 96 06 05 01 FF 03 37 00"), BjLedMDriver.schedule(false, 0xFF, 3, 0x37))
    }

    @Test fun classic_driver_keeps_v1_frames() {
        // Trame couleur de la v1 (8none1/bj_led) : 3 octets, sans luminosité.
        assertArrayEquals(hex("69 96 05 02 FF 80 00"), BjLedClassicDriver.color(255, 128, 0))
        assertArrayEquals(hex("69 96 02 01 01"), BjLedClassicDriver.power(true))
        assertArrayEquals(hex("69 96 03 03 0B 05"), BjLedClassicDriver.effect(EffectFamily.A, 11, 5))
    }

    @Test fun unsupported_features_send_nothing() {
        assertNull(BjLedClassicDriver.effect(EffectFamily.B, 0, 5))
        assertNull(BjLedClassicDriver.setClock(0, 1))
        assertNull(BjLedClassicDriver.schedule(true, 0xFF, 7, 0))
        assertTrue(!BjLedClassicDriver.capabilities.controllerSchedules)
    }

    @Test fun write_targets_cover_every_driver() =
        assertEquals(listOf<Pair<UUID?, UUID>>(BjProtocol.SERVICE_UUID to BjProtocol.WRITE_UUID), Drivers.writeTargets)
}
