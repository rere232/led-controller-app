package fr.ledlibre.protocol.drivers

import fr.ledlibre.protocol.EffectFamily
import java.util.UUID

/*
 * Couche d'abstraction des contrôleurs : l'app parle en commandes ([LedCommand]) et en capacités
 * ([Capabilities]) ; chaque pilote ([LedDriver]) traduit en trames et dit comment se connecter
 * ([ConnectionSpec]). Pur Kotlin, sans API Android : tout se teste sans téléphone.
 *
 * Les pilotes sont compilés dans l'app (pas de code chargé à l'exécution : sécurité, F-Droid).
 * Pour ajouter un modèle : voir CONTRIBUTING.md.
 */

/** Ce que l'annonce BLE d'un appareil laisse voir, avant toute connexion. */
data class ScanInfo(
    /** Nom annoncé (ou nom en cache d'Android), null s'il n'y en a pas. */
    val name: String?,
    /** Services présents dans l'annonce. */
    val services: Set<UUID> = emptySet(),
    /** Données fabricant de l'annonce : identifiant de fabricant → octets. */
    val manufacturerData: Map<Int, ByteArray> = emptyMap()
)

/** Type d'écriture GATT. [AUTO] : sans réponse si la caractéristique le permet, sinon avec réponse. */
enum class WriteType { AUTO, WITH_RESPONSE, WITHOUT_RESPONSE }

/** Comment parler au contrôleur une fois connecté. */
data class ConnectionSpec(
    /** Service qui porte la caractéristique d'écriture ; null = la chercher dans tous les services. */
    val service: UUID?,
    val write: UUID,
    val writeType: WriteType = WriteType.AUTO,
    /** Caractéristique de notifications (retours d'état), abonnée à la connexion ; null = aucune. */
    val notify: UUID? = null,
    /** Trames envoyées à chaque connexion, avant toute autre (poignée de main, etc.). */
    val initFrames: List<ByteArray> = emptyList()
) {
    // ByteArray n'a pas d'égalité par contenu : on la rétablit pour comparer et dédoublonner les specs.
    override fun equals(other: Any?): Boolean = other is ConnectionSpec &&
        service == other.service &&
        write == other.write &&
        writeType == other.writeType &&
        notify == other.notify &&
        initFrames.size == other.initFrames.size &&
        initFrames.zip(other.initFrames).all { (a, b) -> a.contentEquals(b) }

    override fun hashCode(): Int = listOf(service, write, writeType, notify, initFrames.map { it.contentHashCode() }).hashCode()
}

/** Fonctions qu'un contrôleur peut offrir. L'UI masque ce qu'aucun ruban de la cible ne sait faire. */
enum class Feature {
    POWER,
    COLOR,

    /** Effets intégrés au contrôleur (voir [EffectCatalog]). */
    HARDWARE_EFFECTS,

    /** Mise à l'heure du contrôleur. */
    CLOCK,

    /** Horaires ON/OFF exécutés par le contrôleur lui-même, téléphone éteint. */
    CONTROLLER_SCHEDULES
}

/** Effets intégrés d'un contrôleur : des familles d'effets numérotés (noms dans effects.xml). */
data class EffectCatalog(val families: List<EffectFamily> = emptyList()) {
    fun supports(family: EffectFamily, id: Int) = family in families && id in 0 until family.count

    companion object {
        val NONE = EffectCatalog()
    }
}

/** Ce qu'un modèle de contrôleur sait faire : l'UI et le contrôleur s'y adaptent. */
data class Capabilities(val features: Set<Feature>, val effects: EffectCatalog = EffectCatalog.NONE) {
    operator fun contains(f: Feature) = f in features

    /** Familles d'effets intégrés (vide : pas d'effets matériels). */
    val effectFamilies: List<EffectFamily> get() = if (Feature.HARDWARE_EFFECTS in features) effects.families else emptyList()

    /** Programmations exécutées par le contrôleur lui-même (et mise à l'heure). */
    val controllerSchedules: Boolean get() = Feature.CONTROLLER_SCHEDULES in features

    companion object {
        /** Union : il suffit qu'un ruban de la cible sache faire une chose pour la proposer. */
        fun union(all: Collection<Capabilities>) = Capabilities(
            features = all.flatMapTo(mutableSetOf()) { it.features },
            effects = EffectCatalog(EffectFamily.entries.filter { f -> all.any { f in it.effectFamilies } })
        )
    }
}

/** Ce que l'app demande, indépendamment du modèle. Le pilote le traduit en trames. */
sealed interface LedCommand {
    data class Power(val on: Boolean) : LedCommand

    /** Couleur déjà proportionnelle à la luminosité choisie (0..255 par canal). */
    data class Color(val r: Int, val g: Int, val b: Int) : LedCommand

    /** Effet intégré ; [speed] : vitesse de l'UI, 1 = lent … 10 = rapide. */
    data class Effect(val family: EffectFamily, val id: Int, val speed: Int) : LedCommand

    data class SetClock(val epochSecondsUtc: Long, val utcOffsetHours: Int) : LedCommand

    /** Horaire du contrôleur : [on] = allumer (sinon éteindre) ; [weekMask] : bit 0 = lundi … bit 6 = dimanche. */
    data class Schedule(val on: Boolean, val weekMask: Int, val hour: Int, val minute: Int, val enabled: Boolean = true) :
        LedCommand
}

/** Degré de confiance dans les trames d'un pilote, affiché à l'utilisateur. */
enum class DriverMaturity {
    /** Trames vérifiées par une capture et sur du vrai matériel. */
    VERIFIED,

    /** Trames reprises d'une source documentée, pas revérifiées sur matériel. */
    UNTESTED
}

/** Pilote d'un modèle de contrôleur : le reconnaître, s'y connecter, traduire les commandes en trames. */
interface LedDriver {
    /** Identifiant stable, enregistré en base (choix manuel du pilote d'un ruban). Ne jamais le changer. */
    val id: String

    val maturity: DriverMaturity

    val connection: ConnectionSpec

    val capabilities: Capabilities

    /** Ce pilote reconnaît-il l'appareil ? 0 = non ; plus le score est haut, plus il est sûr. */
    fun match(scan: ScanInfo): Int

    /**
     * Trames pour [command], dans l'ordre d'envoi. Liste vide : le modèle ne sait pas faire,
     * rien n'est envoyé. Ne lève jamais d'exception pour une commande non gérée.
     */
    fun encode(command: LedCommand): List<ByteArray>
}
