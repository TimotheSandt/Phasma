package com.phasma.launcher.widgets.official.dev

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.phasma.launcher.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** State of the checks of a commit (GitHub `StatusState` / run conclusion), simplified. */
enum class CheckState { SUCCESS, FAILURE, PENDING, NONE }

data class GitHubItem(
    val number: Int,
    val title: String,
    val url: String,
    val repo: String,
    val draft: Boolean,
    /** `APPROVED`, `CHANGES_REQUESTED`, `REVIEW_REQUIRED` or null (issues, no review). */
    val review: String?,
    val checks: CheckState,
    val updatedAt: Instant?,
    val isPullRequest: Boolean,
)

data class GitHubInbox(val login: String, val total: Int, val items: List<GitHubItem>)

data class WorkflowRun(val name: String, val title: String, val branch: String, val state: CheckState, val url: String, val createdAt: Instant?)

data class RepoStatus(val repo: String, val openPulls: Int, val openIssues: Int, val runs: List<WorkflowRun>)

class GitHubException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** GitHub JSON (GraphQL search, REST runs) to models (T-96). Pure, tested on the JVM. */
object GitHubParser {

    /** GraphQL query of the inbox: open PRs involving me, or open issues assigned to me. */
    fun inboxQuery(issues: Boolean, first: Int = 15): String {
        val search = if (issues) "is:open is:issue assignee:@me archived:false sort:updated-desc" else "is:open is:pr involves:@me archived:false sort:updated-desc"
        val body = """{ viewer { login } search(query: "$search", type: ISSUE, first: $first) { issueCount nodes { """ +
            """... on PullRequest { number title url isDraft updatedAt reviewDecision repository { nameWithOwner } commits(last: 1) { nodes { commit { statusCheckRollup { state } } } } } """ +
            """... on Issue { number title url updatedAt repository { nameWithOwner } } } } }"""
        val obj = JsonObject().apply { addProperty("query", "query $body") }
        return obj.toString()
    }

    fun inbox(json: String): GitHubInbox {
        val root = parse(json)
        root.get("errors")?.takeIf { it.isJsonArray && it.asJsonArray.size() > 0 }?.let { errors ->
            val message = errors.asJsonArray[0].takeIf { it.isJsonObject }?.asJsonObject?.get("message")?.asString
            throw GitHubException("GitHub : ${message ?: "erreur"}")
        }
        val data = root.obj("data") ?: throw GitHubException("Réponse GitHub vide")
        val search = data.obj("search")
        val items = search?.get("nodes")?.takeIf { it.isJsonArray }?.asJsonArray.orEmpty().mapNotNull { n ->
            val o = n.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val number = o.get("number")?.takeIf { it.isJsonPrimitive }?.asInt ?: return@mapNotNull null
            val isPr = o.has("isDraft") || o.has("commits")
            val rollup = o.obj("commits")?.get("nodes")?.takeIf { it.isJsonArray }?.asJsonArray?.lastOrNull()
                ?.takeIf { it.isJsonObject }?.asJsonObject?.obj("commit")?.obj("statusCheckRollup")?.str("state")
            GitHubItem(
                number = number,
                title = o.str("title").orEmpty(),
                url = o.str("url").orEmpty(),
                repo = o.obj("repository")?.str("nameWithOwner").orEmpty(),
                draft = o.get("isDraft")?.takeIf { it.isJsonPrimitive }?.asBoolean == true,
                review = o.str("reviewDecision"),
                checks = rollupState(rollup),
                updatedAt = o.str("updatedAt")?.let(::instant),
                isPullRequest = isPr,
            )
        }
        return GitHubInbox(data.obj("viewer")?.str("login").orEmpty(), search?.get("issueCount")?.takeIf { it.isJsonPrimitive }?.asInt ?: items.size, items)
    }

    fun rollupState(state: String?): CheckState = when (state) {
        "SUCCESS" -> CheckState.SUCCESS
        "FAILURE", "ERROR" -> CheckState.FAILURE
        "PENDING", "EXPECTED" -> CheckState.PENDING
        else -> CheckState.NONE
    }

    fun runState(status: String?, conclusion: String?): CheckState = when {
        status != null && status != "completed" -> CheckState.PENDING
        conclusion == "success" -> CheckState.SUCCESS
        conclusion == "failure" || conclusion == "timed_out" || conclusion == "startup_failure" -> CheckState.FAILURE
        else -> CheckState.NONE
    }

    fun runs(json: String): List<WorkflowRun> = parse(json).get("workflow_runs")?.takeIf { it.isJsonArray }?.asJsonArray.orEmpty().mapNotNull { r ->
        val o = r.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
        WorkflowRun(
            name = o.str("name").orEmpty(),
            title = o.str("display_title") ?: o.str("name").orEmpty(),
            branch = o.str("head_branch").orEmpty(),
            state = runState(o.str("status"), o.str("conclusion")),
            url = o.str("html_url").orEmpty(),
            createdAt = o.str("created_at")?.let(::instant),
        )
    }

    /** `total_count` of a REST search answer. */
    fun count(json: String): Int = parse(json).get("total_count")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0

