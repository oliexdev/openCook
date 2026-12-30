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

import com.food.opencook.data.backup.toBackup
import com.food.opencook.data.backup.toEntity
import com.food.opencook.data.local.dao.PantryDao
import com.food.opencook.data.local.dao.ShoppingDao
import com.food.opencook.data.local.entity.IngredientEntity
import com.food.opencook.data.local.entity.PantryItemEntity
import com.food.opencook.data.local.entity.RecipeEntity
import com.food.opencook.data.local.entity.ShoppingItemEntity
import com.food.opencook.data.local.relation.RecipeWithDetails
import com.food.opencook.repository.PantryRepository
import com.food.opencook.repository.ShoppingRepository
import com.food.opencook.sync.Hlc
import com.food.opencook.sync.MessageCodec
import com.food.opencook.sync.MessageRecorder
import com.food.opencook.sync.ShoppingMessageEncoder
import com.food.opencook.sync.Stamper
import com.food.opencook.sync.SyncTrigger
import com.food.opencook.util.ShoppingContributions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** In-memory shopping store: enough of the DAO for the consolidation/provenance paths. */
private class InMemoryShoppingDao : ShoppingDao {
    val items = mutableListOf<ShoppingItemEntity>()
    override fun observeAll(): Flow<List<ShoppingItemEntity>> = throw NotImplementedError()
    override suspend fun getById(id: String): ShoppingItemEntity? = items.find { it.id == id }
    override suspend fun findOpenByText(text: String): ShoppingItemEntity? =
        items.find { !it.checked && it.text.equals(text, ignoreCase = true) }
    override suspend fun getChecked(): List<ShoppingItemEntity> = items.filter { it.checked }
    override suspend fun getAll(): List<ShoppingItemEntity> = items.toList()
    override suspend fun getByRecipe(recipeId: String): List<ShoppingItemEntity> =
        items.filter { recipeId in it.sourceRecipeIds?.split(',').orEmpty() }
    override suspend fun distinctTexts(): List<String> = items.map { it.text }.distinct()
    override suspend fun upsert(item: ShoppingItemEntity) {
        items.removeAll { it.id == item.id }
        items += item
    }
    override suspend fun deleteById(id: String) { items.removeAll { it.id == id } }
}

/** Pantry store with real contents, so the "pantry covers this line" paths can be exercised. */
private class InMemoryPantryDao(vararg stocked: String) : PantryDao {
    val items = stocked.map { PantryItemEntity(it, it, 0, 0) }.toMutableList()
    override fun observeAll(): Flow<List<PantryItemEntity>> = throw NotImplementedError()
    override suspend fun getById(id: String): PantryItemEntity? = items.find { it.id == id }
    override suspend fun findByName(name: String): PantryItemEntity? =
        items.find { it.name.equals(name, ignoreCase = true) }
    override suspend fun allNames(): List<String> = items.map { it.name }
    override suspend fun getAll(): List<PantryItemEntity> = items.toList()
    override suspend fun upsert(item: PantryItemEntity) {
        items.removeAll { it.id == item.id }
        items += item
    }
    override suspend fun deleteById(id: String) { items.removeAll { it.id == id } }
}

private class NoopPantryDao : PantryDao {
    override fun observeAll(): Flow<List<PantryItemEntity>> = throw NotImplementedError()
    override suspend fun getById(id: String): PantryItemEntity? = null
    override suspend fun findByName(name: String): PantryItemEntity? = null
    override suspend fun allNames(): List<String> = emptyList()
    override suspend fun getAll(): List<PantryItemEntity> = emptyList()
    override suspend fun upsert(item: PantryItemEntity) {}
    override suspend fun deleteById(id: String) {}
}

