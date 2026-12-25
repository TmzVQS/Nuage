package app.nuage.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nuage.BuildConfig
import app.nuage.data.Locator
import app.nuage.data.Place
import app.nuage.data.Units
import app.nuage.data.WeatherCodes
import app.nuage.update.Updater

// ---------------------------------------------------------------- Briques des réglages

/** Un groupe de réglages : petit titre gris, carte blanche, explication dessous. */
@Composable
internal fun Section(title: String, footer: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        if (title.isNotEmpty()) GroupLabel(title) else Spacer(Modifier.height(12.dp))
        MenuCard(inset = 16.dp, content = content)
        if (footer != null) Footnote(footer)
    }
}

/** Un choix parmi quelques-uns, avec son nom au-dessus. */
@Composable
internal fun <T> ChoiceRow(title: String, options: List<Pair<T, String>>, selected: T, note: String? = null, onSelect: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title)
        Spacer(Modifier.height(9.dp))
        Segmented(options, selected, onSelect = onSelect)
        if (note != null) Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 9.dp))
    }
}

/** Écran d'un sous-menu : retour, titre centré, contenu qui défile. */
@Composable
internal fun SubPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour") } })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = LocalBottomPad.current)) { content() }
    }
}

// ---------------------------------------------------------------- Villes

@Composable
fun PlacesScreen(vm: MainViewModel, onAskLocation: () -> Unit, onOpen: (Int) -> Unit) {
    val context = LocalContext.current
    val c = MaterialTheme.colorScheme
    val places by vm.store.places.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    val useLocation by vm.store.useLocation.collectAsStateWithLifecycle()
    val states by vm.states.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val searchError by vm.searchError.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val here = useLocation && Locator.hasPermission(context)

    /** « Ma position » : en haut pour inviter à l'activer, en bas une fois active. */
    val position: @Composable () -> Unit = {
        MenuCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), inset = 16.dp) {
            SwitchRow("Météo de l'endroit où je suis", if (here) "Affichée en premier, sous le nom « Ma position »" else null, here) { on ->
                vm.store.setUseLocation(on)
                if (on && !Locator.hasPermission(context)) onAskLocation() else if (on) vm.refreshAll(force = true)
            }
        }
    }

    TitledList("Villes", Modifier.statusBarsPadding()) {
        item {
            ScreenTitle("Villes") {
                if (places.isNotEmpty()) TextButton(onClick = { editing = !editing }) { Text(if (editing) "OK" else "Modifier") }
            }
        }
        item {
            OutlinedTextField(query, vm::setQuery, singleLine = true, placeholder = { Text("Rechercher une ville") }, shape = SearchShape,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = if (query.isNotEmpty()) ({ IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Rounded.Close, "Effacer", Modifier.size(20.dp)) } }) else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp))
        }
        val found = results
        if (found != null) {
            if (searchError || found.isEmpty()) item {
                Text(if (searchError) "Recherche impossible : vérifie ta connexion." else "Aucune ville trouvée.", color = c.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(28.dp))
            }
            itemsIndexed(found, key = { _, p -> "r-" + p.id }) { i, p ->
                GroupRow(first = i == 0, last = i == found.lastIndex, onClick = { focus.clearFocus(); vm.addPlace(p) }) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name)
                        if (p.detail.isNotBlank()) Text(p.detail, color = c.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.size(32.dp).background(c.primary.copy(alpha = .13f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, "Ajouter", Modifier.size(20.dp), tint = c.primary)
                    }
                }
            }
            return@TitledList
        }
        if (!here) item { position() }
        items(pages.size, key = { pages[it].id }) { i ->
            val p = pages[i]
            val idx = places.indexOfFirst { it.id == p.id }
            PlaceCard(p, states[p.id]?.forecast, editing && !p.isCurrent, canUp = idx > 0, canDown = idx < places.lastIndex,
                onOpen = if (editing) null else ({ onOpen(i) }), onMove = { vm.movePlace(p.id, it) }, onRemove = { vm.removePlace(p.id) })
        }
        if (here) item { position() }
    }
}

