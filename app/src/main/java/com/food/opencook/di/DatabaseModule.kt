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

package com.food.opencook.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.food.opencook.data.local.OpenCookDatabase
import com.food.opencook.data.local.RoomTransactor
import com.food.opencook.data.local.Transactor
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
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideTransactor(impl: RoomTransactor): Transactor = impl

    /** v1 → v2: the mealTypes column (nullable — null means "lunch + dinner", resolved
     *  at read time by [com.food.opencook.util.MealTypes.fromStored], deliberately not
     *  backfilled; see the KDoc there for the sync rationale). */
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE recipes ADD COLUMN mealTypes TEXT")
        }
    }

    /** v2 → v3: the learned "name → aisle" override table (see GroceryOverrideEntity). */
    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS grocery_overrides(" +
                    "name TEXT NOT NULL PRIMARY KEY, category TEXT NOT NULL, updatedAt INTEGER NOT NULL)",
            )
        }
    }

    /** v3 → v4: the learned "not the same product" distinctions table (see IngredientLinkEntity). */
    private val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS ingredient_links(" +
                    "nameA TEXT NOT NULL, nameB TEXT NOT NULL, kind TEXT NOT NULL, " +
                    "updatedAt INTEGER NOT NULL, PRIMARY KEY(nameA, nameB))",
            )
        }
    }

    /** v4 → v5: which meal of the day a planned entry occupies (nullable — null means the
     *  entry predates slots and resolves to the primary slot at read time via
     *  [com.food.opencook.ui.mealplan.MealPlanSlots.resolve]; deliberately not backfilled
     *  for the same sync reason as mealTypes above). */
    private val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE meal_plan ADD COLUMN slot TEXT")
        }
    }

    /** v5 → v6: "the rolling planner has already handled this day". Defaults to 0, which is
     *  the right answer for an existing install: every day currently in the window was put
     *  there by hand or by the old suggest button, so the planner may offer itself once. */
    private val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE meal_days ADD COLUMN autoPlanned INTEGER NOT NULL DEFAULT 0")
        }
    }

    private val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE pantry_items ADD COLUMN basic INTEGER")
            db.execSQL("ALTER TABLE recipes ADD COLUMN sourceUrl TEXT")
        }
    }

    /** v7 → v8: which dish wants how much of a shopping line (nullable — an existing line is
     *  read from its other fields, see [com.food.opencook.util.ShoppingContributions.of]). */
    private val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE shopping_items ADD COLUMN contributions TEXT")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): OpenCookDatabase =
        // v1 is the released baseline schema (see OpenCookDatabase).
        Room.databaseBuilder(context, OpenCookDatabase::class.java, "opencook.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
            .build()

    @Provides
    fun provideRecipeDao(database: OpenCookDatabase): RecipeDao = database.recipeDao()

    @Provides
    fun provideJobDao(database: OpenCookDatabase): JobDao = database.jobDao()

    @Provides
    fun provideMessageDao(database: OpenCookDatabase): MessageDao = database.messageDao()

    @Provides
    fun provideShoppingDao(database: OpenCookDatabase): ShoppingDao = database.shoppingDao()

    @Provides
    fun providePantryDao(database: OpenCookDatabase): PantryDao = database.pantryDao()

    @Provides
    fun provideMealPlanDao(database: OpenCookDatabase): MealPlanDao = database.mealPlanDao()

    @Provides
    fun provideMealDayDao(database: OpenCookDatabase): MealDayDao = database.mealDayDao()

    @Provides
    fun provideRecipeLikeDao(database: OpenCookDatabase): RecipeLikeDao = database.recipeLikeDao()

    @Provides
    fun provideProductCacheDao(database: OpenCookDatabase): ProductCacheDao = database.productCacheDao()

    @Provides
    fun provideGroceryOverrideDao(database: OpenCookDatabase): GroceryOverrideDao = database.groceryOverrideDao()

    @Provides
    fun provideIngredientLinkDao(database: OpenCookDatabase): IngredientLinkDao = database.ingredientLinkDao()
}
