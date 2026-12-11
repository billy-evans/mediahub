package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Back navigation must behave like a trail of breadcrumbs, not a browser
 * history: it always steps one page toward Home and never re-walks a loop.
 *
 * The case that matters is a → b → c → b → c, which must collapse to a → b → c
 * so Back gives c, b, a.
 */
class RouteStackTest {

    private fun detail(id: Int, title: String) =
        Route.Detail(mediaType = "movie", tmdbId = id, title = title)

    private fun keys(stack: List<Route>) = stack.map { it.key }

    /** Walks Back the way the shell does, returning the pages in visit order. */
    private fun drain(stack: MutableList<Route>): List<String> {
        val seen = mutableListOf<String>()
        while (stack.isNotEmpty()) {
            seen += stack.removeAt(stack.lastIndex).key
        }
        return seen
    }

    @Test
    fun `a fresh page is appended`() {
        val stack = mutableListOf<Route>()
        stack.pushCollapsing(detail(1, "A"))
        stack.pushCollapsing(detail(2, "B"))
        assertEquals(listOf("detail:movie:1", "detail:movie:2"), keys(stack))
    }

    @Test
    fun `a loop collapses so Back does not repeat pages`() {
        val a = detail(1, "A")
        val b = detail(2, "B")
        val c = detail(3, "C")
        val stack = mutableListOf<Route>()

        // a -> b -> c -> b -> c
        stack.pushCollapsing(a)
        stack.pushCollapsing(b)
        stack.pushCollapsing(c)
        stack.pushCollapsing(b)
        stack.pushCollapsing(c)

        assertEquals(listOf("detail:movie:1", "detail:movie:2", "detail:movie:3"), keys(stack))
        // Back walks c -> b -> a, not c -> b -> c -> b -> a.
        assertEquals(listOf("detail:movie:3", "detail:movie:2", "detail:movie:1"), drain(stack))
    }

    @Test
    fun `revisiting the top page keeps the stack the same size`() {
        val stack = mutableListOf<Route>()
        stack.pushCollapsing(detail(1, "A"))
        stack.pushCollapsing(detail(2, "B"))
        stack.pushCollapsing(detail(2, "B"))
        assertEquals(2, stack.size)
        assertEquals(listOf("detail:movie:1", "detail:movie:2"), keys(stack))
    }

    @Test
    fun `the same title reached by two routes is one page`() {
        val stack = mutableListOf<Route>()
        stack.pushCollapsing(detail(1, "A"))
        stack.pushCollapsing(Route.Sources(mediaType = "movie", tmdbId = 1, title = "A"))
        // Both are about title 1, so returning to the detail view trims the
        // sources page instead of stacking another copy of the title.
        stack.pushCollapsing(detail(1, "A"))
        assertEquals(listOf("detail:movie:1"), keys(stack))
    }

    @Test
    fun `a different season of the same show is its own page`() {
        val stack = mutableListOf<Route>()
        stack.pushCollapsing(Route.SeasonEpisodes(tmdbId = 5, title = "Show", season = 1))
        stack.pushCollapsing(Route.SeasonEpisodes(tmdbId = 5, title = "Show", season = 2))
        assertEquals(2, stack.size)
    }
}