/** Une ville sur son ciel du moment (figé : rien ne s'anime dans la liste). */
@Composable
private fun PlaceCard(p: Place, f: app.nuage.data.Forecast?, editing: Boolean, canUp: Boolean, canDown: Boolean, onOpen: (() -> Unit)?, onMove: (Int) -> Unit, onRemove: () -> Unit) {
    val mood = moodOf(f)
    val white = Color.White
    Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 118.dp).clip(RoundedCornerShape(22.dp))
        .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)) {
        Box(Modifier.matchParentSize()) { SkyBackground(mood, animated = false) }
        Box(Modifier.matchParentSize().background(skyVeil(mood).let { it.copy(alpha = it.alpha * .8f) }))
        Row(Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Text(if (p.isCurrent) "Ma position" else p.name, color = white, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (p.isCurrent && p.name != Place.CURRENT_LABEL) p.name else localTime(f), color = white, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f).heightIn(min = 10.dp))
                Text(f?.let { WeatherCodes.label(it.current.code) } ?: "", color = white, fontSize = 14.sp, lineHeight = 19.sp)
            }
            Spacer(Modifier.width(10.dp))
            if (editing) Row(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CardButton(Icons.Rounded.KeyboardArrowUp, "Monter", canUp) { onMove(-1) }
                CardButton(Icons.Rounded.KeyboardArrowDown, "Descendre", canDown) { onMove(1) }
                CardButton(Icons.Rounded.Close, "Retirer") { onRemove() }
            } else if (f != null) {
                val today = f.daily.firstOrNull { it.date == f.current.time.toLocalDate() }
                Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.End) {
                    Text(Units.temp(f.current.temperature), color = white, fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-1.5).sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.weight(1f))
                    if (today != null) Text("Max. ${Units.temp(today.max)}  Min. ${Units.temp(today.min)}", color = white, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/** Bouton rond posé sur la carte d'une ville. */
@Composable
private fun CardButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = if (enabled) .24f else .10f)).clickable(enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(24.dp), tint = Color.White.copy(alpha = if (enabled) 1f else .4f))
    }
}

/** Heure locale du lieu (d'après son fuseau). */
private fun localTime(f: app.nuage.data.Forecast?): String {
    if (f == null || f.timezone.isBlank()) return ""
    return runCatching {
        java.time.ZonedDateTime.now(java.time.ZoneId.of(f.timezone)).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    }.getOrDefault("")
}

// ---------------------------------------------------------------- Réglages

private val THEMES = listOf("system" to "Système", "light" to "Clair", "dark" to "Sombre")

/** Les titres des sous-menus. */
private val SETTINGS_TITLES = mapOf("location" to "Position et actualisation", "units" to "Unités", "alerts" to "Notifications", "look" to "Apparence",
    "wallpaper" to "Fond d'écran", "widgets" to "Widgets", "updates" to "Mises à jour", "about" to "À propos")

