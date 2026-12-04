package com.fruitlauncher.data

import android.content.pm.ApplicationInfo

/** Maps Android app categories (plus package-name heuristics) onto App Library folders. */
object Categories {
    const val SOCIAL = "Social"
    const val ENTERTAINMENT = "Entertainment"
    const val CREATIVITY = "Creativity"
    const val PRODUCTIVITY = "Productivity & Finance"
    const val INFO = "Information & Reading"
    const val TRAVEL = "Travel"
    const val GAMES = "Games"
    const val HEALTH = "Health & Fitness"
    const val SHOPPING = "Shopping & Food"
    const val UTILITIES = "Utilities"
    const val EDUCATION = "Education"
    const val OTHER = "Other"

    private val keywords = listOf(
        SOCIAL to listOf("whatsapp", "telegram", "signal", "messenger", "facebook", "instagram", "twitter", "x.android", "tiktok", "musically", "snapchat", "discord", "reddit", "linkedin", "threads", "viber", "wechat", "mastodon", "bluesky", "messaging", "mms", "dialer", "contacts", "skype", "teams", "slack", "zoom"),
        ENTERTAINMENT to listOf("youtube", "netflix", "spotify", "music", "video", "twitch", "primevideo", "disney", "hbo", "max", "player", "podcast", "audible", "deezer", "tidal", "soundcloud", "plex", "vlc", "tv"),
        CREATIVITY to listOf("photo", "camera", "gallery", "lightroom", "snapseed", "canva", "picsart", "capcut", "editor", "draw", "sketch", "adobe", "studio"),
        PRODUCTIVITY to listOf("bank", "pay", "wallet", "finance", "money", "revolut", "wise", "paypal", "crypto", "otp", "office", "docs", "sheets", "drive", "notion", "todo", "tasks", "calendar", "mail", "gmail", "outlook", "keep", "notes", "evernote", "dropbox", "onedrive", "authenticator", "scan", "pdf"),
        INFO to listOf("news", "reader", "kindle", "book", "wiki", "weather", "medium", "feedly", "flipboard", "bbc", "cnn"),
        TRAVEL to listOf("maps", "uber", "lyft", "bolt", "airbnb", "booking", "trip", "flight", "airline", "transit", "waze", "citymapper", "navigation", "train", "rail"),
        HEALTH to listOf("fit", "health", "strava", "runtastic", "running", "workout", "step", "sleep", "meditation", "calm", "headspace", "nike", "garmin", "samsung.android.app.shealth", "period", "flo"),
        SHOPPING to listOf("shop", "amazon", "ebay", "aliexpress", "temu", "shein", "etsy", "food", "eat", "deliver", "wolt", "glovo", "doordash", "ubereats", "foodpanda", "starbucks", "mcdonald", "ikea", "lidl", "tesco", "zalando", "vinted"),
        EDUCATION to listOf("duolingo", "learn", "edu", "school", "course", "coursera", "udemy", "quizlet", "anki", "khan"),
        UTILITIES to listOf("settings", "clock", "calculator", "files", "filemanager", "documentsui", "launcher", "vending", "browser", "chrome", "firefox", "brave", "opera", "vpn", "recorder", "compass", "flashlight", "torch", "assistant", "googlequicksearchbox", "translate", "lens", "store", "phone", "security", "cleaner", "backup", "remote", "home"),
    )

    fun of(ai: ApplicationInfo): String {
        val fromSystem = when (ai.category) {
            ApplicationInfo.CATEGORY_GAME -> GAMES
            ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> ENTERTAINMENT
            ApplicationInfo.CATEGORY_IMAGE -> CREATIVITY
            ApplicationInfo.CATEGORY_SOCIAL -> SOCIAL
            ApplicationInfo.CATEGORY_NEWS -> INFO
            ApplicationInfo.CATEGORY_MAPS -> TRAVEL
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> PRODUCTIVITY
            ApplicationInfo.CATEGORY_ACCESSIBILITY -> UTILITIES
            else -> null
        }
        if (fromSystem != null) return fromSystem
        val pkg = ai.packageName.lowercase()
        for ((cat, words) in keywords) if (words.any { pkg.contains(it) }) return cat
        @Suppress("DEPRECATION")
        if (ai.flags and ApplicationInfo.FLAG_IS_GAME != 0) return GAMES
        if (ai.flags and ApplicationInfo.FLAG_SYSTEM != 0) return UTILITIES
        return OTHER
    }
}
