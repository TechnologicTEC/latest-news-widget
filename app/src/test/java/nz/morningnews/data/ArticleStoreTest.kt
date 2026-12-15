package nz.morningnews.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ArticleStoreTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun article(topic: String, n: Int, published: Long? = 1_000L * n, sourceUrl: String? = "https://s$n.example") =
        Article(topic, "Story $n", "https://x/$topic/$n", "Src$n", sourceUrl, published, n)

    @Test
    fun `nothing saved yet gives no stories`() {
        assertTrue(ArticleStore(File(tmp.root, "articles.json")).load().isEmpty())
    }

    @Test
    fun `saved stories come back exactly, including missing dates and urls`() {
        val bytes = MemoryBytes()
        val data = mapOf(
            "f1" to listOf(article("f1", 0), article("f1", 1, published = null, sourceUrl = null)),
            "farming" to listOf(article("farming", 0)),
            "empty" to emptyList(),
        )
        ArticleStore(bytes).save(data)
        assertEquals(data, ArticleStore(bytes).load())
    }

    @Test
    fun `saving again replaces the old copy`() {
        val store = ArticleStore(MemoryBytes())
        store.save(mapOf("f1" to listOf(article("f1", 0))))
        store.save(mapOf("lawson" to listOf(article("lawson", 3))))
        assertEquals(mapOf("lawson" to listOf(article("lawson", 3))), store.load())
    }

    @Test
    fun `the real file can be read back`() {
        val file = File(tmp.root, "articles.json")
        ArticleStore(file).save(mapOf("f1" to listOf(article("f1", 0))))
        assertTrue(file.length() > 0)
        assertEquals(mapOf("f1" to listOf(article("f1", 0))), ArticleStore(file).load())
    }

    @Test
    fun `a damaged file gives no stories instead of crashing`() {
        val file = File(tmp.root, "articles.json")
        file.writeText("{ not json")
        assertTrue(ArticleStore(file).load().isEmpty())
    }
}
