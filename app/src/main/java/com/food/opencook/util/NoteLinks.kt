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
package com.food.opencook.util

/** Markdown links — `[Video](https://youtu.be/…)` — in a recipe's notes. */
object NoteLinks {

    /** One link: where its markdown sits in the text, and what it shows and opens. */
    data class Link(val range: IntRange, val label: String, val url: String)

    // http(s) only, like SourceLink. The address may hold one level of balanced parentheses
    // ("/wiki/Curry_(dish)"). "![…](…)" is an image, not a link. Possessive quantifiers keep
    // a long or unclosed address from backtracking.
    private val LINK = Regex(
        """(?<!!)\[([^\[\]\r\n]++)\]\((https?://[^\s()]*+(?:\([^\s()]*+\)[^\s()]*+)*+)\)""",
        RegexOption.IGNORE_CASE,
    )

    /** The links in [text], in order. Anything that isn't a complete web link stays plain text. */
    fun findIn(text: String): List<Link> = LINK.findAll(text).mapNotNull { match ->
        val label = match.groupValues[1].trim()
        val url = match.groupValues[2]
        Link(match.range, label, url).takeIf { label.isNotEmpty() && SourceLink.isWebUrl(url) }
    }.toList()
}
