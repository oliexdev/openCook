/*
 *  openCook
 *  Copyright (C) 2026 olie.xdev <olie.xdeveloper@googlemail.com>
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.food.opencook

import com.food.opencook.util.NoteLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** GitHub #46: markdown links in a recipe's notes. */
class NoteLinksTest {

    private fun links(text: String) = NoteLinks.findIn(text).map { it.label to it.url }

    @Test
    fun `finds video links among the text`() {
        val text = "Watch [Dough](https://www.youtube.com/watch?v=a_b-1&t=30s),\n" +
            "[Sauce](https://www.tiktok.com/@cook/video/1) and [Plating](HTTPS://www.instagram.com/reel/x/)."
        assertEquals(
            listOf(
                "Dough" to "https://www.youtube.com/watch?v=a_b-1&t=30s",
                "Sauce" to "https://www.tiktok.com/@cook/video/1",
                "Plating" to "HTTPS://www.instagram.com/reel/x/",
            ),
            links(text),
        )
    }

    @Test
    fun `the range covers exactly the markdown`() {
        val text = "a [b](https://c.de) d"
        assertEquals("[b](https://c.de)", text.substring(NoteLinks.findIn(text).single().range))
    }

    @Test
    fun `balanced parentheses belong to the address`() {
        assertEquals(
            listOf("Curry" to "https://en.wikipedia.org/wiki/Curry_(dish)"),
            links("(see [Curry](https://en.wikipedia.org/wiki/Curry_(dish)))"),
        )
    }

    @Test
    fun `only http and https become links`() {
        listOf("javascript:alert(1)", "intent://x", "file:///sdcard/x", "tel:123", "www.example.org", "").forEach {
            assertTrue(it, links("[x]($it)").isEmpty())
        }
    }

    @Test
    fun `incomplete markdown stays text`() {
        listOf(
            "plain", "[x]", "[x] (https://a.de)", "[x](https://a.de", "[](https://a.de)", "[ ](https://a.de)",
            "[x](https://)", "[x\ny](https://a.de)", "![x](https://a.de/x.jpg)",
        ).forEach { assertTrue(it, links(it).isEmpty()) }
    }

    @Test
    fun `a very long address is handled`() {
        val url = "https://a.de/" + "x(y)".repeat(500)
        assertEquals(listOf("x" to url), links("[x]($url)"))
        assertTrue(links("[x]($url").isEmpty())
    }
}
