package app.dinle

import android.app.Application
import android.content.ComponentCallbacks2
import app.dinle.playback.PlaybackEngine
import kotlinx.coroutines.launch

class DinleApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // PLAN §3.4: a crash mid-import must not leave half-copied models behind.
        container.appScope.launch { container.modelImporter.cleanStaging() }
        container.readingSessionTracker.start()
    }

    /** PLAN §3.4 release trigger: free the native model under real memory pressure, unless it is speaking. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION") // still delivered to apps targeting 36 under real memory pressure
        val speaking = container.playback.state.value.status in PlaybackEngine.ACTIVE
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL && !speaking) {
            container.appScope.launch { container.engineManager.release() }
        }
    }
}
