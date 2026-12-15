package nz.morningnews.data

/** Adding, changing and removing topics. Plain functions on the topic list, so they're easy to test. */
object TopicEditor {

    /** The palette has 8 colours, and fetching more than this many topics gets slow. */
    const val MAX_TOPICS = 8
    private const val PALETTE_SIZE = 8

    /** Search words default to the topic's name, so a beginner only needs to type a name. */
    fun queryFor(name: String, query: String): String = query.trim().ifEmpty { name.trim() }

    fun canAdd(topics: List<Topic>) = topics.size < MAX_TOPICS

    /** Adds a topic at the end, with a new id and the first colour no other topic is using. */
    fun add(topics: List<Topic>, name: String, query: String, region: Region): List<Topic> {
        require(name.isNotBlank()) { "A topic needs a name" }
        require(canAdd(topics)) { "At most $MAX_TOPICS topics" }
        val topic = Topic(
            id = newId(name, topics.map { it.id }.toSet()),
            name = name.trim(),
            query = queryFor(name, query),
            region = region,
            colorIndex = nextColor(topics),
        )
        return topics + topic
    }

    fun update(topics: List<Topic>, id: String, name: String, query: String, region: Region): List<Topic> {
        require(name.isNotBlank()) { "A topic needs a name" }
        return topics.map {
            if (it.id == id) it.copy(name = name.trim(), query = queryFor(name, query), region = region) else it
        }
    }

    fun remove(topics: List<Topic>, id: String): List<Topic> = topics.filterNot { it.id == id }

    /** True when the change means the topic's stories must be fetched again. */
    fun needsFetch(before: Topic?, after: Topic): Boolean =
        before == null || before.query != after.query || before.region != after.region

    fun nextColor(topics: List<Topic>): Int {
        val used = topics.map { it.colorIndex }.toSet()
        return (0 until PALETTE_SIZE).firstOrNull { it !in used } ?: (topics.size % PALETTE_SIZE)
    }

    /** "Rugby league" → "rugby-league" (or "rugby-league-2" if that's taken). */
    fun newId(name: String, taken: Set<String>): String {
        val base = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(24).ifEmpty { "topic" }
        if (base !in taken) return base
        var n = 2
        while ("$base-$n" in taken) n++
        return "$base-$n"
    }
}
