package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.FirebaseSyncRepository
import com.example.data.firebase.configureAppCheck
import com.example.data.network.LocalMovieBoxServer
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.MovieBoxApp
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.CloudSyncViewModel
import com.example.ui.viewmodel.MovieViewModel
import com.example.util.AppNotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

object ExternalIntentBus {
    val sharedDownloaderUrl = MutableStateFlow<String?>(null)
    val externalMediaUri = MutableStateFlow<Pair<android.net.Uri, String?>?>(null)
}

class MainActivity : AppCompatActivity() {
    private var activeMovieViewModel: MovieViewModel? = null
    private var localServer: LocalMovieBoxServer? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val prefs = com.example.data.preferences.PreferencesManager(this)
            if (!prefs.welcomeNotificationSent) {
                AppNotificationHelper.showWelcomeNotification(this)
                prefs.welcomeNotificationSent = true
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check synchronously with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        // Anti-tamper & Anti-Frida environment check
        if (com.example.util.SecurityGuard.isFridaOrHookDetected()) {
            finishAffinity()
            return
        }

        handleExternalMediaOrShareIntent(intent)

        AppNotificationHelper.ensureChannels(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !AppNotificationHelper.hasNotificationPermission(this)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val prefs = com.example.data.preferences.PreferencesManager(this)
            if (!prefs.welcomeNotificationSent) {
                AppNotificationHelper.showWelcomeNotification(this)
                prefs.welcomeNotificationSent = true
            }
        }

        try {
            com.google.android.gms.cast.framework.CastContext.getSharedInstance(this)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Initialize DNS-over-HTTPS before network/image clients
        com.example.data.network.AppDohDns.init(applicationContext)

        // Start local DMXplay+ proxy server automatically inside the phone when opened
        localServer = LocalMovieBoxServer.getInstance(applicationContext, 3000)
        localServer?.start()

        val imageDispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 128
            maxRequestsPerHost = 48
        }

        // Dedicated high-speed OkHttpClient for image/poster loading with parallel connection pool
        val imageOkHttpClient = okhttp3.OkHttpClient.Builder()
            .dns(com.example.data.network.AppDohDns)
            .dispatcher(imageDispatcher)
            .connectionPool(com.example.data.network.AppDohDns.registerConnectionPool(okhttp3.ConnectionPool(64, 15, java.util.concurrent.TimeUnit.MINUTES)))
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        // Configure high-performance Coil ImageLoader with instant Memory & Disk cache and SVG support
        val imageLoader = coil.ImageLoader.Builder(applicationContext)
            .components {
                add(coil.decode.SvgDecoder.Factory())
            }
            .okHttpClient(imageOkHttpClient)
            .memoryCache {
                coil.memory.MemoryCache.Builder(applicationContext)
                    .maxSizePercent(0.35)
                    .strongReferencesEnabled(true)
                    .build()
            }
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(applicationContext.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(250L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .allowHardware(true)
            .allowRgb565(true)
            .build()
        coil.Coil.setImageLoader(imageLoader)

        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = androidx.activity.SystemBarStyle.auto(
                android.graphics.Color.argb(0xE6, 0xF2, 0xF3, 0xF7),
                android.graphics.Color.argb(0xE6, 0x00, 0x00, 0x00)
            )
        )
        setContent {
            MyApplicationTheme {
                val currentUser by Firebase.auth.authStateFlow()
                    .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
                val user = currentUser
                val sessionKey = user?.uid ?: "guest"
                key(sessionKey) {
                    val cloudSyncViewModel: CloudSyncViewModel? = if (user != null) {
                        viewModel(
                            key = "cloud_${user.uid}",
                            factory = viewModelFactory {
                                initializer {
                                    val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                                    val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                                    CloudSyncViewModel(FirebaseSyncRepository(db), user.uid)
                                }
                            }
                        )
                    } else null

                    val movieViewModel: MovieViewModel = viewModel(
                        key = "movie_$sessionKey",
                        factory = viewModelFactory {
                            initializer {
                                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                                val db = if (user != null) FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id)) else null
                                val repo = if (db != null) FirebaseSyncRepository(db) else null
                                MovieViewModel(app, repo, user?.uid)
                            }
                        }
                    )

                    DisposableEffect(movieViewModel) {
                        activeMovieViewModel = movieViewModel
                        movieViewModel.handleNotificationIntent(intent)
                        onDispose {
                            if (activeMovieViewModel === movieViewModel) {
                                activeMovieViewModel = null
                            }
                        }
                    }

                    MovieBoxApp(viewModel = movieViewModel, cloudSyncViewModel = cloudSyncViewModel)
                }
            }
        }
    }

    private fun handleExternalMediaOrShareIntent(incoming: Intent?) {
        if (incoming == null) return
        when (incoming.action) {
            Intent.ACTION_SEND -> {
                val sharedText = incoming.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                if (!sharedText.isNullOrBlank()) {
                    val urlMatch = Regex("https?://\\S+").find(sharedText)?.value ?: sharedText
                    ExternalIntentBus.sharedDownloaderUrl.value = urlMatch
                }
            }
            Intent.ACTION_VIEW -> {
                val dataUri = incoming.data
                if (dataUri != null) {
                    ExternalIntentBus.externalMediaUri.value = dataUri to incoming.type
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternalMediaOrShareIntent(intent)
        activeMovieViewModel?.handleNotificationIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!com.example.cast.CastForegroundService.isCasting) {
            localServer?.stop()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val prefs = com.example.data.preferences.PreferencesManager(this)
        if (prefs.autoPipEnabled && activeMovieViewModel?.playInfo != null) {
            val pipBuilder = android.app.PictureInPictureParams.Builder()
            val aspectRatio = android.util.Rational(16, 9)
            pipBuilder.setAspectRatio(aspectRatio)
            enterPictureInPictureMode(pipBuilder.build())
        }
    }
}
