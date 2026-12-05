package com.fruitlauncher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * In-app translations. The English text is the key, so untranslated strings simply stay English.
 * [lang] is Compose state: anything that calls [tr] during composition updates when it changes.
 * Hungarian wording follows the iOS 26 Hungarian UI where it exists.
 */
object I18n {
    /** Setting values: "system", "en" or "hu". */
    val choices = listOf("system", "en", "hu")

    var lang by mutableStateOf(resolve("system"))
        private set

    val locale: Locale get() = if (lang == "hu") Locale.forLanguageTag("hu-HU") else Locale.ENGLISH

    fun resolve(setting: String): String = when (setting) {
        "en", "hu" -> setting
        else -> if (Locale.getDefault().language == "hu") "hu" else "en"
    }

    fun apply(setting: String) {
        lang = resolve(setting)
    }

    fun t(en: String, ctx: String? = null): String {
        if (lang != "hu") return en
        if (ctx != null) HU["$ctx|$en"]?.let { return it }
        return HU[en] ?: en
    }

    private val HU = mapOf(
        // ---- general
        "Cancel" to "Mégsem",
        "Done" to "Kész",
        "Search" to "Keresés",
        "Delete" to "Törlés",
        "Remove" to "Eltávolítás",
        "Rename" to "Átnevezés",
        "Off" to "Ki",
        "Auto" to "Auto",
        "Allowed" to "Engedélyezve",
        "Loading…" to "Betöltés…",
        "App" to "App",
        "Apps" to "Appok",
        "Work App" to "Munkahelyi app",
        "App icon" to "App ikonja",
        "Folder" to "Mappa",
        "Reading" to "Olvasás",
        "Shopping" to "Vásárlás",
        "Health" to "Egészség",
        "Badges need notification access. Gyümölcs only counts notifications, nothing leaves your phone." to
            "A jelvényekhez értesítési hozzáférés kell. A Gyümölcs csak megszámolja az értesítéseket, semmi sem hagyja el a telefont.",
        "Widgets" to "Widgetek",
        "Language" to "Nyelv",
        "System" to "Rendszer",

        // ---- home / menus
        "App Library" to "Appkönyvtár",
        "Edit Home Screen" to "Főképernyő szerkesztése",
        "Remove App" to "App eltávolítása",
        "App Info" to "App infó",
        "Edit Widget" to "Widget szerkesztése",
        "Remove Widget" to "Widget eltávolítása",
        "Add Widget" to "Widget hozzáadása",
        "Customize" to "Testreszabás",
        "Edit Wallpaper" to "Háttérkép szerkesztése",
        "Edit Pages" to "Oldalak szerkesztése",
        "Launcher Settings" to "Indító beállításai",
        "Add to Home Screen" to "Hozzáadás a Főképernyőhöz",
        "Remove Folder" to "Mappa eltávolítása",
        "Touch and hold to add widgets" to "Widgetek hozzáadásához tartsa megérintve",
        "Widget unavailable" to "A widget nem érhető el",

        // ---- alerts
        "Remove “%s”?" to "Eltávolítja a következőt: „%s”?",
        "Removing from Home Screen will keep the app in your App Library." to "A Főképernyőről való eltávolítás megtartja az appot az Appkönyvtárban.",
        "Remove from Home Screen" to "Eltávolítás a Főképernyőről",
        "Delete App" to "App törlése",
        "The apps in this folder will stay in your App Library." to "A mappában lévő appok az Appkönyvtárban maradnak.",
        "Remove Widget?" to "Eltávolítja a widgetet?",
        "Removing this widget will not delete any data." to "A widget eltávolítása nem töröl semmilyen adatot.",
        "Delete “%s”?" to "Törli a következőt: „%s”?",
        "Deleting this app will also delete its data." to "Az app törlésével az adatai is törlődnek.",
        "Reset Home Screen?" to "Visszaállítja a Főképernyőt?",
        "Your Home Screen will return to its original layout. Apps stay installed." to "A Főképernyő visszaáll az eredeti elrendezésére. Az appok telepítve maradnak.",
        "Reset Home Screen" to "Főképernyő visszaállítása",

        // ---- Spotlight
        "Suggestions" to "Javaslatok",
        "Top Hit" to "Legjobb találat",
        "Search Web for “%s”" to "Keresés a weben: „%s”",
        "Search in Play Store" to "Keresés a Play Áruházban",

        // ---- App Library categories
        "Recently Added" to "Nemrég hozzáadott",
        "Social" to "Közösségi",
        "Entertainment" to "Szórakozás",
        "Creativity" to "Kreativitás",
        "Productivity & Finance" to "Hatékonyság, pénzügy",
        "Productivity" to "Hatékonyság",
        "Information & Reading" to "Információ és olvasás",
        "Travel" to "Utazás",
        "Games" to "Játékok",
        "Health & Fitness" to "Egészség és fitnesz",
        "Shopping & Food" to "Vásárlás és étel",
        "Utilities" to "Segédprogramok",
        "Education" to "Oktatás",
        "Other" to "Egyéb",

        // ---- widgets
        "Weather" to "Időjárás",
        "Calendar" to "Naptár",
        "Clock" to "Óra",
        "Batteries" to "Akkumulátorok",
        "Siri Suggestions" to "Siri-javaslatok",
        "App Suggestions" to "Appjavaslatok",
        "Up Next" to "Következő",
        "City" to "Város",
        "Forecast" to "Napi előrejelzés",
        "Status" to "Állapot",
        "Search Widgets" to "Widgetek keresése",
        "Apps you are likely to open next, based on how you use your phone." to "Azok az appok, amelyeket a telefonhasználata alapján valószínűleg legközelebb megnyit.",
        "See your upcoming events at a glance." to "Egy pillantással láthatja a közelgő eseményeket.",
        "See your upcoming events and today's date." to "Láthatja a közelgő eseményeket és a mai dátumot.",
        "See the current time." to "Láthatja a pontos időt.",
        "See the current conditions and forecast for your location." to "Láthatja a tartózkodási helye aktuális időjárását és előrejelzését.",
        "Check the battery level of your phone." to "Ellenőrizheti a telefon akkumulátorának töltöttségét.",
        "All-day" to "Egész nap",
        "No more events today" to "Ma nincs több esemény",
        "No Events Today" to "Ma nincs esemény",
        "Tap to show your events" to "Koppintson az események megjelenítéséhez",
        "Tap to show events" to "Koppintson az eseményekhez",
        "Tap to allow location access" to "Koppintson a helyhozzáférés engedélyezéséhez",
        "My Location" to "Saját hely",
        "H:%s° L:%s°" to "Max: %s° Min: %s°",

        // ---- weather conditions
        "Sunny" to "Napos",
        "weather|Clear" to "Derült",
        "Mostly Clear" to "Többnyire derült",
        "Partly Cloudy" to "Részben felhős",
        "Cloudy" to "Felhős",
        "Foggy" to "Ködös",
        "Drizzle" to "Szitálás",
        "Rain" to "Eső",
        "Heavy Rain" to "Heves eső",
        "Snow" to "Havazás",
        "Showers" to "Záporok",
        "Snow Showers" to "Hózáporok",
        "Thunderstorms" to "Zivatarok",

        // ---- Customize (icon styles) and appearance
        "Default" to "Alap",
        "Clear" to "Színtelen",
        "Tinted" to "Színezett",
        "glass|Clear" to "Átlátszó",
        "Large Icons" to "Nagy ikonok",
        "Columns" to "Oszlopok",
        "Rows" to "Sorok",
        "Icons keep their place; anything outside a smaller grid moves to a free spot." to "Az ikonok a helyükön maradnak; ami egy kisebb rácsból kilóg, szabad helyre kerül.",
        "Hides app names" to "Elrejti az appok nevét",

        // ---- wallpaper chooser
        "Pair" to "Pár",
        "Color" to "Szín",
        "Gradient" to "Átmenet",
        "Photo" to "Fotó",
        "Blur" to "Elmosás",
        "Wallpaper" to "Háttérkép",
        "Wallpaper Zoom" to "Háttérkép nagyítása",
        "How much the system enlarges the wallpaper on the Home Screen and lock screen. Match it so the glass and blur line up with the wallpaper behind them." to
            "Mennyire nagyítja a rendszer a háttérképet a Főképernyőn és a zárolási képernyőn. Állítsa be úgy, hogy az üveg és az elmosás illeszkedjen a mögöttük lévő háttérképhez.",
        "Allow Wallpaper Access" to "Háttérkép-hozzáférés engedélyezése",
        "Lets the glass and the blur use your system wallpaper. Android only allows reading it with All files access; nothing else is read." to
            "Így az üveg és az elmosás a rendszer háttérképét használhatja. Az Android csak a „Hozzáférés minden fájlhoz” engedéllyel engedi beolvasni; más fájlt az indító nem olvas.",

        // ---- Launcher Settings
        "Set as Default Home App" to "Beállítás alapértelmezett kezdőappként",
        "Make Gyümölcs open when you press Home." to "A Kezdőlap gomb megnyomásakor a Gyümölcs nyíljon meg.",
        "Appearance" to "Megjelenés",
        "Icons & Widgets" to "Ikonok és widgetek",
        "Liquid Glass" to "Liquid Glass",
        "Motion Highlights" to "Mozgási fények",
        "Light moves across glass as you tilt the phone" to "A fény végigfut az üvegen, ahogy dönti a telefont",
        "Reduce Transparency" to "Átlátszóság csökkentése",
        "Dim Wallpaper" to "Háttérkép sötétítése",
        "Adjust how transparent glass looks on the dock, folders, menus and widgets." to "Beállíthatja, mennyire legyen átlátszó az üveg a Dockon, a mappákon, a menükön és a widgeteken.",
        "Reduce Transparency is on, so glass is drawn solid. Moving the slider turns it off." to "Az Átlátszóság csökkentése be van kapcsolva, ezért az üveg nem átlátszó. A csúszka mozgatása kikapcsolja.",
        "Reduce Transparency is on. Moving the slider turns it off." to "Az Átlátszóság csökkentése be van kapcsolva. A csúszka mozgatása kikapcsolja.",
        "Home Screen" to "Főképernyő",
        "Show Search Button" to "Keresés gomb megjelenítése",
        "Replaces the page dots above the dock" to "Az oldaljelző pöttyök helyén, a Dock felett",
        "Swipe Down for Notifications" to "Lehúzás: értesítések",
        "Otherwise swiping down opens Search" to "Különben a lehúzás a Keresést nyitja meg",
        "Today View" to "Mai nézet",
        "Widgets page left of the first Home Screen page" to "Widgetoldal az első Főképernyő-oldaltól balra",
        "Notification Badges" to "Értesítési jelvények",
        "Show on Home Screen" to "Megjelenítés a Főképernyőn",
        "Show in App Library" to "Megjelenítés az Appkönyvtárban",
        "Allow Notification Access" to "Értesítési hozzáférés engedélyezése",
        "Newly Downloaded Apps" to "Újonnan letöltött appok",
        "App Library Only" to "Csak Appkönyvtár",
        "Location for Weather" to "Hely az időjáráshoz",
        "Calendar Events" to "Naptáresemények",
        "Reset Home Screen Layout" to "Főképernyő elrendezésének visszaállítása",
        "Gyümölcs 1.0 · Liquid Glass home screen for Android" to "Gyümölcs 1.0 · Liquid Glass főképernyő Androidra",
    )
}

/** Translate a UI string (English text is the key). [ctx] separates identical English words. */
fun tr(en: String, ctx: String? = null): String = I18n.t(en, ctx)

/** Translate a format string, then fill in the arguments. */
fun trf(en: String, vararg args: Any?): String = I18n.t(en).format(I18n.locale, *args)