private class NoopMessageDao : com.food.opencook.data.local.dao.MessageDao {
    override suspend fun insert(message: com.food.opencook.data.local.entity.MessageEntity) {}
    override suspend fun insertAll(messages: List<com.food.opencook.data.local.entity.MessageEntity>) {}
    override suspend fun maxTimestamp(dataset: String, rowId: String, column: String): String? = null
    override suspend fun maxTimestamp(): String? = null
    override suspend fun all(): List<com.food.opencook.data.local.entity.MessageEntity> = emptyList()
    override suspend fun since(cursor: String): List<com.food.opencook.data.local.entity.MessageEntity> = emptyList()
    override suspend fun forRow(dataset: String, rowId: String): List<com.food.opencook.data.local.entity.MessageEntity> = emptyList()
    override suspend fun hasValue(dataset: String, rowId: String, column: String, value: String): Boolean = false
    override suspend fun existingTimestamps(timestamps: List<String>): List<String> = emptyList()
    override suspend fun count(): Int = 0
}

private class SeqStamper : Stamper {
    private var n = 0L
    override suspend fun stamp(): Hlc = Hlc(1_000 + n++, 0, "T")
}

class ShoppingConsolidationTest {

    private fun repo(dao: ShoppingDao, pantryDao: PantryDao = NoopPantryDao()): ShoppingRepository {
        val recorder = MessageRecorder(NoopMessageDao(), SeqStamper(), object : SyncTrigger {
            override fun requestSync() {}
        })
        return ShoppingRepository(dao, recorder, PantryRepository(pantryDao, recorder))
    }

    @Test
    fun `manual add sets the manual flag`() = runTest {
        val dao = InMemoryShoppingDao()
        repo(dao).addItem("Salz", manual = true)
        assertEquals(1, dao.items.size)
        assertTrue(dao.items.single().manual)
    }

    @Test
    fun `recipe add is not manual and records its source in the id set`() = runTest {
        val dao = InMemoryShoppingDao()
        repo(dao).addItem("Zwiebeln", quantity = 2.0, sourceRecipeId = "r1")
        val item = dao.items.single()
        assertFalse(item.manual)
        assertEquals("r1", item.sourceRecipeIds)
    }

