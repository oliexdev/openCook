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

package com.food.opencook.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One structured ingredient line: a numeric [quantity] + [unit] + [name]
 * (e.g. 400 / "g" / "Nudeln"). [quantity]/[unit] are null for non-quantifiable
 * items ("etwas Salz"). Structured (not free text) so the meal planner can scale
 * servings and the shopping list can sum same-unit amounts.
 */
@Entity(
    tableName = "ingredients",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("recipeId")],
)
data class IngredientEntity(
    @PrimaryKey val id: String,
    val recipeId: String,
    val position: Int,
    val quantity: Double?,
    val unit: String?,
    val name: String,
)

/** A sub-header between the ingredients rather than food — see [IngredientHeading]. */
val IngredientEntity.isHeading: Boolean get() = IngredientHeading.matches(quantity, unit, name)

/**
 * Sub-headers inside an ingredient list ("For the dough:"). There is no field for them:
 * schema.org keeps ingredients as one flat list, and recipe sites put the header in there as
 * a line of its own — no amount, ending in a colon. openCook reads and writes that same form,
 * so imports, sync and backups carry headings without knowing about them.
 */
object IngredientHeading {

    /** An amount or a unit makes it food, whatever the name ends in ("2 tbsp paste, homemade:"). */
    fun matches(quantity: Double?, unit: String?, name: String): Boolean =
        quantity == null && unit.isNullOrBlank() && name.trimEnd().endsWith(':') && title(name).isNotEmpty()

    /** The heading as shown: "Für den Teig:" → "Für den Teig". */
    fun title(name: String): String = name.trim().trimEnd { it == ':' || it.isWhitespace() }

    /** The heading as stored: "Teig" → "Teig:". */
    fun stored(title: String): String = title(title) + ":"
}
