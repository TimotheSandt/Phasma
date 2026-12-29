package com.phasma.launcher.widgets.official.common

import android.Manifest
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import coil3.compose.AsyncImage
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.PhasmaIcons
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.OfficialSettingsHandle
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.launchOrToast
import com.phasma.launcher.widgets.official.rememberNow
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

@HiltViewModel
class MediaViewModel @Inject constructor(val reader: MediaReader, val contacts: ContactsReader, val apps: LaunchableApps) : ViewModel()

/** « Lecture en cours » (T-133): what plays, its cover, play / pause and skip. */
@Composable
internal fun NowPlayingWidget(modifier: Modifier = Modifier, viewModel: MediaViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val reader = viewModel.reader
    var tick by remember { mutableIntStateOf(0) }
    val now = rememberNow(1_000)
    var access by remember { mutableStateOf(true) }
    var playing by remember { mutableStateOf<NowPlaying?>(null) }
    var cover by remember { mutableStateOf<Pair<String, ImageBitmap?>?>(null) }
    LaunchedEffect(now, tick) {
        withContext(Dispatchers.IO) {
            access = reader.hasAccess()
            val current = if (access) reader.current() else null
            playing = current
            val key = current?.let { it.packageName + "|" + it.title }
            // Read again while the cover is missing: sessions often publish the title before it.
            if (key != null && (cover?.first != key || cover?.second == null)) cover = key to reader.cover(current.packageName)?.asImageBitmap()
        }
    }
    val accent = LocalLauncherTheme.current.accent
    val shown = playing
    OfficialCard(
        modifier,
        onClick = when {
            !access -> ({ context.launchOrToast(MediaReader.accessIntent, "l'accès aux notifications") })
            shown != null -> ({ reader.open(shown.packageName) })
            else -> null
        },
        clickLabel = if (!access) "Autoriser" else "Ouvrir le lecteur",
    ) {
        when {
            !access -> WidgetMessage("Touchez pour autoriser l'accès aux notifications (lecture en cours seulement)")
            shown == null -> WidgetMessage("Rien en lecture")
            else -> BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp)) {
                val tall = maxHeight >= 110.dp
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    val art = cover?.second
                    Box(
                        Modifier.fillMaxHeight(if (tall) 0.62f else 1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                            .background(WidgetText.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (art != null) Image(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Icon(DeviceIcons.Music, contentDescription = null, tint = WidgetMuted, modifier = Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 10.dp).semantics(mergeDescendants = true) {
                        contentDescription = "${if (shown.playing) "En lecture" else "En pause"} : ${shown.title}, ${shown.artist}"
                    }) {
                        Text(shown.title, color = WidgetText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(shown.artist, color = WidgetMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (tall) {
                            shown.progress?.let { ShareBar(it, Modifier.padding(top = 6.dp), color = accent) }
                            Text(
                                listOfNotNull(shown.positionMillis?.let(NowPlaying::time), shown.durationMillis?.let(NowPlaying::time)).joinToString(" / "),
                                color = WidgetMuted, fontSize = 9.sp, maxLines = 1,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { reader.previous(shown.packageName); tick++ }, modifier = Modifier.size(34.dp)) {
                                Icon(DeviceIcons.SkipPrevious, contentDescription = "Précédent", tint = WidgetText, modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { reader.playPause(shown); tick++ }, modifier = Modifier.size(38.dp)) {
                                Icon(
                                    if (shown.playing) PhasmaIcons.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (shown.playing) "Pause" else "Lecture",
                                    tint = accent, modifier = Modifier.size(26.dp),
                                )
                            }
                            IconButton(onClick = { reader.next(shown.packageName); tick++ }, modifier = Modifier.size(34.dp)) {
                                Icon(DeviceIcons.SkipNext, contentDescription = "Suivant", tint = WidgetText, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * « Photo » (T-133): pictures chosen with Android's photo picker (kept readable across restarts),
 * one at a time, changed every hour, every day or on a tap; « + » chooses them again.
 */
@Composable
internal fun PhotoWidget(handle: OfficialSettingsHandle, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = handle.values.orEmpty()
    val uris = PhotoRotation.parse(settings[OfficialSettingsSpec.PHOTO_URIS])
    val period = PhotoRotation.periodOf(settings[OfficialSettingsSpec.PHOTO_PERIOD])
    val taps = settings[PHOTO_TAPS]?.toIntOrNull() ?: 0
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(PhotoRotation.MAX)) { picked ->
        if (picked.isEmpty()) return@rememberLauncherForActivityResult
        val kept = picked.map { it.toString() }
        keepReadable(context, kept, uris)
        handle.update { it + (OfficialSettingsSpec.PHOTO_URIS to PhotoRotation.join(kept)) + (PHOTO_TAPS to "0") }
    }
    fun choose() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    val now = rememberNow(if (period == PhotoRotation.Period.TAP) 3_600_000 else 60_000)
    val offset = TimeZone.getDefault().getOffset(now).toLong()
    val index = PhotoRotation.index(uris.size, period, now, taps, offset)
    val shape = LocalLauncherTheme.current.tileShape
    OfficialCard(
        modifier,
        onClick = if (uris.isEmpty()) ({ choose() }) else ({ handle.update { it + (PHOTO_TAPS to (taps + 1).toString()) } }),
        clickLabel = if (uris.isEmpty()) "Choisir des photos" else "Photo suivante",
        onSettings = onSettings,
    ) {
        if (uris.isEmpty()) {
            WidgetMessage("Touchez pour choisir des photos")
            return@OfficialCard
        }
        AsyncImage(
            model = Uri.parse(uris[index]),
            contentDescription = "Photo ${index + 1} sur ${uris.size}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(shape),
        )
        IconButton(onClick = { choose() }, modifier = Modifier.align(Alignment.BottomStart).size(40.dp)) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Add, contentDescription = "Choisir d'autres photos", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

private const val PHOTO_TAPS = "photo.taps"

/** Keeps the read grant of [picked] after a restart and lets go of the pictures no longer chosen. */
private fun keepReadable(context: Context, picked: List<String>, previous: List<String>) {
    val resolver = context.contentResolver
    for (uri in picked) {
        runCatching { resolver.takePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
    for (uri in previous - picked.toSet()) {
        runCatching { resolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
}

/** A starred contact. */
data class FavoriteContact(val id: Long, val lookupKey: String, val name: String, val photo: String?)

/** Starred contacts of the phone for « Contacts favoris » (T-133). Needs READ_CONTACTS. */
@Singleton
class ContactsReader @Inject constructor(@ApplicationContext private val context: Context) {
    fun permitted(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun favorites(limit: Int): List<FavoriteContact> {
        if (!permitted()) return emptyList()
        val list = ArrayList<FavoriteContact>()
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, ContactsContract.Contacts.PHOTO_THUMBNAIL_URI),
            "${ContactsContract.Contacts.STARRED} = 1", null,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC",
        )?.use { c ->
            while (c.moveToNext() && list.size < limit) {
                list += FavoriteContact(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getString(3))
            }
        }
        return list
    }

    /** The contact's main number, or null. */
    fun number(contactId: Long): String? {
        if (!permitted()) return null
        return context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?", arrayOf(contactId.toString()),
            "${ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY} DESC",
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }

    fun intent(contact: FavoriteContact, action: ContactFace.Action): Intent {
        val number = if (action == ContactFace.Action.OPEN) null else number(contact.id)
        return when {
            number != null && action == ContactFace.Action.DIAL -> Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
            number != null && action == ContactFace.Action.MESSAGE -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
            else -> Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.getLookupUri(contact.id, contact.lookupKey))
        }
    }
}

/** « Contacts favoris » (T-133): the starred contacts, a tap opens, dials or writes. */
@Composable
internal fun ContactsWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: MediaViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val reader = viewModel.contacts
    val action = ContactFace.actionOf(settings[OfficialSettingsSpec.CONTACT_ACTION])
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val now = rememberNow(5 * 60_000)
    var permitted by remember { mutableStateOf(true) }
    var contacts by remember { mutableStateOf<List<FavoriteContact>?>(null) }
    LaunchedEffect(now, tick) {
        withContext(Dispatchers.IO) {
            permitted = reader.permitted()
            contacts = if (permitted) reader.favorites(8) else emptyList()
        }
    }
    OfficialCard(modifier, onSettings = onSettings) {
        val list = contacts
        when {
            !permitted -> Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Vos favoris demandent l'accès aux contacts", color = WidgetMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                TextButton(onClick = { ask.launch(Manifest.permission.READ_CONTACTS) }) { Text("Autoriser", color = WidgetText) }
            }
            list == null -> Unit
            list.isEmpty() -> WidgetMessage("Aucun favori : ajoutez une étoile à un contact")
            else -> BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) {
                val rows = if (maxHeight >= 150.dp) 2 else 1
                val shown = list.take(rows * 4)
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                    shown.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { contact ->
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                        .clickable(role = Role.Button, onClickLabel = "${action.label} : ${contact.name}") {
                                            // The number is read off the main thread, then the screen opens.
                                            scope.launch {
                                                val intent = withContext(Dispatchers.IO) { reader.intent(contact, action) }
                                                context.launchOrToast(intent, "le contact")
                                            }
                                        }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    ContactFaceView(contact)
                                    Text(contact.name.substringBefore(' '), color = WidgetText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                                }
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactFaceView(contact: FavoriteContact) {
    val accent = LocalLauncherTheme.current.accent
    Box(Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
        Text(ContactFace.initials(contact.name), color = WidgetText, fontSize = 14.sp)
        contact.photo?.let { AsyncImage(model = Uri.parse(it), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

/** A launchable app for « Recherche ». */
data class LaunchableApp(val packageName: String, val label: String)

/** The launchable apps of the phone, read once per search, for « Recherche » (T-133). */
@Singleton
class LaunchableApps @Inject constructor(@ApplicationContext private val context: Context) {
    fun all(): List<LaunchableApp> {
        val pm = context.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0)
            .map { LaunchableApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
    }

    fun icon(packageName: String): ImageBitmap? =
        runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap() }.getOrNull()

    fun launch(packageName: String): Intent? = context.packageManager.getLaunchIntentForPackage(packageName)
}

/** « Recherche » (T-133): a search bar that finds apps as you type and searches the web on Enter. */
@Composable
internal fun SearchWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: MediaViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val engine = SearchEngine.of(settings[OfficialSettingsSpec.SEARCH_ENGINE])
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<LaunchableApp>>(emptyList()) }
    var icons by remember { mutableStateOf<Map<String, ImageBitmap?>>(emptyMap()) }
    LaunchedEffect(query.isNotEmpty()) {
        if (query.isNotEmpty() && apps.isEmpty()) apps = withContext(Dispatchers.IO) { viewModel.apps.all() }
    }
    val matches = remember(query, apps) { AppMatch.filter(apps, { it.label }, query) }
    LaunchedEffect(matches) {
        val missing = matches.filter { it.packageName !in icons }
        if (missing.isNotEmpty()) {
            val loaded = withContext(Dispatchers.IO) { missing.associate { it.packageName to viewModel.apps.icon(it.packageName) } }
            icons = icons + loaded
        }
    }
    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        val intent = engine.url(q)?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)) }
            ?: Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, q)
        if (context.launchOrToast(intent, "la recherche")) query = ""
    }
    OfficialCard(modifier, onSettings = onSettings) {
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
            if (matches.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp, end = 24.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    matches.forEach { app ->
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Ouvrir ${app.label}") {
                                viewModel.apps.launch(app.packageName)?.let { if (context.launchOrToast(it, app.label)) query = "" }
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            icons[app.packageName]?.let { Image(it, contentDescription = null, modifier = Modifier.size(28.dp)) } ?: Spacer(Modifier.height(28.dp))
                            Text(app.label, color = WidgetText, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(20.dp)).background(WidgetText.copy(alpha = 0.10f)).padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = WidgetMuted, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Apps ou ${engine.label}", color = WidgetMuted, fontSize = 13.sp, maxLines = 1)
                    androidx.compose.foundation.text.BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = WidgetText, fontSize = 14.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(LocalLauncherTheme.current.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Rechercher" },
                    )
                }
                IconButton(onClick = { context.launchOrToast(Intent(android.speech.RecognizerIntent.ACTION_WEB_SEARCH), "la recherche vocale") }, modifier = Modifier.size(36.dp)) {
                    Icon(DeviceIcons.Mic, contentDescription = "Recherche vocale", tint = WidgetText, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** Starts the player screen of a media session from the launcher (Android 14 asks the sender to allow it). */
internal fun sendOptions(): android.os.Bundle? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
    } else {
        null
    }
