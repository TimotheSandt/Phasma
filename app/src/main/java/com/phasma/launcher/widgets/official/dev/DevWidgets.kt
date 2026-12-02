package com.phasma.launcher.widgets.official.dev

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.SmallButton
import com.phasma.launcher.widgets.official.WidgetMessage
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.launchOrToast
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Result of a GitHub read (T-96). */
sealed interface GitHubUi<out T> {
    data object NoToken : GitHubUi<Nothing>
    data object Loading : GitHubUi<Nothing>
    data class Ready<T>(val value: T, val error: String? = null) : GitHubUi<T>
    data class Failed(val message: String) : GitHubUi<Nothing>
}

@HiltViewModel
class GitHubViewModel @Inject constructor(private val client: GitHubClient, private val tokens: GitHubTokenStore) : ViewModel() {

    fun inbox(issues: Boolean): Flow<GitHubUi<GitHubInbox>> = poll { client.inbox(issues) }

    fun repo(repo: String): Flow<GitHubUi<RepoStatus>> = poll { client.repo(repo) }

    suspend fun saveToken(token: String) = withContext(Dispatchers.IO) {
        tokens.save(token)
        client.clearCache()
    }

    suspend fun clearToken() = withContext(Dispatchers.IO) {
        tokens.clear()
        client.clearCache()
    }

    private fun <T : Any> poll(read: suspend () -> T): Flow<GitHubUi<T>> = flow {
        var last: T? = null
        while (true) {
            if (withContext(Dispatchers.IO) { tokens.load() } == null) {
                emit(GitHubUi.NoToken)
                delay(30_000)
                continue
            }
            try {
                val value = read()
                last = value
                emit(GitHubUi.Ready(value))
            } catch (e: CancellationException) {
                throw e
            } catch (e: GitHubException) {
                Log.w("GitHubWidgets", "GitHub read failed: ${e.message}")
                emit(last?.let { GitHubUi.Ready(it, e.message) } ?: GitHubUi.Failed(e.message ?: "GitHub indisponible"))
            }
            delay(GitHubClient.TTL_MILLIS)
        }
    }
}

private fun CheckState.color(): Color = when (this) {
    CheckState.SUCCESS -> Color(0xFF66BB6A)
    CheckState.FAILURE -> Color(0xFFEF5350)
    CheckState.PENDING -> Color(0xFFFFCA28)
    CheckState.NONE -> Color.White.copy(alpha = 0.25f)
}

private fun reviewLabel(review: String?): String? = when (review) {
    "APPROVED" -> "approuvée"
    "CHANGES_REQUESTED" -> "changements demandés"
    "REVIEW_REQUIRED" -> "revue attendue"
    else -> null
}

/**
 * Dialog to give the widgets a GitHub token (T-96): a fine-grained token, read-only on the chosen
 * repositories (Contents, Pull requests, Issues, Actions, Metadata). Stored encrypted.
 */
@Composable
private fun TokenDialog(onDismiss: () -> Unit, viewModel: GitHubViewModel, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Jeton GitHub") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Créez un jeton « fine-grained » en lecture seule sur vos dépôts (Pull requests, Issues, Actions, Contents : lecture), " +
                        "puis collez-le ici. Il reste chiffré sur le téléphone.",
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = { context.launchOrToast(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/personal-access-tokens/new")), "GitHub") }) {
                    Text("Créer un jeton sur github.com")
                }
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true, label = { Text("Jeton") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { scope.launch { viewModel.saveToken(text); onSaved() } }) { Text("Enregistrer") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { scope.launch { viewModel.clearToken(); onSaved() } }) { Text("Oublier") }
                TextButton(onClick = onDismiss) { Text("Annuler") }
            }
        },
    )
}

@Composable
private fun <T> GitHubCard(
    modifier: Modifier,
    onSettings: (() -> Unit)?,
    viewModel: GitHubViewModel,
    flow: (tick: Int) -> Flow<GitHubUi<T>>,
    content: @Composable (T, String?) -> Unit,
) {
    var tick by remember { mutableIntStateOf(0) }
    var asking by remember { mutableStateOf(false) }
    val source = remember(tick) { flow(tick) }
    val state by source.collectAsStateWithLifecycle(initialValue = GitHubUi.Loading)
    OfficialCard(modifier, onClick = if (state is GitHubUi.NoToken) ({ asking = true }) else null, clickLabel = "Connecter GitHub", onSettings = onSettings) {
        when (val s = state) {
            GitHubUi.NoToken -> WidgetMessage("GitHub · touchez pour coller un jeton d'accès")
            GitHubUi.Loading -> com.phasma.launcher.widgets.official.WidgetSkeleton()
            is GitHubUi.Failed -> Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.message, color = WidgetMuted, fontSize = 11.sp, textAlign = TextAlign.Center)
                TextButton(onClick = { asking = true }) { Text("Changer le jeton", color = WidgetText) }
            }
            is GitHubUi.Ready -> Box(Modifier.fillMaxSize().padding(start = 10.dp, end = 26.dp, top = 8.dp, bottom = 8.dp)) { content(s.value, s.error) }
        }
    }
    if (asking) TokenDialog(onDismiss = { asking = false }, viewModel = viewModel) { asking = false; tick++ }
}

