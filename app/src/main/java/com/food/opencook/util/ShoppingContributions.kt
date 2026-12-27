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

import com.food.opencook.data.local.entity.ShoppingItemEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One share of a shopping line: which dish (null = added by hand) wants how much, for which
 * planned day. A copy taken when the dish was added, not a link to the recipe's ingredient —
 * the scaling isn't recorded anywhere else, and editing the recipe must not rewrite the list.
 */
@Serializable
data class ShoppingContribution(
    val recipeId: String? = null,
    val date: String? = null,
    val quantity: Double? = null,
    val unit: String? = null,
) {
    /** Is this [recipeId]'s share — for [date], or for any day when that is null? */
    fun isFrom(recipeId: String, date: String?): Boolean =
        this.recipeId == recipeId && (date == null || this.date == date)
}

/**
 * The shares behind a shopping line (`ShoppingItemEntity.contributions`, a JSON array). There is
 * exactly one line per ingredient and units are never converted: shares in the same unit add
 * up ("500 g Nudeln"), others stand side by side ("2 cups + 300 g Rice", GitHub #68). Below
 * it, each dish says how much of that is its own ("For: Soup (2 cups), Pilaf (300 g)").
 *
 * The line's `quantity`, `unit` and `source…` fields are always derived from the shares by
 * [apply] — without an amount when there are several units — so app versions that don't know
 * the shares still read a correct line.
 */
object ShoppingContributions {
    private data class Amount(val quantity: Double?, val unit: String?) {
        override fun toString() = Numbers.displayIngredient(quantity, unit, "")
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** The shares of [item]. A line without them, or one an older app version has changed since
     *  (they no longer add up to it), falls back to what its own fields still tell. */
    fun of(item: ShoppingItemEntity): List<ShoppingContribution> {
        val stored = item.contributions?.let { runCatching { json.decodeFromString<List<ShoppingContribution>>(it) }.getOrNull() }
        if (stored != null && apply(item, stored).copy(contributions = item.contributions) == item) return stored
        val dishes = item.sourceRecipeIds?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        dishes.singleOrNull()?.let {
            return listOf(ShoppingContribution(it, item.sourceDate, item.quantity, item.unit))
        }
        // Several dishes: nobody knows who wanted how much, so the amount belongs to no one.
        return listOf(ShoppingContribution(quantity = item.quantity, unit = item.unit)) +
            dishes.map { ShoppingContribution(it, item.sourceDate.takeIf { _ -> it == item.sourceRecipeId }) }
    }

    /** [item] carrying exactly [shares]. */
    fun apply(item: ShoppingItemEntity, shares: List<ShoppingContribution>): ShoppingItemEntity {
        val total = amounts(shares).singleOrNull()
        val first = shares.firstOrNull { it.recipeId != null }
        return item.copy(
            quantity = total?.quantity,
            unit = total?.unit,
            sourceRecipeId = first?.recipeId,
            sourceDate = first?.date,
            sourceRecipeIds = shares.mapNotNull { it.recipeId }.distinct().joinToString(",").ifEmpty { null },
            contributions = json.encodeToString(shares),
        )
    }

    /** [shares] with [add] on top, summed into the same dish's share of that day if it has one. */
    fun plus(shares: List<ShoppingContribution>, add: ShoppingContribution): List<ShoppingContribution> {
        val same = shares.indexOfFirst { it.copy(quantity = null) == add.copy(quantity = null) }
        if (same < 0) return shares + add
        val summed = shares[same].copy(quantity = sum(listOf(shares[same].quantity, add.quantity)))
        return shares.toMutableList().also { it[same] = summed }
    }

    /** The whole amount of the line, "500 g" or "2 cups + 300 g"; null when no share names one. */
    fun amountText(item: ShoppingItemEntity): String? = amountText(of(item))

    /** The entries of the "For: …" line: every dish by name with its own share of the amount —
     *  left out when it is the only dish and would just repeat the line. [names] maps recipe
     *  ids to names; shares without one (added by hand, recipe gone) are only in the total. */
    fun neededFor(item: ShoppingItemEntity, names: Map<String, String>): List<String> {
        val shares = of(item)
        val total = amountText(shares)
        val dishes = shares.filter { !names[it.recipeId].isNullOrBlank() }.groupBy { names.getValue(it.recipeId!!) }
        return dishes.map { (name, own) ->
            val amount = amountText(own)
            if (amount == null || (dishes.size == 1 && amount == total)) name else "$name ($amount)"
        }
    }

    private fun amountText(shares: List<ShoppingContribution>): String? =
        amounts(shares).joinToString(" + ").ifEmpty { null }

    /** One amount per unit; shares that name none ("salt") don't count. */
    private fun amounts(shares: List<ShoppingContribution>): List<Amount> =
        shares.filter { it.quantity != null || it.unit != null }
            .groupBy { it.unit }
            .map { (unit, same) -> Amount(sum(same.map { it.quantity }), unit) }

    /** Rounded like a scaled quantity, so 0.1 + 0.2 doesn't show as 0.30000000000000004. */
    private fun sum(quantities: List<Double?>): Double? =
        Numbers.scaleQuantity(quantities.filterNotNull().takeIf { it.isNotEmpty() }?.sum(), 1.0)
}
