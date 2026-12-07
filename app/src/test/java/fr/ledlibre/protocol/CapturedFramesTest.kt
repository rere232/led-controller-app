package fr.ledlibre.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Trames relevées dans une capture HCI (btsnoop) de l'app officielle MohuanLED pilotant un
 * contrôleur BJ_LED_M (7 décembre 2026, téléphone en France, UTC+1). Nos constructeurs doivent
 * les reproduire octet pour octet : c'est ce qui justifie toute modification de BjProtocol.
 * (Seuls les octets de protocole sont recopiés ici, pas la capture elle-même.)
 */
class CapturedFramesTest {

    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    // ----- Couleur : 4 octets de données, le dernier est la luminosité (= max de R, G, B) -----

    @Test fun color_frames_from_capture() {
        assertArrayEquals(hex("69 96 05 02 7F 1E 00 7F"), BjProtocol.color(0x7F, 0x1E, 0x00))
        assertArrayEquals(hex("69 96 05 02 00 27 7F 7F"), BjProtocol.color(0x00, 0x27, 0x7F))
        assertArrayEquals(hex("69 96 05 02 29 7C 00 7F"), BjProtocol.color(0x29, 0x7C, 0x00, v = 0x7F))
        assertArrayEquals(hex("69 96 05 02 00 00 00 00"), BjProtocol.color(0, 0, 0))
    }

    @Test fun color_frame_length_byte_matches_payload() {
        val f = BjProtocol.color(1, 2, 3)
        // 69 96 <longueur> : la longueur compte la commande et ses données.
        assertEquals(f.size - 3, f[2].toInt())
    }

    @Test fun brightness_byte_is_never_zero_for_a_visible_color() {
        // Le bug : sans ce 4e octet, le contrôleur mémorisait une luminosité nulle.
        assertEquals(0xFF.toByte(), BjProtocol.color(255, 0, 0)[7])
        assertEquals(0x40.toByte(), BjProtocol.color(0x10, 0x40, 0x20)[7])
    }

    // ----- ON avec couleur -----

    @Test fun power_on_with_color_from_capture() =
        assertArrayEquals(hex("69 96 06 01 01 FF FF FF 7F"), BjProtocol.powerOnWithColor(0xFF, 0xFF, 0xFF, 0x7F))

    @Test fun power_on_with_color_default_brightness_is_not_zero() =
        assertArrayEquals(hex("69 96 06 01 01 FF 00 00 FF"), BjProtocol.powerOnWithColor(0xFF, 0, 0))

    // ----- Effets (inchangés, confirmés) -----

    @Test fun effect_frames_from_capture() {
        assertArrayEquals(hex("69 96 03 03 04 03"), BjProtocol.effect(4, 3))
        assertArrayEquals(hex("69 96 03 03 0B 03"), BjProtocol.effect(EffectFamily.A, 0x0B, 3))
        assertArrayEquals(hex("69 96 03 04 06 03"), BjProtocol.effect(EffectFamily.B, 6, 3))
    }

    // ----- Horloge : timestamp Unix UTC + fuseau en heures -----

    @Test fun clock_frame_from_capture() {
        // 0x6B16E724 = 2026-12-07 17:04:36 UTC, envoyé à 18:04:36 heure de Paris.
        assertArrayEquals(hex("69 96 06 07 6B 16 E7 24 01"), BjProtocol.setClock(0x6B16E724, utcOffsetHours = 1))
    }

    // ----- Programmations : <slot> <jours> <HH> <MM> <action> -----

    @Test fun schedule_frames_from_capture() {
        assertArrayEquals(hex("69 96 06 05 00 DD 11 29 01"), BjProtocol.schedule(on = true, days = 0xDD, hour = 0x11, minute = 0x29))
        assertArrayEquals(hex("69 96 06 05 01 FF 03 37 00"), BjProtocol.schedule(on = false, days = 0xFF, hour = 3, minute = 0x37))
        assertArrayEquals(hex("69 96 06 05 01 EF 13 04 00"), BjProtocol.schedule(on = false, days = 0xEF, hour = 0x13, minute = 4))
    }
}
