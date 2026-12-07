package fr.ledlibre

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Contrainte non négociable n° 1 : aucune permission réseau dans le manifest fusionné
 * (le nôtre + celui de toutes les dépendances). Le chemin est fourni par app/build.gradle.kts.
 */
class ManifestPermissionsTest {

    private val forbidden = listOf(
        "android.permission.INTERNET",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.ACCESS_WIFI_STATE",
        "android.permission.CHANGE_NETWORK_STATE",
    )

    private fun permissions(): List<String> {
        val path = System.getProperty("ledlibre.mergedManifest")
            ?: error("Propriété ledlibre.mergedManifest absente : lancer via ./gradlew test")
        val file = File(path)
        assertTrue("Manifest fusionné introuvable : $path", file.isFile)
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(file)
        val ns = "http://schemas.android.com/apk/res/android"
        return listOf("uses-permission", "uses-permission-sdk-23").flatMap { tag ->
            val nodes = doc.getElementsByTagName(tag)
            (0 until nodes.length).map { (nodes.item(it) as org.w3c.dom.Element).getAttributeNS(ns, "name") }
        }
    }

    @Test fun merged_manifest_has_no_network_permission() {
        val perms = permissions()
        assertTrue("Le manifest devrait déclarer BLUETOOTH_CONNECT", "android.permission.BLUETOOTH_CONNECT" in perms)
        forbidden.forEach { assertFalse("Permission interdite trouvée : $it", it in perms) }
    }
}
