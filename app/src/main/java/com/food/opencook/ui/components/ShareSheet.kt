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

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.food.opencook.R
import com.food.opencook.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The share sheet of a list (shopping list, meal plan) — the same two first rows as the
 * recipe's: as a chat message, or as a Markdown file for notes apps.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(
    title: String,
    @StringRes markdownDescription: Int,
    onDismiss: () -> Unit,
    onMessage: () -> Unit,
    onMarkdown: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        ShareSheetTitle(title)
        MessageShareRow(onMessage)
        ShareOptionRow(
            icon = Icons.Outlined.Description,
            title = R.string.recipe_export_markdown_title,
            description = markdownDescription,
            onClick = onMarkdown,
        )
        Spacer(Modifier.height(Spacing.lg))
    }
}

@Composable
fun ShareSheetTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    )
}

/** First row of every share sheet: what most people want — a chat message anyone can read. */
@Composable
fun MessageShareRow(onClick: () -> Unit) = ShareOptionRow(
    icon = Icons.AutoMirrored.Outlined.Chat,
    title = R.string.recipe_share_message_title,
    description = R.string.recipe_share_message_desc,
    onClick = onClick,
)

/** One way to share: icon, name, a line on what it is for. */
@Composable
fun ShareOptionRow(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes description: Int,
    onClick: () -> Unit,
) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(description)) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/**
 * "Save as…" for a Markdown text: returns `save(fileName, content)`, which opens the system
 * file picker and writes [content] where the user chose. [onDone] reports success.
 */
@Composable
fun rememberMarkdownSaver(onDone: (Boolean) -> Unit): (fileName: String, content: String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Saveable: the picker is another activity, and the text has to survive the trip.
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        val text = pending
        pending = null
        if (uri == null || text == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(text.toByteArray()) }
                }.isSuccess
            }
            onDone(ok)
        }
    }
    return { fileName, content ->
        pending = content
        launcher.launch(fileName)
    }
}
