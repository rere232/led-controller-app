package fr.ledlibre.protocol.drivers

import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.EffectFamily

/**
 * Famille BJ_LED (app MohuanLED, Shenzhen Bojia) : socle commun, trames de [BjProtocol].
 * Une trame par commande, écriture sans réponse si possible, pas de notifications ni d'initialisation.
 * Les modèles ne diffèrent (pour ce qu'on en sait) que par la trame couleur et leurs capacités.
 */
abstract class BjLedFamilyDriver : LedDriver {
    override val connection = ConnectionSpec(service = BjProtocol.SERVICE_UUID, write = BjProtocol.WRITE_UUID)

    /** Trame couleur propre au modèle. */
    protected abstract fun color(r: Int, g: Int, b: Int): ByteArray

    override fun encode(command: LedCommand): List<ByteArray> = listOfNotNull(frame(command))

    private fun frame(c: LedCommand): ByteArray? = when (c) {
        is LedCommand.Power -> BjProtocol.power(c.on)
        is LedCommand.Color -> color(c.r, c.g, c.b)
        // Numéro hors plage : ramené dans la plage par BjProtocol, comme avant la couche de pilotes.
        is LedCommand.Effect -> if (c.family in capabilities.effectFamilies) {
            BjProtocol.effect(c.family, c.id, BjProtocol.speedByteFor(c.speed))
        } else {
            null
        }
        is LedCommand.SetClock -> if (Feature.CLOCK in capabilities) BjProtocol.setClock(c.epochSecondsUtc, c.utcOffsetHours) else null
        is LedCommand.Schedule -> if (Feature.CONTROLLER_SCHEDULES in capabilities) {
            BjProtocol.schedule(c.on, BjProtocol.scheduleDays(c.weekMask, c.enabled), c.hour, c.minute)
        } else {
            null
        }
    }
}

/**
 * BJ_LED_M et variantes récentes. Toutes les trames sont vérifiées par une capture de MohuanLED
 * (CapturedFramesTest) : couleur sur 4 octets (luminosité), horloge, programmations, effets A et B.
 * Pilote par défaut pour les variantes inconnues « BJ_LED_* » et les appareils trouvés par leur service.
 */
object BjLedMDriver : BjLedFamilyDriver() {
    override val id = "bj_led_m"
    override val maturity = DriverMaturity.VERIFIED
    override val capabilities = Capabilities(Feature.entries.toSet(), EffectCatalog(EffectFamily.entries))

    override fun match(scan: ScanInfo): Int = when {
        scan.name != null && scan.name.startsWith("BJ_LED_M", ignoreCase = true) -> 100
        BjProtocol.isBjLedName(scan.name) && !scan.name.equals(BjProtocol.DEVICE_NAME, ignoreCase = true) -> 50
        BjProtocol.SERVICE_UUID in scan.services -> 20
        else -> 0
    }

    override fun color(r: Int, g: Int, b: Int) = BjProtocol.color(r, g, b)
}

/**
 * BJ_LED « classique » (nom exact « BJ_LED »), décodé par 8none1/bj_led et utilisé par la v1.
 * Garde la trame couleur d'origine sur 3 octets, la seule documentée pour ce modèle : on ne change
 * pas ce qui marchait sans capture qui le justifie. Effets A seulement, pas de programmation connue.
 */
object BjLedClassicDriver : BjLedFamilyDriver() {
    override val id = "bj_led_classic"
    override val maturity = DriverMaturity.UNTESTED
    override val capabilities = Capabilities(
        setOf(Feature.POWER, Feature.COLOR, Feature.HARDWARE_EFFECTS),
        EffectCatalog(listOf(EffectFamily.A))
    )

    override fun match(scan: ScanInfo): Int = if (scan.name.equals(BjProtocol.DEVICE_NAME, ignoreCase = true)) 100 else 0

    override fun color(r: Int, g: Int, b: Int) = BjProtocol.colorV1(r, g, b)
}