    @Test
    fun `a manual touch latches manual on a consolidated line`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addItem("Nudeln", quantity = 400.0, unit = "g", sourceRecipeId = "r1") // recipe first
        r.addItem("Nudeln", quantity = 100.0, unit = "g", manual = true)          // then manual
        val item = dao.items.single()
        assertTrue(item.manual)
        assertEquals(500.0, item.quantity!!, 0.0001)
    }

    /** #56: pantry "add to list" onto a pantry-hidden recipe line with another unit. */
    @Test
    fun `a manual add latches manual even when the units differ`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao, InMemoryPantryDao("Milch"))
        r.addItem("Milch", quantity = 200.0, unit = "ml", sourceRecipeId = "r1") // hidden by pantry
        r.addItem("Milch", manual = true)
        val item = dao.items.single()
        assertTrue(item.manual)
        assertEquals(200.0, item.quantity!!, 0.0001)
        assertEquals("ml", item.unit)
    }

    /** #56: "Need it anyway" must un-hide a line even when pantry and recipe share the name. */
    @Test
    fun `markManual un-hides a pantry-covered recipe line`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao, InMemoryPantryDao("Milch"))
        r.addItem("Milch", quantity = 200.0, unit = "ml", sourceRecipeId = "r1")
        r.markManual(dao.items.single().id)
        assertTrue(dao.items.single().manual)
    }

    /** A dish for the add paths. */
    private fun recipe(id: String, vararg ingredients: Pair<String, Double>, unit: String = "g"): RecipeWithDetails =
        RecipeWithDetails(
            recipe = RecipeEntity(id = id, name = "R-$id", createdAt = 0, updatedAt = 0),
            ingredients = ingredients.mapIndexed { i, (name, qty) ->
                IngredientEntity(id = "$id-$i", recipeId = id, position = i, quantity = qty, unit = unit, name = name)
            },
            instructions = emptyList(),
            images = emptyList(),
            nutrition = null,
        )

    @Test
    fun `addFromRecipe is idempotent per planned day`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        val rec = recipe("r1", "Zwiebeln" to 500.0)
        r.addFromRecipe(rec, sourceDate = "2026-06-15")
        r.addFromRecipe(rec, sourceDate = "2026-06-15") // second tap → no-op
        assertEquals(1, dao.items.size)
        assertEquals(500.0, dao.items.single().quantity!!, 0.0001)
    }

    @Test
    fun `addFromRecipe is idempotent for the recipe-screen add`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        val rec = recipe("r1", "Zwiebeln" to 500.0)
        r.addFromRecipe(rec) // no date (recipe screen)
        r.addFromRecipe(rec)
        assertEquals(1, dao.items.size)
    }

    @Test
    fun `addFromRecipe keeps basics like salt - only the pantry decides`() = runTest {
        val dao = InMemoryShoppingDao()
        // GitHub #26: what counts as "always at home" differs per household, so no built-in
        // list drops salt here; a household that has it keeps it in the pantry.
        repo(dao).addFromRecipe(recipe("r1", "Zwiebeln" to 500.0, "Salz" to 5.0))
        assertEquals(listOf("Zwiebeln", "Salz"), dao.items.map { it.text })
    }

    /** Issue #9: clearing the list must not leave a dish permanently un-addable. */
    @Test
    fun `a recipe can be added again once its visible lines are gone`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        val rec = recipe("r1", "Zwiebeln" to 500.0, "Salz" to 5.0)
        r.addFromRecipe(rec)
        dao.items.map { it.id }.forEach { r.deleteItem(it) } // user wipes the list
        assertTrue(dao.items.isEmpty())

        r.addFromRecipe(rec)
        assertEquals(listOf("Zwiebeln", "Salz"), dao.items.map { it.text })
    }

    @Test
    fun `a pantry-covered leftover neither blocks nor inflates a re-add`() = runTest {
        val dao = InMemoryShoppingDao()
        // Onions are in stock, so the line this add writes is invisible from the start.
        val r = repo(dao, InMemoryPantryDao("Zwiebeln"))
        val rec = recipe("r1", "Zwiebeln" to 500.0)
        r.addFromRecipe(rec)
        assertEquals(1, dao.items.size)

        assertNotNull(r.addFromRecipe(rec)) // not vetoed by the row nobody can see
        assertEquals(1, dao.items.size)
        assertEquals(500.0, dao.items.single().quantity!!, 0.0001) // replaced, not summed to 1000
    }

    @Test
    fun `the cleanup leaves a line another dish also needs`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao, InMemoryPantryDao("Zwiebeln"))
        r.addFromRecipe(recipe("r1", "Zwiebeln" to 500.0))
        r.addFromRecipe(recipe("r2", "Zwiebeln" to 200.0))
        assertEquals("r1,r2", dao.items.single().sourceRecipeIds)

        r.addFromRecipe(recipe("r1", "Zwiebeln" to 500.0))
        // r2 still needs it, so the shared line survives — and r1 counts once, not twice.
        assertEquals("r2,r1", dao.items.single().sourceRecipeIds)
        assertEquals(700.0, dao.items.single().quantity!!, 0.0001)
    }

    @Test
    fun `a visible line still blocks a second add`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        val rec = recipe("r1", "Zwiebeln" to 500.0)
        r.addFromRecipe(rec)
        assertNull(r.addFromRecipe(rec))
        assertEquals(500.0, dao.items.single().quantity!!, 0.0001)
    }

    @Test
    fun `consolidation collects every contributing recipe`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addItem("Zwiebeln", quantity = 1.0, sourceRecipeId = "r1")
        r.addItem("Zwiebeln", quantity = 2.0, sourceRecipeId = "r2")
        r.addItem("Zwiebeln", quantity = 1.0, sourceRecipeId = "r1") // dup id ignored
        val item = dao.items.single()
        assertEquals("r1,r2", item.sourceRecipeIds)
        assertEquals(4.0, item.quantity!!, 0.0001)
    }

    // --- One line per ingredient, each dish with its own share of it (#68) --------------

    private val names = mapOf("r1" to "Tomato Soup", "r2" to "Rice Pilaf")

    @Test
    fun `different units stand side by side instead of being dropped`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addFromRecipe(recipe("r1", "Rice" to 2.0, unit = "cups"))
        r.addFromRecipe(recipe("r2", "Rice" to 300.0))
        val item = dao.items.single()
        assertNull(item.quantity) // no single total; an older app shows just "Rice"
        assertNull(item.unit)
        assertEquals(listOf("Tomato Soup (2 cups)", "Rice Pilaf (300 g)"), ShoppingContributions.neededFor(item, names))
        assertEquals("2 cups + 300 g", ShoppingContributions.amountText(item))

        // A second tap on a dish whose only line was started by another one changes nothing.
        assertNull(r.addFromRecipe(recipe("r2", "Rice" to 300.0)))

        // With the cups gone, the rest has a total again.
        r.removeOpenForRecipe("r1")
        assertEquals(300.0, dao.items.single().quantity!!, 0.0001)
        assertEquals("g", dao.items.single().unit)
        assertEquals(listOf("Rice Pilaf"), ShoppingContributions.neededFor(dao.items.single(), names))
    }

    @Test
    fun `one dish may need the same ingredient in two units`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addItem("Butter", quantity = 100.0, unit = "g", sourceRecipeId = "r1")
        r.addItem("Butter", quantity = 1.0, unit = "EL", sourceRecipeId = "r1")
        r.addItem("Butter", quantity = 50.0, unit = "g", sourceRecipeId = "r1")
        r.addItem("Butter", quantity = 2.0, unit = "EL", sourceRecipeId = "gone") // recipe not on this phone
        val item = dao.items.single()
        assertEquals("150 g + 3 EL", ShoppingContributions.amountText(item))
        assertEquals(listOf("Tomato Soup (150 g + 1 EL)"), ShoppingContributions.neededFor(item, names))
    }

    @Test
    fun `a total is split by dish, but one dish alone does not repeat it`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addItem("Milch", manual = true)
        r.addItem("Milch", quantity = 0.1, unit = "l", sourceRecipeId = "r1")
        assertEquals("0.1 l", ShoppingContributions.amountText(dao.items.single()))
        assertEquals(listOf("Tomato Soup"), ShoppingContributions.neededFor(dao.items.single(), names))

        r.addItem("Milch", quantity = 0.2, unit = "l", sourceRecipeId = "r2")
        assertEquals("0.3 l", ShoppingContributions.amountText(dao.items.single()))
        assertEquals(
            listOf("Tomato Soup (0.1 l)", "Rice Pilaf (0.2 l)"),
            ShoppingContributions.neededFor(dao.items.single(), names),
        )
    }

    /** Lines from before the shares existed, or changed by a phone that doesn't know them. */
    @Test
    fun `a line without trustworthy shares keeps its amount`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        dao.upsert(
            ShoppingItemEntity(
                id = "old", text = "Nudeln", quantity = 500.0, unit = "g",
                sourceRecipeId = "r1", sourceDate = "2026-08-15", sourceRecipeIds = "r1,r2",
                createdAt = 0, updatedAt = 0,
            ),
        )
        r.addItem("Nudeln", quantity = 100.0, unit = "g", sourceRecipeId = "r3")
        assertEquals(600.0, dao.items.single().quantity!!, 0.0001)
        assertEquals("r1,r2,r3", dao.items.single().sourceRecipeIds)
        r.removeOpenForRecipe("r1") // its part of the 500 g is unknown, so nothing is taken
        assertEquals(600.0, dao.items.single().quantity!!, 0.0001)

        // An older app summed 50 g on top without touching the shares.
        dao.upsert(dao.items.single().copy(quantity = 650.0))
        r.addItem("Nudeln", quantity = 10.0, unit = "g", sourceRecipeId = "r3")
        assertEquals(660.0, dao.items.single().quantity!!, 0.0001)
    }

    @Test
    fun `the shares survive backup and sync encoding`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addItem("Rice", quantity = 2.0, unit = "cups", sourceRecipeId = "r1", sourceDate = "2026-08-15")
        r.addItem("Rice", quantity = 300.0, unit = "g", sourceRecipeId = "r2")
        val item = dao.items.single()
        assertEquals(item, item.toBackup().toEntity())
        val sent = ShoppingMessageEncoder.encode(item).single { it.column == "contributions" }
        assertEquals(item.contributions, MessageCodec.decodeString(sent.value))
    }

    // --- Undo of a single "add this dish to the list" ---------------------------------

    @Test
    fun `undo removes the rows the add created`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        val undo = r.addFromRecipe(recipe("r1", "Zwiebeln" to 500.0, "Karotten" to 100.0), sourceDate = "2026-08-15")
        assertEquals(2, dao.items.size)
        r.undoAddFromRecipe(undo!!)
        assertTrue(dao.items.isEmpty())
    }

    /** The whole reason the undo carries a snapshot: a line summed into somebody else's row
     *  has to give back exactly its own share, not take the row with it. */
    @Test
    fun `undo restores a row another dish had contributed to`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addFromRecipe(recipe("r1", "Nudeln" to 400.0), sourceDate = "2026-08-15")
        val undo = r.addFromRecipe(recipe("r2", "Nudeln" to 100.0), sourceDate = "2026-08-15")
        assertEquals(500.0, dao.items.single().quantity!!, 0.0001)

        r.undoAddFromRecipe(undo!!)
        val item = dao.items.single()
        assertEquals(400.0, item.quantity!!, 0.0001)
        assertEquals("r1", item.sourceRecipeIds)
    }

    @Test
    fun `undo restores a row the same add merged into twice`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addFromRecipe(recipe("r1", "Butter" to 1.0, unit = "EL"))
        val before = dao.items.single()
        val undo = r.addFromRecipe(recipe("r2", "Butter" to 100.0, "Butter" to 50.0))
        r.undoAddFromRecipe(undo!!)
        assertEquals(before, dao.items.single())
    }

    /** Two lines of the *same* recipe landing on one row: the row is this call's own doing,
     *  so undo must delete it rather than restore a "before" that never existed. */
    @Test
    fun `undo drops a row the same add both created and merged into`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        val undo = r.addFromRecipe(recipe("r1", "Zwiebeln" to 1.0, "Zwiebeln" to 2.0), sourceDate = "2026-08-15")
        assertEquals(3.0, dao.items.single().quantity!!, 0.0001)
        r.undoAddFromRecipe(undo!!)
        assertTrue(dao.items.isEmpty())
    }

    // --- Deleting a planned dish takes its own lines back off the list ----------------

    @Test
    fun `deleting a dish removes the lines only it contributed`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addFromRecipe(recipe("r1", "Basilikum" to 1.0), sourceDate = "2026-08-15")
        val removed = r.removeContributionOf("r1", "2026-08-15")
        assertEquals(1, removed.size)
        assertTrue(dao.items.isEmpty())
    }

    @Test
    fun `a line another dish also contributed to goes back to that dish's share`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addFromRecipe(recipe("r1", "Nudeln" to 400.0), sourceDate = "2026-08-15")
        r.addFromRecipe(recipe("r2", "Nudeln" to 100.0), sourceDate = "2026-08-15")

        val before = dao.items.single()
        val removed = r.removeContributionOf("r1", "2026-08-15")
        val item = dao.items.single()
        assertEquals(100.0, item.quantity!!, 0.0001)
        assertEquals("r2", item.sourceRecipeIds)
        assertEquals("r2", item.sourceRecipeId) // provenance passes on to who is left

        r.importItems(removed)
        assertEquals(before, dao.items.single())
    }

    /** Already in the trolley — changing the plan does not un-buy it. */
    @Test
    fun `a checked line survives`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addFromRecipe(recipe("r1", "Zwiebeln" to 500.0), sourceDate = "2026-08-15")
        r.setChecked(dao.items.single().id, true)

        assertTrue(r.removeContributionOf("r1", "2026-08-15").isEmpty())
        assertEquals(1, dao.items.size)
    }

    /** The removed rows come back byte-for-byte, so the deletion's Undo is complete. */
    @Test
    fun `removed lines can be restored`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addFromRecipe(recipe("r1", "Zwiebeln" to 500.0, "Hefe" to 1.0), sourceDate = "2026-08-15")
        val before = dao.items.sortedBy { it.text }.toList()

        val removed = r.removeContributionOf("r1", "2026-08-15")
        assertTrue(dao.items.isEmpty())
        r.importItems(removed)
        assertEquals(before, dao.items.sortedBy { it.text })
    }

    /** The same dish on two days shares one row; deleting a day takes only that day's share. */
    @Test
    fun `deleting one of two days leaves the other its share`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addFromRecipe(recipe("r1", "Zwiebeln" to 500.0), sourceDate = "2026-08-18")
        r.addFromRecipe(recipe("r1", "Zwiebeln" to 500.0), sourceDate = "2026-08-21")
        assertEquals("2026-08-18", dao.items.single().sourceDate)
        assertEquals(1000.0, dao.items.single().quantity!!, 0.0001)

        r.removeContributionOf("r1", "2026-08-18", stillPlanned = listOf("2026-08-21"))
        assertEquals(500.0, dao.items.single().quantity!!, 0.0001)
        assertEquals("2026-08-21", dao.items.single().sourceDate)

        r.removeContributionOf("r1", "2026-08-21")
        assertTrue(dao.items.isEmpty())
    }

    /** Shopped for once but planned twice: the one share has to feed the day that is left. */
    @Test
    fun `a share stays while another planned day has none of its own`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addFromRecipe(recipe("r1", "Zwiebeln" to 500.0), sourceDate = "2026-08-18")
        assertTrue(r.removeContributionOf("r1", "2026-08-18", stillPlanned = listOf("2026-08-21")).isEmpty())
        assertTrue(r.removeContributionOf("r1", "2026-08-18", stillPlanned = listOf("2026-08-18")).isEmpty())
        assertEquals(500.0, dao.items.single().quantity!!, 0.0001)
    }

    @Test
    fun `a hand-added line outlives the dish that joined it`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addItem("Milch", manual = true)
        r.addFromRecipe(recipe("r1", "Milch" to 200.0), sourceDate = "2026-08-15")
        assertEquals(200.0, dao.items.single().quantity!!, 0.0001)
        r.removeOpenForRecipe("r1")
        val item = dao.items.single()
        assertNull(item.quantity)
        assertNull(item.sourceRecipeIds)
        assertTrue(item.manual)
    }

    /** Shares follow the dish to its new day, also on a line another dish started. */
    @Test
    fun `moving a dish moves its share only`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        r.addFromRecipe(recipe("r1", "Nudeln" to 400.0), sourceDate = "2026-08-15")
        r.addFromRecipe(recipe("r2", "Nudeln" to 100.0), sourceDate = "2026-08-15")
        r.moveSource("r2", "2026-08-15", "2026-08-17")
        assertTrue(r.hasItemsFor("r1", "2026-08-15"))
        assertFalse(r.hasItemsFor("r2", "2026-08-15"))
        assertFalse(r.isProcured("r2", "2026-08-17"))
        r.setChecked(dao.items.single().id, true)
        assertTrue(r.isProcured("r2", "2026-08-17"))
    }

    @Test
    fun `a repeat add reports nothing to undo`() = runTest {
        val dao = InMemoryShoppingDao()
        val r = repo(dao)
        val rec = recipe("r1", "Zwiebeln" to 500.0)
        assertTrue(r.addFromRecipe(rec, sourceDate = "2026-08-15") != null)
        assertEquals(null, r.addFromRecipe(rec, sourceDate = "2026-08-15"))
        assertEquals(1, dao.items.size)
    }

    /** #69: "For the dough:" structures the recipe, nobody can buy it. */
    @Test
    fun `ingredient headings stay off the shopping list`() = runTest {
        val dao = InMemoryShoppingDao()
        val dish = recipe("r1", "Mehl" to 250.0).let {
            it.copy(ingredients = listOf(IngredientEntity("h", "r1", -1, null, null, "Für den Teig:")) + it.ingredients)
        }
        repo(dao).addFromRecipe(dish)
        assertEquals(listOf("Mehl"), dao.items.map { it.text })
    }
}
