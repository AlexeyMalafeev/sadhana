package sadhana.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.delay
import sadhana.app.ui.AboutScreen
import sadhana.core.run.Phase
import sadhana.app.ui.HistoryScreen
import sadhana.app.ui.HomeScreen
import sadhana.app.ui.LibraryScreen
import sadhana.app.ui.ListeningScreen
import sadhana.app.ui.MainViewModel
import sadhana.app.ui.PoseDetailScreen
import sadhana.app.ui.PracticeScreen
import sadhana.app.ui.PreviewScreen
import sadhana.app.ui.SadhanaTheme
import sadhana.app.ui.SettingsScreen
import sadhana.app.ui.SummaryScreen
import sadhana.app.ui.musicLabel

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var currentRoute: String? = null
    /** A screen the notification asked to open. */
    private val openRequest = mutableStateOf<String?>(null)
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openRequest.value = intent?.getStringExtra(EXTRA_OPEN)
        val app = application as SadhanaApp
        if (savedInstanceState == null && app.controller.state.value == null && app.store.settings.value.musicOnOpen) {
            app.listening.autoStart()
            // The notification's Stop button is how to stop the music with the screen off.
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // Light icons on our dark background.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            SadhanaTheme {
                Surface(Modifier.fillMaxSize()) {
                    App(vm, openRequest.value, onOpened = { openRequest.value = null },
                        onRouteChanged = { currentRoute = it }, keepDisplayAwake = { awake ->
                            val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                            if (awake) window.addFlags(flag) else window.clearFlags(flag)
                        })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.listening.resumeFromBackground()
        vm.controller.setMusicPausedForBackground(false)
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        // Home and app switches pause the clock. Turning off the display keeps guidance running.
        if (getSystemService(PowerManager::class.java).isInteractive) vm.controller.pause()
        if (currentRoute != "listen") {
            vm.listening.pauseForBackground()
            vm.controller.setMusicPausedForBackground(true)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_OPEN)?.let { openRequest.value = it }
    }

    companion object {
        const val EXTRA_OPEN = "open"
    }
}

@Composable
private fun App(
    vm: MainViewModel,
    openRequest: String?,
    onOpened: () -> Unit,
    onRouteChanged: (String?) -> Unit,
    keepDisplayAwake: (Boolean) -> Unit,
) {
    val nav = rememberNavController()
    val running by vm.controller.state.collectAsState()
    val settings by vm.store.settings.collectAsState()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    DisposableEffect(nav) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ -> onRouteChanged(destination.route) }
        nav.addOnDestinationChangedListener(listener)
        onDispose { nav.removeOnDestinationChangedListener(listener) }
    }
    val keepScreenOn = settings.keepScreenOn &&
        (route == "practice" || (route == "listen" && running != null) || route == "summary")
    LaunchedEffect(route, keepScreenOn) {
        keepDisplayAwake(keepScreenOn)
        if (route == "summary" && keepScreenOn) {
            // Give time to read the summary even when the normal screen timeout has elapsed.
            delay(60_000)
            keepDisplayAwake(false)
        }
    }
    // Coming back to the app during a practice goes straight to it.
    LaunchedEffect(Unit) {
        if (vm.controller.state.value?.phase?.let { it != Phase.DONE } == true && nav.currentDestination?.route == "home") nav.navigate("practice")
    }
    LaunchedEffect(openRequest) {
        if (openRequest == "listen") { nav.navigate("listen") { launchSingleTop = true }; onOpened() }
    }
    val listening by vm.listening.state.collectAsState()
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(vm,
                onFree = { vm.beginFree(); nav.navigate("practice") { popUpTo("home") } },
                onCreate = { vm.createPlan(); nav.navigate("preview") },
                onLibrary = { nav.navigate("library") },
                onHistory = { nav.navigate("history") },
                onSettings = { nav.navigate("settings") },
                onListen = { nav.navigate("listen") },
                listening = listening?.let { musicLabel(it.preset, it.ambience, it.scaleLabel, it.options.arrangement, it.options.mehfil, it.options.mehfilVersion) },
                onResume = { nav.navigate("practice") },
                running = running.let { it != null && it.phase != Phase.DONE })
        }
        composable("preview") {
            PreviewScreen(vm, onBack = back, onPose = { nav.navigate("pose/$it") },
                onBegin = { if (vm.begin()) nav.navigate("practice") { popUpTo("home") } })
        }
        composable("practice") {
            PracticeScreen(vm, onFinished = { nav.navigate("summary") { popUpTo("home") } }, onLeave = { nav.popBackStack("home", false) },
                onMusic = { nav.navigate("listen") { launchSingleTop = true } })
        }
        composable("summary") { SummaryScreen(vm, onDone = { nav.popBackStack("home", false) }) }
        composable("library") { LibraryScreen(vm, onBack = back, onPose = { nav.navigate("pose/$it") }) }
        composable("pose/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            PoseDetailScreen(vm, entry.arguments?.getString("id") ?: "", onBack = back)
        }
        composable("history") { HistoryScreen(vm, onBack = back, onPose = { nav.navigate("pose/$it") }) }
        composable("settings") { SettingsScreen(vm, onBack = back, onAbout = { nav.navigate("about") }, onListen = { nav.navigate("listen") }) }
        composable("about") { AboutScreen(onBack = back) }
        composable("listen") { ListeningScreen(vm, onBack = back) }
    }
}
