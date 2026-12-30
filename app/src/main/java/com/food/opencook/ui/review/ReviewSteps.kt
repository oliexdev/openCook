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

package com.food.opencook.ui.review

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.compose.rememberAsyncImagePainter
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import com.food.opencook.data.local.entity.IngredientHeading
import sh.calvin.reorderable.DragGestureDetector
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import com.food.opencook.R
import com.food.opencook.util.MealTypes
import com.food.opencook.util.SourceLink
import com.food.opencook.util.PastedList
import com.food.opencook.util.RecipeCategories
import com.food.opencook.ui.theme.Spacing
import kotlin.math.roundToInt

/* ------------------------------------------------------------------------- */
/* Step 1 — Bild & Basics                                                     */
/* ------------------------------------------------------------------------- */

@Composable
fun BasicsStep(
    recipe: EditableRecipe,
    viewModel: ReviewViewModel,
    index: Int,
    onTakePhoto: () -> Unit,
) {
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) viewModel.attachImage(index, uri) }

    StepScroll {
        ImageHero(
            recipe = recipe,
            viewModel = viewModel,
            index = index,
            onTakePhoto = onTakePhoto,
            onPickGallery = {
                galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
        )
        Spacer(Modifier.height(Spacing.lg))

        WizardTextField(
            label = stringResource(R.string.review_name),
            value = recipe.name,
            onValueChange = { v -> viewModel.updateRecipe(index) { it.copy(name = v) } },
        )
        Spacer(Modifier.height(Spacing.md))

        ServingsStepper(
            servings = recipe.servings,
            onChange = { v -> viewModel.updateRecipe(index) { it.copy(servings = v) } },
        )
        Spacer(Modifier.height(Spacing.md))

        CategoryChips(
            current = recipe.category,
            onPick = { v -> viewModel.updateRecipe(index) { it.copy(category = v) } },
        )
        Spacer(Modifier.height(Spacing.md))

        MealTypeChips(
            selected = recipe.mealTypes,
            onToggle = { key ->
                viewModel.updateRecipe(index) {
                    it.copy(
                        mealTypes = if (key in it.mealTypes) it.mealTypes - key else it.mealTypes + key,
                    )
                }
            },
        )
        Spacer(Modifier.height(Spacing.md))

        val cookbooks by viewModel.cookbooks.collectAsStateWithLifecycle()
        CookbookField(
            value = recipe.cookbook,
            cookbooks = cookbooks,
            onValueChange = { v -> viewModel.updateRecipe(index) { it.copy(cookbook = v) } },
        )
        Spacer(Modifier.height(Spacing.md))

        // Where the recipe came from — set by web imports, typed in for anything else (#45, #46).
        OutlinedTextField(
            value = recipe.sourceUrl.orEmpty(),
            onValueChange = { v -> viewModel.updateRecipe(index) { it.copy(sourceUrl = v) } },
            label = { Text(stringResource(R.string.review_source_url)) },
            placeholder = { Text("https://") },
            isError = !SourceLink.isValidInput(recipe.sourceUrl),
            supportingText = if (SourceLink.isValidInput(recipe.sourceUrl)) null else {
                { Text(stringResource(R.string.review_source_url_invalid)) }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * The cookbook, typed or picked: the household's existing cookbooks drop down and narrow
 * while typing, so a collection is spelled the same on every recipe (#45). Anything new can
 * still be typed — the list only offers, it never restricts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CookbookField(
    value: String,
    cookbooks: List<String>,
    onValueChange: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    // Opened by a tap, the list shows every cookbook — the field usually holds one already,
    // and filtering by it would leave nothing to pick. Only typing narrows it down.
    var filtering by remember { mutableStateOf(false) }
    val typed = value.trim()
    val suggestions = if (filtering) {
        cookbooks.filter { it.contains(typed, ignoreCase = true) && it != typed }
    } else {
        cookbooks
    }
    ExposedDropdownMenuBox(
        expanded = expanded && suggestions.isNotEmpty(),
        onExpandedChange = { expanded = it; filtering = false },
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { onValueChange(it); expanded = true; filtering = true },
            label = { Text(stringResource(R.string.review_cookbook)) },
            trailingIcon = {
                if (cookbooks.isNotEmpty()) ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && suggestions.isNotEmpty())
            },
            singleLine = true,
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(
            expanded = expanded && suggestions.isNotEmpty(),
            onDismissRequest = { expanded = false },
        ) {
            suggestions.forEach { name ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = { onValueChange(name); expanded = false },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

@Composable
private fun ImageHero(
    recipe: EditableRecipe,
    viewModel: ReviewViewModel,
    index: Int,
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit,
) {
    val primary = recipe.images.firstOrNull { it.isPrimary } ?: recipe.images.firstOrNull()
    val imageUrl = primary?.let { viewModel.imageUrlFor(it) }
    val canEdit = imageUrl != null && viewModel.canEditImage(index)
    var cropping by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (imageUrl != null) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Outlined.Restaurant,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(56.dp).align(Alignment.Center),
            )
        }
        if (canEdit) {
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                FilledTonalIconButton(onClick = { viewModel.rotateImage(index) }) {
                    Icon(Icons.AutoMirrored.Outlined.RotateRight, contentDescription = stringResource(R.string.review_image_rotate))
                }
                FilledTonalIconButton(onClick = { cropping = true }) {
                    Icon(Icons.Outlined.Crop, contentDescription = stringResource(R.string.review_image_crop))
                }
            }
        }
        Row(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            FilledTonalButton(onClick = onTakePhoto) {
                Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                Spacer(Modifier.width(Spacing.xs))
                Text(stringResource(R.string.review_image_take))
            }
            FilledTonalButton(onClick = onPickGallery) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                Spacer(Modifier.width(Spacing.xs))
                Text(stringResource(R.string.review_image_gallery))
            }
        }
    }
    if (cropping && imageUrl != null) {
        CropDialog(
            model = imageUrl,
            onCancel = { cropping = false },
            onApply = { l, t, r, b -> viewModel.cropImage(index, l, t, r, b); cropping = false },
        )
    }
}

/**
 * Full-screen crop overlay: a draggable/resizable rectangle over the image. The image is
 * sized to its own aspect ratio with [ContentScale.Fit], so the crop box coordinates map
 * 1:1 to image fractions (0..1) — which is what [ReviewViewModel.cropImage] expects.
 */
@Composable
private fun CropDialog(
    model: Any,
    onCancel: () -> Unit,
    onApply: (Float, Float, Float, Float) -> Unit,
) {
    val painter = rememberAsyncImagePainter(model)
    val intrinsic = painter.intrinsicSize
    var rect by remember { mutableStateOf(floatArrayOf(0.1f, 0.1f, 0.9f, 0.9f)) }
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f))
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f) {
                    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(intrinsic.width / intrinsic.height)) {
                        Image(painter, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        val density = LocalDensity.current
                        val boxW = constraints.maxWidth.toFloat()
                        val boxH = constraints.maxHeight.toFloat()
                        val minPx = with(density) { 48.dp.toPx() }
                        val handleDp = 28.dp
                        val handlePx = with(density) { handleDp.toPx() }
                        var l by remember(boxW, boxH) { mutableStateOf(boxW * 0.1f) }
                        var t by remember(boxW, boxH) { mutableStateOf(boxH * 0.1f) }
                        var r by remember(boxW, boxH) { mutableStateOf(boxW * 0.9f) }
                        var b by remember(boxW, boxH) { mutableStateOf(boxH * 0.9f) }
                        fun emit() { rect = floatArrayOf(l / boxW, t / boxH, r / boxW, b / boxH) }

                        Canvas(Modifier.fillMaxSize()) {
                            val scrim = Color.Black.copy(alpha = 0.5f)
                            drawRect(scrim, Offset(0f, 0f), Size(boxW, t))
                            drawRect(scrim, Offset(0f, b), Size(boxW, boxH - b))
                            drawRect(scrim, Offset(0f, t), Size(l, b - t))
                            drawRect(scrim, Offset(r, t), Size(boxW - r, b - t))
                            drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(width = 2.dp.toPx()))
                        }
                        // Move the whole selection.
                        Box(
                            Modifier
                                .offset { IntOffset(l.roundToInt(), t.roundToInt()) }
                                .size(with(density) { (r - l).toDp() }, with(density) { (b - t).toDp() })
                                .pointerInput(boxW, boxH) {
                                    detectDragGestures { change, d ->
                                        change.consume()
                                        val w = r - l; val h = b - t
                                        val nl = (l + d.x).coerceIn(0f, boxW - w)
                                        val nt = (t + d.y).coerceIn(0f, boxH - h)
                                        l = nl; r = nl + w; t = nt; b = nt + h; emit()
                                    }
                                },
                        )
                        // Four corner handles.
                        CropHandle(l, t) { dx, dy -> l = (l + dx).coerceIn(0f, r - minPx); t = (t + dy).coerceIn(0f, b - minPx); emit() }
                        CropHandle(r - handlePx, t) { dx, dy -> r = (r + dx).coerceIn(l + minPx, boxW); t = (t + dy).coerceIn(0f, b - minPx); emit() }
                        CropHandle(l, b - handlePx) { dx, dy -> l = (l + dx).coerceIn(0f, r - minPx); b = (b + dy).coerceIn(t + minPx, boxH); emit() }
                        CropHandle(r - handlePx, b - handlePx) { dx, dy -> r = (r + dx).coerceIn(l + minPx, boxW); b = (b + dy).coerceIn(t + minPx, boxH); emit() }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.crop_cancel))
                }
                FilledTonalButton(
                    onClick = { onApply(rect[0], rect[1], rect[2], rect[3]) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.crop_apply))
                }
            }
        }
    }
}

