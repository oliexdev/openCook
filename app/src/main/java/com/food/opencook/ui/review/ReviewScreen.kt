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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.food.opencook.R
import com.food.opencook.util.SourceLink
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(
    onSaved: () -> Unit,
    onClose: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    capturedImagePath: String? = null,
    onCapturedConsumed: () -> Unit = {},
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    val recipes by viewModel.recipes.collectAsStateWithLifecycle()
    val list = recipes

    if (list == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
        }
        return
    }

    val message by viewModel.message.collectAsStateWithLifecycle()
    val conflict by viewModel.conflict.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val nameRequiredMsg = stringResource(R.string.wizard_name_required)
    // A pasted list split into rows: say so, with a way back for a paste meant as one entry.
    val pasted by viewModel.pasted.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    val undoLabel = stringResource(R.string.undo)
    LaunchedEffect(pasted) {
        val event = pasted ?: return@LaunchedEffect
        val text = resources.getQuantityString(
            if (event.steps) R.plurals.review_pasted_steps else R.plurals.review_pasted_ingredients,
            event.count, event.count,
        )
        // Cleared only afterwards: clearing first would restart this effect and cancel the
        // snackbar before it is ever shown.
        if (snackbarHostState.showSnackbar(text, undoLabel, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
            viewModel.undoPaste()
        }
        viewModel.clearPasted(event)
    }
    LaunchedEffect(message) {
        message?.let { snackbarHostState.showSnackbar(it); viewModel.clearMessage() }
    }

    val pagerState = rememberPagerState(pageCount = { list.size.coerceAtLeast(1) })
    val stepByPage by viewModel.stepByPage.collectAsStateWithLifecycle()

    // A photo captured via the review camera comes back here; attach it to the
    // recipe currently being viewed, then clear the one-shot result.
    LaunchedEffect(capturedImagePath) {
        capturedImagePath?.let {
            viewModel.attachLocalImage(pagerState.currentPage, it)
            onCapturedConsumed()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.back))
                }
                Text(
                    if (list.isEmpty()) stringResource(R.string.review_title)
                    else stringResource(R.string.review_recipe_index, pagerState.currentPage + 1, list.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                // Quick-save shortcut for power users / edits: always available, doesn't
                // require walking through the wizard's last step.
                // A link that isn't one would be stored as a dead "https://…": fix it first.
                val linksValid = list.all { SourceLink.isValidInput(it.sourceUrl) }
                TextButton(onClick = { viewModel.save(onSaved) }, enabled = list.isNotEmpty() && linksValid) {
                    Text(stringResource(R.string.review_save))
                }
            }

            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                if (page < list.size) {
                    val recipe = list[page]
                    val currentStep = stepByPage[page] ?: WizardStep.BASICS
                    val steps = WizardStep.values()
                    val canAdvance = when (currentStep) {
                        WizardStep.BASICS -> recipe.name.isNotBlank() && SourceLink.isValidInput(recipe.sourceUrl)
                        else -> true
                    }
                    WizardScaffold(
                        step = currentStep,
                        isFirst = currentStep.ordinal == 0,
                        isLast = currentStep.ordinal == steps.lastIndex,
                        canAdvance = canAdvance,
                        saveLabel = stringResource(R.string.review_save),
                        onBack = {
                            val idx = currentStep.ordinal
                            if (idx > 0) viewModel.setStep(page, steps[idx - 1])
                        },
                        onNext = {
                            val idx = currentStep.ordinal
                            if (idx < steps.lastIndex) viewModel.setStep(page, steps[idx + 1])
                            else viewModel.save(onSaved)
                        },
                        onSave = { viewModel.save(onSaved) },
                    ) {
                        when (currentStep) {
                            WizardStep.BASICS -> BasicsStep(recipe, viewModel, page, onTakePhoto)
                            WizardStep.INGREDIENTS -> IngredientsStep(recipe, viewModel, page)
                            WizardStep.STEPS -> StepsStep(recipe, viewModel, page)
                            WizardStep.DETAILS -> DetailsStep(recipe, viewModel, page)
                            WizardStep.SUMMARY -> SummaryStep(recipe, viewModel)
                        }
                    }
                    // Soft warning when arriving past Basics without a name (defensive — the
                    // Next button is gated, but the user might still land here via pager swipe).
                    if (currentStep != WizardStep.BASICS && recipe.name.isBlank()) {
                        LaunchedEffect(currentStep) {
                            scope.launch { snackbarHostState.showSnackbar(nameRequiredMsg) }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }

    conflict?.let { c ->
        NameConflictDialog(
            conflict = c,
            onReplace = { viewModel.resolveByReplacing(onSaved) },
            onDiscard = { viewModel.resolveByDiscarding(onSaved) },
            onRename = {
                scope.launch { pagerState.animateScrollToPage(c.pageIndex) }
                viewModel.resolveByRenaming()
            },
        )
    }
}

/**
 * The way out of a name clash. Three actions, so they stack in the confirm slot rather
 * than fighting over confirm/dismiss: replacing is the common one (the same page scanned
 * twice), renaming is the escape hatch, and discarding is offered only where the draft
 * really is disposable — never when the editor was opened on a saved recipe.
 */
@Composable
private fun NameConflictDialog(
    conflict: NameConflict,
    onReplace: () -> Unit,
    onDiscard: () -> Unit,
    onRename: () -> Unit,
) {
    AlertDialog(
        // Tapping outside means "let me keep editing", not "throw something away".
        onDismissRequest = onRename,
        title = { Text(stringResource(R.string.review_conflict_title, conflict.name)) },
        text = {
            Text(
                stringResource(
                    if (conflict.isDraft) R.string.review_conflict_body_scan
                    else R.string.review_conflict_body,
                ),
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onReplace) {
                    Text(stringResource(R.string.review_conflict_replace))
                }
                if (conflict.canDiscard) {
                    TextButton(onClick = onDiscard) {
                        Text(stringResource(R.string.review_conflict_discard))
                    }
                }
                TextButton(onClick = onRename) {
                    Text(stringResource(R.string.review_conflict_rename))
                }
            }
        },
    )
}
