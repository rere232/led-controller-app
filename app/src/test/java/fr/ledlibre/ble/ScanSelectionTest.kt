package fr.ledlibre.ble

import fr.ledlibre.protocol.BjProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ScanSelectionTest {

    // ----- Filtre sur le nom -----

    @Test fun name_filter_accepts_bj_led_variants() {
        assertTrue(BjProtocol.isBjLedName("BJ_LED"))
        assertTrue(BjProtocol.isBjLedName("BJ_LED_M"))
        assertTrue(BjProtocol.isBjLedName("bj_led_x"))
    }

    @Test fun name_filter_refuses_others() {
        assertFalse(BjProtocol.isBjLedName("ELK-BLEDOM"))
        assertFalse(BjProtocol.isBjLedName(null))
        assertFalse(BjProtocol.isBjLedName(""))
        assertFalse(BjProtocol.isBjLedName("MY_BJ_LED"))
    }

    // ----- Liste affichée -----

    private val realController = ScanCandidate("BE:68:DA:00:1E:C5", "BJ_LED_M", -60, services = setOf(BjProtocol.SERVICE_UUID))

    @Test fun real_controller_with_any_mac_is_found() =
        assertEquals(listOf(FoundDevice("BE:68:DA:00:1E:C5", "BJ_LED_M", -60)), ScanSelection.select(listOf(realController)))

    @Test fun mac_prefix_is_not_a_criterion() {
        val other = ScanCandidate("FF:FF:00:00:00:01", "ELK-BLEDOM", -40, services = emptySet())
        assertFalse(ScanSelection.isRelevant(other))
        assertEquals(listOf("BE:68:DA:00:1E:C5"), ScanSelection.select(listOf(realController, other)).map { it.address })
    }

    @Test fun named_devices_win_over_service_only_ones() {
        val serviceOnly = ScanCandidate("11:22:33:44:55:66", null, -30, services = setOf(BjProtocol.SERVICE_UUID))
        assertEquals(listOf("BE:68:DA:00:1E:C5"), ScanSelection.select(listOf(serviceOnly, realController)).map { it.address })
    }

    @Test fun service_only_devices_are_shown_when_no_name_matches() {
        val a = ScanCandidate("11:22:33:44:55:66", null, -70, services = setOf(BjProtocol.SERVICE_UUID))
        val b = ScanCandidate("AA:BB:CC:DD:EE:FF", "LEDnet", -50, services = setOf(BjProtocol.SERVICE_UUID))
        val c = ScanCandidate("00:00:00:00:00:01", "Casque", -20, services = emptySet())
        assertTrue(ScanSelection.isRelevant(a))
        assertEquals(listOf("AA:BB:CC:DD:EE:FF", "11:22:33:44:55:66"), ScanSelection.select(listOf(a, b, c)).map { it.address })
    }

    @Test fun nothing_relevant_gives_empty_list() =
        assertEquals(emptyList<FoundDevice>(), ScanSelection.select(listOf(ScanCandidate("X", "TV", -10))))

    // ----- Caractéristique d'écriture -----

    private val other = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
    private val otherChar = UUID.fromString("00002a29-0000-1000-8000-00805f9b34fb")

    @Test fun write_characteristic_is_looked_up_in_eea0_first() {
        val services = listOf(
            other to listOf(otherChar, BjProtocol.WRITE_UUID),
            BjProtocol.SERVICE_UUID to listOf(BjProtocol.WRITE_UUID),
        )
        assertEquals(BjProtocol.SERVICE_UUID to BjProtocol.WRITE_UUID, BjProtocol.locateWrite(services))
    }

    @Test fun write_characteristic_falls_back_to_any_service() {
        val services = listOf(BjProtocol.SERVICE_UUID to listOf(otherChar), other to listOf(BjProtocol.WRITE_UUID))
        assertEquals(other to BjProtocol.WRITE_UUID, BjProtocol.locateWrite(services))
    }

    @Test fun no_write_characteristic() = assertNull(BjProtocol.locateWrite(listOf(other to listOf(otherChar))))

    @Test fun service_uuid() = assertEquals("0000eea0-0000-1000-8000-00805f9b34fb", BjProtocol.SERVICE_UUID.toString())
}