/** A draggable 28dp corner handle positioned at the given pixel offset within the crop box. */
@Composable
private fun CropHandle(xPx: Float, yPx: Float, onDrag: (Float, Float) -> Unit) {
    Box(
        Modifier
            .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
            .size(28.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.85f))
            .pointerInput(Unit) {
                detectDragGestures { change, d -> change.consume(); onDrag(d.x, d.y) }
            },
    )
}

@Composable
private fun ServingsStepper(servings: String, onChange: (String) -> Unit) {
    val value = servings.toIntOrNull() ?: 0
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(stringResource(R.string.review_servings), modifier = Modifier.weight(1f))
        FilledTonalIconButton(onClick = { if (value > 1) onChange((value - 1).toString()) }) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            if (value > 0) value.toString() else "—",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.width(40.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        FilledTonalIconButton(onClick = { onChange(((value.takeIf { it > 0 } ?: 0) + 1).toString()) }) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Step 2 — Zutaten                                                          */
/* ------------------------------------------------------------------------- */

@Composable
fun IngredientsStep(
    recipe: EditableRecipe,
    viewModel: ReviewViewModel,
    index: Int,
) {
    ReorderableCardList(
        items = recipe.ingredients,
        key = { it.rowKey },
        emptyHint = stringResource(R.string.wizard_no_ingredients),
        onMove = { from, to -> viewModel.moveIngredient(index, from, to) },
        addButtons = {
            // Two buttons share the row, so each shows just its noun; TalkBack reads the full action.
            AddButton(
                label = stringResource(R.string.wizard_ingredient_name),
                description = stringResource(R.string.review_add_ingredient),
                onClick = { viewModel.addIngredient(index) },
            )
            AddButton(
                label = stringResource(R.string.wizard_ingredient_heading),
                description = stringResource(R.string.review_add_heading),
                onClick = { viewModel.addHeading(index) },
            )
        },
    ) { i, ingredient, modifier, fieldModifier ->
        if (ingredient.isHeading) {
            HeadingCard(
                title = ingredient.name,
                modifier = modifier,
                fieldModifier = fieldModifier,
                onChange = { v ->
                    if ('\n' in v) viewModel.pasteIngredients(index, i, v)
                    else viewModel.updateRecipe(index) {
                        it.copy(ingredients = it.ingredients.mapIndexed { j, ing -> if (j == i) ing.copy(name = v) else ing })
                    }
                },
                onRemove = { viewModel.removeIngredient(index, i) },
            )
            return@ReorderableCardList
        }
        IngredientCard(
            ingredient = ingredient,
            modifier = modifier,
            fieldModifier = fieldModifier,
            onChange = { transform ->
                viewModel.updateRecipe(index) {
                    it.copy(ingredients = it.ingredients.mapIndexed { j, ing -> if (j == i) transform(ing) else ing })
                }
            },
            onPasteList = { text -> viewModel.pasteIngredients(index, i, text) },
            onApplySuggestion = { viewModel.applySuggestion(index, i) },
            onRemove = { viewModel.removeIngredient(index, i) },
        )
    }
}

/** A sub-header between ingredients: one field, tinted so the groups stand out while scrolling. */
@Composable
private fun HeadingCard(
    title: String,
    modifier: Modifier,
    fieldModifier: Modifier,
    onChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(Modifier.padding(Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = title,
                onValueChange = onChange,
                label = {
                    Text(stringResource(
                        if (title.isEmpty()) R.string.review_heading_hint else R.string.wizard_ingredient_heading,
                    ))
                },
                singleLine = true,
                modifier = Modifier.weight(1f).then(fieldModifier),
            )
            Spacer(Modifier.width(Spacing.xs))
            IconButton(onClick = onRemove) {
                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.review_remove))
            }
        }
    }
}

