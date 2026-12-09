package fr.ledlibre.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/** Langue par app (AppCompat), indépendante de celle du téléphone. */
object AppLanguages {
    /** Langues livrées. Garder synchronisé avec res/xml/locales_config.xml (vérifié par un test). */
    val SUPPORTED = listOf("en", "fr", "de", "it", "es")

    /** Nom de la langue écrit dans sa propre langue : « English », « Français »… */
    fun nativeName(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
    }

    /** Langue choisie dans l'app, ou null si elle suit le système. */
    fun current(): String? =
        AppCompatDelegate.getApplicationLocales().takeIf { !it.isEmpty }?.get(0)?.language

    /** null = suivre le système. AppCompat recrée l'activité et mémorise le choix. */
    fun set(tag: String?) {
        AppCompatDelegate.setApplicationLocales(
            if (tag == null) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
        )
    }
}