    /** `owner/name` typed by the user (also a github.com URL); null when not a repository. */
    fun repo(text: String?): String? {
        val t = text?.trim()?.removePrefix("https://")?.removePrefix("http://")?.removePrefix("github.com/")?.removeSuffix("/")?.removeSuffix(".git") ?: return null
        val parts = t.split('/')
        if (parts.size != 2) return null
        val ok = Regex("^[A-Za-z0-9_.-]+$")
        // « . » and « .. » would move the API path elsewhere (revue #97).
        return if (parts.all { it.isNotEmpty() && ok.matches(it) && it != "." && it != ".." }) t else null
    }

    private fun parse(json: String): JsonObject = try {
        JsonParser.parseString(json).takeIf(JsonElement::isJsonObject)?.asJsonObject ?: throw GitHubException("Réponse GitHub illisible")
    } catch (e: JsonParseException) {
        throw GitHubException("Réponse GitHub illisible", e)
    }

    private fun instant(text: String): Instant? = try {
        Instant.parse(text)
    } catch (e: DateTimeParseException) {
        null
    }

    private fun JsonObject.obj(key: String): JsonObject? = get(key)?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.str(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive }?.asString
    private fun com.google.gson.JsonArray?.orEmpty(): List<JsonElement> = this?.toList() ?: emptyList()
}

/** The GitHub token of the widgets (T-96), encrypted on the phone, shared by every GitHub widget. */
@Singleton
class GitHubTokenStore @Inject constructor(private val secrets: SecretStore) {
    fun load(): String? = secrets.get(KEY)?.takeIf { it.isNotBlank() }
    fun save(token: String) = secrets.set(KEY, token.trim())
    fun clear() = secrets.remove(KEY)

    private companion object {
        const val KEY = "github.widgets_token"
    }
}

/**
 * GitHub client of the widgets (T-96): GraphQL for the inbox, REST for a repository's runs and
 * counts, with the user's token (read-only use). Answers kept [ttlMillis] in memory.
 */
@Singleton
class GitHubClient internal constructor(
    client: OkHttpClient,
    private val api: HttpUrl,
    private val tokens: () -> String?,
    private val clock: () -> Long,
    private val ttlMillis: Long = TTL_MILLIS,
) {
    @Inject
    constructor(client: OkHttpClient, store: GitHubTokenStore) : this(client, API.toHttpUrl(), store::load, System::currentTimeMillis)

    private val http = client.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
    private val mutex = Mutex()
    private val cache = HashMap<String, Pair<Long, String>>()

    suspend fun inbox(issues: Boolean): GitHubInbox = GitHubParser.inbox(call("graphql", GitHubParser.inboxQuery(issues)))

    suspend fun repo(repo: String): RepoStatus {
        val runs = GitHubParser.runs(call("repos/$repo/actions/runs?per_page=5", null))
        val pulls = GitHubParser.count(call("search/issues?q=" + java.net.URLEncoder.encode("repo:$repo is:pr is:open", "UTF-8") + "&per_page=1", null))
        val issues = GitHubParser.count(call("search/issues?q=" + java.net.URLEncoder.encode("repo:$repo is:issue is:open", "UTF-8") + "&per_page=1", null))
        return RepoStatus(repo, pulls, issues, runs)
    }

    suspend fun clearCache() {
        mutex.withLock { cache.clear() }
    }

    /** The network call runs outside the lock: only the cache is guarded (revue #97). */
    private suspend fun call(path: String, body: String?): String {
        val key = path + (body ?: "")
        mutex.withLock { cache[key]?.takeIf { (at, _) -> clock() - at < ttlMillis }?.second }?.let { return it }
        val token = withContext(Dispatchers.IO) { tokens() } ?: throw GitHubException("Pas de jeton GitHub")
        val url = (api.toString().trimEnd('/') + "/" + path).toHttpUrl()
        val builder = Request.Builder().url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "PHASMA-launcher")
        if (body != null) builder.post(body.toRequestBody("application/json".toMediaType()))
        val text = withContext(Dispatchers.IO) {
            try {
                http.newCall(builder.build()).execute().use { r ->
                    when {
                        r.code == 401 -> throw GitHubException("Jeton GitHub refusé : vérifiez-le ou créez-en un nouveau")
                        r.code == 403 || r.code == 429 -> throw GitHubException("GitHub limite les demandes ou refuse l'accès (HTTP ${r.code})")
                        r.code == 404 -> throw GitHubException("Introuvable sur GitHub (dépôt privé non autorisé par le jeton ?)")
                        !r.isSuccessful -> throw GitHubException("GitHub indisponible (HTTP ${r.code})")
                    }
                    val source = r.body?.source() ?: throw GitHubException("Réponse GitHub vide")
                    if (source.request(MAX_BODY_BYTES + 1)) throw GitHubException("Réponse GitHub trop grande")
                    source.buffer.readUtf8()
                }
            } catch (e: IOException) {
                throw GitHubException("Pas de réseau pour GitHub", e)
            }
        }
        mutex.withLock { cache[key] = clock() to text }
        return text
    }

    companion object {
        const val API = "https://api.github.com/"
        const val TTL_MILLIS = 2 * 60_000L
        private const val MAX_BODY_BYTES = 1024L * 1024
    }
}
