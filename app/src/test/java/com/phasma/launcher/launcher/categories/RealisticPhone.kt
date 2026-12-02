package com.phasma.launcher.launcher.categories

/**
 * About 100 apps of a realistic phone (T-70 review #70): system apps of a maker, Google apps,
 * well-known apps, apps that declare a category and many that declare none. Third argument:
 * `ApplicationInfo.category` (-1 undefined).
 */
object RealisticPhone {

    private fun a(pkg: String, label: String, category: Int = -1) = CategorizableApp(pkg, label, category)

    val apps: List<CategorizableApp> = listOf(
        // System and maker
        a("com.android.settings", "Paramètres"),
        a("com.android.calculator2", "Calculatrice"),
        a("com.android.deskclock", "Horloge"),
        a("com.android.contacts", "Contacts"),
        a("com.android.dialer", "Téléphone"),
        a("com.android.mms", "Messages"),
        a("com.android.camera2", "Appareil photo"),
        a("com.android.documentsui", "Fichiers"),
        a("com.android.vending", "Play Store"),
        a("com.android.chrome", "Chrome"),
        a("com.android.stk", "Services SIM"),
        a("com.samsung.android.app.notes", "Samsung Notes", 7),
        a("com.samsung.android.calendar", "Agenda Samsung", 7),
        a("com.samsung.android.game.gamehome", "Game Launcher", 0),
        a("com.samsung.android.spay", "Samsung Wallet"),
        a("com.samsung.android.app.tips", "Astuces"),
        a("com.samsung.android.voc", "Samsung Members"),
        a("com.sec.android.gallery3d", "Galerie", 3),
        a("com.sec.android.app.myfiles", "Mes fichiers"),
        a("com.sec.android.app.voicenote", "Enregistreur vocal"),
        // Google
        a("com.google.android.gm", "Gmail", 7),
        a("com.google.android.apps.maps", "Maps", 6),
        a("com.google.android.youtube", "YouTube", 2),
        a("com.google.android.apps.photos", "Photos", 3),
        a("com.google.android.calendar", "Agenda", 7),
        a("com.google.android.keep", "Keep Notes", 7),
        a("com.google.android.apps.docs", "Drive", 7),
        a("com.google.android.apps.fitness", "Fit"),
        a("com.google.android.apps.messaging", "Messages", 4),
        a("com.google.android.apps.wellbeing", "Bien-être numérique"),
        a("com.google.android.apps.translate", "Traduction"),
        a("com.google.android.googlequicksearchbox", "Google"),
        a("com.google.android.apps.walletnfcrel", "Wallet"),
        a("com.google.android.apps.youtube.music", "YouTube Music", 1),
        a("com.google.android.apps.nbu.files", "Files"),
        // Social and messaging
        a("com.whatsapp", "WhatsApp", 4),
        a("com.instagram.android", "Instagram", 4),
        a("com.facebook.katana", "Facebook", 4),
        a("com.facebook.orca", "Messenger", 4),
        a("com.snapchat.android", "Snapchat", 4),
        a("org.telegram.messenger", "Telegram"),
        a("org.thoughtcrime.securesms", "Signal"),
        a("com.discord", "Discord", 4),
        a("com.reddit.frontpage", "Reddit"),
        a("com.linkedin.android", "LinkedIn", 4),
        a("com.pinterest", "Pinterest", 4),
        // Music and video
        a("com.spotify.music", "Spotify", 1),
        a("deezer.android.app", "Deezer"),
        a("com.netflix.mediaclient", "Netflix", 2),
        a("com.disney.disneyplus", "Disney+", 2),
        a("tv.twitch.android.app", "Twitch", 2),
        a("fr.francetv.pluzz", "france.tv"),
        a("com.vlcmobile.vlc", "Lecteur VLC"),
        a("au.com.shiftyjelly.pocketcasts", "Pocket Casts", 1),
        a("fr.radiofrance.app", "Radio France"),
        // Games
        a("com.king.candycrushsaga", "Candy Crush Saga", 0),
        a("com.supercell.clashroyale", "Clash Royale", 0),
        a("com.supercell.brawlstars", "Brawl Stars", 0),
        a("com.mojang.minecraftpe", "Minecraft", 0),
        a("com.chess", "Chess", 0),
        a("com.innersloth.spacemafia", "Among Us"),
        a("com.ubisoft.hungrysharkevolution", "Hungry Shark Evolution"),
        a("com.ubisoft.rabbids", "Rabbids Coding"),
        a("com.nintendo.zara", "Super Mario Run", 0),
        // News and reading
        a("fr.lemonde.android", "Le Monde", 5),
        a("com.lefigaro.android", "Le Figaro"),
        a("fr.liberation.liberation", "Libération"),
        a("com.ouest.france", "Ouest-France", 5),
        a("com.amazon.kindle", "Kindle"),
        // Maps and transport
        a("com.waze", "Waze", 6),
        a("com.sncf.fusion", "SNCF Connect"),
        a("com.citymapper.app.release", "Citymapper", 6),
        a("com.ubercab", "Uber"),
        a("fr.ratp.bonjour", "Bonjour RATP"),
        a("com.blablacar.android", "BlaBlaCar"),
        // Shopping
        a("com.amazon.mshop.android.shopping", "Amazon Shopping"),
        a("fr.leboncoin", "leboncoin"),
        a("fr.vinted", "Vinted"),
        a("com.ebay.mobile", "eBay"),
        a("com.carrefour.fid.android", "Carrefour"),
        a("com.ikea.kompis", "IKEA"),
        // Finance
        a("com.paypal.android.p2pmobile", "PayPal"),
        a("fr.creditagricole.androidapp", "Ma Banque"),
        a("com.boursorama.android.clients", "Boursorama Banque"),
        a("com.revolut.revolut", "Revolut"),
        a("fr.lcl.android.customerarea", "LCL Mes Comptes"),
        a("fr.impots.mobile", "impots.gouv"),
        // Health
        a("com.doctolib.android", "Doctolib"),
        a("fr.ameli.android", "ameli"),
        a("com.strava", "Strava"),
        a("com.myfitnesspal.android", "MyFitnessPal"),
        // Productivity and tools
        a("com.microsoft.office.outlook", "Outlook", 7),
        a("com.microsoft.teams", "Teams", 7),
        a("com.microsoft.office.word", "Word", 7),
        a("com.notion.id", "Notion", 7),
        a("com.todoist", "Todoist", 7),
        a("org.mozilla.firefox", "Firefox"),
        a("com.adobe.reader", "Adobe Acrobat"),
        a("com.duolingo", "Duolingo"),
        a("com.shazam.android", "Shazam", 1),
        a("com.meteofrance.meteo", "Météo-France"),
        a("com.lastpass.lpandroid", "LastPass"),
    )

    /** A small studio with two apps that neither declares nor names a category. */
    val studioFirst = a("com.lunastudio.stellar", "Stellar")
    val studioSecond = a("com.lunastudio.orbit", "Orbit")
}
