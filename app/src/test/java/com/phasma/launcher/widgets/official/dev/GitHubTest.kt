package com.phasma.launcher.widgets.official.dev

import com.google.gson.JsonParser
import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** T-96 / T-97: GitHub answers, client, repository setting, Claude links. */
class GitHubTest {

    private val server = MockWebServer()

    @After
    fun tearDown() = server.shutdown()

    /** Shape of a real GraphQL answer (2026-12-02), shortened. */
    private val inbox = """{"data":{"viewer":{"login":"TimotheSandt"},"search":{"issueCount":7,"nodes":[
        {"number":20,"title":"fix: suites de la revue","url":"https://github.com/TimotheSandt/revuo/pull/20","isDraft":false,"repository":{"nameWithOwner":"TimotheSandt/revuo"},"reviewDecision":null,"updatedAt":"2026-12-02T17:51:18Z","commits":{"nodes":[{"commit":{"statusCheckRollup":{"state":"SUCCESS"}}}]}},
        {"number":19,"title":"feat: Mistral","url":"https://github.com/TimotheSandt/revuo/pull/19","isDraft":true,"repository":{"nameWithOwner":"TimotheSandt/revuo"},"reviewDecision":"CHANGES_REQUESTED","updatedAt":"2026-12-02T17:35:20Z","commits":{"nodes":[{"commit":{"statusCheckRollup":null}}]}},
        {"number":3,"title":"Une issue","url":"https://github.com/a/b/issues/3","updatedAt":"2026-12-01T10:00:00Z","repository":{"nameWithOwner":"a/b"}},
        {}]}}}"""

    @Test
    fun `inbox is parsed with checks, drafts and reviews`() {
        val i = GitHubParser.inbox(inbox)
        assertEquals("TimotheSandt", i.login)
        assertEquals(7, i.total)
        assertEquals(3, i.items.size)
        assertEquals(CheckState.SUCCESS, i.items[0].checks)
        assertTrue(i.items[1].draft)
        assertEquals("CHANGES_REQUESTED", i.items[1].review)
        assertEquals(CheckState.NONE, i.items[1].checks)
        assertTrue(!i.items[2].isPullRequest)
    }

    @Test
    fun `graphql errors are reported`() {
        try {
            GitHubParser.inbox("""{"errors":[{"message":"Bad credentials"}]}""")
            fail("expected an error")
        } catch (e: GitHubException) {
            assertEquals("GitHub : Bad credentials", e.message)
        }
    }

    @Test
    fun `inbox query is valid JSON with the right search`() {
        val q = JsonParser.parseString(GitHubParser.inboxQuery(issues = true)).asJsonObject.get("query").asString
        assertTrue(q.contains("assignee:@me"))
        assertTrue(JsonParser.parseString(GitHubParser.inboxQuery(issues = false)).asJsonObject.get("query").asString.contains("involves:@me"))
    }

    @Test
    fun `runs and their states`() {
        val runs = GitHubParser.runs(
            """{"total_count":2,"workflow_runs":[{"name":"CI","display_title":"feat: x","head_branch":"dev","status":"completed","conclusion":"failure","html_url":"u","created_at":"2026-12-02T17:24:02Z"},{"name":"Revue","status":"in_progress","conclusion":null,"head_branch":"f"}]}""",
        )
        assertEquals(listOf(CheckState.FAILURE, CheckState.PENDING), runs.map { it.state })
        assertEquals("feat: x", runs[0].title)
        assertEquals(CheckState.SUCCESS, GitHubParser.runState("completed", "success"))
        assertEquals(CheckState.NONE, GitHubParser.runState("completed", "cancelled"))
        assertEquals(CheckState.FAILURE, GitHubParser.rollupState("ERROR"))
        assertEquals(12, GitHubParser.count("""{"total_count":12,"items":[]}"""))
    }

    @Test
    fun `repository setting accepts owner slash name or a github url`() {
        assertEquals("TimotheSandt/Phasma", GitHubParser.repo(" https://github.com/TimotheSandt/Phasma.git "))
        assertEquals("a/b", GitHubParser.repo("a/b/"))
        assertNull(GitHubParser.repo("a"))
        assertNull(GitHubParser.repo("a/b/c"))
        assertNull(GitHubParser.repo("a b/c"))
        // Path tricks would point the API somewhere else (revue #97).
        assertNull(GitHubParser.repo("a/.."))
        assertNull(GitHubParser.repo("../b"))
        assertNull(GitHubParser.repo("a/."))
        assertEquals("a/b.c", GitHubParser.repo("a/b.c"))
        assertNotNull(OfficialSettingsSpec.validate(OfficialWidgetKind.GITHUB_REPO, mapOf("repo" to "nope")))
        assertNull(OfficialSettingsSpec.validate(OfficialWidgetKind.GITHUB_REPO, mapOf("repo" to "a/b")))
    }

    @Test
    fun `client sends the token, caches, and explains refusals`() = runTest {
        server.enqueue(MockResponse().setBody(inbox))
        server.enqueue(MockResponse().setResponseCode(401))
        var now = 0L
        val client = GitHubClient(OkHttpClient(), server.url("/"), { "TOK" }, { now })
        client.inbox(issues = false)
        client.inbox(issues = false)
        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("/graphql", request.path)
        assertEquals("POST", request.method)
        assertEquals("Bearer TOK", request.getHeader("Authorization"))
        now = GitHubClient.TTL_MILLIS
        try {
            client.inbox(issues = false)
            fail("expected an error")
        } catch (e: GitHubException) {
            assertTrue(e.message!!.contains("refusé"))
        }
        val noToken = GitHubClient(OkHttpClient(), server.url("/"), { null }, { 0 })
        try {
            noToken.inbox(issues = true)
            fail("expected an error")
        } catch (e: GitHubException) {
            assertEquals("Pas de jeton GitHub", e.message)
        }
    }

    @Test
    fun `repository status reads runs and counts`() = runTest {
        server.enqueue(MockResponse().setBody("""{"workflow_runs":[{"name":"CI","status":"completed","conclusion":"success","head_branch":"dev"}]}"""))
        server.enqueue(MockResponse().setBody("""{"total_count":3}"""))
        server.enqueue(MockResponse().setBody("""{"total_count":5}"""))
        val status = GitHubClient(OkHttpClient(), server.url("/"), { "T" }, { 0 }).repo("a/b")
        assertEquals(RepoStatus("a/b", 3, 5, listOf(WorkflowRun("CI", "CI", "dev", CheckState.SUCCESS, "", null))), status)
        assertEquals("/repos/a/b/actions/runs?per_page=5", server.takeRequest().path)
        assertTrue(server.takeRequest().path!!.contains("is%3Apr"))
    }

    @Test
    fun `claude links`() {
        assertEquals("https://claude.ai/new?q=R%C3%A9sume%20mes%20PR", ClaudeLinks.webUrl("Résume mes PR"))
        assertEquals(listOf("a", "b", "c", "d"), ClaudeLinks.prompts(" a \n\nb\nc\nd\ne"))
        assertEquals(emptyList<String>(), ClaudeLinks.prompts(null))
    }
}
