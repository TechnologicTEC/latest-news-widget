package nz.morningnews.data

import org.json.JSONArray
import org.json.JSONObject

/** Turns topics and articles into JSON text and back, using the built-in org.json. */
object Json {

    fun topicsToString(topics: List<Topic>): String =
        JSONArray().apply {
            topics.forEach { t ->
                put(
                    JSONObject()
                        .put("id", t.id)
                        .put("name", t.name)
                        .put("query", t.query)
                        .put("region", t.region.name)
                        .put("color", t.colorIndex),
                )
            }
        }.toString()

    fun topicsFromString(text: String): List<Topic> {
        val arr = JSONArray(text)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Topic(
                id = o.getString("id"),
                name = o.getString("name"),
                query = o.getString("query"),
                region = Region.entries.firstOrNull { it.name == o.optString("region") } ?: Region.NZ,
                colorIndex = o.optInt("color", 0),
            )
        }
    }

    fun articleToJson(a: Article): JSONObject =
        JSONObject()
            .put("title", a.title)
            .put("link", a.link)
            .put("source", a.source)
            .put("sourceUrl", a.sourceUrl ?: JSONObject.NULL)
            .put("publishedAt", a.publishedAt ?: JSONObject.NULL)
            .put("rank", a.feedRank)

    fun articleFromJson(topicId: String, o: JSONObject): Article =
        Article(
            topicId = topicId,
            title = o.getString("title"),
            link = o.getString("link"),
            source = o.optString("source", ""),
            sourceUrl = if (o.isNull("sourceUrl")) null else o.getString("sourceUrl"),
            publishedAt = if (o.isNull("publishedAt")) null else o.getLong("publishedAt"),
            feedRank = o.optInt("rank", 0),
        )

    fun channelsToString(channels: List<Channel>): String =
        JSONArray().apply {
            channels.forEach { c ->
                put(JSONObject().put("id", c.id).put("name", c.name).put("handle", c.handle ?: JSONObject.NULL))
            }
        }.toString()

    fun channelsFromString(text: String): List<Channel> {
        val arr = JSONArray(text)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Channel(
                id = o.getString("id"),
                name = o.getString("name"),
                handle = if (o.isNull("handle")) null else o.optString("handle").ifEmpty { null },
            )
        }
    }

    fun videoToJson(v: Video): JSONObject =
        JSONObject()
            .put("id", v.videoId)
            .put("title", v.title)
            .put("channel", v.channelName)
            .put("publishedAt", v.publishedAt ?: JSONObject.NULL)
            .put("views", v.views ?: JSONObject.NULL)
            .put("rank", v.feedRank)

    fun videoFromJson(channelId: String, o: JSONObject): Video =
        Video(
            channelId = channelId,
            videoId = o.getString("id"),
            title = o.getString("title"),
            channelName = o.optString("channel", ""),
            publishedAt = if (o.isNull("publishedAt")) null else o.getLong("publishedAt"),
            views = if (o.isNull("views")) null else o.getLong("views"),
            feedRank = o.optInt("rank", 0),
        )
}
