package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import java.util.UUID

/** Section of the picker's « PHASMA » tab that lists an official widget (T-90). */
enum class OfficialCategory(val label: String) {
    CLOCKS("Horloges et temps"),
    WEATHER("Météo"),
    HEALTH("Santé et activité"),
    AGENDA("Agenda"),
    PROJECTS("Projets : GitHub et Claude"),
    TOOLS("Outils"),
    F1("Formule 1"),
    DEVICE("Appareil"),
    USAGE("Usage du téléphone"),
    MEDIA("Médias et contacts"),
    PRODUCTIVITY("Productivité"),
    ONLINE("En ligne"),
    FUN("Pour s'amuser"),
}

/**
 * Official PHASMA widgets (T-74, T-90), drawn natively in Compose. The kind is kept in the row's
 * `widgetId` (`official-<id>-<random>`), so no Room column is added (Q-29). An [id] never changes
 * once released (rows on the phone hold it). [configurable]: the widget has settings
 * (`widgets/official/OfficialSettingsSpec`), opened by its gear.
 */
enum class OfficialWidgetKind(
    val id: String,
    val label: String,
    val description: String,
    /** Sizes tried in order when the widget is added (columns × rows), largest first. */
    val sizes: List<Pair<Int, Int>>,
    val category: OfficialCategory,
    val configurable: Boolean = false,
) {
    F1_LIVE(
        id = "f1",
        label = "F1 en direct",
        description = "Tracé du circuit et position des voitures (OpenF1, relecture de la dernière course)",
        sizes = listOf(4 to 3, 4 to 2, 3 to 2, 2 to 2),
        category = OfficialCategory.F1,
    ),
    CLOCK(
        id = "clock",
        label = "Horloge",
        description = "Heure et date en grand ; un appui ouvre l'horloge du téléphone",
        sizes = listOf(4 to 2, 3 to 1, 2 to 1),
        category = OfficialCategory.CLOCKS,
        configurable = true,
    ),
    ANALOG_CLOCK(
        id = "clock-analog",
        label = "Horloge à aiguilles",
        description = "Cadran avec aiguilles des heures, minutes et secondes",
        sizes = listOf(2 to 2, 1 to 1),
        category = OfficialCategory.CLOCKS,
        configurable = true,
    ),
    WORLD_CLOCK(
        id = "world-clock",
        label = "Horloges du monde",
        description = "L'heure de plusieurs villes, avec l'écart avec la vôtre",
        sizes = listOf(4 to 2, 2 to 2, 2 to 1),
        category = OfficialCategory.CLOCKS,
        configurable = true,
    ),
    STOPWATCH(
        id = "stopwatch",
        label = "Chronomètre",
        description = "Départ, pause, tours ; continue de tourner launcher fermé",
        sizes = listOf(2 to 2, 4 to 2, 2 to 1),
        category = OfficialCategory.CLOCKS,
    ),
    TIMER(
        id = "timer",
        label = "Minuteur",
        description = "Durées en un appui ; la sonnerie est confiée à l'horloge du téléphone",
        sizes = listOf(4 to 2, 2 to 2),
        category = OfficialCategory.CLOCKS,
        configurable = true,
    ),
    COUNTDOWN(
        id = "countdown",
        label = "Compte à rebours",
        description = "Jours, heures et minutes jusqu'à une date (vacances, anniversaire…)",
        sizes = listOf(2 to 2, 4 to 1, 2 to 1),
        category = OfficialCategory.CLOCKS,
        configurable = true,
    ),
    NEXT_ALARM(
        id = "alarm",
        label = "Prochain réveil",
        description = "Heure du prochain réveil du téléphone et temps restant",
        sizes = listOf(2 to 1, 2 to 2),
        category = OfficialCategory.CLOCKS,
    ),
    WEATHER(
        id = "weather",
        label = "Météo",
        description = "Temps actuel, min et max, prochaines heures, pluie dans l'heure (Open-Meteo)",
        sizes = listOf(4 to 2, 2 to 2, 2 to 1),
        category = OfficialCategory.WEATHER,
        configurable = true,
    ),
    WEATHER_WEEK(
        id = "weather-week",
        label = "Prévisions 7 jours",
        description = "Ciel, min, max et risque de pluie des sept prochains jours (Open-Meteo)",
        sizes = listOf(4 to 2, 4 to 3, 2 to 3),
        category = OfficialCategory.WEATHER,
        configurable = true,
    ),
    STEPS(
        id = "steps",
        label = "Pas du jour",
        description = "Pas, distance et calories, avec l'objectif ; Health Connect (OHealth, Samsung Health…) ou le podomètre du téléphone",
        sizes = listOf(4 to 2, 2 to 2),
        category = OfficialCategory.HEALTH,
        configurable = true,
    ),
    STEPS_WEEK(
        id = "steps-week",
        label = "Pas de la semaine",
        description = "Une barre par jour sur 7 jours et la ligne de l'objectif (Health Connect)",
        sizes = listOf(4 to 2, 2 to 2),
        category = OfficialCategory.HEALTH,
        configurable = true,
    ),
    HEART(
        id = "heart",
        label = "Fréquence cardiaque",
        description = "Dernière mesure et min / max du jour (Health Connect, montre connectée)",
        sizes = listOf(2 to 2, 2 to 1),
        category = OfficialCategory.HEALTH,
    ),
    SLEEP(
        id = "sleep",
        label = "Sommeil",
        description = "Durée de sommeil de la dernière nuit, coucher et lever (Health Connect)",
        sizes = listOf(2 to 2, 2 to 1),
        category = OfficialCategory.HEALTH,
    ),
    AGENDA(
        id = "agenda",
        label = "Agenda",
        description = "Événements des prochains jours de l'agenda du téléphone, groupés par jour",
        sizes = listOf(4 to 3, 4 to 2, 2 to 2),
        category = OfficialCategory.AGENDA,
        configurable = true,
    ),
    NEXT_EVENT(
        id = "next-event",
        label = "Prochain événement",
        description = "Le prochain rendez-vous (ou celui en cours) et le temps restant",
        sizes = listOf(4 to 1, 2 to 2, 2 to 1),
        category = OfficialCategory.AGENDA,
    ),
    F1_DRIVERS(
        id = "f1-drivers",
        label = "F1 · Classement pilotes",
        description = "Points, écart au leader et équipe de chaque pilote (Jolpica, sans compte)",
        sizes = listOf(4 to 3, 2 to 3, 4 to 2, 2 to 2),
        category = OfficialCategory.F1,
    ),
    F1_TEAMS(
        id = "f1-teams",
        label = "F1 · Classement constructeurs",
        description = "Points et écart au leader de chaque écurie (Jolpica, sans compte)",
        sizes = listOf(4 to 3, 4 to 2, 2 to 2),
        category = OfficialCategory.F1,
    ),
    F1_NEXT(
        id = "f1-next",
        label = "F1 · Prochain Grand Prix",
        description = "Compte à rebours et horaires des séances du week-end à l'heure locale",
        sizes = listOf(2 to 2, 4 to 2, 4 to 1),
        category = OfficialCategory.F1,
    ),
    F1_LAST(
        id = "f1-last",
        label = "F1 · Dernier Grand Prix",
        description = "Classement, temps et points de la dernière course, meilleur tour marqué",
        sizes = listOf(4 to 3, 2 to 3, 4 to 2),
        category = OfficialCategory.F1,
    ),
    F1_LIVE_TIMING(
        id = "f1tv-timing",
        label = "F1 TV · Classement en direct",
        description = "Pendant une séance : positions, écarts, meilleurs tours, pneus (compte F1 TV)",
        sizes = listOf(4 to 4, 2 to 4, 4 to 3, 2 to 3),
        category = OfficialCategory.F1,
        configurable = true,
    ),
    F1_LIVE_POINTS(
        id = "f1tv-points",
        label = "F1 TV · Points provisoires",
        description = "Pendant la course : championnat pilotes ou constructeurs si l'arrivée était maintenant (compte F1 TV)",
        sizes = listOf(4 to 3, 2 to 3, 4 to 2),
        category = OfficialCategory.F1,
        configurable = true,
    ),
    F1_LIVE_DRIVER(
        id = "f1tv-driver",
        label = "F1 TV · Pilote en direct",
        description = "Le tour en cours d'un pilote, ses secteurs et mini-secteurs, écarts devant et derrière (compte F1 TV)",
        sizes = listOf(4 to 2, 2 to 2),
        category = OfficialCategory.F1,
        configurable = true,
    ),
    GITHUB_INBOX(
        id = "github-inbox",
        label = "GitHub · Pull requests",
        description = "Vos PR ouvertes (ou issues assignées) avec l'état de la CI et de la revue",
        sizes = listOf(4 to 3, 4 to 2, 2 to 2),
        category = OfficialCategory.PROJECTS,
        configurable = true,
    ),
    GITHUB_REPO(
        id = "github-repo",
        label = "GitHub · Dépôt",
        description = "Dernières exécutions de la CI, PR et issues ouvertes d'un dépôt",
        sizes = listOf(4 to 2, 2 to 2),
        category = OfficialCategory.PROJECTS,
        configurable = true,
    ),
    CLAUDE(
        id = "claude",
        label = "Claude",
        description = "Poser une question à Claude (app ou claude.ai), raccourcis vers Claude Code et les projets",
        sizes = listOf(4 to 2, 2 to 2),
        category = OfficialCategory.PROJECTS,
        configurable = true,
    ),
    BATTERY(
        id = "battery",
        label = "Batterie",
        description = "Niveau, charge en cours, temps avant la charge complète, température",
        sizes = listOf(2 to 1, 2 to 2),
        category = OfficialCategory.TOOLS,
    ),
    MOON(
        id = "moon",
        label = "Phase de la lune",
        description = "Lune du jour dessinée, illumination et prochaine pleine lune",
        sizes = listOf(2 to 2, 2 to 1),
        category = OfficialCategory.TOOLS,
    ),
    NOTE(
        id = "note",
        label = "Note rapide",
        description = "Un texte libre sur l'accueil ; un appui pour le modifier",
        sizes = listOf(2 to 2, 4 to 2, 4 to 1),
        category = OfficialCategory.TOOLS,
        configurable = true,
    ),
    // T-130: common widgets, time and date.
    DATE(
        id = "date",
        label = "Date",
        description = "La feuille du jour : jour, date, mois, semaine et jour férié",
        sizes = listOf(2 to 2, 4 to 1, 2 to 1),
        category = OfficialCategory.AGENDA,
    ),
    MONTH(
        id = "month",
        label = "Calendrier du mois",
        description = "Le mois en grille, aujourd'hui et les jours fériés marqués",
        sizes = listOf(4 to 3, 3 to 3, 2 to 2),
        category = OfficialCategory.AGENDA,
    ),
    PROGRESS(
        id = "progress",
        label = "Progression",
        description = "L'année, le mois, la semaine et le jour déjà passés, en points",
        sizes = listOf(4 to 2, 2 to 2, 4 to 1),
        category = OfficialCategory.CLOCKS,
        configurable = true,
    ),
    WORD_CLOCK(
        id = "word-clock",
        label = "Horloge en mots",
        description = "« Il est dix heures et quart », à cinq minutes près",
        sizes = listOf(4 to 2, 2 to 2, 4 to 1),
        category = OfficialCategory.CLOCKS,
    ),
    SUN(
        id = "sun",
        label = "Soleil",
        description = "Lever, coucher, heure dorée et durée du jour, sans réseau",
        sizes = listOf(4 to 2, 2 to 2, 2 to 1),
        category = OfficialCategory.WEATHER,
        configurable = true,
    ),
    FOCUS(
        id = "focus",
        label = "Focus (Pomodoro)",
        description = "25 min de travail puis 5 de pause, séances du jour ; l'horloge sonne la fin",
        sizes = listOf(2 to 2, 4 to 2, 2 to 1),
        category = OfficialCategory.CLOCKS,
        configurable = true,
    ),
    BREATH(
        id = "breath",
        label = "Respiration",
        description = "Une respiration guidée animée : carré, 4-7-8 ou cohérence cardiaque",
        sizes = listOf(2 to 2, 4 to 2),
        category = OfficialCategory.HEALTH,
        configurable = true,
    ),
    DEVICE_INFO(
        id = "device",
        label = "Appareil",
        description = "Stockage libre, mémoire utilisée et temps depuis le dernier démarrage",
        sizes = listOf(2 to 2, 4 to 2, 2 to 1),
        category = OfficialCategory.DEVICE,
    ),
    CONNECTION(
        id = "connection",
        label = "Connexion",
        description = "Réseau en cours (Wi-Fi, mobile), réseau limité, VPN et mode avion",
        sizes = listOf(2 to 2, 2 to 1),
        category = OfficialCategory.DEVICE,
    ),
    QUICK_SETTINGS(
        id = "quick-settings",
        label = "Réglages rapides",
        description = "Lampe, Ne pas déranger, sonnerie et rotation en un geste ; Wi-Fi, Bluetooth et mode avion ouvrent leur panneau",
        sizes = listOf(4 to 2, 4 to 1),
        category = OfficialCategory.DEVICE,
    ),
    COMPASS(
        id = "compass",
        label = "Boussole",
        description = "Le cap du téléphone et sa direction, avec un cadran qui tourne",
        sizes = listOf(2 to 2),
        category = OfficialCategory.DEVICE,
    ),
    SCREEN_TIME(
        id = "screen-time",
        label = "Temps d'écran",
        description = "Temps passé sur le téléphone aujourd'hui, déverrouillages, plus longue pause et apps en tête",
        sizes = listOf(2 to 2, 4 to 2, 2 to 1),
        category = OfficialCategory.USAGE,
    ),
    MOBILE_DATA(
        id = "mobile-data",
        label = "Données mobiles",
        description = "Données mobiles du jour et du forfait, avec la limite et le jour de renouvellement",
        sizes = listOf(2 to 2, 4 to 2),
        category = OfficialCategory.USAGE,
        configurable = true,
    ),
    TOP_APPS(
        id = "top-apps",
        label = "Apps du moment",
        description = "Les quatre apps les plus utilisées aujourd'hui, ouvertes d'un geste",
        sizes = listOf(4 to 1, 4 to 2),
        category = OfficialCategory.USAGE,
    ),
    NOW_PLAYING(
        id = "now-playing",
        label = "Lecture en cours",
        description = "La musique ou le podcast en cours, sa pochette, lecture, pause et piste suivante",
        sizes = listOf(4 to 2, 4 to 1, 2 to 2),
        category = OfficialCategory.MEDIA,
    ),
    PHOTO(
        id = "photo",
        label = "Photo",
        description = "Vos photos préférées, une à la fois, changées toutes les heures, chaque jour ou au toucher",
        sizes = listOf(2 to 2, 4 to 2, 4 to 4, 2 to 1),
        category = OfficialCategory.MEDIA,
        configurable = true,
    ),
    CONTACTS(
        id = "contacts",
        label = "Contacts favoris",
        description = "Vos contacts favoris en photo ; un toucher ouvre la fiche, appelle ou écrit",
        sizes = listOf(4 to 1, 4 to 2),
        category = OfficialCategory.MEDIA,
        configurable = true,
    ),
    SEARCH(
        id = "search",
        label = "Recherche",
        description = "Une barre de recherche qui trouve les apps en tapant et cherche sur le web, à la voix aussi",
        sizes = listOf(4 to 1, 4 to 2),
        category = OfficialCategory.TOOLS,
        configurable = true,
    ),
    TODO(
        id = "todo",
        label = "Liste de tâches",
        description = "Des tâches tapées dans le widget, cochées d'un geste, gardées sur le téléphone",
        sizes = listOf(2 to 2, 4 to 2, 4 to 3),
        category = OfficialCategory.PRODUCTIVITY,
    ),
    HABITS(
        id = "habits",
        label = "Habitudes",
        description = "Jusqu'à quatre habitudes, les sept derniers jours et la série en cours",
        sizes = listOf(4 to 2, 4 to 1),
        category = OfficialCategory.PRODUCTIVITY,
        configurable = true,
    ),
    COUNTER(
        id = "counter",
        label = "Compteur",
        description = "Un nombre à monter ou baisser (verres d'eau, cafés…), avec objectif, remis à zéro chaque jour",
        sizes = listOf(2 to 2, 2 to 1),
        category = OfficialCategory.PRODUCTIVITY,
        configurable = true,
    ),
    DAYS_SINCE(
        id = "days-since",
        label = "Jours depuis",
        description = "Le nombre de jours depuis une date, remis à zéro d'un geste",
        sizes = listOf(2 to 2, 2 to 1),
        category = OfficialCategory.PRODUCTIVITY,
        configurable = true,
    ),
    DAY_DIAL(
        id = "day-dial",
        label = "Journée en cadran",
        description = "Les 24 heures du jour sur un cadran, vos rendez-vous en arcs et l'heure qui avance",
        sizes = listOf(2 to 2, 4 to 4),
        category = OfficialCategory.AGENDA,
    ),
    AIR(
        id = "air",
        label = "Air et UV",
        description = "Qualité de l'air, particules fines, indice UV et pollen de votre ville (Open-Meteo)",
        sizes = listOf(2 to 2, 4 to 2, 2 to 1),
        category = OfficialCategory.WEATHER,
        configurable = true,
    ),
    EXCHANGE(
        id = "exchange",
        label = "Taux de change",
        description = "Les taux de la Banque centrale européenne et la courbe sur 30 jours, sans compte",
        sizes = listOf(2 to 2, 4 to 2),
        category = OfficialCategory.ONLINE,
        configurable = true,
    ),
    CRYPTO(
        id = "crypto",
        label = "Crypto",
        description = "Prix et variation sur 24 h de quelques cryptomonnaies (CoinGecko), sans compte",
        sizes = listOf(2 to 2, 4 to 2),
        category = OfficialCategory.ONLINE,
        configurable = true,
    ),
    RSS(
        id = "rss",
        label = "Fil RSS",
        description = "Les derniers titres d'un site ou d'un blog, ouverts d'un geste",
        sizes = listOf(4 to 2, 4 to 3, 2 to 2),
        category = OfficialCategory.ONLINE,
        configurable = true,
    ),
    WIKI(
        id = "wiki",
        label = "Wikipédia",
        description = "Ce jour-là dans l'histoire, l'article le plus lu d'hier ou un article au hasard",
        sizes = listOf(4 to 2, 2 to 2),
        category = OfficialCategory.ONLINE,
        configurable = true,
    ),
    LED_BOARD(
        id = "led-board",
        label = "Panneau LED",
        description = "Un texte qui défile sur des points lumineux, avec l'heure, la date ou le jour s'il le faut",
        sizes = listOf(4 to 1, 4 to 2, 2 to 1),
        category = OfficialCategory.FUN,
        configurable = true,
    ),
    DICE(
        id = "dice",
        label = "Dé et pile ou face",
        description = "Un dé, deux dés, pile ou face ou un nombre au hasard, d'une touche",
        sizes = listOf(2 to 2, 2 to 1, 4 to 2),
        category = OfficialCategory.FUN,
        configurable = true,
    ),
    SNAKE(
        id = "snake",
        label = "Serpent",
        description = "Le jeu du serpent dans un widget : touchez pour jouer, glissez pour tourner",
        sizes = listOf(4 to 4, 4 to 3, 2 to 2),
        category = OfficialCategory.FUN,
    ),
    STACK(
        id = "stack",
        label = "Pile de widgets",
        description = "Météo, F1 et agenda qui défilent dans une seule carte ; l'état actif met les siens en tête",
        sizes = listOf(4 to 2, 4 to 3, 2 to 2),
        category = OfficialCategory.TOOLS,
        configurable = true,
    ),
}