@Composable
private fun IngredientCard(
    ingredient: EditableIngredient,
    modifier: Modifier,
    fieldModifier: Modifier,
    onChange: ((EditableIngredient) -> EditableIngredient) -> Unit,
    onPasteList: (String) -> Unit,
    onApplySuggestion: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        // Delete sits on the right, vertically centred — the same spot as on a step card.
        Row(Modifier.padding(Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                OutlinedTextField(
                    value = ingredient.name,
                    onValueChange = { v ->
                        // A name never holds a line break, so one arriving is a pasted list.
                        if ('\n' in v) onPasteList(v)
                        else onChange { it.copy(name = v, suggestion = null, autoCorrected = false) }
                    },
                    // While empty the label carries the paste hint: a placeholder would only
                    // show once the field is focused.
                    label = {
                        Text(stringResource(
                            if (ingredient.name.isEmpty()) R.string.review_paste_hint_ingredient
                            else R.string.wizard_ingredient_name,
                        ))
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().then(fieldModifier),
                )
                Spacer(Modifier.height(Spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    OutlinedTextField(
                        value = ingredient.quantity,
                        onValueChange = { v -> onChange { it.copy(quantity = v) } },
                        label = { Text(stringResource(R.string.wizard_ingredient_qty)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).then(fieldModifier),
                    )
                    OutlinedTextField(
                        value = ingredient.unit,
                        onValueChange = { v -> onChange { it.copy(unit = v) } },
                        label = { Text(stringResource(R.string.wizard_ingredient_unit)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).then(fieldModifier),
                    )
                }
                when {
                    ingredient.suggestion != null -> TextButton(onClick = onApplySuggestion) {
                        Text(
                            stringResource(R.string.wizard_correction_suggest, ingredient.suggestion),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    ingredient.autoCorrected -> Text(
                        stringResource(R.string.wizard_correction_auto),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = Spacing.xs),
                    )
                }
            }
            Spacer(Modifier.width(Spacing.xs))
            IconButton(onClick = onRemove) {
                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.review_remove))
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Step 3 — Schritte                                                          */
/* ------------------------------------------------------------------------- */

@Composable
fun StepsStep(
    recipe: EditableRecipe,
    viewModel: ReviewViewModel,
    index: Int,
) {
    ReorderableCardList(
        items = recipe.instructions,
        key = { it.rowKey },
        emptyHint = stringResource(R.string.wizard_no_steps),
        onMove = { from, to -> viewModel.moveStep(index, from, to) },
        addButtons = {
            AddButton(stringResource(R.string.review_add_step), onClick = { viewModel.addStep(index) })
        },
    ) { i, step, modifier, fieldModifier ->
        StepCard(
            number = i + 1,
            text = step.text,
            modifier = modifier,
            fieldModifier = fieldModifier,
            onChange = { v ->
                viewModel.updateRecipe(index) {
                    it.copy(instructions = it.instructions.mapIndexed { j, s -> if (j == i) s.copy(text = v) else s })
                }
            },
            onPasteList = { text -> viewModel.pasteSteps(index, i, text) },
            onRemove = { viewModel.removeStep(index, i) },
        )
    }
}

@Composable
private fun StepCard(
    number: Int,
    text: String,
    modifier: Modifier,
    fieldModifier: Modifier,
    onChange: (String) -> Unit,
    onPasteList: (String) -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        // Number and delete vertically centred, delete in the same spot as on an ingredient card.
        Row(Modifier.padding(Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    number.toString(),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(Spacing.md))
            OutlinedTextField(
                value = text,
                // A typed Enter stays a line break; several lines pasted at once are a list.
                onValueChange = { v -> if (PastedList.isPastedSteps(text, v)) onPasteList(v) else onChange(v) },
                placeholder = { Text(stringResource(R.string.review_paste_hint_step)) },
                modifier = Modifier.weight(1f).then(fieldModifier),
                minLines = 2,
            )
            Spacer(Modifier.width(Spacing.xs))
            IconButton(onClick = onRemove) {
                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.review_remove))
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Step 4 — Optionales / Nährwerte                                            */
/* ------------------------------------------------------------------------- */

private val TIME_PRESETS = listOf(0, 5, 10, 15, 20, 30, 45, 60, 90, 120)

@Composable
fun DetailsStep(
    recipe: EditableRecipe,
    viewModel: ReviewViewModel,
    index: Int,
) {
    StepScroll {
        TimeStepper(
            label = stringResource(R.string.review_prep_time),
            humanValue = recipe.prepTime,
            onChange = { v -> viewModel.updateRecipe(index) { it.copy(prepTime = v) } },
        )
        Spacer(Modifier.height(Spacing.lg))
        TimeStepper(
            label = stringResource(R.string.review_cook_time),
            humanValue = recipe.cookTime,
            onChange = { v -> viewModel.updateRecipe(index) { it.copy(cookTime = v) } },
        )
        Spacer(Modifier.height(Spacing.lg))

        Text(stringResource(R.string.review_notes), style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = recipe.notes,
            onValueChange = { v -> viewModel.updateRecipe(index) { it.copy(notes = v) } },
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
            minLines = 3,
        )

        Spacer(Modifier.height(Spacing.lg))
        TagsEditor(
            tags = recipe.tags,
            onChange = { v -> viewModel.updateRecipe(index) { it.copy(tags = v) } },
        )

        Spacer(Modifier.height(Spacing.lg))
        NutritionSection(recipe = recipe, viewModel = viewModel, index = index)
    }
}

/**
 * Search-tag editor: the current tags as removable chips plus an add field.
 * Tags start out AI-assigned but are plain user data — the detail screen shows them
 * and the search matches them, so they must be correctable here. Storage stays the
 * newline-joined string on [EditableRecipe.tags]; a comma in the add field separates
 * several tags at once. Empty input → null, so "no tags" is stored as absence.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagsEditor(tags: String?, onChange: (String?) -> Unit) {
    val current = tags.orEmpty().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    fun pack(list: List<String>): String? = list.takeIf { it.isNotEmpty() }?.joinToString("\n")

    Text(stringResource(R.string.review_tags), style = MaterialTheme.typography.titleSmall)
    if (current.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.padding(top = Spacing.xs),
        ) {
            current.forEach { tag ->
                InputChip(
                    selected = false,
                    onClick = { onChange(pack(current - tag)) },
                    label = { Text(tag) },
                    trailingIcon = {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.review_tag_remove, tag),
                            modifier = Modifier.size(InputChipDefaults.IconSize),
                        )
                    },
                )
            }
        }
    }
    var draft by remember { mutableStateOf("") }
    fun commit() {
        val added = draft.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (added.isNotEmpty()) {
            // Case-insensitive dedupe; first spelling wins.
            val merged = (current + added).distinctBy { it.lowercase() }
            onChange(pack(merged))
        }
        draft = ""
    }
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it },
        placeholder = { Text(stringResource(R.string.review_tags_add_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { commit() }),
        trailingIcon = {
            IconButton(onClick = ::commit, enabled = draft.isNotBlank()) {
                Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.review_tags_add))
            }
        },
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
    )
}

/**
 * Minutes-as-chips: tap one to set the time, then nudge with ±5 / ±15 buttons.
 * Storage uses the existing humanized format ("30 Min", "1 Std 10 Min") so
 * [com.food.opencook.util.DurationFormat.toIso] keeps working on save.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeStepper(
    label: String,
    humanValue: String,
    onChange: (String) -> Unit,
) {
    val currentMinutes = parseHumanMinutes(humanValue)
    Text(label, style = MaterialTheme.typography.titleSmall)
    Text(
        humanMinutes(currentMinutes),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(vertical = Spacing.xs),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        TIME_PRESETS.forEach { mins ->
            FilterChip(
                selected = currentMinutes == mins,
                onClick = { onChange(formatHumanMinutes(mins)) },
                label = { Text(humanMinutes(mins)) },
            )
        }
    }
    Row(
        Modifier.padding(top = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        OutlinedButton(onClick = { onChange(formatHumanMinutes((currentMinutes - 5).coerceAtLeast(0))) }) {
            Text("−5")
        }
        OutlinedButton(onClick = { onChange(formatHumanMinutes((currentMinutes - 15).coerceAtLeast(0))) }) {
            Text("−15")
        }
        OutlinedButton(onClick = { onChange(formatHumanMinutes(currentMinutes + 5)) }) { Text("+5") }
        OutlinedButton(onClick = { onChange(formatHumanMinutes(currentMinutes + 15)) }) { Text("+15") }
    }
}

private fun parseHumanMinutes(text: String): Int {
    val iso = com.food.opencook.util.DurationFormat.toIso(text) ?: return 0
    return com.food.opencook.util.DurationFormat.minutes(iso) ?: 0
}

@Composable
private fun humanMinutes(total: Int): String {
    if (total <= 0) return stringResource(R.string.wizard_time_none)
    val hours = total / 60
    val mins = total % 60
    return when {
        hours > 0 && mins > 0 -> stringResource(R.string.wizard_time_hour_minutes, hours, mins)
        hours > 0 -> stringResource(R.string.wizard_time_hour, hours)
        else -> stringResource(R.string.wizard_time_minutes, mins)
    }
}

private fun formatHumanMinutes(total: Int): String {
    if (total <= 0) return ""
    val hours = total / 60
    val mins = total % 60
    return when {
        hours > 0 && mins > 0 -> "$hours Std $mins Min"
        hours > 0 -> "$hours Std"
        else -> "$mins Min"
    }
}

@Composable
private fun NutritionSection(
    recipe: EditableRecipe,
    viewModel: ReviewViewModel,
    index: Int,
) {
    var expanded by remember { mutableStateOf(recipe.nutrition != null) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.wizard_nutrition_toggle),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = expanded,
            onCheckedChange = { on ->
                expanded = on
                if (on && recipe.nutrition == null) {
                    viewModel.updateRecipe(index) {
                        it.copy(nutrition = EditableNutrition("", "", "", "", ""))
                    }
                } else if (!on && recipe.nutrition != null) {
                    viewModel.updateRecipe(index) { it.copy(nutrition = null) }
                }
            },
        )
    }
    if (expanded) {
        recipe.nutrition?.let { n ->
            Column(Modifier.fillMaxWidth().padding(top = Spacing.sm)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    WizardTextField(
                        label = "kcal",
                        value = n.calories,
                        onValueChange = { v -> viewModel.updateRecipe(index) { it.copy(nutrition = n.copy(calories = v)) } },
                        modifier = Modifier.weight(1f),
                    )
                    WizardTextField(
                        label = stringResource(R.string.nutrition_protein),
                        value = n.protein,
                        onValueChange = { v -> viewModel.updateRecipe(index) { it.copy(nutrition = n.copy(protein = v)) } },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(Spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    WizardTextField(
                        label = stringResource(R.string.nutrition_fat),
                        value = n.fat,
                        onValueChange = { v -> viewModel.updateRecipe(index) { it.copy(nutrition = n.copy(fat = v)) } },
                        modifier = Modifier.weight(1f),
                    )
                    WizardTextField(
                        label = stringResource(R.string.nutrition_carbs),
                        value = n.carbs,
                        onValueChange = { v -> viewModel.updateRecipe(index) { it.copy(nutrition = n.copy(carbs = v)) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Step 5 — Übersicht                                                         */
/* ------------------------------------------------------------------------- */

@Composable
fun SummaryStep(
    recipe: EditableRecipe,
    viewModel: ReviewViewModel,
) {
    StepScroll {
        val primary = recipe.images.firstOrNull { it.isPrimary } ?: recipe.images.firstOrNull()
        val imageUrl = primary?.let { viewModel.imageUrlFor(it) }
        if (imageUrl != null) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(16.dp)),
            )
        } else {
            Text(
                stringResource(R.string.wizard_summary_no_image),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Spacing.md))
        Text(
            recipe.name.ifBlank { "—" },
            style = MaterialTheme.typography.headlineSmall,
        )
        if (recipe.servings.isNotBlank()) {
            Text(
                stringResource(R.string.wizard_summary_servings, recipe.servings),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (recipe.category.isNotBlank() || recipe.cookbook.isNotBlank()) {
            Spacer(Modifier.height(Spacing.xs))
            val context = LocalContext.current
            val catLabel = recipe.category.takeIf { it.isNotBlank() }?.let { RecipeCategories.displayLabel(context, it) }
            Text(
                listOfNotNull(catLabel, recipe.cookbook.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (recipe.prepTime.isNotBlank() || recipe.cookTime.isNotBlank()) {
            Text(
                listOfNotNull(
                    recipe.prepTime.takeIf { it.isNotBlank() }?.let { "Vorb. $it" },
                    recipe.cookTime.takeIf { it.isNotBlank() }?.let { "Kochen $it" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (recipe.ingredients.any { it.name.isNotBlank() }) {
            Spacer(Modifier.height(Spacing.md))
            HorizontalDivider()
            Text(
                stringResource(R.string.review_ingredients),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = Spacing.sm),
            )
            recipe.ingredients.filter { it.name.isNotBlank() }.forEach { ing ->
                if (ing.isHeading) Text(
                    IngredientHeading.title(ing.name),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = Spacing.sm),
                ) else Text("• ${listOf(ing.quantity, ing.unit, ing.name).filter { it.isNotBlank() }.joinToString(" ")}")
            }
        }
        if (recipe.instructions.any { it.text.isNotBlank() }) {
            Spacer(Modifier.height(Spacing.md))
            HorizontalDivider()
            Text(
                stringResource(R.string.review_instructions),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = Spacing.sm),
            )
            recipe.instructions.filter { it.text.isNotBlank() }.forEachIndexed { i, s ->
                Text("${i + 1}. ${s.text}")
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Shared widgets                                                             */
/* ------------------------------------------------------------------------- */

/* ------------------------------------------------------------------------- */
/* Reordering ingredients / steps                                             */
/* ------------------------------------------------------------------------- */

// A gesture-driven drag (sh.calvin.reorderable), not platform drag & drop like the shopping
// list and meal planner: those drop a card onto a *different* target (aisle, day), here it
// only moves within its own list. The lifted card follows the finger, its neighbours make
// room as it passes, and the edge scroll is driven by where the finger is right now — not by
// system DragEvents, which some devices deliver late or not at all, leaving a list scrolling
// on with nothing to stop it (GitHub #13).

/**
 * The ingredient/step editor list: a long press on a card's free area lifts it, and the
 * [addButtons] stay pinned below the list so they are reachable without scrolling to the end.
 * [card] gets its list position, its item, the modifier for the card itself and the one for
 * each of its text fields (see [CardLongPress]).
 */
@Composable
private fun <T> ReorderableCardList(
    items: List<T>,
    key: (T) -> Any,
    emptyHint: String,
    onMove: (from: Int, to: Int) -> Unit,
    addButtons: @Composable RowScope.() -> Unit,
    card: @Composable (i: Int, item: T, modifier: Modifier, fieldModifier: Modifier) -> Unit,
) {
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        onMove(from.index, to.index)
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }
    val longPress = remember { CardLongPress() }
    val moveUp = stringResource(R.string.wizard_step_move_up)
    val moveDown = stringResource(R.string.wizard_step_move_down)

    // A freshly added row lands at the end, below the fold of a long list: bring it into view.
    var lastSize by remember { mutableIntStateOf(items.size) }
    LaunchedEffect(items.size) {
        if (items.size > lastSize) listState.animateScrollToItem(items.lastIndex)
        lastSize = items.size
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            if (items.isEmpty()) item { EmptyHint(emptyHint) }
            itemsIndexed(items, key = { _, item -> key(item) }) { i, item ->
                ReorderableItem(reorderState, key = key(item)) { isDragging ->
                    val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp, label = "lift")
                    val modifier = Modifier
                        .shadow(elevation, CardDefaults.shape)
                        // TalkBack users can't drag, so they get "move up"/"move down" instead.
                        .semantics {
                            customActions = buildList {
                                if (i > 0) add(CustomAccessibilityAction(moveUp) { onMove(i, i - 1); true })
                                if (i < items.lastIndex) add(CustomAccessibilityAction(moveDown) { onMove(i, i + 1); true })
                            }
                        }
                        .draggableHandle(
                            onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                            dragGestureDetector = longPress,
                        )
                    card(i, item, modifier, longPress.fieldModifier)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            content = addButtons,
        )
    }
}

/** One of the buttons below a [ReorderableCardList]; several share the width equally. */
@Composable
private fun RowScope.AddButton(label: String, description: String = label, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.weight(1f).semantics { contentDescription = description },
    ) {
        Icon(Icons.Outlined.Add, contentDescription = null)
        Spacer(Modifier.width(Spacing.xs))
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Long press, then drag — except when the press lands in a text field, where a long press
 * must keep selecting text. The field sees the touch-down first (initial pass, before the
 * card) and flags it via [fieldModifier]; the card's detector then sits that gesture out.
 */
private class CardLongPress : DragGestureDetector {
    private var fieldTouched = false

    val fieldModifier: Modifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            fieldTouched = true
        }
    }

    override suspend fun PointerInputScope.detect(
        onDragStart: (Offset) -> Unit,
        onDragEnd: () -> Unit,
        onDragCancel: () -> Unit,
        onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
    ) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (fieldTouched) {
                fieldTouched = false
                return@awaitEachGesture
            }
            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            onDragStart(press.position)
            val completed = drag(press.id) { change ->
                onDrag(change, change.positionChange())
                change.consume()
            }
            if (completed) onDragEnd() else onDragCancel()
        }
    }
}

@Composable
private fun StepScroll(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screen, vertical = Spacing.sm),
    ) {
        content()
    }
}

@Composable
fun WizardTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = modifier.then(Modifier.fillMaxWidth()),
    )
}

@Composable
private fun EmptyHint(text: String) {
    AssistChip(
        onClick = {},
        enabled = false,
        label = { Text(text) },
    )
}

/** Multi-select "suitable for" picker: [MealTypes.KEYS] as toggleable chips. Unlike the
 *  single-select [CategoryChips], several meals can be active (soup = lunch AND dinner).
 *  An empty selection is allowed — it stores null, and the lunch+dinner default applies.
 *  [mixed] marks meals only some of several recipes have (the recipe list's bulk edit). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MealTypeChips(
    selected: List<String>,
    onToggle: (String) -> Unit,
    mixed: Set<String> = emptySet(),
    showLabel: Boolean = true,
) {
    Column {
        if (showLabel) {
            Text(
                stringResource(R.string.recipe_mealtypes_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.xs))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            MealTypes.KEYS.forEach { key ->
                FilterChip(
                    selected = key in selected,
                    onClick = { onToggle(key) },
                    label = { Text(stringResource(MealTypes.labelRes(key))) },
                    // The checkbox's "indeterminate" dash, so "some of them" reads as its own state.
                    leadingIcon = if (key in mixed && key !in selected) {
                        { Icon(Icons.Outlined.Remove, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null,
                )
            }
        }
    }
}

/** Coarse-category picker: the fixed [RecipeCategories.KEYS] as toggleable chips. Multi-select —
 *  [current] and the value handed to [onPick] are the newline-joined stored form. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategoryChips(current: String, onPick: (String) -> Unit, showLabel: Boolean = true) {
    val selected = RecipeCategories.fromStored(current)
    Column {
        if (showLabel) {
            Text(
                stringResource(R.string.review_category),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.xs))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            RecipeCategories.KEYS.forEach { key ->
                FilterChip(
                    selected = key in selected,
                    onClick = { onPick(RecipeCategories.toggle(current, key)) },
                    label = { Text(stringResource(RecipeCategories.labelRes(key))) },
                )
            }
        }
    }
}
