package app.dinle

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.dinle.core.tts.PlaybackStatus
import app.dinle.locale.AppLocaleController
import app.dinle.playback.PlaybackService
import app.dinle.ui.library.LibraryScreen
import app.dinle.ui.models.ModelsScreen
import app.dinle.ui.nav.NavHost
import app.dinle.ui.nav.Route
import app.dinle.ui.nav.rememberNavigator
import app.dinle.ui.reader.ReaderScreen
import app.dinle.ui.settings.LicensesScreen
import app.dinle.ui.settings.SettingsScreen
import app.dinle.ui.theme.DinleTheme
import app.dinle.ui.theme.Palette
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var askedForNotifications = false
    private lateinit var notificationPermission: ActivityResultLauncher<String>

    /** API < 33: the in-app language (no per-app locale there); a no-op on 33+, where the framework applies it. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleController.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as DinleApp).container
        // Denying only hides the notification; playback still runs as a foreground service.
        notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
        // §3.3 process topology: the UI talks to the PlaybackController directly; this connection only keeps the
        // MediaSessionService (and so the notification, focus and media buttons) alive while the app is open.
        controllerFuture = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java)))
            .buildAsync()
        lifecycleScope.launch {
            container.playback.state.collect { if (it.status == PlaybackStatus.PREPARING) askForNotificationsOnce() }
        }
        setContent {
            DinleTheme(if (isSystemInDarkTheme()) Palette.NIGHT else Palette.PAPER) {
                val navigator = rememberNavigator()
                NavHost(navigator) { route ->
                    when (route) {
                        Route.Library -> LibraryScreen(container, navigator)
                        Route.Settings -> SettingsScreen(
                            container,
                            onBack = navigator::pop,
                            onLicenses = { navigator.push(Route.Licenses) },
                            onModels = { navigator.push(Route.Models) },
                        )
                        Route.Licenses -> LicensesScreen(onBack = navigator::pop)
                        is Route.Reader -> ReaderScreen(
                            container,
                            route.bookId,
                            onBack = navigator::pop,
                            onOpenModels = { navigator.push(Route.Models) },
                        )
                        Route.Models -> ModelsScreen(container, onBack = navigator::pop)
                    }
                }
            }
        }
    }

    /** §3.3: POST_NOTIFICATIONS is requested at the first play, not at launch. */
    private fun askForNotificationsOnce() {
        if (askedForNotifications || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        askedForNotifications = true
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** §3.1: positions are flushed when the Activity stops, so a kill right after never loses one. */
    override fun onStop() {
        super.onStop()
        val container = (application as DinleApp).container
        container.appScope.launch { container.positionRepository.flush() }
    }

    override fun onDestroy() {
        controllerFuture?.let(MediaController::releaseFuture)
        controllerFuture = null
        super.onDestroy()
    }
}
