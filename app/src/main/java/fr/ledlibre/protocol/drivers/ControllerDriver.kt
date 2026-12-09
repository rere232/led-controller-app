package fr.ledlibre.protocol.drivers

import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.EffectFamily
import java.util.UUID

/** Ce qu'un modèle de contrôleur sait faire : l'UI et le contrôleur s'y adaptent. */
data class Capabilities(
    /** Familles d'effets intégrés (vide : pas d'effets matériels). */
    val effectFamilies: List<EffectFamily> = EffectFamily.entries,
    /** Programmations exécutées par le contrôleur lui-même (et mise à l'heure). */
    val controllerSchedules: Boolean = false,
)

/**
 * Pilote d'un modèle de contrôleur : comment le reconnaître, où écrire, quelles trames envoyer.
 * Pur Kotlin, testé sans téléphone. Pour ajouter un modèle : voir CONTRIBUTING.md.
 *
 * Les pilotes sont compilés dans l'app (pas de code chargé à l'exécution : sécurité, F-Droid).
 */
interface ControllerDriver {
    /** Identifiant stable, enregistré en base (choix manuel du pilote d'un ruban). Ne jamais le changer. */
    val id: String

    /** Service et caractéristique d'écriture. */
    val writeService: UUID?
    val writeCharacteristic: UUID

    val capabilities: Capabilities

    /**
     * Ce pilote reconnaît-il l'appareil ? 0 = non ; plus le score est haut, plus il est sûr.
     * [name] : nom annoncé ; [advertisedServices] : services présents dans l'annonce BLE.
     */
    fun match(name: String?, advertisedServices: Set<UUID>): Int

    fun power(on: Boolean): ByteArray

    /** Couleur déjà proportionnelle à la luminosité choisie (0..255 par canal). */
    fun color(r: Int, g: Int, b: Int): ByteArray

    /** [speedByte] : 0x01 = rapide … 0x0A = lent (voir [BjProtocol.speedByteFor]). */
    fun effect(family: EffectFamily, id: Int, speedByte: Int): ByteArray?

    fun setClock(epochSecondsUtc: Long, utcOffsetHours: Int): ByteArray?

    fun schedule(on: Boolean, days: Int, hour: Int, minute: Int): ByteArray?
}

/**
 * Famille BJ_LED (app MohuanLED, Shenzhen Bojia) : socle commun, trames de [BjProtocol].
 * Les modèles ne diffèrent (pour ce qu'on en sait) que par la trame couleur.
 */
abstract class BjLedFamilyDriver : ControllerDriver {
    override val writeService: UUID = BjProtocol.SERVICE_UUID
    override val writeCharacteristic: UUID = BjProtocol.WRITE_UUID

    override fun power(on: Boolean) = BjProtocol.power(on)

    override fun effect(family: EffectFamily, id: Int, speedByte: Int): ByteArray? =
        if (family in capabilities.effectFamilies) BjProtocol.effect(family, id, speedByte) else null

    override fun setClock(epochSecondsUtc: Long, utcOffsetHours: Int): ByteArray? =
        if (capabilities.controllerSchedules) BjProtocol.setClock(epochSecondsUtc, utcOffsetHours) else null

    override fun schedule(on: Boolean, days: Int, hour: Int, minute: Int): ByteArray? =
        if (capabilities.controllerSchedules) BjProtocol.schedule(on, days, hour, minute) else null
}

/**
 * BJ_LED_M et variantes récentes. Toutes les trames sont vérifiées par une capture de MohuanLED
 * (CapturedFramesTest) : couleur sur 4 octets (luminosité), horloge, programmations, effets A et B.
 * Pilote par défaut pour les variantes inconnues « BJ_LED_* » et les appareils trouvés par leur service.
 */
object BjLedMDriver : BjLedFamilyDriver() {
    override val id = "bj_led_m"
    override val capabilities = Capabilities(EffectFamily.entries, controllerSchedules = true)

    override fun match(name: String?, advertisedServices: Set<UUID>): Int = when {
        name != null && name.startsWith("BJ_LED_M", ignoreCase = true) -> 100
        BjProtocol.isBjLedName(name) && !name.equals(BjProtocol.DEVICE_NAME, ignoreCase = true) -> 50
        BjProtocol.SERVICE_UUID in advertisedServices -> 20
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
    override val capabilities = Capabilities(listOf(EffectFamily.A), controllerSchedules = false)

    override fun match(name: String?, advertisedServices: Set<UUID>): Int =
        if (name.equals(BjProtocol.DEVICE_NAME, ignoreCase = true)) 100 else 0

    override fun color(r: Int, g: Int, b: Int) = BjProtocol.colorV1(r, g, b)
}

/** Les pilotes connus. Pour ajouter un modèle : une classe, une ligne ici, des tests. */
object Drivers {
    val all: List<ControllerDriver> = listOf(BjLedMDriver, BjLedClassicDriver)

    /** Pilote utilisé quand rien n'est connu de l'appareil : celui dont les trames sont vérifiées. */
    val default: ControllerDriver = BjLedMDriver

    fun byId(id: String?): ControllerDriver? = all.firstOrNull { it.id == id }

    /** Meilleur pilote pour cet appareil, ou null si aucun ne le reconnaît. */
    fun detect(name: String?, advertisedServices: Set<UUID> = emptySet()): ControllerDriver? =
        all.map { it to it.match(name, advertisedServices) }.filter { it.second > 0 }.maxByOrNull { it.second }?.first

    /** Choix manuel s'il existe, sinon détection par le nom, sinon pilote par défaut. */
    fun resolve(manualId: String?, name: String?): ControllerDriver = byId(manualId) ?: detect(name) ?: default

    /** Où chercher la caractéristique d'écriture : couples (service, caractéristique) de tous les pilotes. */
    val writeTargets: List<Pair<UUID?, UUID>> get() = all.map { it.writeService to it.writeCharacteristic }.distinct()

    /**
     * Caractéristique d'écriture parmi les services découverts (UUID du service → ses caractéristiques) :
     * d'abord dans le service attendu par un pilote, sinon dans n'importe quel service. Null si aucune.
     */
    fun locateWrite(services: List<Pair<UUID, List<UUID>>>): Pair<UUID, UUID>? {
        for ((svc, char) in writeTargets) {
            services.firstOrNull { it.first == svc && char in it.second }?.let { return it.first to char }
        }
        for ((_, char) in writeTargets) {
            services.firstOrNull { char in it.second }?.let { return it.first to char }
        }
        return null
    }
}
