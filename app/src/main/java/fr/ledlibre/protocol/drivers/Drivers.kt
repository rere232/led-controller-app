package fr.ledlibre.protocol.drivers

import java.util.UUID

/**
 * Registre des pilotes connus. Pour ajouter un modèle : un objet [LedDriver], une ligne dans [all], des tests.
 * Le choix manuel d'un pilote pour un ruban est enregistré en base (Room, colonne `driver`) et passe
 * avant la détection : voir [resolve].
 */
object Drivers {
    val all: List<LedDriver> = listOf(BjLedMDriver, BjLedClassicDriver)

    /** Pilote utilisé quand rien n'est connu de l'appareil : celui dont les trames sont vérifiées. */
    val default: LedDriver = BjLedMDriver

    fun byId(id: String?): LedDriver? = all.firstOrNull { it.id == id }

    /** Meilleur pilote pour cet appareil, ou null si aucun ne le reconnaît. */
    fun detect(scan: ScanInfo): LedDriver? = all.map { it to it.match(scan) }.filter { it.second > 0 }.maxByOrNull { it.second }?.first

    fun detect(name: String?, advertisedServices: Set<UUID> = emptySet()): LedDriver? = detect(ScanInfo(name, advertisedServices))

    /** Choix manuel s'il existe, sinon détection par le nom, sinon pilote par défaut. */
    fun resolve(manualId: String?, name: String?): LedDriver = byId(manualId) ?: detect(name) ?: default

    /**
     * Quelle connexion utiliser parmi les services découverts (UUID du service → ses caractéristiques).
     * On essaie d'abord la connexion du pilote [preferred], puis celles des autres pilotes ; pour chacune,
     * la caractéristique d'écriture dans son service attendu, sinon dans n'importe quel service.
     * Renvoie la connexion retenue et le service où se trouve la caractéristique, ou null.
     */
    fun locate(services: List<Pair<UUID, List<UUID>>>, preferred: LedDriver? = null): Located? {
        val specs = (listOfNotNull(preferred) + all).map { it.connection }.distinct()
        return specs.firstNotNullOfOrNull { spec ->
            services.firstOrNull { it.first == spec.service && spec.write in it.second }?.let { Located(spec, it.first) }
        } ?: specs.firstNotNullOfOrNull { spec ->
            services.firstOrNull { spec.write in it.second }?.let { Located(spec, it.first) }
        }
    }

    /** Résultat de [locate] : la connexion à utiliser, et le service où se trouve sa caractéristique d'écriture. */
    data class Located(val spec: ConnectionSpec, val service: UUID)
}
