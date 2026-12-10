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

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.food.opencook.data.local.relation.RecipeListItem
import com.food.opencook.data.local.relation.RecipeSummary
import com.food.opencook.data.settings.SettingsRepository
import com.food.opencook.repository.PantryRepository
import com.food.opencook.repository.RecipeRepository
import com.food.opencook.util.CookedFilter
import com.food.opencook.util.CookedStatus
import com.food.opencook.util.MealTypes
import com.food.opencook.util.RecipeAvailability
import com.food.opencook.util.RecipeCategories
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Collator
import java.text.Normalizer
import java.time.LocalDate

/** Filter-sheet state: multi-select within a group, AND between groups. Empty = off. */
/** Order of the recipe list. Not a filter: [RecipesViewModel.clearFilters] leaves it alone. */
enum class RecipeSort {
    NEWEST,
    NAME,
    ;

    companion object {
        fun fromStored(value: String?): RecipeSort = entries.firstOrNull { it.name == value } ?: NEWEST
    }
}

data class RecipeFilters(
    val mealTypes: Set<String> = emptySet(),
    val categories: Set<String> = emptySet(),
    val cookbooks: Set<String> = emptySet(),
    val likedOnly: Boolean = false,
    /** Only dishes the pantry covers end to end — "what can I cook right now?". */
    val cookableOnly: Boolean = false,
    /** Where a dish stands in the rotation. Single-select: the three states contradict
     *  each other, so they are one choice rather than three switches. Null = off. */
    val cooked: CookedFilter? = null,
    /** Selected tags as [recipeTagKey]s; a recipe matches if it carries any of them. */
    val tags: Set<String> = emptySet(),
) {
    /** Number of active filters — drives the badge on the search field's filter icon. */
    val activeCount: Int get() =
        mealTypes.size + categories.size + cookbooks.size + tags.size +
            (if (likedOnly) 1 else 0) + (if (cookableOnly) 1 else 0) + (if (cooked != null) 1 else 0)
}

enum class RecipeLayout {
    PHOTO,
    COMPACT,
    LIST,
    ;

    fun next(): RecipeLayout = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromStored(value: String?): RecipeLayout = entries.firstOrNull { it.name == value } ?: PHOTO
    }
}

/** Comparison key for a tag: case and Unicode composition don't make a different tag. */
internal fun recipeTagKey(tag: String): String =
    Normalizer.normalize(tag.trim().lowercase(), Normalizer.Form.NFC)

/** The tags of one recipe, from the stored newline-joined string. */
internal fun recipeTags(stored: String?): Sequence<String> =
    stored.orEmpty().lineSequence().map(String::trim).filter(String::isNotEmpty)

/** One choice in an open-ended filter section (tags, cookbooks): [key] is what the
 *  filter stores, [label] the first spelling found in the library, [count] how many
 *  recipes carry it. */
data class FacetOption(val key: String, val label: String, val count: Int)

/**
 * Counts [values] (one list per recipe) into options, most-used first, ties alphabetical.
 * Libraries are long-tailed — a handful of tags or books cover most dishes, many hold a
 * single recipe — so this order is what lets the sheet show the useful few up front and
 * keep the rest behind "show all". A recipe counts once per key.
 */
private fun facetOptions(values: Sequence<List<String>>, keyOf: (String) -> String): List<FacetOption> {
    val labels = LinkedHashMap<String, String>()
    val counts = HashMap<String, Int>()
    values.forEach { perRecipe ->
        perRecipe.distinctBy(keyOf).forEach { value ->
            val key = keyOf(value)
            labels.getOrPut(key) { value }
            counts[key] = (counts[key] ?: 0) + 1
        }
    }
    val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
    return labels.map { (key, label) -> FacetOption(key, label, counts.getValue(key)) }
        .sortedWith(
            compareByDescending<FacetOption> { it.count }
                .thenComparator { a, b -> collator.compare(a.label, b.label) },
        )
}

/** Every tag in the library, keyed by [recipeTagKey]. */
internal fun countTags(storedTags: Sequence<String?>): List<FacetOption> =
    facetOptions(storedTags.map { recipeTags(it).toList() }, ::recipeTagKey)

/** Every cookbook in the library, keyed by its exact name (that is what the filter compares). */
internal fun countCookbooks(cookbooks: Sequence<String?>): List<FacetOption> =
    facetOptions(cookbooks.map { listOfNotNull(it?.takeIf(String::isNotBlank)) }) { it }