/** Pure rules of official widgets (T-74), tested on the JVM. */
object OfficialWidgets {

    private const val PREFIX = "official-"

    fun widgetIdFor(kind: OfficialWidgetKind, random: String = UUID.randomUUID().toString().take(8)): String =
        "$PREFIX${kind.id}-$random"

    /** Kind of an official widget row, or null when [widget] is not one (or of an unknown kind). */
    fun kindOf(widget: WidgetEntity): OfficialWidgetKind? {
        if (widget.type != WidgetType.OFFICIAL) return null
        return kindOfId(widget.widgetId)
    }

    /** Kind of the official widget [widgetId] (`official-<id>-<random>`), or null when it is not one. */
    fun kindOfId(widgetId: String): OfficialWidgetKind? {
        if (!widgetId.startsWith(PREFIX)) return null
        val id = widgetId.removePrefix(PREFIX).substringBeforeLast('-')
        return OfficialWidgetKind.entries.firstOrNull { it.id == id }
    }

    /**
     * Sizes tried for a widget of [kind], in order: without [preferred], [OfficialWidgetKind.sizes];
     * with it (a favorite's stored size, T-73), that size clamped to [grid], then the official sizes
     * smaller than it that fit the grid.
     */
    fun sizes(kind: OfficialWidgetKind, preferred: Pair<Int, Int>?, grid: GridSize): List<Pair<Int, Int>> {
        if (preferred == null) return kind.sizes
        val own = preferred.first.coerceIn(1, grid.columns) to preferred.second.coerceIn(1, grid.rows)
        val smaller = kind.sizes.filter { (w, h) -> w <= grid.columns && h <= grid.rows && w * h < own.first * own.second }
        return (listOf(own) + smaller).distinct()
    }