private fun clock(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

@Composable
fun SettingsScreen(vm: MainViewModel, onOpen: (String) -> Unit) {
    val alerts by vm.store.alerts.collectAsStateWithLifecycle()
    val rainSoon by vm.store.rainSoon.collectAsStateWithLifecycle()
    val vigilance by vm.store.vigilanceAlerts.collectAsStateWithLifecycle()
    val morning by vm.store.morning.collectAsStateWithLifecycle()
    val morningTime by vm.store.morningTime.collectAsStateWithLifecycle()
    val theme by vm.store.theme.collectAsStateWithLifecycle()
    val update by vm.updater.state.collectAsStateWithLifecycle()
    val units = Units.settings
    val card = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 22.dp)
    TitledList("Réglages", Modifier.statusBarsPadding()) {
        item { ScreenTitle("Réglages") }
        // Nouvelle version : en tête, on ne peut pas la manquer
        (update as? Updater.State.Available)?.let { u ->
            item {
                MenuCard(card) { MenuRow(Icons.Rounded.SystemUpdate, Color(0xFF248A3D), "Nouvelle version de Nuage", "Version ${u.release.version} disponible") { onOpen("updates") } }
            }
        }
        item {
            MenuCard(card) {
                MenuRow(Icons.Rounded.MyLocation, Color(0xFF1A64B0), "Position et actualisation", "En arrière-plan, fréquence des mises à jour") { onOpen("location") }
                MenuRow(Icons.Rounded.Notifications, Color(0xFFC6001A), "Notifications",
                    listOfNotNull("Vigilances".takeIf { vigilance }, "Alertes".takeIf { alerts }, "Pluie".takeIf { rainSoon },
                        "Résumé à ${clock(morningTime)}".takeIf { morning }).joinToString(" · ").ifEmpty { "Aucune" }) { onOpen("alerts") }
                MenuRow(Icons.Rounded.Straighten, Color(0xFFB85C00), "Unités",
                    "${if (units.temp == Units.Temp.C) "°C" else "°F"} · ${units.wind.label} · ${if (units.precip == Units.Precip.MM) "mm" else "pouces"} · " +
                        "${units.pressure.label} · ${if (units.distance == Units.Distance.KM) "km" else "miles"}") { onOpen("units") }
            }
        }
        item {
            MenuCard(card) {
                MenuRow(Icons.Rounded.Contrast, Color(0xFF55555C), "Apparence", value = THEMES.firstOrNull { it.first == theme }?.second) { onOpen("look") }
                MenuRow(Icons.Rounded.Wallpaper, Color(0xFF6B4FD8), "Fond d'écran", "Météo, Terre ou Lune en direct") { onOpen("wallpaper") }
                MenuRow(Icons.Rounded.Widgets, Color(0xFF0E7A78), "Widgets", "Les ajouter et choisir leur lieu") { onOpen("widgets") }
            }
        }
        item {
            MenuCard(card) {
                MenuRow(Icons.Rounded.SystemUpdate, Color(0xFF248A3D), "Mises à jour", value = BuildConfig.VERSION_NAME) { onOpen("updates") }
                MenuRow(Icons.Rounded.Info, Color(0xFF55555C), "À propos", "Sources des données, vie privée") { onOpen("about") }
            }
        }
    }
}

/** Un sous-menu des réglages. */
@Composable
fun SettingsPageScreen(vm: MainViewModel, page: String, onBack: () -> Unit) = SubPage(SETTINGS_TITLES[page] ?: "Réglages", onBack) {
    when (page) {
        "location" -> LocationSettings(vm)
        "units" -> UnitSettings(vm)
        "alerts" -> AlertSettings(vm)
        "look" -> LookSettings(vm)
        "wallpaper" -> WallpaperSection(vm.store)
        "widgets" -> Section("") {
            Text("Appui long sur l'écran d'accueil › Widgets › Nuage. Chaque widget affiche le lieu de ton choix : par défaut " +
                "« Ma position » (ou ta première ville) ; pour en changer, appui long sur le widget › Configurer.", modifier = Modifier.padding(16.dp))
            Text("Tu peux en mettre plusieurs, un par ville, et leur donner la taille que tu veux.", modifier = Modifier.padding(16.dp))
        }
        "updates" -> UpdateSettings(vm)
        "about" -> Section("", "Aucun compte, aucune publicité, aucun pistage : tes lieux restent sur le téléphone ; seules les coordonnées des lieux " +
            "affichés sont envoyées à ces services.") {
            Source("Prévisions, qualité de l'air et pollens", "Open-Meteo (gratuit, sans compte, modèles nationaux comme Météo-France)")
            Source("Vigilances", "MeteoAlarm")
            Source("Radar", "RainViewer")
            Source("Cartes et noms des lieux", "OpenStreetMap")
        }
    }
}

@Composable
private fun Source(what: String, from: String) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
    Text(what)
    Text(from, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp)
}

@Composable
private fun LookSettings(vm: MainViewModel) {
    val theme by vm.store.theme.collectAsStateWithLifecycle()
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Choices(THEMES, theme, detail = { if (it == "system") "Comme le téléphone" else null }) { vm.store.setTheme(it) }
        Footnote("La page météo garde toujours les couleurs de son ciel.")
    }
}

