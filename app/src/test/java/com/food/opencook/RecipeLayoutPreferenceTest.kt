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

package com.food.opencook

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.food.opencook.data.settings.SettingsRepository
import com.food.opencook.ui.recipes.RecipeLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecipeLayoutPreferenceTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun cycleStartsOnPhotoAndOldValuesFallBack() {
        assertEquals(RecipeLayout.PHOTO, RecipeLayout.fromStored(null))
        assertEquals(RecipeLayout.PHOTO, RecipeLayout.fromStored("missing"))
        assertEquals(RecipeLayout.COMPACT, RecipeLayout.PHOTO.next())
        assertEquals(RecipeLayout.LIST, RecipeLayout.COMPACT.next())
        assertEquals(RecipeLayout.PHOTO, RecipeLayout.LIST.next())
    }

    @Test
    fun keepsLayoutWhenDataStoreReopens() = runBlocking {
        val file = folder.root.resolve("settings.preferences_pb")
        val writer = Job()
        try {
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + writer)) { file }
            SettingsRepository(store).setRecipeLayout(RecipeLayout.LIST.name)
        } finally {
            writer.cancelAndJoin()
        }
        val reader = Job()
        try {
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + reader)) { file }
            assertEquals(RecipeLayout.LIST, RecipeLayout.fromStored(SettingsRepository(store).recipeLayout.first()))
        } finally {
            reader.cancelAndJoin()
        }
    }
}
