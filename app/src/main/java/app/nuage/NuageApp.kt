package app.nuage

import android.app.Application
import app.nuage.data.Store
import app.nuage.data.WeatherRepo
import app.nuage.update.Updater
import app.nuage.work.Background
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NuageApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var store: Store; private set
    lateinit var repo: WeatherRepo; private set
    lateinit var updater: Updater; private set

    private var updateChecked = false

    /** Nouvelle version ? Une fois, à l'ouverture de l'appli (pas à chaque réveil pour le widget ou le fond d'écran). */
    fun checkUpdateOnce() {
        if (updateChecked || !store.autoCheckUpdates.value) return
        updateChecked = true
        scope.launch { updater.check() }
    }

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        repo = WeatherRepo(this, store)
        updater = Updater(this)
        Background.createChannels(this)
        // Mise à jour régulière (widget, alertes) : Android la regroupe avec ses autres réveils
        Background.schedule(this)
        Background.applyTracking(this)
        Background.scheduleMorning(this)
    }
}
