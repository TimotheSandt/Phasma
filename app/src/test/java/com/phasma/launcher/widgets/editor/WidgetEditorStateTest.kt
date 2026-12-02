package com.phasma.launcher.widgets.editor

import com.phasma.launcher.widgets.JsonPathExtractor
import com.phasma.launcher.widgets.JsonWidgetTokenNeeds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetEditorStateTest {

    private val origin = "https://a:443"
    private val draft = WidgetDraft(name = "W", url = "https://a/x", headers = listOf(HeaderDraft("K", "", "OLD_KEY")))
    private val loaded = ApiTest.Loaded(JsonPathExtractor.parseJson("""{ "temperature": 21 }"""), 1L)
    private val ui = WidgetEditorUi(
        target = EditorTarget.New(0),
        draft = draft,
        tokenNeeds = JsonWidgetTokenNeeds(origin, listOf("OLD_KEY"), emptyList()),
        typedTokens = mapOf("OLD_KEY" to "typed-for-a"),
        approvedTokens = setOf("SHARED"),
        test = loaded,
        expanded = setOf(listOf(PathStep.Key("current"))),
        session = 3,
        needsSource = WidgetEditorUi.sourceOf(draft),
    )

    @Test
    fun `a token added after the last check is not shown as stored`() {
        val added = ui.withDraft(draft.copy(headers = draft.headers + HeaderDraft("N", "", "NEW_KEY")))
        val status = added.tokens.toMap()
        assertNotEquals(TokenStatus.STORED, status.getValue("NEW_KEY"))
        assertEquals(TokenStatus.CHECKING, status.getValue("NEW_KEY"))
        // Once read for this source, the real status shows; a stale read is dropped.
        val source = WidgetEditorUi.sourceOf(added.draft)
        val checked = added.withTokenNeeds(source, JsonWidgetTokenNeeds(origin, listOf("NEW_KEY"), emptyList()))
        assertEquals(TokenStatus.MISSING, checked.tokens.toMap().getValue("NEW_KEY"))
        assertEquals(TokenStatus.STORED, checked.tokens.toMap().getValue("OLD_KEY"))
        assertEquals(added, added.withTokenNeeds(WidgetEditorUi.sourceOf(draft), null))
    }

    @Test
    fun `changing the source drops the test response, a layout change keeps it`() {
        val otherApi = ui.withDraft(draft.copy(url = "https://a/y"))
        assertEquals(ApiTest.Idle, otherApi.test)
        assertTrue(otherApi.expanded.isEmpty())
        val header = ui.withDraft(draft.copy(headers = draft.headers + HeaderDraft("Accept", "json")))
        assertEquals(ApiTest.Idle, header.test)
        val renamed = ui.withDraft(draft.copy(name = "Autre"))
        assertSame(loaded, renamed.test)
        assertEquals(ui.expanded, renamed.expanded)
    }

    @Test
    fun `headers that print the same are still another source`() {
        val one = ui.withDraft(draft.copy(headers = listOf(HeaderDraft("X", "a, Y=b"))))
            .withTestResult(3, loaded, WidgetEditorUi.sourceOf(draft.copy(headers = listOf(HeaderDraft("X", "a, Y=b")))))
        assertSame(loaded, one.test)
        val two = one.withDraft(one.draft.copy(headers = listOf(HeaderDraft("X", "a"), HeaderDraft("Y", "b"))))
        assertEquals(ApiTest.Idle, two.test)
    }

    @Test
    fun `typed tokens and approvals do not follow the url to another origin`() {
        val samePlace = ui.withDraft(draft.copy(url = "https://a/other?q=1"))
        assertEquals(ui.typedTokens, samePlace.typedTokens)
        assertEquals(ui.approvedTokens, samePlace.approvedTokens)
        val elsewhere = ui.withDraft(draft.copy(url = "https://b/x"))
        assertTrue(elsewhere.typedTokens.isEmpty())
        assertTrue(elsewhere.approvedTokens.isEmpty())
    }

    @Test
    fun `a test started before a source change is not published`() {
        val changed = ui.withDraft(draft.copy(url = "https://a/y"))
        val late = changed.withTestResult(fromSession = 3, result = loaded, fromSource = WidgetEditorUi.sourceOf(draft))
        assertEquals(ApiTest.Idle, late.test)
    }

    @Test
    fun `results of another opening of the editor are dropped`() {
        val other = ui.copy(session = 4, draft = WidgetDraft(name = "B"), typedTokens = mapOf("B_KEY" to "b"))
        val saved = other.withSaved(3, EditorSaved("A", null))
        assertEquals(other, saved)
        assertEquals(other, other.withSaveError(3, "échec de A"))
        assertEquals(other, other.withTestResult(3, ApiTest.Failed("x"), WidgetEditorUi.sourceOf(other.draft)))
        // The same opening still gets them.
        assertEquals(EditorSaved("A", null), ui.withSaved(3, EditorSaved("A", null)).saved)
    }
}
