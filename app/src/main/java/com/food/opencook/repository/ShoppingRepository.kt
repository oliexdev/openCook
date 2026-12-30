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

package com.food.opencook.repository

import com.food.opencook.data.local.dao.ShoppingDao
import com.food.opencook.data.local.entity.ShoppingItemEntity
import com.food.opencook.data.local.relation.RecipeWithDetails
import com.food.opencook.data.local.relation.foods
import com.food.opencook.util.IngredientMatch
import com.food.opencook.util.Numbers
import com.food.opencook.util.ShoppingContribution
import com.food.opencook.util.ShoppingContributions
import com.food.opencook.sync.MessageRecorder
import com.food.opencook.sync.ShoppingMessageEncoder
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Shopping list: offline-first, syncs over the same engine as recipes. */
@Singleton
class ShoppingRepository @Inject constructor(
    private val shoppingDao: ShoppingDao,
    private val messageRecorder: MessageRecorder,
    private val pantryRepository: PantryRepository,
) {
    fun observeItems(): Flow<List<ShoppingItemEntity>> = shoppingDao.observeAll()

    /**
     * Everything one [addFromRecipe] call changed, enough to reverse it exactly.
     * [created] are rows that did not exist before; [modified] holds the prior state of rows
     * the call merged into.
     */
    data class ShoppingAddUndo(
        val created: List<String>,
        val modified: List<ShoppingItemEntity>,
    )

    /**
     * "Were this dish's ingredients procured?" for the self-healing roll-forward:
     * a shopping list was generated for (recipe, day) and nothing is left unchecked.
     * False when no list was ever generated — we can't assume the food is on hand.
     *
     * A dish made of nothing but staples writes no rows at all (see [addFromRecipe]) and so
     * never counts as procured. Correct: there was nothing to buy, but there is also nothing
     * on record saying anyone shopped for that day.
     */
    suspend fun isProcured(recipeId: String, date: String): Boolean =
        linesOf(recipeId, date).let { lines -> lines.isNotEmpty() && lines.all { it.checked } }

    /** Are this dish's ingredients on the shopping list for [date] at all (bought or still open)? */
    suspend fun hasItemsFor(recipeId: String, date: String): Boolean =
        linesOf(recipeId, date).isNotEmpty()

    /** The lines [recipeId] has a share in (any state) — for [date], or for any day. */
    private suspend fun linesOf(recipeId: String, date: String? = null): List<ShoppingItemEntity> =
        shoppingDao.getByRecipe(recipeId)
            .filter { line -> ShoppingContributions.of(line).any { it.isFrom(recipeId, date) } }

    /**
     * Take [recipeId]'s share — for [date], or for every day — off [lines]. What other dishes
     * or a hand-add want stays; a line nobody else wants goes. Returns the lines as they were,
     * which is all [importItems] needs to undo it.
     */
    private suspend fun subtract(
        lines: List<ShoppingItemEntity>,
        recipeId: String,
        date: String? = null,
    ): List<ShoppingItemEntity> {
        val now = System.currentTimeMillis()
        lines.forEach { line ->
            val rest = ShoppingContributions.of(line).filterNot { it.isFrom(recipeId, date) }
            if (rest.isEmpty()) {
                shoppingDao.deleteById(line.id)
                messageRecorder.record(ShoppingMessageEncoder.tombstone(line.id))
            } else {
                val updated = ShoppingContributions.apply(line, rest).copy(updatedAt = now)
                shoppingDao.upsert(updated)
                messageRecorder.record(ShoppingMessageEncoder.encode(updated))
            }
        }
        return lines
    }

    /** Re-tag a dish's shopping items from [fromDate] to [toDate] when the dish is rescheduled,
     *  so provenance ("which day is this for?") follows the move. */
    suspend fun moveSource(recipeId: String, fromDate: String, toDate: String) {
        val now = System.currentTimeMillis()
        linesOf(recipeId, fromDate).forEach { item ->
            val shares = ShoppingContributions.of(item)
                .map { if (it.isFrom(recipeId, fromDate)) it.copy(date = toDate) else it }
            val updated = ShoppingContributions.apply(item, shares).copy(updatedAt = now)
            shoppingDao.upsert(updated)
            messageRecorder.record(ShoppingMessageEncoder.encode(updated))
        }
    }

    suspend fun addItem(
        text: String,
        quantity: Double? = null,
        unit: String? = null,
        sourceRecipeId: String? = null,
        sourceDate: String? = null,
        manual: Boolean = false,
    ) {
        addItemTracked(text, quantity, unit, sourceRecipeId, sourceDate, manual)
    }

    /**
     * [addItem], reporting what it did: the id of the row that now carries the line, and the
     * row **as it was before** — null when the row is brand new. That pair is everything an
     * undo needs, and it has to come from in here: a caller cannot tell afterwards whether a
     * line became its own row or was summed into one that already existed.
     */
    private suspend fun addItemTracked(
        text: String,
        quantity: Double? = null,
        unit: String? = null,
        sourceRecipeId: String? = null,
        sourceDate: String? = null,
        manual: Boolean = false,
    ): Pair<String, ShoppingItemEntity?>? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val now = System.currentTimeMillis()
        val cleanUnit = unit?.trim()?.takeIf { it.isNotEmpty() }

        // Consolidate into an existing open item of the same name: one line per ingredient, on
        // which every dish keeps its own share. Same unit → they add up (400 g + 100 g = 500 g);
        // different units stand side by side (#68), see [ShoppingContributions]. A
        // manual touch latches [manual] on so the line beats the pantry cover (#56).
        val existing = shoppingDao.findOpenByText(trimmed)
        val line = existing ?: ShoppingItemEntity(
            id = UUID.randomUUID().toString(),
            text = trimmed,
            position = (now % Int.MAX_VALUE).toInt(),
            createdAt = now,
            updatedAt = now,
        )
        val share = ShoppingContribution(sourceRecipeId?.takeIf { it.isNotBlank() }, sourceDate, quantity, cleanUnit)
        val shares = ShoppingContributions.plus(existing?.let(ShoppingContributions::of).orEmpty(), share)
        val item = ShoppingContributions.apply(line, shares)
            .copy(manual = line.manual || manual, updatedAt = now)
        shoppingDao.upsert(item)
        messageRecorder.record(ShoppingMessageEncoder.encode(item))
        return item.id to existing
    }

    /**
     * Finish the shop: checked items were bought, so move them into the pantry (stock)
     * and drop them from the list (tombstoned, so both sides sync). This is the "in" half
     * of the pantry cycle — "cooked" is the "out" half (see [PantryRepository.consume]).
     */
    suspend fun checkoutChecked() {
        val checked = shoppingDao.getChecked()
        checked.forEach { pantryRepository.addItem(it.text) } // dedupe-safe, records its own sync msg
        checked.forEach { shoppingDao.deleteById(it.id) }
        messageRecorder.record(checked.flatMap { ShoppingMessageEncoder.tombstone(it.id) })
    }

    /** Take a deleted recipe's share off the still-open items (across all days); checked items stay. */
    suspend fun removeOpenForRecipe(recipeId: String) {
        subtract(linesOf(recipeId).filterNot { it.checked }, recipeId)
    }

    /**
     * Take a dish's share off the list once it was removed from [date] in the plan — exactly
     * its own share, so "Nudeln 500 g" built from 400 g + 100 g goes back to the other dish's
     * 100 g. Returns the lines as they were, so the removal can be undone as one piece.
     *
     * [stillPlanned] are the days the same dish is still coming up on. None → all of it goes,
     * whichever day it was added for. Otherwise only [date]'s share does, and only if every
     * remaining day has its own: a list generated once for both must keep feeding the other.
     *
     * A checked line stays because it is already in the trolley — the plan changing does not
     * un-buy it.
     */
    suspend fun removeContributionOf(
        recipeId: String,
        date: String,
        stillPlanned: Collection<String> = emptyList(),
    ): List<ShoppingItemEntity> {
        val day = when {
            stillPlanned.isEmpty() -> null
            date !in stillPlanned && stillPlanned.all { hasItemsFor(recipeId, it) } -> date
            else -> return emptyList()
        }
        return subtract(linesOf(recipeId, day).filterNot { it.checked }, recipeId, day)
    }

    /** Wipe the entire shopping list (tombstoned, so the clear syncs across devices). */
    suspend fun clearAll() {
        val all = shoppingDao.getAll()
        all.forEach { shoppingDao.deleteById(it.id) }
        messageRecorder.record(all.flatMap { ShoppingMessageEncoder.tombstone(it.id) })
    }

    suspend fun setChecked(id: String, checked: Boolean) {
        val item = shoppingDao.getById(id) ?: return
        val updated = item.copy(checked = checked, updatedAt = System.currentTimeMillis())
        shoppingDao.upsert(updated)
        messageRecorder.record(ShoppingMessageEncoder.encode(updated))
    }

    /** Mark a line as wanted by hand, so the pantry no longer hides it ("Need it anyway", #56). */
    suspend fun markManual(id: String) {
        val item = shoppingDao.getById(id) ?: return
        if (item.manual) return
        val updated = item.copy(manual = true, updatedAt = System.currentTimeMillis())
        shoppingDao.upsert(updated)
        messageRecorder.record(ShoppingMessageEncoder.encode(updated))
    }

    suspend fun deleteItem(id: String) {
        shoppingDao.deleteById(id)
        messageRecorder.record(ShoppingMessageEncoder.tombstone(id))
    }

    /**
     * Restore items from a backup. Ids and timestamps come from the archive, so this
     * upserts the same rows rather than duplicating them — running a restore twice is a
     * no-op. Recording the changes means a restored list syncs out to the household like
     * any other edit. Never deletes: a restore only ever adds back.
     */
    suspend fun importItems(items: List<ShoppingItemEntity>) {
        if (items.isEmpty()) return
        items.forEach { shoppingDao.upsert(it) }
        messageRecorder.record(items.flatMap { ShoppingMessageEncoder.encode(it) })
    }

    /**
     * Does the list actually show this line? Mirrors the filter in `ShoppingListViewModel.items`:
     * a hand-added line always shows, a recipe line only for as long as the pantry does not
     * cover it. Staples are not tested here — [addFromRecipe] never writes one.
     */
    private fun isVisible(item: ShoppingItemEntity, pantryNames: Set<String>): Boolean =
        item.manual || !IngredientMatch.containsLike(pantryNames, item.text)

    /**
     * Add a recipe's ingredients to the list (amount → quantity). [sourceDate] tags the
     * items with their planned day so the "not found" flow can find the dish to replace.
     *
     * Every ingredient becomes a row — basics like salt included: whether one is needed is
     * the pantry's call, which the household edits (GitHub #26), not a built-in list. Hiding
     * pantry-covered rows is the view layer's job (`ShoppingListViewModel`), and keeping the
     * row means it stays syncable and resurfaces via the "brauch ich doch" chip or once the
     * pantry item is gone.
     */
    suspend fun addFromRecipe(
        recipe: RecipeWithDetails,
        sourceDate: String? = null,
        scale: Double = 1.0,
    ): ShoppingAddUndo? {
        // Idempotent per dish: while this recipe's ingredients are still on the list, don't add
        // them again (a second tap must not double the quantities). Scoped to the planned day
        // when there is one — there a ticked line still counts, since "already bought for that
        // day" is precisely what should block a re-add — otherwise (recipe-screen add) to the
        // recipe's open lines across all days. The replace-the-dish flow deletes the old lines
        // first, so the incoming dish is never blocked.
        //
        // "Still on the list" has to mean *visible*. A line the pantry covers is invisible and
        // out of the user's reach, so it must not veto the add: letting it do so is what left a
        // dish permanently un-addable once its visible lines were gone (issue #9).
        val rid = recipe.recipe.id
        val pantryNames = pantryRepository.stockedNames()
        val existing =
            if (sourceDate != null) linesOf(rid, sourceDate)
            else linesOf(rid).filterNot { it.checked }
        if (existing.any { isVisible(it, pantryNames) }) return null
        // Nothing of it is visible any more: start from a clean slate instead of piling the
        // quantities onto lines nobody can see.
        subtract(existing, rid, sourceDate)

        val created = mutableListOf<String>()
        val modified = mutableListOf<ShoppingItemEntity>()
        recipe.foods.sortedBy { it.position }
            .forEach { ingredient ->
                val (id, before) = addItemTracked(
                    text = ingredient.name,
                    quantity = Numbers.scaleQuantity(ingredient.quantity, scale),
                    unit = ingredient.unit,
                    sourceRecipeId = recipe.recipe.id,
                    sourceDate = sourceDate,
                ) ?: return@forEach
                if (before == null) created += id else modified += before
            }
        return ShoppingAddUndo(created, modified).takeIf { created.isNotEmpty() || modified.isNotEmpty() }
    }

    /**
     * Put the list back exactly as it stood before one [addFromRecipe] call: rows the call
     * created are removed, rows it summed into are restored to their old quantity and source
     * set. Rows created *and then* added to again by a second line of the same recipe are
     * simply removed — their "before" state belongs to this same call and must not survive.
     *
     * Not a general "remove this recipe": that is [removeOpenForRecipe].
     */
    suspend fun undoAddFromRecipe(undo: ShoppingAddUndo) {
        val createdIds = undo.created.toSet()
        // A recipe naming an ingredient twice touched the row twice: only the first is "before".
        undo.modified.filterNot { it.id in createdIds }.distinctBy { it.id }.forEach { before ->
            shoppingDao.upsert(before)
            messageRecorder.record(ShoppingMessageEncoder.encode(before))
        }
        undo.created.forEach { id ->
            shoppingDao.deleteById(id)
            messageRecorder.record(ShoppingMessageEncoder.tombstone(id))
        }
    }

    /**
     * "Ingredient not found → replace the dish": take the old dish's share for [date] off
     * the open items and add the alternative recipe's ingredients instead.
     */
    suspend fun replaceMealContribution(
        oldRecipeId: String,
        date: String,
        newRecipe: RecipeWithDetails,
        scale: Double = 1.0,
    ) {
        subtract(linesOf(oldRecipeId, date).filterNot { it.checked }, oldRecipeId, date)
        addFromRecipe(newRecipe, sourceDate = date, scale = scale)
    }
}
