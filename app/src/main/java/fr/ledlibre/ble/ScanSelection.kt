package fr.ledlibre.ble

import fr.ledlibre.protocol.drivers.Drivers
import fr.ledlibre.protocol.drivers.ScanInfo
import java.util.UUID

/** Appareil vu pendant le scan : nom annoncé, services et données fabricant présents dans l'annonce. */
data class ScanCandidate(
    val address: String,
    val name: String?,
    val rssi: Int,
    val services: Set<UUID> = emptySet(),
    val manufacturerData: Map<Int, ByteArray> = emptyMap()
) {
    val scanInfo get() = ScanInfo(name, services, manufacturerData)
}

/**
 * Quels appareils du scan montrer. Pur Kotlin, testé.
 *
 * 1. Ceux qu'un pilote reconnaît à leur nom (BJ_LED, BJ_LED_M…, insensible à la casse).
 * 2. S'il n'y en a aucun, ceux qu'un pilote reconnaît à un service de leur annonce (EEA0…).
 *
 * L'adresse MAC n'est pas un critère : elle varie selon les modèles.
 */
object ScanSelection {
    /** Vaut-il la peine de garder cet appareil pendant le scan ? */
    fun isRelevant(c: ScanCandidate) = Drivers.detect(c.scanInfo) != null

    fun select(candidates: Collection<ScanCandidate>): List<FoundDevice> {
        val named = candidates.filter { Drivers.detect(it.name) != null }
        val chosen = named.ifEmpty { candidates.filter { isRelevant(it) } }
        return chosen.sortedByDescending { it.rssi }.map { FoundDevice(it.address, it.name, it.rssi) }
    }
}
