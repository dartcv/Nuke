package me.dartcv.nuke.feature.message

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageMenuTest {
    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(menu.results)
    private val tapped = ArrayList<Long>()

    private fun install(install: FeatureScope.() -> Unit) = scope.install(object : FeatureEntry {
        override fun FeatureScope.install() = install()
    })

    @Test fun anItemStandsWithTheMessagesItFits() {
        install { addToMessageMenu(TITLE, "copy", { it.type == 34 }) { tapped += it.id } }
        assertEquals(listOf(100, 102), menu.open(scope, TableMessage(field_type = 1)))
        assertEquals(listOf(100, 102, TITLE), menu.open(scope, TableMessage(field_type = 34, field_msgId = 5)))
        menu.tap(scope, 100)
        assertEquals("an item of WeChat", emptyList<Long>(), tapped)
        menu.open(scope, TableMessage(field_type = 34, field_msgId = 6))
        menu.tap(scope, TITLE)
        assertEquals(listOf(6L), tapped)
    }

    @Test fun eachFeatureHearsOfItsOwnItem() {
        install {
            addToMessageMenu(TITLE, "copy", { true }) { tapped += 1 }
            addToMessageMenu(TITLE + 1, "copy", { true }) { tapped += 2 }
        }
        menu.open(scope, TableMessage())
        menu.tap(scope, TITLE + 1)
        assertEquals(listOf(2L), tapped)
    }

    @Test fun aLateChangeSeesWhatOthersAdded() {
        val seen = ArrayList<Int>()
        install {
            onMessageMenu(priority = 90) { menu, _, _ ->
                seen += menu.size()
                menu.removeItem(102)
            }
            addToMessageMenu(TITLE, "copy", { true }) { }
        }
        assertEquals(listOf(100, TITLE), menu.open(scope, TableMessage()))
        assertEquals(listOf(3), seen)
    }

    private companion object {
        const val TITLE = 0x79010001
    }
}