/**
 * The list's filter predicate, extracted as a pure function so the search behavior
 * is unit-testable without Android. [categoryLabel] resolves the localized category
 * label (needs a Context at the call site, so it's injected as a lambda).
 */
internal object RecipeSearchFilter {
    fun matches(
        item: RecipeSummary,
        query: String,
        filters: RecipeFilters,
        likedIds: Set<String>,
        pantry: Set<String> = emptySet(),
        today: LocalDate = LocalDate.now(),
        categoryLabel: (String?) -> String,
    ): Boolean {
        val q = query.trim()
        // Full text covers everything a user would type from memory: the dish name,
        // a tag, an ingredient ("what can I cook with leek?"), the category word,
        // or the cookbook the recipe came from.
        val matchesQuery = q.isBlank() ||
            item.recipe.name?.contains(q, ignoreCase = true) == true ||
            recipeTags(item.recipe.tags).any { it.contains(q, ignoreCase = true) } ||
            item.ingredients.any { it.name.contains(q, ignoreCase = true) } ||
            item.recipe.cookbook?.contains(q, ignoreCase = true) == true ||
            (item.recipe.category != null && categoryLabel(item.recipe.category).contains(q, ignoreCase = true))
        val matchesMeal = filters.mealTypes.isEmpty() ||
            MealTypes.fromStored(item.recipe.mealTypes).any { it in filters.mealTypes }
        val matchesCategory = filters.categories.isEmpty() ||
            filters.categories.any { RecipeCategories.matches(item.recipe.category, it) }
        val matchesCookbook = filters.cookbooks.isEmpty() || item.recipe.cookbook in filters.cookbooks
        val matchesTags = filters.tags.isEmpty() ||
            recipeTags(item.recipe.tags).any { recipeTagKey(it) in filters.tags }
        val matchesLiked = !filters.likedOnly || item.recipe.id in likedIds
        val matchesCookable = !filters.cookableOnly || RecipeAvailability.isStocked(item, pantry)
        val matchesCooked = CookedStatus.matches(filters.cooked, item.recipe.lastCookedAt, today)
        return matchesQuery && matchesMeal && matchesCategory && matchesCookbook &&
            matchesLiked && matchesCookable && matchesCooked && matchesTags
    }
}

