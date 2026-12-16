package nz.morningnews.data

/** Which Google News edition a topic is searched in. */
enum class Region(val label: String, val hl: String, val gl: String, val ceid: String) {
    NZ("New Zealand", "en-NZ", "NZ", "NZ:en"),
    US("USA", "en-US", "US", "US:en"),
    UK("UK", "en-GB", "GB", "GB:en"),
    AU("Australia", "en-AU", "AU", "AU:en"),
}

/**
 * A topic the reader follows.
 * [name] is what the reader sees ("Formula 1"); [query] is what is searched
 * for (Google News operators allowed: quotes, OR, -word).
 * [colorIndex] picks the topic's colour from the fixed palette.
 */
data class Topic(
    val id: String,
    val name: String,
    val query: String,
    val region: Region = Region.NZ,
    val colorIndex: Int = 0,
)

/** One headline as stored and shown. [feedRank] is its position in the source feed (0 = top). */
data class Article(
    val topicId: String,
    val title: String,
    val link: String,
    val source: String,
    val sourceUrl: String?,
    val publishedAt: Long?,
    val feedRank: Int,
)

/** The topics the app starts with, tuned against real Google News results. */
object StarterTopics {
    val all = listOf(
        Topic("f1", "Formula 1", "\"Formula 1\" OR F1", Region.NZ, 0),
        Topic("lawson", "Liam Lawson", "\"Liam Lawson\"", Region.NZ, 1),
        Topic("nzpol", "NZ politics", "NZ politics", Region.NZ, 2),
        Topic("uspol", "US politics", "\"US politics\" OR Congress OR \"White House\"", Region.US, 3),
        Topic("farming", "Farming", "farming OR farmers OR dairy OR agriculture", Region.NZ, 4),
        Topic(
            "health", "Natural health",
            "\"natural health\" OR \"natural remedies\" OR \"gut health\" OR \"herbal remedies\" OR supplements",
            Region.NZ, 5,
        ),
    )
}

/**
 * A YouTube channel the reader watches. [id] is YouTube's channel id ("UC" +
 * 22 characters); [handle] is its "@name", when known, to show in Settings.
 */
data class Channel(val id: String, val name: String, val handle: String? = null)

/**
 * One video as stored and shown. [views] is YouTube's view count when fetched;
 * [feedRank] is its position in the channel's feed (0 = newest).
 */
data class Video(
    val channelId: String,
    val videoId: String,
    val title: String,
    val channelName: String,
    val publishedAt: Long?,
    val views: Long?,
    val feedRank: Int,
) {
    /** Opens in the YouTube app when it's installed, otherwise in the browser. */
    val link: String get() = "https://www.youtube.com/watch?v=$videoId"
}

/** The channels the reader watches, found on YouTube on 16 December 2026. They can be changed in Settings. */
object StarterChannels {
    val all = listOf(
        Channel("UCO9GUoLUa4bzb41vcrzX8BA", "Mark's Cosmic Adventures", "@MarksCosmicAdventures"),
        Channel("UCsoVZ8kP_AiWaI6P0WFwlDQ", "FORMULA NATION", "@FORMULA.NATION"),
        Channel("UC3sE-OIzExkhKVJK35YL_0A", "Rich Does Politics", "@RichDoesPolitics"),
        Channel("UCwGU9v8IXLangFRsJRK_3lw", "The Ground Effect F1", "@TheGroundEffectF1"),
        Channel("UCU56G7ZKkB7xkua6EhMz5dg", "Visa Cash App RB F1 Team", "@VisaCashAppRB"),
        Channel("UCKXm93J-6YEUEBs8WlLagrA", "LawVS", "@LawVS"),
        // Sky News Australia, renamed News24.
        Channel("UCO0akufu9MOzyz3nvGIXAAw", "News24", "@news24"),
        Channel("UCB_qr75-ydFVKSF9Dmo6izg", "FORMULA 1", "@Formula1"),
        Channel("UCL7CET6UI4bqIyliKEfruLA", "Englishman In NY", "@Englishman-In-NewYork"),
        Channel("UCmk6ZFMy1CT80orXca4tKew", "The Financial Express", "@FinancialExpress"),
        Channel("UCxkBlK_PMsW2SROFPNHnoUQ", "RJ Talks", "@RJTalksTV"),
        Channel("UCwMkOYmbbt_7NCb_jpmdXsQ", "Doug In Exile", "@douginexile"),
        Channel("UCWM3hAGXUIgqsdEkTeUxATA", "MattMorseTV", "@MattMorseTV"),
        Channel("UC7qUL2EsTHpNcgsz7woW9Iw", "Promethean Updates", "@PrometheanAction"),
    )
}
