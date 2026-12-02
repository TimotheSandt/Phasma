package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.entity.HomeAppEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-79: folders of apps stored in a pinned row. */
class HomeFoldersTest {

    private val maps = ComponentKey("maps", "maps.Main")
    private val mail = ComponentKey("mail", "mail.Main")
    private val chat = ComponentKey("chat", "chat.Main")

    private fun row(key: ComponentKey, id: Long = 7) =
        HomeAppEntity(id = id, page = 1, packageName = key.packageName, className = key.className, cellX = 2, cellY = 3, spanX = 2, spanY = 2)

    @Test
    fun `a folder survives its stored form, name on the first line then the apps in order`() {
        val folder = HomeFolders.Folder("Jeux", listOf(mail, maps))
        assertEquals("Jeux\nmail/mail.Main\nmaps/maps.Main", HomeFolders.encode(folder))
        assertEquals(folder, HomeFolders.decode(HomeFolders.encode(folder)))
        assertEquals(HomeFolders.Folder("Dossier", emptyList()), HomeFolders.decode(""))
    }

    @Test
    fun `a name is one trimmed line, never blank, never too long`() {
        assertEquals("Mes jeux", HomeFolders.cleanName("  Mes\n jeux "))
        assertEquals(HomeFolders.DEFAULT_NAME, HomeFolders.cleanName(" \n "))
        assertEquals(HomeFolders.MAX_NAME, HomeFolders.cleanName("x".repeat(100)).length)
        assertEquals("A B", HomeFolders.decode(HomeFolders.encode(HomeFolders.Folder("A\nB", listOf(maps)))).name)
    }

    @Test
    fun `an app dropped on an app makes a folder of the two, at its place and size`() {
        val drop = HomeFolders.dropOn(row(maps), mail) as HomeFolders.Drop.Folder
        assertEquals(listOf(maps, mail), drop.folder.apps)
        val written = HomeFolders.write(row(maps), drop.folder)
        assertTrue(HomeFolders.isFolder(written))
        assertEquals(7L, written.id)
        assertEquals(listOf(1, 2, 3, 2, 2), listOf(written.page, written.cellX, written.cellY, written.spanX, written.spanY))
        assertEquals(drop.folder, HomeFolders.of(written))
        assertNull(HomeFolders.of(row(maps)))
    }

    @Test
    fun `a folder takes a new app at its end, refuses one it holds, a folder or an app on itself`() {
        val folderRow = HomeFolders.write(row(maps), HomeFolders.Folder("F", listOf(maps, mail)))
        assertEquals(listOf(maps, mail, chat), (HomeFolders.dropOn(folderRow, chat) as HomeFolders.Drop.Folder).folder.apps)
        assertEquals(HomeFolders.Drop.Unchanged, HomeFolders.dropOn(folderRow, mail))
        assertEquals(HomeFolders.Drop.Unchanged, HomeFolders.dropOn(row(maps), maps))
        assertEquals(HomeFolders.Drop.Unchanged, HomeFolders.dropOn(row(maps), ComponentKey(HomeFolders.PACKAGE, "x")))
    }

    @Test
    fun `a folder left with one app becomes that app, an empty one goes`() {
        val folderRow = HomeFolders.write(row(maps), HomeFolders.Folder("F", listOf(maps, mail)))
        val one = HomeFolders.afterChange(HomeFolders.remove(HomeFolders.of(folderRow)!!, maps))
        assertEquals(HomeFolders.Change.BecomeApp(mail), one)
        val back = HomeFolders.applyChange(folderRow, one)!!
        assertFalse(HomeFolders.isFolder(back))
        assertEquals(mail, HomeAppGrid.keyOf(back))
        assertEquals(listOf(2, 3, 2, 2), listOf(back.cellX, back.cellY, back.spanX, back.spanY))
        assertNull(HomeFolders.applyChange(folderRow, HomeFolders.afterChange(HomeFolders.Folder("F", emptyList()))))
        val three = HomeFolders.Folder("F", listOf(maps, mail, chat))
        assertEquals(HomeFolders.Change.Keep(HomeFolders.remove(three, chat)), HomeFolders.afterChange(HomeFolders.remove(three, chat)))
    }

    @Test
    fun `uninstalled apps leave the folder, disabled ones stay, a failed query changes nothing`() {
        val folder = HomeFolders.Folder("F", listOf(maps, mail, chat))
        assertEquals(listOf(maps, chat), HomeFolders.prune(folder, setOf(maps), componentExists = { it == chat }).apps)
        assertEquals(folder, HomeFolders.prune(folder, emptySet()) { false })
    }

    @Test
    fun `a folder row is never taken for an uninstalled app`() {
        val folderRow = HomeFolders.write(row(maps), HomeFolders.Folder("F", listOf(maps, mail)))
        assertEquals(emptyList<HomeAppEntity>(), HomeAppGrid.uninstalled(listOf(folderRow), setOf(chat)) { false })
    }
}