/** « GitHub · Pull requests » (T-96): open PRs involving me (or issues assigned to me), CI and review state. */
@Composable
fun GitHubInboxWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: GitHubViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val issues = settings[OfficialSettingsSpec.COLUMN] == "issues"
    GitHubCard(modifier, onSettings, viewModel, { viewModel.inbox(issues) }) { inbox, error ->
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                (if (issues) "Issues assignées" else "Pull requests") + " · ${inbox.total}" + (error?.let { " · hors ligne" } ?: ""),
                color = WidgetMuted, fontSize = 11.sp,
            )
            if (inbox.items.isEmpty()) Text(if (issues) "Aucune issue ouverte" else "Aucune PR ouverte", color = WidgetText, fontSize = 13.sp)
            inbox.items.forEach { item ->
                Row(
                    Modifier.fillMaxWidth().clickable { context.launchOrToast(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)), "GitHub") },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.isPullRequest) Box(Modifier.size(7.dp).background(item.checks.color(), CircleShape))
                    Column(Modifier.weight(1f).padding(start = 6.dp)) {
                        Text(item.title, color = if (item.draft) WidgetMuted else WidgetText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull("${item.repo.substringAfter('/')}#${item.number}", "brouillon".takeIf { item.draft }, reviewLabel(item.review)).joinToString(" · "),
                            color = WidgetMuted, fontSize = 9.sp, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** « GitHub · Dépôt » (T-96): last workflow runs, open PRs and issues of one repository. */
@Composable
fun GitHubRepoWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier, viewModel: GitHubViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val repo = GitHubParser.repo(settings[OfficialSettingsSpec.REPO])
    if (repo == null) {
        OfficialCard(modifier, onClick = onSettings, clickLabel = "Choisir le dépôt", onSettings = onSettings) { WidgetMessage("GitHub · touchez pour choisir un dépôt (propriétaire/nom)") }
        return
    }
    GitHubCard(modifier, onSettings, viewModel, { viewModel.repo(repo) }) { status, error ->
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                status.repo, color = WidgetText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { context.launchOrToast(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${status.repo}")), "GitHub") },
            )
            Text("${status.openPulls} PR · ${status.openIssues} issues ouvertes" + (error?.let { " · hors ligne" } ?: ""), color = WidgetMuted, fontSize = 10.sp)
            status.runs.forEach { run ->
                Row(
                    Modifier.fillMaxWidth().clickable { context.launchOrToast(Intent(Intent.ACTION_VIEW, Uri.parse(run.url)), "GitHub") },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(7.dp).background(run.state.color(), CircleShape))
                    Text(" ${run.name} · ${run.branch}", color = WidgetText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * « Claude » (T-97): ask Claude from the home screen. The question goes to the Claude app (or
 * claude.ai in the browser); shortcuts to Claude Code and the projects. No API key: nothing is
 * sent by PHASMA itself.
 */
@Composable
fun ClaudeWidget(settings: Map<String, String>, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    val prompts = ClaudeLinks.prompts(settings[OfficialSettingsSpec.PROMPTS])
    OfficialCard(modifier, onSettings = onSettings) {
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("✳ Claude", color = Color(0xFFD97757), fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            Text(
                "Demander quelque chose…", color = WidgetMuted, fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.08f), CircleShape).clickable { asking = true }.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallButton("Code", outlined = true) { context.launchOrToast(Intent(Intent.ACTION_VIEW, Uri.parse(ClaudeLinks.CODE)), "Claude Code") }
                SmallButton("Projets", outlined = true) { context.launchOrToast(Intent(Intent.ACTION_VIEW, Uri.parse(ClaudeLinks.PROJECTS)), "les projets Claude") }
            }
            prompts.forEach { p ->
                Text("› $p", color = WidgetText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable { ClaudeLinks.ask(context, p) })
            }
        }
    }
    if (asking) AskDialog(onDismiss = { asking = false }) { ClaudeLinks.ask(context, it); asking = false }
}

@Composable
private fun AskDialog(onDismiss: () -> Unit, onAsk: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Demander à Claude") },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, minLines = 3, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onAsk(text.trim()) }) { Text("Envoyer à Claude") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** Links and intents of the Claude widget (T-97). */
object ClaudeLinks {
    const val PACKAGE = "com.anthropic.claude"
    const val CODE = "https://claude.ai/code"
    const val PROJECTS = "https://claude.ai/projects"

    /** Web fallback: claude.ai opens a new chat with the question typed in. */
    fun webUrl(question: String): String = "https://claude.ai/new?q=" + java.net.URLEncoder.encode(question, "UTF-8").replace("+", "%20")

    /** Saved questions of the settings, one per line, at most 4. */
    fun prompts(text: String?): List<String> = text.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.take(4)

    /** Sends [question] to the Claude app when installed (share), else opens claude.ai with it. */
    fun ask(context: android.content.Context, question: String) {
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, question).setPackage(PACKAGE)
        val installed = runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess
        if (installed) context.launchOrToast(share, "l'app Claude") else context.launchOrToast(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl(question))), "claude.ai")
    }
}
