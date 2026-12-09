package fr.ledlibre.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Les langues du sélecteur, de locales_config.xml et des dossiers values-xx restent cohérentes. */
class AppLanguagesTest {

    // Les tests unitaires tournent depuis le dossier du module (app/).
    private val res = File("src/main/res")

    private fun localesConfig(): List<String> {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(File(res, "xml/locales_config.xml"))
        val nodes = doc.getElementsByTagName("locale")
        return (0 until nodes.length).map {
            (nodes.item(it) as org.w3c.dom.Element).getAttributeNS("http://schemas.android.com/apk/res/android", "name")
        }
    }

    @Test fun selector_matches_locales_config() = assertEquals(AppLanguages.SUPPORTED, localesConfig())

    @Test fun every_language_has_its_strings() {
        // L'anglais est la langue de base (res/values).
        assertTrue(File(res, "values/strings.xml").isFile)
        AppLanguages.SUPPORTED.filter { it != "en" }.forEach {
            assertTrue("values-$it/strings.xml manquant", File(res, "values-$it/strings.xml").isFile)
        }
    }

    @Test fun names_are_written_in_their_own_language() {
        assertEquals("English", AppLanguages.nativeName("en"))
        assertEquals("Français", AppLanguages.nativeName("fr"))
        assertEquals("Deutsch", AppLanguages.nativeName("de"))
        assertEquals("Español", AppLanguages.nativeName("es"))
        assertEquals("Italiano", AppLanguages.nativeName("it"))
    }
}
