package app.nuage

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nuage.data.LocationProblem
import app.nuage.data.Place
import app.nuage.data.PlaceWeather
import app.nuage.ui.*

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    /** Localisation réactivée depuis les réglages rapides : on relance la recherche aussitôt. */
    private val locationSwitch = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = vm.refreshAll(force = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) vm.requestPlace(intent?.getStringExtra(EXTRA_PLACE))
        (application as NuageApp).checkUpdateOnce()
        setContent { NuageTheme { Root() } }
    }

    /** Ouvert depuis un widget ou une notification alors que l'appli tournait déjà. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.requestPlace(intent.getStringExtra(EXTRA_PLACE))
    }

    companion object {
        /** Lieu à afficher à l'ouverture (id). */
        const val EXTRA_PLACE = "app.nuage.PLACE"
    }

    override fun onStart() {
        super.onStart()
        // Diffusion du système : reçue même en « non exportée »
        androidx.core.content.ContextCompat.registerReceiver(this, locationSwitch,
            IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStop() {
        runCatching { unregisterReceiver(locationSwitch) }
        vm.onHidden()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Retour dans l'appli (souvent après un déplacement) : position et prévisions à jour
        vm.refreshAll()
        // Confirmation d'installation fermée sans installer : « Installer » revient au lieu de tourner 45 s
        vm.updater.onAppVisible()
    }

    override fun onPause() {
        super.onPause()
        vm.updater.onAppHidden()
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Root() {
        var tab by rememberSaveable { mutableStateOf(Tab.WEATHER) }
        var settingsPage by rememberSaveable { mutableStateOf<String?>(null) } // sous-menu des réglages ouvert
        var targetPage by rememberSaveable { mutableIntStateOf(-1) }
        val pages by vm.pages.collectAsStateWithLifecycle()
        val states by vm.states.collectAsStateWithLifecycle()
        val locating by vm.locating.collectAsStateWithLifecycle()
        val problem by vm.locationProblem.collectAsStateWithLifecycle()
        val openPlace by vm.openPlace.collectAsStateWithLifecycle()
        var dayDetail by rememberSaveable { mutableStateOf<String?>(null) } // « idDuLieu|2026-12-03 »

        // Premier lancement : position (approximative suffit), puis notifications
        val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            vm.onLocationPermissionResult()
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val askLocation = { locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }
        LaunchedEffect(Unit) {
            if (!vm.store.askedPermissions) {
                vm.store.askedPermissions = true
                askLocation()
            }
        }

        val pager = rememberPagerState(pageCount = { pages.size })
        LaunchedEffect(targetPage, pages.size) {
            if (targetPage in pages.indices) { pager.scrollToPage(targetPage); targetPage = -1 }
        }
        // Ouverture depuis un widget ou une notification : page de ce lieu
        LaunchedEffect(openPlace, pages) {
            val id = openPlace ?: return@LaunchedEffect
            val i = pages.indexOfFirst { it.id == id }
            if (i >= 0) { dayDetail = null; settingsPage = null; tab = Tab.WEATHER; pager.scrollToPage(i); vm.consumeOpenPlace() }
            else if (pages.isNotEmpty() && id != app.nuage.data.Place.CURRENT_ID) vm.consumeOpenPlace()
        }
        val current = pages.getOrNull(pager.currentPage) ?: pages.firstOrNull()

        // Retour : la liste des réglages, puis la météo, puis on quitte
        BackHandler(enabled = tab != Tab.WEATHER) { if (tab == Tab.SETTINGS && settingsPage != null) settingsPage = null else tab = Tab.WEATHER }

        val c = MaterialTheme.colorScheme
        val holder = rememberSaveableStateHolder()
        val behind = rememberGraphicsLayer()
        val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val typing = WindowInsets.isImeVisible
        BoxWithConstraints(Modifier.fillMaxSize().background(c.background)) {
            val wide = maxWidth >= 840.dp
            // Grand écran : l'heure est au-dessus de la colonne des onglets, pas du ciel
            SystemBars(onDark = isDark() || (tab == Tab.WEATHER && !wide))
            val still = tab == Tab.PLACES || tab == Tab.SETTINGS // écrans immobiles : le flou de la barre ne coûte rien
            val bars = !wide && !typing && (tab != Tab.SETTINGS || settingsPage == null)
            Row(Modifier.fillMaxSize()) {
                if (wide) SideTabs(tab) { settingsPage = null; tab = it }
                // Un sous-menu arrive de la droite et repart par là ; d'un onglet à l'autre, on change net
                AnimatedContent(tab to settingsPage.takeIf { tab == Tab.SETTINGS },
                    Modifier.weight(1f).fillMaxHeight().then(if (bars && still) Modifier.glassSource(behind) else Modifier), label = "écran",
                    transitionSpec = {
                        val t = tween<IntOffset>(320, easing = SoftCurve)
                        when {
                            targetState.first == initialState.first && targetState.second != null ->
                                (slideInHorizontally(t) { it } togetherWith slideOutHorizontally(t) { -it / 4 }).apply { targetContentZIndex = 1f }
                            targetState.first == initialState.first ->
                                (slideInHorizontally(t) { -it / 4 } togetherWith slideOutHorizontally(t) { it }).apply { targetContentZIndex = -1f }
                            else -> EnterTransition.None togetherWith ExitTransition.None
                        }.using(null)
                    }) { (shown, page) ->
                    val low = if (!wide && page == null) nav + 88.dp else nav + 24.dp
                    CompositionLocalProvider(LocalBottomPad provides low) {
                        holder.SaveableStateProvider("$shown/$page") {
                            when (shown) {
                                Tab.WEATHER -> Weather(pages, states, current, pager, locating, problem, askLocation,
                                    onAddPlace = { tab = Tab.PLACES }, onOpenDay = { dayDetail = it }, onOpenRadar = { tab = Tab.RADAR })
                                // Position pas encore trouvée (0, 0) : la carte montrerait un océan vide
                                Tab.RADAR -> if (current != null && (current.lat != 0.0 || current.lon != 0.0)) RadarScreen(current) else Calm {
                                    TitledList("Radar", Modifier.statusBarsPadding()) {
                                        item { ScreenTitle("Radar") }
                                        item { Text(if (current != null) "Ta position n'est pas encore connue. Ajoute une ville pour voir la pluie autour d'elle." else "Ajoute une ville pour voir la pluie autour d'elle.", color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp)) }
                                        item { Button(onClick = { tab = Tab.PLACES }, Modifier.padding(20.dp)) { Text("Ajouter une ville") } }
                                    }
                                }
                                Tab.PLACES -> Calm {
                                    PlacesScreen(vm, onAskLocation = askLocation, onOpen = { index -> targetPage = index; tab = Tab.WEATHER })
                                }
                                Tab.SETTINGS -> Calm {
                                    if (page == null) SettingsScreen(vm) { settingsPage = it }
                                    else SettingsPageScreen(vm, page) { settingsPage = null }
                                }
                            }
                        }
                    }
                }
            }
            if (bars) FloatingTabs(tab, behind.takeIf { still }, Modifier.align(Alignment.BottomCenter).padding(bottom = maxOf(nav, 10.dp))) { settingsPage = null; tab = it }
        }
        // Détail d'un jour (feuille par-dessus la page)
        dayDetail?.let { key ->
            val (id, date) = key.split("|").let { it[0] to it.getOrNull(1) }
            val place = pages.firstOrNull { it.id == id }
            val f = place?.let { states[it.id]?.forecast }
            val day = runCatching { java.time.LocalDate.parse(date) }.getOrNull()
            if (place == null || f == null || day == null || f.daily.isEmpty()) { dayDetail = null; return@let }
            DayDetailSheet(place, f, day, onDismiss = { dayDetail = null })
        }
    }

    /** Fond gris des écrans calmes ; contenu centré, pas plus large qu'un grand téléphone. */
    @Composable
    private fun Calm(content: @Composable () -> Unit) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 720.dp).fillMaxSize().imePadding()) { content() }
        }
    }

    /** Les pages météo, une par lieu, sur leur ciel animé. */
    @Composable
    private fun Weather(
        pages: List<Place>, states: Map<String, PlaceWeather>, current: Place?, pager: PagerState, locating: Boolean, problem: LocationProblem?,
        askLocation: () -> Unit, onAddPlace: () -> Unit, onOpenDay: (String) -> Unit, onOpenRadar: () -> Unit,
    ) {
        if (current == null) {
            // Ni position ni ville : on invite à en ajouter une
            Box(Modifier.fillMaxSize()) {
                SkyBackground(moodOf(null))
                Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    app.nuage.ui.GlyphIcon(app.nuage.ui.Glyph.CLOUD, 88.dp)
                    Text("Ajoute une ville pour voir sa météo.", color = Color.White, fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp))
                    SkyButton("Ajouter une ville", onAddPlace)
                }
            }
            return
        }
        val low = LocalBottomPad.current
        Box(Modifier.fillMaxSize()) {
            // Ciel animé selon le temps du lieu affiché (fondu en changeant de page)
            Crossfade(moodOf(states[current.id]?.forecast), animationSpec = tween(600), label = "ciel") { m -> SkyBackground(m) }
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { pages.getOrNull(it)?.id ?: it }) { i ->
                val place = pages.getOrNull(i) ?: return@HorizontalPager
                WeatherPage(
                    place, states[place.id], locating, if (place.isCurrent) problem else null,
                    onRefresh = { vm.refresh(place) },
                    onFixLocation = { p ->
                        when (p) {
                            LocationProblem.DISABLED -> runCatching { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                            LocationProblem.NO_PERMISSION -> askLocation()
                            LocationProblem.NOT_FOUND -> vm.refresh(place)
                        }
                    },
                    onOpenDay = { d -> onOpenDay("${place.id}|$d") },
                    onOpenRadar = onOpenRadar,
                    bottomPadding = low + 20.dp,
                )
            }
            if (pages.size > 1) PageDots(pages, pager.currentPage, Modifier.align(Alignment.BottomCenter).padding(bottom = low - 12.dp))
        }
    }

    /** Où l'on est parmi les lieux (flèche pour « Ma position »). */
    @Composable
    private fun PageDots(pages: List<Place>, at: Int, modifier: Modifier) {
        Row(modifier.clip(CircleShape).background(Color(0xB3101C2C)).padding(horizontal = 8.dp, vertical = 3.dp)
            .clearAndSetSemantics { contentDescription = "Lieu ${at + 1} sur ${pages.size}" }, verticalAlignment = Alignment.CenterVertically) {
            if (pages.size > 12) Text("${at + 1} / ${pages.size}", color = Color.White, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
            else pages.forEachIndexed { i, p ->
                val tint = Color.White.copy(alpha = if (i == at) 1f else 0.45f)
                Box(Modifier.padding(horizontal = 3.dp).size(12.dp), contentAlignment = Alignment.Center) {
                    if (p.isCurrent) Icon(Icons.Rounded.NearMe, null, tint = tint, modifier = Modifier.size(12.dp))
                    else Box(Modifier.size(7.dp).clip(CircleShape).background(tint))
                }
            }
        }
    }
}
