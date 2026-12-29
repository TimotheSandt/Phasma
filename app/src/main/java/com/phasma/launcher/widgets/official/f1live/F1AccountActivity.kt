package com.phasma.launcher.widgets.official.f1live

import android.widget.FrameLayout
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import com.phasma.launcher.core.theme.safeScreenMargins
import androidx.compose.foundation.layout.PaddingValues
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

/** Account screen state (T-95). */
data class F1AccountUi(val token: F1TvToken? = null, val message: String? = null, val busy: Boolean = false)

@HiltViewModel
class F1AccountViewModel @Inject constructor(
    private val store: F1TvTokenStore,
    private val live: LiveTimingRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(F1AccountUi())
    val ui: StateFlow<F1AccountUi> = _ui

    init {
        reload(null)
    }

    fun reload(message: String?) {
        viewModelScope.launch {
            val token = withContext(Dispatchers.IO) { store.load() }
            _ui.value = F1AccountUi(token, message)
        }
    }

    /** Token pasted by the user (advanced: copied from another device). */
    fun paste(text: String): Boolean {
        val token = F1TvTokens.find(text) ?: return false
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { F1LoginResult.trySave { store.save(token) } }
            reload(if (saved) "Jeton enregistré" else "Le jeton n'a pas pu être enregistré (espace disque ?) : réessayez")
        }
        return true
    }

    fun signOut() {
        viewModelScope.launch {
            val cleared = withContext(Dispatchers.IO) { F1LoginResult.trySave { store.clear() } }
            CookieManager.getInstance().removeAllCookies(null)
            reload(if (cleared) "Déconnecté : le jeton et les cookies formula1.com sont effacés" else "Le jeton n'a pas pu être effacé : réessayez")
        }
    }

    fun test() {
        _ui.value = _ui.value.copy(busy = true, message = "Connexion au direct…")
        viewModelScope.launch { _ui.value = _ui.value.copy(busy = false, message = live.test()) }
    }

    fun tryWidgets() {
        live.forceFor(30)
        _ui.value = _ui.value.copy(message = "Les widgets du direct se connectent pendant 30 min (dernière séance si aucune n'est en cours)")
    }
}

/**
 * « Compte F1 TV » (T-95, Q-46): sign in on formula1.com (in [F1LoginActivity]), paste a token,
 * test the live feed, sign out. Unofficial access, for personal use, said on the screen.
 */
@AndroidEntryPoint
class F1AccountActivity : ComponentActivity() {

    private val viewModel: F1AccountViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) { AccountScreen(viewModel) }
            }
        }
    }
}

@Composable
private fun AccountScreen(viewModel: F1AccountViewModel) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var pasting by remember { mutableStateOf(false) }
    val login = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        viewModel.reload(F1LoginResult.message(result.resultCode))
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(safeScreenMargins(PaddingValues())).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Compte F1 TV", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Le classement en direct, les écarts, les secteurs et les points provisoires viennent du flux de " +
                "chronométrage officiel de F1, réservé aux abonnés F1 TV. F1 ne publie pas d'API pour ça : c'est un " +
                "accès non officiel, pour votre usage personnel, qui peut cesser de marcher si F1 change son site. " +
                "Vous vous connectez sur la vraie page de formula1.com : PHASMA ne voit pas votre mot de passe, il garde " +
                "seulement le jeton d'abonnement (chiffré sur le téléphone, valable quelques jours).",
            style = MaterialTheme.typography.bodyMedium,
        )
        val token = ui.token
        val now = Instant.now().epochSecond
        Text(
            when {
                token == null -> "Non connecté"
                token.isValid(now) -> "Connecté jusqu'au " + Instant.ofEpochSecond(token.expiresAt).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("d MMMM 'à' HH:mm", Locale.FRENCH)) +
                    listOfNotNull(token.product, token.status).joinToString(" · ").let { if (it.isEmpty()) "" else " ($it)" }
                else -> "Jeton expiré : reconnectez-vous"
            },
            style = MaterialTheme.typography.titleMedium,
        )
        Button(onClick = { login.launch(Intent(context, F1LoginActivity::class.java)) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (token == null) "Se connecter sur formula1.com" else "Se reconnecter")
        }
        OutlinedButton(onClick = { viewModel.test() }, enabled = token != null && !ui.busy, modifier = Modifier.fillMaxWidth()) { Text("Tester le direct") }
        OutlinedButton(onClick = { viewModel.tryWidgets() }, enabled = token != null, modifier = Modifier.fillMaxWidth()) { Text("Essayer les widgets pendant 30 min") }
        TextButton(onClick = { pasting = true }) { Text("Coller un jeton (avancé)") }
        if (token != null) TextButton(onClick = { viewModel.signOut() }) { Text("Se déconnecter") }
        ui.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
    }
    if (pasting) PasteDialog(onDismiss = { pasting = false }) { text -> viewModel.paste(text).also { if (it) pasting = false } }
}

