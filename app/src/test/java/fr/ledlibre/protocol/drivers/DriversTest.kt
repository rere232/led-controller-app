package fr.ledlibre.protocol.drivers

import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.EffectFamily
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DriversTest {
    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()
    private val eea0 = setOf(BjProtocol.SERVICE_UUID)

    /** Une seule trame attendue pour cette commande. */
    private fun LedDriver.one(c: LedCommand): ByteArray = encode(c).single()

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

    @Test fun detection_receives_manufacturer_data() {
        val scan = ScanInfo("BJ_LED_M", eea0, mapOf(0x5A4C to byteArrayOf(1, 2)))
        assertSame(BjLedMDriver, Drivers.detect(scan))
        assertArrayEquals(byteArrayOf(1, 2), scan.manufacturerData[0x5A4C])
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

    // ----- Trames par pilote (octet pour octet, comme avant la couche de pilotes) -----

    @Test fun m_driver_uses_captured_frames() {
        assertArrayEquals(hex("69 96 05 02 7F 1E 00 7F"), BjLedMDriver.one(LedCommand.Color(0x7F, 0x1E, 0x00)))
        // Vitesse 8 sur 10 dans l'UI = octet 03.
        assertArrayEquals(hex("69 96 03 04 06 03"), BjLedMDriver.one(LedCommand.Effect(EffectFamily.B, 6, 8)))
        assertArrayEquals(hex("69 96 06 07 6B 16 E7 24 01"), BjLedMDriver.one(LedCommand.SetClock(0x6B16E724, 1)))
        assertArrayEquals(hex("69 96 06 05 01 FF 03 37 00"), BjLedMDriver.one(LedCommand.Schedule(false, 0x7F, 3, 0x37)))
        assertArrayEquals(hex("69 96 06 05 00 7F 07 00 01"), BjLedMDriver.one(LedCommand.Schedule(true, 0x7F, 7, 0, enabled = false)))
    }

    @Test fun classic_driver_keeps_v1_frames() {
        // Trame couleur de la v1 (8none1/bj_led) : 3 octets, sans luminosité.
        assertArrayEquals(hex("69 96 05 02 FF 80 00"), BjLedClassicDriver.one(LedCommand.Color(255, 128, 0)))
        assertArrayEquals(hex("69 96 02 01 01"), BjLedClassicDriver.one(LedCommand.Power(true)))
        assertArrayEquals(hex("69 96 03 03 0B 05"), BjLedClassicDriver.one(LedCommand.Effect(EffectFamily.A, 11, 6)))
    }

    /** Toutes les commandes, sur toute leur plage : mêmes octets que BjProtocol appelé directement. */
    @Test fun bj_drivers_are_byte_identical_to_bj_protocol() {
        val bj = listOf(BjLedMDriver, BjLedClassicDriver)
        for (d in bj) {
            for (on in listOf(true, false)) assertArrayEquals(BjProtocol.power(on), d.one(LedCommand.Power(on)))
        }
        val effects = bj.flatMap { d -> d.capabilities.effectFamilies.flatMap { f -> (-1..f.count).map { Triple(d, f, it) } } }
        for ((d, f, id) in effects) {
            for (speed in 0..11) {
                val expected = BjProtocol.effect(f, id, BjProtocol.speedByteFor(speed))
                assertArrayEquals("${d.id} $f $id $speed", expected, d.one(LedCommand.Effect(f, id, speed)))
            }
        }
        for (v in listOf(0, 1, 30, 128, 254, 255)) {
            assertArrayEquals(BjProtocol.color(v, 255 - v, v / 2), BjLedMDriver.one(LedCommand.Color(v, 255 - v, v / 2)))
            assertArrayEquals(BjProtocol.colorV1(v, 255 - v, v / 2), BjLedClassicDriver.one(LedCommand.Color(v, 255 - v, v / 2)))
        }
        for (mask in listOf(0, 1, 0x15, 0x7F)) {
            assertArrayEquals(
                BjProtocol.schedule(true, BjProtocol.scheduleDays(mask), 6, 30),
                BjLedMDriver.one(LedCommand.Schedule(true, mask, 6, 30))
            )
        }
    }

    @Test fun unsupported_commands_send_nothing() {
        assertTrue(BjLedClassicDriver.encode(LedCommand.Effect(EffectFamily.B, 0, 5)).isEmpty())
        assertTrue(BjLedClassicDriver.encode(LedCommand.SetClock(0, 1)).isEmpty())
        assertTrue(BjLedClassicDriver.encode(LedCommand.Schedule(true, 0x7F, 7, 0)).isEmpty())
        assertFalse(BjLedClassicDriver.capabilities.controllerSchedules)
    }

    @Test fun every_driver_encodes_what_it_claims() {
        for (d in Drivers.all) {
            val caps = d.capabilities
            assertEquals(Feature.POWER in caps, d.encode(LedCommand.Power(true)).isNotEmpty())
            assertEquals(Feature.COLOR in caps, d.encode(LedCommand.Color(1, 2, 3)).isNotEmpty())
            assertEquals(Feature.CLOCK in caps, d.encode(LedCommand.SetClock(0, 0)).isNotEmpty())
            assertEquals(caps.controllerSchedules, d.encode(LedCommand.Schedule(true, 1, 0, 0)).isNotEmpty())
            for (f in EffectFamily.entries) {
                assertEquals("${d.id} $f", f in caps.effectFamilies, d.encode(LedCommand.Effect(f, 0, 5)).isNotEmpty())
            }
        }
    }

    // ----- Capacités -----

    @Test fun capabilities_union_covers_every_strip() {
        val u = Capabilities.union(listOf(BjLedClassicDriver.capabilities, BjLedMDriver.capabilities))
        assertEquals(EffectFamily.entries, u.effectFamilies)
        assertTrue(u.controllerSchedules)
        val classicOnly = Capabilities.union(listOf(BjLedClassicDriver.capabilities))
        assertEquals(listOf(EffectFamily.A), classicOnly.effectFamilies)
        assertFalse(classicOnly.controllerSchedules)
    }

    @Test fun effect_families_require_the_feature() {
        val c = Capabilities(setOf(Feature.POWER), EffectCatalog(EffectFamily.entries))
        assertTrue(c.effectFamilies.isEmpty())
        assertTrue(EffectCatalog(listOf(EffectFamily.B)).supports(EffectFamily.B, 9))
        assertFalse(EffectCatalog(listOf(EffectFamily.B)).supports(EffectFamily.B, 10))
    }

    // ----- Connexion -----

    @Test fun bj_connection_spec() {
        val spec = BjLedMDriver.connection
        assertEquals(BjProtocol.SERVICE_UUID, spec.service)
        assertEquals(BjProtocol.WRITE_UUID, spec.write)
        assertEquals(WriteType.AUTO, spec.writeType)
        assertNull(spec.notify)
        assertTrue(spec.initFrames.isEmpty())
        assertEquals(spec, BjLedClassicDriver.connection)
    }

    @Test fun connection_specs_compare_init_frames_by_content() {
        val a = ConnectionSpec(null, BjProtocol.WRITE_UUID, initFrames = listOf(byteArrayOf(1, 2)))
        assertEquals(a, a.copy(initFrames = listOf(byteArrayOf(1, 2))))
        assertEquals(a.hashCode(), a.copy(initFrames = listOf(byteArrayOf(1, 2))).hashCode())
        assertNotEquals(a, a.copy(initFrames = listOf(byteArrayOf(1, 3))))
    }

    private val other = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")

    @Test fun locate_finds_write_char_in_expected_service_first() {
        val services = listOf(other to listOf(BjProtocol.WRITE_UUID), BjProtocol.SERVICE_UUID to listOf(BjProtocol.WRITE_UUID))
        val found = Drivers.locate(services)!!
        assertEquals(BjProtocol.SERVICE_UUID, found.service)
        assertEquals(BjLedMDriver.connection, found.spec)
    }

    @Test fun locate_falls_back_to_any_service_then_gives_up() {
        assertEquals(other, Drivers.locate(listOf(other to listOf(BjProtocol.WRITE_UUID)))!!.service)
        assertNull(Drivers.locate(listOf(other to listOf(UUID.randomUUID()))))
    }

    @Test fun locate_tries_the_preferred_driver_first() {
        val custom = object : LedDriver by BjLedMDriver {
            override val id = "test"
            override val connection = ConnectionSpec(other, BjProtocol.WRITE_UUID, WriteType.WITH_RESPONSE)
        }
        val services = listOf(BjProtocol.SERVICE_UUID to listOf(BjProtocol.WRITE_UUID), other to listOf(BjProtocol.WRITE_UUID))
        assertEquals(custom.connection, Drivers.locate(services, custom)!!.spec)
        assertEquals(BjLedMDriver.connection, Drivers.locate(services)!!.spec)
    }
}
