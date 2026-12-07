package fr.ledlibre

import android.app.Application

class LedLibreApp : Application() {
    val container by lazy { AppContainer(this) }
}
