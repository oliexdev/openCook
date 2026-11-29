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
package com.food.opencook.ui.recipes

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import com.food.opencook.util.NoteLinks

/**
 * A recipe's notes with their markdown links shown as tappable titles — a tap opens the page,
 * or the app that handles it (YouTube, Instagram, …). See [NoteLinks].
 */
@Composable
internal fun NotesText(notes: String) {
    val uriHandler by rememberUpdatedState(LocalUriHandler.current)
    val linkColor = MaterialTheme.colorScheme.primary
    val annotated = remember(notes, linkColor) {
        val styles = TextLinkStyles(
            SpanStyle(
                color = linkColor,
                fontWeight = FontWeight.Medium,
                textDecoration = TextDecoration.Underline,
            ),
        )
        buildAnnotatedString {
            var from = 0
            NoteLinks.findIn(notes).forEach { link ->
                append(notes.substring(from, link.range.first))
                withLink(
                    // Notes can come from an import: a URL nothing can open must not crash.
                    LinkAnnotation.Url(link.url, styles) { runCatching { uriHandler.openUri(link.url) } },
                ) {
                    append(link.label)
                }
                from = link.range.last + 1
            }
            append(notes.substring(from))
        }
    }
    Text(annotated, style = MaterialTheme.typography.bodyLarge)
}
