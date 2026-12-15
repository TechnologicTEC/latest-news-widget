package nz.morningnews.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopicEditorTest {

    private val starters = StarterTopics.all

    @Test
    fun `a new topic goes last with the next free colour`() {
        val list = TopicEditor.add(starters, "  Rugby ", "", Region.NZ)
        val rugby = list.last()
        assertEquals(7, list.size)
        assertEquals("rugby", rugby.id)
        assertEquals("Rugby", rugby.name)
        assertEquals("Rugby", rugby.query)
        assertEquals(6, rugby.colorIndex)
    }

    @Test
    fun `a removed topic's colour is reused`() {
        val list = TopicEditor.add(TopicEditor.remove(starters, "lawson"), "Cricket", "cricket -IPL", Region.UK)
        assertEquals(1, list.last().colorIndex)
        assertEquals("cricket -IPL", list.last().query)
        assertEquals(Region.UK, list.last().region)
    }

    @Test
    fun `ids stay unique`() {
        assertEquals("formula-1", TopicEditor.newId("Formula 1!", emptySet()))
        assertEquals("f1-3", TopicEditor.newId("F1", setOf("f1", "f1-2")))
        assertEquals("topic", TopicEditor.newId("???", emptySet()))
    }

    @Test
    fun `editing keeps the id and colour`() {
        val list = TopicEditor.update(starters, "uspol", "US news", "", Region.US)
        val t = list.first { it.id == "uspol" }
        assertEquals("US news", t.name)
        assertEquals("US news", t.query)
        assertEquals(3, t.colorIndex)
        assertEquals(starters.map { it.id }, list.map { it.id })
    }

    @Test
    fun `only a new search or region needs a fetch`() {
        val f1 = starters.first()
        assertTrue(TopicEditor.needsFetch(null, f1))
        assertFalse(TopicEditor.needsFetch(f1, f1.copy(name = "F1")))
        assertTrue(TopicEditor.needsFetch(f1, f1.copy(query = "F1")))
        assertTrue(TopicEditor.needsFetch(f1, f1.copy(region = Region.UK)))
    }

    @Test
    fun `stops at eight topics`() {
        var list = starters
        list = TopicEditor.add(list, "Seven", "", Region.NZ)
        assertTrue(TopicEditor.canAdd(list))
        list = TopicEditor.add(list, "Eight", "", Region.NZ)
        assertFalse(TopicEditor.canAdd(list))
        assertEquals((0 until 8).toList(), list.map { it.colorIndex }.sorted())
    }
}