@HiltViewModel
class RecipesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: RecipeRepository,
    pantryRepository: PantryRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    /** Pantry contents, lowercased — feeds the "cookable now" filter. */
    private val pantryNames: StateFlow<Set<String>> = pantryRepository.observeItems()
        .map { items -> items.map { it.name.lowercase().trim() }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val all: StateFlow<List<RecipeListItem>> =
        repository.observeRecipeListItems()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _filters = MutableStateFlow(RecipeFilters())
    val filters: StateFlow<RecipeFilters> = _filters.asStateFlow()

    /** Distinct cookbook names present, for the filter chips. */
    val cookbooks: StateFlow<List<String>> = all
        .map { list -> list.mapNotNull { it.recipe.cookbook?.takeIf(String::isNotBlank) }.distinct().sorted() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Cookbooks for the filter sheet, most-used first, with their recipe counts. */
    val cookbookOptions: StateFlow<List<FacetOption>> = all
        .map { list -> countCookbooks(list.asSequence().map { it.recipe.cookbook }) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Tags in the library for the filter sheet, most-used first. */
    val tagOptions: StateFlow<List<FacetOption>> = all
        .map { list -> countTags(list.asSequence().map { it.recipe.tags }) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Recipes anyone in the household likes — feeds the "favorites only" filter *and* the
     *  heart badge on each card, so a liked dish is marked in the list, not only on its page. */
    val likedIds: StateFlow<Set<String>> =
        repository.observeLikedRecipeIds()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val sort: StateFlow<RecipeSort> = settings.recipeSort
        .map(RecipeSort::fromStored)
        .stateIn(viewModelScope, SharingStarted.Eagerly, RecipeSort.NEWEST)

    /** Null until the stored choice is read, so a list-view user never sees photo cards flash first. */
    val layout: StateFlow<RecipeLayout?> = settings.recipeLayout
        .map(RecipeLayout::fromStored)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setLayout(value: RecipeLayout) {
        viewModelScope.launch { settings.setRecipeLayout(value.name) }
    }

    private val filtered = combine(all, _query, _filters, likedIds, pantryNames) { list, q, filters, liked, pantry ->
        list.filter { item ->
            RecipeSearchFilter.matches(item, q, filters, liked, pantry) { key ->
                RecipeCategories.displayLabel(context, key)
            }
        }
    }

    val recipes: StateFlow<List<RecipeListItem>> =
        combine(filtered, sort) { list, sort ->
            when (sort) {
                // The DAO already delivers newest first.
                RecipeSort.NEWEST -> list
                // Locale-aware, so "Äpfel" files under A and case doesn't matter;
                // nameless recipes go last instead of heading the list.
                RecipeSort.NAME -> {
                    val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
                    list.sortedWith(
                        compareBy<RecipeListItem> { it.recipe.name.isNullOrBlank() }
                            .thenComparing({ it.recipe.name.orEmpty().trim() }, collator),
                    )
                }
            }
        }
            // Scanning every recipe's ingredients and resolving a localized category label per
            // row is real work — off the main thread, or it lands in the frame that draws the
            // list (and in the tab transition that got us here).
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selection = MutableStateFlow<Set<String>>(emptySet())

    /**
     * Recipes picked for a bulk action; empty = not in selection mode. Always a subset of
     * what the list shows: narrowing the search drops what scrolled out of it, so the count
     * in the bar and the confirmation is exactly what the user can see being deleted.
     */
    val selection: StateFlow<Set<String>> =
        combine(_selection, recipes) { picked, shown ->
            if (picked.isEmpty()) picked else picked intersect shown.mapTo(HashSet()) { it.recipe.id }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun toggleSelected(recipeId: String) = _selection.update {
        if (recipeId in it) it - recipeId else it + recipeId
    }

    fun selectAll() { _selection.value = recipes.value.mapTo(HashSet()) { it.recipe.id } }

    fun clearSelection() { _selection.value = emptySet() }

    /** Delete the selected recipes (each emits its own tombstone) and leave selection mode. */
    fun deleteSelected() {
        val ids = selection.value
        _selection.value = emptySet()
        viewModelScope.launch { repository.deleteRecipes(ids) }
    }

    /** The picked recipes themselves — the bulk-edit dialogs start from their current values. */
    fun selectedRecipes(): List<RecipeListItem> = selection.value.let { ids ->
        recipes.value.filter { it.recipe.id in ids }
    }

    /**
     * Apply the bulk-edit sheet to the selection. Null / empty means "left alone": only the
     * fields the user actually touched are written, each recipe keeping the rest.
     */
    fun editSelection(cookbook: String?, category: String?, addMeals: Set<String>, removeMeals: Set<String>) =
        bulkEdit { ids ->
            cookbook?.let { repository.setCookbook(ids, it) }
            category?.let { repository.setCategory(ids, it) }
            repository.editMealTypes(ids, addMeals, removeMeals)
        }

    /** Edits keep the selection — setting a cookbook and then the meals is one job, not two. */
    private fun bulkEdit(action: suspend (Set<String>) -> Unit) {
        val ids = selection.value
        viewModelScope.launch { action(ids) }
    }

    val serverBaseUrl: StateFlow<String?> =
        settings.serverUrl.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setQuery(value: String) { _query.value = value }

    fun setSort(value: RecipeSort) {
        viewModelScope.launch { settings.setRecipeSort(value.name) }
    }

    fun toggleMealType(key: String) = _filters.update {
        it.copy(mealTypes = if (key in it.mealTypes) it.mealTypes - key else it.mealTypes + key)
    }

    fun toggleCookbook(name: String) = _filters.update {
        it.copy(cookbooks = if (name in it.cookbooks) it.cookbooks - name else it.cookbooks + name)
    }

    fun toggleTag(key: String) = _filters.update {
        it.copy(tags = if (key in it.tags) it.tags - key else it.tags + key)
    }

    /** The pick screen's "Alle" chip: back to every cookbook. */
    fun clearCookbooks() = _filters.update { it.copy(cookbooks = emptySet()) }

    /** Set the meal filter outright — the meal-plan picker seeds it from the row the user
     *  tapped, which is a replacement rather than a toggle. */
    fun setMealTypeFilter(keys: Set<String>) = _filters.update { it.copy(mealTypes = keys) }

    fun toggleCategory(key: String) = _filters.update {
        it.copy(categories = if (key in it.categories) it.categories - key else it.categories + key)
    }

    fun setLikedOnly(value: Boolean) = _filters.update { it.copy(likedOnly = value) }

    fun setCookableOnly(value: Boolean) = _filters.update { it.copy(cookableOnly = value) }

    /** Single-select: tapping the active chip again turns the group off. */
    fun toggleCooked(value: CookedFilter) = _filters.update {
        it.copy(cooked = if (it.cooked == value) null else value)
    }

    fun clearFilters() { _filters.value = RecipeFilters() }
}
