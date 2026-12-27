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

package com.food.opencook.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.food.opencook.data.local.dao.GroceryOverrideDao
import com.food.opencook.data.local.dao.IngredientLinkDao
import com.food.opencook.data.local.dao.JobDao
import com.food.opencook.data.local.dao.MealDayDao
import com.food.opencook.data.local.dao.MealPlanDao
import com.food.opencook.data.local.dao.MessageDao
import com.food.opencook.data.local.dao.PantryDao
import com.food.opencook.data.local.dao.ProductCacheDao
import com.food.opencook.data.local.dao.RecipeDao
import com.food.opencook.data.local.dao.RecipeLikeDao
import com.food.opencook.data.local.dao.ShoppingDao
import com.food.opencook.data.local.entity.GroceryOverrideEntity
import com.food.opencook.data.local.entity.ImageEntity
import com.food.opencook.data.local.entity.IngredientLinkEntity
import com.food.opencook.data.local.entity.MealDayEntity
import com.food.opencook.data.local.entity.MealPlanEntity
import com.food.opencook.data.local.entity.IngredientEntity
import com.food.opencook.data.local.entity.InstructionEntity
import com.food.opencook.data.local.entity.JobEntity
import com.food.opencook.data.local.entity.MessageEntity
import com.food.opencook.data.local.entity.NutritionEntity
import com.food.opencook.data.local.entity.RecipeEntity
import com.food.opencook.data.local.entity.RecipeLikeEntity
import com.food.opencook.data.local.entity.PantryItemEntity
import com.food.opencook.data.local.entity.ProductCacheEntity
import com.food.opencook.data.local.entity.ShoppingItemEntity

@Database(
    entities = [
        RecipeEntity::class,
        IngredientEntity::class,
        InstructionEntity::class,
        NutritionEntity::class,
        ImageEntity::class,
        JobEntity::class,
        MessageEntity::class,
        ShoppingItemEntity::class,
        PantryItemEntity::class,
        MealPlanEntity::class,
        MealDayEntity::class,
        RecipeLikeEntity::class,
        ProductCacheEntity::class,
        GroceryOverrideEntity::class,
        IngredientLinkEntity::class,
    ],
    // v1: the final, collapsed schema for the first public release. The dev-time
    // migration chain (2..17) was squashed here since no published version ever
    // shipped and old local data is disposable (it re-syncs from the server log).
    // exportSchema=true commits app/schemas/.../1.json as the baseline for real
    // migrations from this version onward.
    // v2: recipes.mealTypes (nullable TEXT; null = "lunch + dinner" default).
    // v3: grocery_overrides (learned "name → aisle" corrections; synced).
    // v4: ingredient_links (learned "not the same product" distinctions; synced).
    // v5: meal_plan.slot (nullable TEXT; null = the primary slot, resolved at read time).
    // v8: shopping_items.contributions (nullable TEXT; which dish wants how much of a line).
    version = 8,
    exportSchema = true,
)
abstract class OpenCookDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao
    abstract fun jobDao(): JobDao
    abstract fun messageDao(): MessageDao
    abstract fun shoppingDao(): ShoppingDao
    abstract fun pantryDao(): PantryDao
    abstract fun mealPlanDao(): MealPlanDao
    abstract fun mealDayDao(): MealDayDao
    abstract fun recipeLikeDao(): RecipeLikeDao
    abstract fun productCacheDao(): ProductCacheDao
    abstract fun groceryOverrideDao(): GroceryOverrideDao
    abstract fun ingredientLinkDao(): IngredientLinkDao
}
