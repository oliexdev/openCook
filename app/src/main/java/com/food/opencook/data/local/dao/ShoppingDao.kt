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

package com.food.opencook.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.food.opencook.data.local.entity.ShoppingItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ShoppingDao {

    // Checked items keep their position — only their styling changes in the UI.
    // Use "Abgehakte entfernen" to clear them; they are never auto-shifted.
    @Query("SELECT * FROM shopping_items ORDER BY position ASC, createdAt ASC")
    fun observeAll(): Flow<List<ShoppingItemEntity>>

    @Query("SELECT * FROM shopping_items WHERE id = :id")
    suspend fun getById(id: String): ShoppingItemEntity?

    /** An open (unchecked) item with the same name, for consolidating duplicates. */
    @Query("SELECT * FROM shopping_items WHERE checked = 0 AND text = :text COLLATE NOCASE LIMIT 1")
    suspend fun findOpenByText(text: String): ShoppingItemEntity?

    @Query("SELECT * FROM shopping_items WHERE checked = 1")
    suspend fun getChecked(): List<ShoppingItemEntity>

    @Query("SELECT * FROM shopping_items")
    suspend fun getAll(): List<ShoppingItemEntity>

    /** Every item (any state) a recipe contributed to, whether it was the first dish on the
     *  line or a later one. */
    @Query("SELECT * FROM shopping_items WHERE instr(',' || sourceRecipeIds || ',', ',' || :recipeId || ',') > 0")
    suspend fun getByRecipe(recipeId: String): List<ShoppingItemEntity>

    /** Distinct item names — one source for the add-field autocomplete. */
    @Query("SELECT DISTINCT text FROM shopping_items")
    suspend fun distinctTexts(): List<String>

    @Upsert
    suspend fun upsert(item: ShoppingItemEntity)

    @Query("DELETE FROM shopping_items WHERE id = :id")
    suspend fun deleteById(id: String)
}