    /**
     * New widget of [kind] in the first free area of page [pageIndex] that holds one of its
     * [OfficialWidgetKind.sizes] (largest first), around the page's widgets and pinned [apps]
     * (one grid, Q-10); null when none fits.
     */
    fun newWidget(
        kind: OfficialWidgetKind,
        pageIndex: Int,
        existing: List<WidgetEntity>,
        grid: GridSize,
        apps: List<HomeAppEntity> = emptyList(),
        widgetId: String = widgetIdFor(kind),
        preferred: Pair<Int, Int>? = null,
    ): WidgetEntity? {
        val pageId = SystemWidgetPlacement.pageIdFor(pageIndex)
        val occupied = WidgetGrid.resolveHome(
            SystemWidgetPlacement.drawable(existing.filter { it.pageId == pageId }),
            apps.filter { it.page == pageIndex },
            grid,
        ).placed.values
        val spot = sizes(kind, preferred, grid).firstNotNullOfOrNull { (w, h) ->
            if (w > grid.columns || h > grid.rows) null else WidgetGrid.findFreeSpot(w, h, occupied, grid)
        } ?: return null
        return WidgetEntity(
            widgetId = widgetId,
            type = WidgetType.OFFICIAL,
            pageId = pageId,
            x = spot.x.toFloat(),
            y = spot.y.toFloat(),
            width = spot.width,
            height = spot.height,
        )
    }
}