@Composable
private fun PasteDialog(onDismiss: () -> Unit, onPaste: (String) -> Boolean) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Coller un jeton F1 TV") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Le jeton d'abonnement (JWT), ou le cookie « login-session » de formula1.com.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = text, onValueChange = { text = it }, minLines = 3, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { if (!onPaste(text)) error = "Aucun jeton d'abonnement F1 TV reconnu" }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/**
 * Sign-in on formula1.com in a WebView (T-95): once signed in, the subscription token is looked for
 * in the site's cookies and web storage ([F1TvTokens.find]), saved, and the screen closes. Only
 * formula1.com pages are opened here; any other link goes to the browser.
 */
@AndroidEntryPoint
class F1LoginActivity : ComponentActivity() {

    @Inject lateinit var store: F1TvTokenStore

    private val handler = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var done = false

    private val poll = object : Runnable {
        override fun run() {
            check()
            if (!done) handler.postDelayed(this, 1_500)
        }
    }

    @SuppressLint("SetJavaScriptEnabled") // the formula1.com sign-in needs JavaScript
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CookieManager.getInstance().setAcceptCookie(true)
        val view = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val host = request.url.host.orEmpty()
                    val f1 = request.url.scheme == "https" && (host == "formula1.com" || host.endsWith(".formula1.com"))
                    if (f1) return false
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                    return true
                }

                override fun onPageFinished(view: WebView, url: String) = check()
            }
        }
        // First-party cookies only: the token is read from formula1.com's own cookies and storage.
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        webView = view
        // T-129: Android 15 draws the activity edge to edge (targetSdk 35); the page stays clear of
        // the bars, the cut-out and the keyboard. The margins go on a frame around the WebView,
        // which would draw its page under its own padding (review #149).
        val frame = FrameLayout(this).apply { addView(view) }
        setContentView(frame)
        ViewCompat.setOnApplyWindowInsetsListener(frame) { v, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime(),
            )
            v.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            WindowInsetsCompat.CONSUMED
        }
        view.loadUrl(LOGIN_URL)
        handler.postDelayed(poll, 1_500)
    }

    private fun check() {
        if (done) return
        val cookies = COOKIE_ORIGINS.mapNotNull { CookieManager.getInstance().getCookie(it) }.joinToString("; ")
        if (found(cookies)) return
        webView?.evaluateJavascript(STORAGE_DUMP) { dump -> if (dump != null) found(dump) }
    }

    private fun found(text: String): Boolean {
        if (done) return true
        val token = F1TvTokens.find(text) ?: return false
        done = true
        Thread {
            // A failed write (disk full, Keystore) must not look like a success (revue #101).
            val saved = F1LoginResult.trySave { store.save(token) }
            runOnUiThread {
                setResult(if (saved) Activity.RESULT_OK else RESULT_SAVE_FAILED)
                finish()
            }
        }.start()
        return true
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    companion object {
        /** Result of the sign-in when the token was found but could not be saved. */
        const val RESULT_SAVE_FAILED = Activity.RESULT_FIRST_USER
        private const val LOGIN_URL = "https://account.formula1.com/#/fr/login"
        private val COOKIE_ORIGINS = listOf("https://account.formula1.com", "https://www.formula1.com", "https://f1tv.formula1.com", "https://id.formula1.com", "https://formula1.com")
        private const val STORAGE_DUMP = "(function(){var o=[];try{for(var i=0;i<localStorage.length;i++){o.push(localStorage.getItem(localStorage.key(i)));}}catch(e){}" +
            "try{for(var j=0;j<sessionStorage.length;j++){o.push(sessionStorage.getItem(sessionStorage.key(j)));}}catch(e){}return o.join(' ');})()"
    }
}

/** Message of the account screen after the sign-in screen closed with [resultCode] (T-95). Pure. */
object F1LoginResult {
    /**
     * Runs a write of the token store; false when it failed (disk full, Keystore…), so that a
     * failure is never reported as a success (revue #101, #102).
     */
    fun trySave(write: () -> Unit): Boolean = try {
        write()
        true
    } catch (e: Exception) {
        false
    }

    fun message(resultCode: Int): String = when (resultCode) {
        Activity.RESULT_OK -> "Connecté à F1 TV"
        F1LoginActivity.RESULT_SAVE_FAILED -> "Connexion réussie, mais le jeton n'a pas pu être enregistré (espace disque ?) : réessayez"
        else -> "Connexion annulée"
    }
}
