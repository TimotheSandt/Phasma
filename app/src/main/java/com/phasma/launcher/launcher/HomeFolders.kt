package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.entity.HomeAppEntity

/**
 * Folders of apps on the home pages (T-79, Q-37 point 5). Pure logic, unit tested.
 *
 * A folder is a pinned row ([HomeAppEntity]) whose `packageName` is [PACKAGE]: it takes a cell
 * (or a larger square) like an app, moves and resizes like one, changes page with its page and
 * belongs to the Default State of its row. Its `className` holds the folder ([encode]): its name
 * on the first line, then one app per line ("package/class", as the dock stores them). No schema
 * change: a version without folders simply does not draw these rows (no installed app matches).
 */
object HomeFolders {

    /** `packageName` of a folder row; not a valid Android package name, so never an app's. */
    const val PACKAGE = "phasma.folder"

    const val DEFAULT_NAME = "Dossier"

    /** Longest name kept (the label under the icon is one line anyway). */
    const val MAX_NAME = 40

    data class Folder(val name: String, val apps: List<ComponentKey>)

    fun isFolder(entity: HomeAppEntity): Boolean = entity.packageName == PACKAGE

    fun isFolder(key: ComponentKey): Boolean = key.packageName == PACKAGE

    /** One line, trimmed, at most [MAX_NAME] characters; [DEFAULT_NAME] when blank. */
    fun cleanName(name: String): String =
        name.replace(Regex("\\s+"), " ").trim().take(MAX_NAME).trim().ifEmpty { DEFAULT_NAME }

    fun encode(folder: Folder): String {
        val apps = folder.apps.filterNot { isFolder(it) }.distinct()
        return if (apps.isEmpty()) cleanName(folder.name) else cleanName(folder.name) + "\n" + DockApps.encode(apps)
    }

    fun decode(stored: String): Folder {
        val name = stored.substringBefore('\n')
        val apps = if ('\n' in stored) DockApps.parseKeys(stored.substringAfter('\n')).filterNot { isFolder(it) }.toList() else emptyList()
        return Folder(cleanName(name), apps)
    }

    /** The folder of row [entity], or null when it is an app. */
    fun of(entity: HomeAppEntity): Folder? = if (isFolder(entity)) decode(entity.className) else null

    /** Row [entity] holding [folder] (same id, cell and size). */
    fun write(entity: HomeAppEntity, folder: Folder): HomeAppEntity =
        entity.copy(packageName = PACKAGE, className = encode(folder))

    /** Outcome of a drop on a pinned item ([dropOn]). */
    sealed interface Drop {
        /** The row becomes (or stays) a folder holding these apps. */
        data class Folder(val folder: HomeFolders.Folder) : Drop

        /** Nothing to do: the app is already there, or it was dropped on itself / a folder on a folder. */
        data object Unchanged : Drop
    }

    /**
     * [dropped] let go on pinned row [target]: an app makes a folder with it ([dropped] second), a
     * folder takes it at its end. A folder cannot go in a folder, nor an app on itself.
     */
    fun dropOn(target: HomeAppEntity, dropped: ComponentKey, newName: String = DEFAULT_NAME): Drop {
        if (isFolder(dropped)) return Drop.Unchanged
        val folder = of(target)
        return when {
            folder != null -> if (dropped in folder.apps) Drop.Unchanged else Drop.Folder(folder.copy(apps = folder.apps + dropped))
            HomeAppGrid.keyOf(target) == dropped -> Drop.Unchanged
            else -> Drop.Folder(Folder(cleanName(newName), listOf(HomeAppGrid.keyOf(target), dropped)))
        }
    }

    /** What a folder row becomes once it holds [apps] ([afterChange]). */
    sealed interface Change {
        data class Keep(val folder: HomeFolders.Folder) : Change

        /** One app left: the folder gives way to that app, at its place. */
        data class BecomeApp(val app: ComponentKey) : Change

        /** No app left: the row goes. */
        data object Remove : Change
    }

    fun afterChange(folder: Folder): Change = when (folder.apps.size) {
        0 -> Change.Remove
        1 -> Change.BecomeApp(folder.apps.single())
        else -> Change.Keep(folder)
    }

    /** [folder] without [app]. */
    fun remove(folder: Folder, app: ComponentKey): Folder = folder.copy(apps = folder.apps - app)

    /**
     * [folder] without its uninstalled apps (same rule as the home pages, T-69: a disabled activity
     * stays). An empty [launchable] set means the query failed: nothing is removed.
     */
    fun prune(folder: Folder, launchable: Set<ComponentKey>, componentExists: (ComponentKey) -> Boolean): Folder =
        if (launchable.isEmpty()) folder else folder.copy(apps = folder.apps.filter { it in launchable || componentExists(it) })

    /** The row as it must be after [change]: the folder rewritten, the app back, or null to delete it. */
    fun applyChange(entity: HomeAppEntity, change: Change): HomeAppEntity? = when (change) {
        is Change.Keep -> write(entity, change.folder)
        is Change.BecomeApp -> entity.copy(packageName = change.app.packageName, className = change.app.className)
        Change.Remove -> null
    }
}