@Composable
private fun LocationSettings(vm: MainViewModel) {
    val context = LocalContext.current
    val useLocation by vm.store.useLocation.collectAsStateWithLifecycle()
    val background by vm.store.backgroundLocation.collectAsStateWithLifecycle()
    val interval by vm.store.refreshInterval.collectAsStateWithLifecycle()
    val locationName by vm.store.locationName.collectAsStateWithLifecycle()
    // Position en arrière-plan : Android demande « Toujours autoriser » dans ses propres réglages
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.store.setBackgroundLocation(granted)
        app.nuage.work.Background.applyTracking(context)
    }
    Section("",
        "Le widget et les alertes suivent l'endroit où tu es, même appli fermée : dès que le téléphone a bougé d'environ " +
            "1,5 km (en réutilisant les positions déjà calculées pour d'autres applis, sans réveiller le GPS), et au plus tard " +
            "à chaque mise à jour régulière. Android demande « Toujours autoriser » la position.") {
        SwitchRow("Position en arrière-plan", null, background && Locator.hasBackgroundPermission(context), enabled = useLocation) { on ->
            if (!on) { vm.store.setBackgroundLocation(false); app.nuage.work.Background.applyTracking(context) }
            else if (Locator.hasBackgroundPermission(context)) { vm.store.setBackgroundLocation(true); app.nuage.work.Background.applyTracking(context) }
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }
    Section("Mise à jour régulière", "15 min est le plus court qu'Android autorise pour une appli en arrière-plan.") {
        ChoiceRow("Widgets et alertes", listOf(15 to "15 min", 30 to "30 min", 60 to "1 h"), interval) { m ->
            vm.store.setRefreshInterval(m); app.nuage.work.Background.schedule(context, replace = true)
        }
    }
    Section("Captures d'écran", "« Ma position » remplace le nom de ta ville dans l'appli, le widget et les notifications. " +
        "« Masquer » ne laisse que l'icône de position sur le widget. Les villes que tu as ajoutées gardent leur nom.") {
        ChoiceRow("Nom de la ville", listOf(0 to "Afficher", 1 to "« Ma position »", 2 to "Masquer"), locationName) { m ->
            vm.store.setLocationName(m); app.nuage.widget.NuageWidget.updateAll(context)
        }
    }
}

@Composable
private fun UnitSettings(vm: MainViewModel) {
    val units = Units.settings
    Section("") {
        ChoiceRow("Température", listOf(Units.Temp.C to "°C", Units.Temp.F to "°F"), units.temp) { vm.setUnits(units.copy(temp = it)) }
        ChoiceRow("Vent", Units.Wind.entries.map { it to it.label }, units.wind) { vm.setUnits(units.copy(wind = it)) }
        ChoiceRow("Pluie", listOf(Units.Precip.MM to "mm", Units.Precip.IN to "pouces"), units.precip) { vm.setUnits(units.copy(precip = it)) }
        ChoiceRow("Pression", Units.Pressure.entries.map { it to it.label }, units.pressure) { vm.setUnits(units.copy(pressure = it)) }
        ChoiceRow("Distance", listOf(Units.Distance.KM to "km", Units.Distance.MI to "miles"), units.distance) { vm.setUnits(units.copy(distance = it)) }
    }
}

