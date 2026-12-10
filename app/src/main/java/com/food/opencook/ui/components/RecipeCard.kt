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

package com.food.opencook.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.food.opencook.ui.theme.Spacing

/** How a [RecipeCard] arranges photo and text. */
enum class RecipeCardStyle {
    /** Full-width photo of `imageHeight` above the text — the default card. */
    PHOTO,

    /** Smaller photo for a dense grid; the title gets two lines, as the tile is narrow. */
    COMPACT,

    /** Thumbnail beside the text, one recipe per row. */
    ROW,
}

private const val COMPACT_IMAGE_HEIGHT = 105
private val ROW_THUMBNAIL = 72.dp

/**
 * Photo-forward recipe card: large image (with a warm placeholder + heart overlay when
 * liked), title and a meta line. [imageModel] is a Coil model (File / URL) or null.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecipeCard(
    title: String,
    subtitle: String?,
    imageModel: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    liked: Boolean = false,
    /** Photo height for [RecipeCardStyle.PHOTO]; the other styles size their own. */
    imageHeight: Int = 150,
    /** Override the card's ground — used to lift one card out of an otherwise uniform list. */
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    /** Optional outline, for the same purpose. */
    border: BorderStroke? = null,
    /** Long-press — the recipe list uses it to start selecting. */
    onLongClick: (() -> Unit)? = null,
    /** Selection mode: null = off, otherwise whether this card is picked. */
    selected: Boolean? = null,
    style: RecipeCardStyle = RecipeCardStyle.PHOTO,
) {
    val shape = CardDefaults.shape
    val content: @Composable () -> Unit = {
        CardContent(title, subtitle, imageModel, liked, imageHeight, selected, style)
    }
    val colors = CardDefaults.cardColors(containerColor = containerColor)
    // A picked card is outlined in the primary colour, so the selection reads at a glance
    // even where the check mark sits on a busy photo.
    val outline = if (selected == true) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else border
    if (onLongClick == null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, border = outline) {
            content()
        }
    } else {
        // Card(onClick) has no long-press, so the click moves onto the modifier.
        Card(
            modifier = modifier
                .fillMaxWidth()
                .clip(shape)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
            shape = shape,
            colors = colors,
            border = outline,
        ) {
            content()
        }
    }
}

@Composable
private fun CardContent(
    title: String,
    subtitle: String?,
    imageModel: Any?,
    liked: Boolean,
    imageHeight: Int,
    selected: Boolean?,
    style: RecipeCardStyle,
) {
    when (style) {
        RecipeCardStyle.ROW -> Row(verticalAlignment = Alignment.CenterVertically) {
            CardImage(imageModel, liked, selected = null, Modifier.size(ROW_THUMBNAIL), smallBadge = true)
            CardText(title, subtitle, Modifier.weight(1f), titleLines = 2)
            if (selected != null) SelectionMark(selected)
        }
        RecipeCardStyle.COMPACT -> Column {
            CardImage(imageModel, liked, selected, Modifier.fillMaxWidth().height(COMPACT_IMAGE_HEIGHT.dp))
            // Always two lines, so the tiles of a grid row end at the same height.
            CardText(title, subtitle, titleLines = 2, titleStyle = MaterialTheme.typography.titleSmall, minTitleLines = 2)
        }
        RecipeCardStyle.PHOTO -> Column {
            CardImage(imageModel, liked, selected, Modifier.fillMaxWidth().height(imageHeight.dp))
            CardText(title, subtitle)
        }
    }
}

@Composable
private fun CardImage(
    imageModel: Any?,
    liked: Boolean,
    selected: Boolean?,
    modifier: Modifier,
    smallBadge: Boolean = false,
) {
    Box(modifier) {
        if (imageModel != null) {
            AsyncImage(
                model = imageModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Restaurant,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        if (liked) LikedBadge(Modifier.align(Alignment.TopStart), small = smallBadge)
        if (selected != null) SelectionMark(selected, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun CardText(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    titleLines: Int = 1,
    minTitleLines: Int = 1,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
) {
    Column(modifier.padding(Spacing.md)) {
        Text(
            title,
            style = titleStyle,
            maxLines = titleLines,
            minLines = minTitleLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Check mark in the photo's corner while selecting: filled when picked, an empty ring
 *  otherwise — so every card shows it can be picked, not only the ones that are. */
@Composable
private fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.padding(Spacing.sm),
    ) {
        Icon(
            if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
        )
    }
}
