package fr.ledlibre.ble

import fr.ledlibre.protocol.BjProtocol

/** Appareil vu pendant le scan : nom annoncé et présence du service EEA0 dans l'annonce. */
data class ScanCandidate(val address: String, val name: String?, val rssi: Int, val advertisesBjService: Boolean)

/**
 * Quels appareils du scan montrer. Pur Kotlin, testé.
 *
 * 1. Ceux dont le nom commence par « BJ_LED » (insensible à la casse : BJ_LED, BJ_LED_M…).
 * 2. S'il n'y en a aucun, ceux qui annoncent le service EEA0 (nom absent ou différent).
 *
 * L'adresse MAC n'est pas un critère : elle varie selon les modèles.
 */
object ScanSelection {
    /** Vaut-il la peine de garder cet appareil pendant le scan ? */
    fun isRelevant(c: ScanCandidate) = BjProtocol.isBjLedName(c.name) || c.advertisesBjService

    fun select(candidates: Collection<ScanCandidate>): List<FoundDevice> {
        val named = candidates.filter { BjProtocol.isBjLedName(it.name) }
        val chosen = named.ifEmpty { candidates.filter { it.advertisesBjService } }
        return chosen.sortedByDescending { it.rssi }.map { FoundDevice(it.address, it.name, it.rssi) }
    }
}