@Composable
private fun AlertSettings(vm: MainViewModel) {
    val context = LocalContext.current
    val c = MaterialTheme.colorScheme
    val alerts by vm.store.alerts.collectAsStateWithLifecycle()
    val rainSoon by vm.store.rainSoon.collectAsStateWithLifecycle()
    val vigilance by vm.store.vigilanceAlerts.collectAsStateWithLifecycle()
    val morning by vm.store.morning.collectAsStateWithLifecycle()
    val morningTime by vm.store.morningTime.collectAsStateWithLifecycle()
    var pickTime by rememberSaveable { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val ask = { on: Boolean -> if (on && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }

    Section("Vigilances et alertes", "Les vigilances officielles viennent de Météo-France (et des services des autres pays d'Europe) via " +
        "MeteoAlarm ; on te prévient pour l'orange et le rouge. Les alertes météo sont tirées des prévisions (orages, fortes pluies, " +
        "vent violent, neige, verglas, grand froid, forte chaleur, UV).") {
        SwitchRow("Vigilances officielles", "Orange et rouge", vigilance) { on -> vm.store.setVigilanceAlerts(on); ask(on) }
        SwitchRow("Alertes météo", null, alerts) { on -> vm.store.setAlerts(on); ask(on) }
        SwitchRow("Pluie dans l'heure", "Prévenu quand la pluie arrive", rainSoon) { on -> vm.store.setRainSoon(on); ask(on) }
    }
    Section("Résumé du matin", "Chaque jour à l'heure choisie : le temps de la journée, les températures, la pluie, le vent et " +
        "les vigilances, pour ta position (ou ta première ville). Il arrive à l'heure, même téléphone en veille.") {
        SwitchRow("Résumé du matin", null, morning) { on ->
            vm.store.setMorning(on)
            app.nuage.work.Background.scheduleMorning(context)
            ask(on)
        }
        Row(Modifier.fillMaxWidth().clickable(enabled = morning, role = Role.Button) { pickTime = true }.heightIn(min = 54.dp).padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Heure", color = if (morning) c.onSurface else c.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(clock(morningTime), color = if (morning) c.primary else c.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(4.dp)); Chevron()
        }
    }
    if (pickTime) MorningTimeDialog(morningTime, onDismiss = { pickTime = false }) { minutes ->
        vm.store.setMorningTime(minutes)
        app.nuage.work.Background.scheduleMorning(context)
        pickTime = false
    }
}

@Composable
private fun UpdateSettings(vm: MainViewModel) {
    val c = MaterialTheme.colorScheme
    val autoUpdate by vm.store.autoCheckUpdates.collectAsStateWithLifecycle()
    val update by vm.updater.state.collectAsStateWithLifecycle()
    Section("") {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Version installée", Modifier.weight(1f))
            Text(BuildConfig.VERSION_NAME, color = c.onSurfaceVariant)
        }
        SwitchRow("Vérifier à l'ouverture", null, autoUpdate, onChange = vm.store::setAutoCheckUpdates)
    }
    // Où en est la mise à jour : barre et pourcentage, puis confirmation d'Android
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when (val u = update) {
            is Updater.State.Downloading -> {
                Text("Téléchargement de la version ${u.release.version} : ${(u.progress * 100).toInt()} %", color = c.primary, fontSize = 15.sp)
                LinearProgressIndicator({ u.progress }, Modifier.fillMaxWidth().padding(top = 10.dp), color = c.primary, trackColor = c.surfaceContainerHighest)
            }
            Updater.State.Checking, Updater.State.Installing -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), color = c.primary, strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(if (u == Updater.State.Checking) "Recherche…" else "Installation… confirme dans la fenêtre d'Android si elle s'affiche.", color = c.primary, fontSize = 15.sp, lineHeight = 20.sp)
            }
            is Updater.State.Available -> Button(onClick = { vm.installUpdate(u.release) }, Modifier.fillMaxWidth()) { Text("Installer la version ${u.release.version}") }
            else -> Button(onClick = vm::checkUpdate, Modifier.fillMaxWidth()) { Text("Rechercher une mise à jour") }
        }
        Footnote(when (val u = update) {
            Updater.State.UpToDate -> "Nuage est à jour."
            is Updater.State.Error -> "Mise à jour impossible : ${u.message}"
            is Updater.State.Available -> u.note ?: u.release.notes.replace(Regex("(?m)^- "), "• ")
            else -> "Les nouvelles versions viennent des releases GitHub du projet."
        }, Modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MorningTimeDialog(minutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = minutes / 60, initialMinute = minutes % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { Button(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("Enregistrer") } },
        title = { Text("Heure du résumé") },
        text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state) } },
    )
}
