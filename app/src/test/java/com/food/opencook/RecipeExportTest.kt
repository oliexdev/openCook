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

import com.food.opencook.data.backup.RecipeDtoEncoder
import com.food.opencook.data.export.MarkdownLabels
import com.food.opencook.data.export.MessageText
import com.food.opencook.data.export.RecipeExporter
import com.food.opencook.data.export.RecipeMarkdown
import com.food.opencook.data.local.entity.IngredientEntity
import com.food.opencook.data.local.entity.InstructionEntity
import com.food.opencook.data.local.entity.NutritionEntity
import com.food.opencook.data.local.entity.RecipeEntity
import com.food.opencook.data.local.relation.RecipeWithDetails
import com.food.opencook.data.recipeimport.RecipeImportParser
import com.food.opencook.data.remote.dto.RecipeDto
import kotlinx.serialization.json.Json
import com.food.opencook.util.DurationFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

/**
 * The single-recipe export: the Markdown document must carry every printed section (and
 * only those), and the JSON file must stay parseable by our own import path so a shared
 * file round-trips into another openCook.
 */
class RecipeExportTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    private var previousLocale: Locale = Locale.getDefault()

    @Before
    fun pinLocale() {
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.GERMAN)
        // On a device the duration wording comes from android.icu MeasureFormat; pin a German
        // stand-in so the export assertions stay about the markdown, not about ICU's spelling.
        DurationFormat.setRenderer { h, m ->
            listOfNotNull(
                h.takeIf { it > 0 }?.let { "$it Std" },
                m.takeIf { it > 0 }?.let { "$it Min" },
            ).joinToString(" ")
        }
    }

    @After
    fun restoreLocale() = Locale.setDefault(previousLocale)

    private val labels = MarkdownLabels(
        servings = "Portionen",
        category = "Kategorie",
        prep = "Vorbereitung",
        cook = "Kochzeit",
        total = "Gesamt",
        ingredients = "Zutaten",
        ingredientsForTemplate = "Zutaten (für %1\$s)",
        servingsValueTemplate = "%1\$s Portionen",
        instructions = "Zubereitung",
        nutrition = "Nährwerte",
        nutrientHeader = "Nährwert",
        valueHeader = "Wert",
        calories = "Kalorien",
        protein = "Eiweiß",
        fat = "Fett",
        carbs = "Kohlenhydrate",
        fiber = "Ballaststoffe",
        sugar = "Zucker",
        notes = "Notizen",
        fromCookbookTemplate = "Aus „%1\$s“",
        exportedTemplate = "Exportiert aus openCook am %1\$s",
    )

    private fun sample() = RecipeWithDetails(
        recipe = RecipeEntity(
            id = "recipe-1",
            name = "Pfannkuchen",
            description = "Dünn und golden.",
            recipeYield = "4 Portionen",
            servings = 4,
            category = "Dessert",
            notes = "Teig 30 Min ruhen lassen\nMit Zucker servieren",
            tags = "süß\nschnell",
            lastCookedAt = "2026-07-01",
            cookbook = "Omas Küche",
            prepTime = "PT10M",
            cookTime = "PT1H20M",
            totalTime = "PT90M",
            sourcePhotoId = null,
            householdId = null,
            createdAt = 1_700_000_000_000,
            updatedAt = 1_700_000_500_000,
        ),
        ingredients = listOf(
            IngredientEntity("ing-1", "recipe-1", 0, 250.0, "g", "Mehl"),
            IngredientEntity("ing-2", "recipe-1", 1, 3.0, null, "Eier"),
            IngredientEntity("ing-3", "recipe-1", 2, null, null, "Salz"),
        ),
        instructions = listOf(
            InstructionEntity("step-1", "recipe-1", 0, "Alles verrühren."),
            InstructionEntity("step-2", "recipe-1", 1, "In der Pfanne backen."),
        ),
        images = emptyList(),
        nutrition = NutritionEntity("recipe-1", "560 kcal", "17 g", "22 g", "70 g", null, "3 g", "pro Portion"),
    )

    // --- Markdown ---

    @Test
    fun markdownCarriesEverySection() {
        val md = RecipeMarkdown.render(sample(), labels, imageDataUri = null, exportDate = "22.07.2026")
        assertTrue(md.startsWith("# Pfannkuchen\n"))
        // Description is the italic lede between title and meta strip.
        assertTrue(md.contains("*Dünn und golden.*"))
        assertTrue(md.contains("**Kategorie:** Dessert"))
        assertTrue(md.contains("**Portionen:** 4 ·"))
        assertTrue(md.contains("**Vorbereitung:** 10 Min"))
        assertTrue(md.contains("**Kochzeit:** 1 Std 20 Min"))
        assertTrue(md.contains("**Gesamt:** 1 Std 30 Min"))
        // A rule closes the header block before the content.
        assertTrue(md.contains("---\n\n## Zutaten (für 4 Portionen)"))
        // Amounts are bold, cookbook-style; a bare ingredient stays plain.
        assertTrue(md.contains("- **250 g** Mehl"))
        assertTrue(md.contains("- **3** Eier"))
        assertTrue(md.contains("- Salz"))
        assertTrue(md.contains("## Zubereitung"))
        assertTrue(md.contains("1. Alles verrühren."))
        assertTrue(md.contains("2. In der Pfanne backen."))
        // The basis is the value column's header, not a heading suffix.
        assertTrue(md.contains("## Nährwerte"))
        assertFalse(md.contains("## Nährwerte (pro Portion)"))
        assertTrue(md.contains("| Nährwert"))
        assertTrue(md.contains("| pro Portion"))
        assertTrue(md.contains("| Kalorien"))
        assertTrue(md.contains("| 560 kcal"))
        assertTrue(md.contains("## Notizen"))
        assertTrue(md.contains("> Teig 30 Min ruhen lassen"))
        assertTrue(md.contains("> Mit Zucker servieren"))
        // Tags as code-span chips, footer as italic small print.
        assertTrue(md.contains("`süß` · `schnell`"))
        assertTrue(md.contains("---\n*Aus „Omas Küche“ · Exportiert aus openCook am 22.07.2026*"))
    }

    @Test
    fun emptySectionsAreOmittedEntirely() {
        val bare = sample().copy(
            recipe = sample().recipe.copy(
                description = null, notes = null, tags = null, cookbook = null,
                category = null, prepTime = null, cookTime = null, totalTime = null,
                servings = null, recipeYield = null,
            ),
            nutrition = null,
        )
        val md = RecipeMarkdown.render(bare, labels, imageDataUri = null, exportDate = null)
        assertFalse(md.contains("## Nährwerte"))
        assertFalse(md.contains("## Notizen"))
        assertFalse(md.contains("`"))          // no tag chips
        assertFalse(md.contains("Kategorie"))  // no meta strip
        assertFalse(md.contains("*Aus"))       // no footer
        assertTrue(md.contains("## Zutaten\n"))
        // Exactly one rule: the header/content divider — no footer rule.
        assertEquals(1, md.lines().count { it == "---" })
    }

    @Test
    fun photoIsAFullWidthCoverBanner() {
        val uri = "data:image/jpeg;base64,AAAA"
        val md = RecipeMarkdown.render(sample(), labels, imageDataUri = uri, exportDate = null)
        // Cover style: the banner opens the document, the title sits beneath it. The
        // exporter pre-crops the bitmap to a slim 3:1 strip, so 100% width renders as
        // a header band — a plain Markdown image would show a portrait photo full-height.
        assertTrue(md.startsWith("<img src=\"$uri\" alt=\"Pfannkuchen\" width=\"100%\">\n\n# Pfannkuchen\n"))

        val withoutImage = RecipeMarkdown.render(sample(), labels, imageDataUri = null, exportDate = null)
        assertFalse(withoutImage.contains("<img"))
    }

    @Test
    fun zeroDurationsAndBlankFieldsDoNotLeak() {
        val odd = sample().copy(
            recipe = sample().recipe.copy(prepTime = "PT0M", cookTime = null, totalTime = "PT900S"),
        )
        val md = RecipeMarkdown.render(odd, labels, imageDataUri = null, exportDate = null)
        assertFalse(md.contains("Vorbereitung"))   // zero-length duration renders nothing
        assertFalse(md.contains("PT0M"))
        assertTrue(md.contains("**Gesamt:** 15 Min")) // seconds fold into minutes
    }

    // --- JSON (the exporter serializes exactly this encoder output, pretty-printed) ---

    @Test
    fun jsonExportRoundTripsThroughOurOwnImportParser() {
        val pretty = Json(from = json) { prettyPrint = true }
        val text = pretty.encodeToString(RecipeDto.serializer(), RecipeDtoEncoder.encode(sample(), imageRef = null))
        // What foreign tools look for is in the file itself: the JSON-LD markers and
        // the flattened ingredient lines.
        assertTrue(text.contains("\"@context\": \"https://schema.org\""))
        assertTrue(text.contains("\"@type\": \"Recipe\""))
        assertTrue(text.contains("250 g Mehl"))
        // Our own import parser rebuilds DTOs (markers dropped, structured ingredients
        // preferred over the flattened lines) and still gets the recipe back intact.
        val parsed = RecipeImportParser.parse(text, json)
        assertEquals(1, parsed.size)
        assertEquals("recipe-1", parsed[0].identifier)
        assertEquals("Pfannkuchen", parsed[0].name)
        assertEquals(listOf("Mehl", "Eier", "Salz"), parsed[0].openCookIngredients.map { it.name })
        assertEquals(listOf(250.0, 3.0, null), parsed[0].openCookIngredients.map { it.quantity })
        assertTrue(parsed[0].image.isEmpty())
    }

    // --- File names ---

    @Test
    fun fileNamesAreSluggedAndNeverEmpty() {
        assertEquals("Omas-Pfannkuchen.md", RecipeExporter.exportFileName("Omas Pfannkuchen", "md"))
        assertEquals("Fisch-Chips.json", RecipeExporter.exportFileName("Fisch / \"Chips\"?", "json"))
        assertEquals("recipe.md", RecipeExporter.exportFileName(null, "md"))
        assertEquals("recipe.md", RecipeExporter.exportFileName("  ", "md"))
    }

    // --- Plain chat message (WhatsApp & co.) ---

    private val messageLabels = MessageText.RecipeLabels("Zutaten", "Zubereitung", "%1\$s Portionen")

    @Test
    fun messageReadsLikeATypedRecipe() {
        val withSource = sample().copy(recipe = sample().recipe.copy(sourceUrl = "https://www.chefkoch.de/rezepte/1"))
        assertEquals(
            """
            *Pfannkuchen*
            4 Portionen · 1 Std 30 Min

            *Zutaten*
            - 250 g Mehl
            - 3 Eier
            - Salz

            *Zubereitung*
            1. Alles verrühren.
            2. In der Pfanne backen.

            https://www.chefkoch.de/rezepte/1
            """.trimIndent(),
            MessageText.recipe(withSource, servings = null, labels = messageLabels),
        )
    }

    @Test
    fun messageScalesToTheChosenServings() {
        val text = MessageText.recipe(sample(), servings = 2, labels = messageLabels)
        assertTrue(text, text.contains("2 Portionen"))
        assertTrue(text, text.contains("- 125 g Mehl"))
        assertTrue(text, text.contains("- 1.5 Eier"))
        // Nothing the chat can't show: no Markdown headings, no nutrition table, no notes.
        assertFalse(text, text.contains("#") || text.contains("|") || text.contains("ruhen"))
    }

    @Test
    fun shoppingMessageGroupsByAisleAndSkipsEmptyOnes() {
        val text = MessageText.shoppingList(
            "Einkaufsliste",
            listOf(
                MessageText.Section("Obst & Gemüse", listOf(MessageText.Line("2", "Zwiebeln"), MessageText.Line("1", "Kürbis"))),
                MessageText.Section("Getränke", emptyList()),
                MessageText.Section("Kühlregal", listOf(MessageText.Line("200 ml", "Sahne"))),
            ),
        )
        assertEquals("*Einkaufsliste*\n\n*Obst & Gemüse*\n- 2 Zwiebeln\n- 1 Kürbis\n\n*Kühlregal*\n- 200 ml Sahne", text)
    }

    @Test
    fun planMessageIsOneLinePerDayForASingleMeal() {
        val text = MessageText.mealPlan(
            "Essensplan",
            listOf(
                MessageText.PlanDay("Mo., 15. Dez.", listOf(MessageText.PlanMeal(null, listOf(MessageText.Dish("Kürbis-Risotto"))))),
                MessageText.PlanDay("Di., 16. Dez.", listOf(MessageText.PlanMeal(null, emptyList()))),
                MessageText.PlanDay("Mi., 17. Dez.", listOf(MessageText.PlanMeal(null, listOf(MessageText.Dish("Lasagne"), MessageText.Dish("Salat"))))),
            ),
        )
        // The empty Tuesday is left out.
        assertEquals("*Essensplan*\n\nMo., 15. Dez.: Kürbis-Risotto\nMi., 17. Dez.: Lasagne, Salat", text)
    }

    @Test
    fun planMessageNamesTheMealsWhenThereAreSeveral() {
        val text = MessageText.mealPlan(
            "Essensplan",
            listOf(
                MessageText.PlanDay(
                    "Mo., 15. Dez.",
                    listOf(MessageText.PlanMeal("Mittag", listOf(MessageText.Dish("Linsensuppe"))), MessageText.PlanMeal("Abend", emptyList())),
                ),
                MessageText.PlanDay("Di., 16. Dez.", listOf(MessageText.PlanMeal("Abend", listOf(MessageText.Dish("Lasagne"))))),
            ),
        )
        assertEquals(
            "*Essensplan*\n\n*Mo., 15. Dez.*\nMittag: Linsensuppe\n\n*Di., 16. Dez.*\nAbend: Lasagne",
            text,
        )
    }

    @Test
    fun shoppingListMarkdownIsAChecklistWithAisleSymbols() {
        val list = MessageText.shoppingListMarkdown(
            "Einkaufsliste",
            listOf(
                MessageText.Section("Kühlregal", listOf(MessageText.Line("200 ml", "Sahne"), MessageText.Line(null, "Küchenrolle")), icon = "🧀"),
                MessageText.Section("Getränke", emptyList()),
            ),
            MessageText.MarkdownMeta(summary = "2 Sachen", extra = "Für: Lasagne", footer = "Aus openCook"),
        )
        assertEquals(
            "# Einkaufsliste\n\n**2 Sachen**  \nFür: Lasagne\n\n### 🧀 Kühlregal\n\n" +
                "- [ ] **200 ml** Sahne\n- [ ] Küchenrolle\n\n---\n\n<sub>Aus openCook</sub>\n",
            list,
        )
    }

    private val tableLabels = MessageText.PlanTableLabels("Tag", "Gericht", "Zeit", "nichts geplant", "heute")

    @Test
    fun planMarkdownIsAWeekTable() {
        val plan = MessageText.mealPlanMarkdown(
            "Essensplan",
            listOf(
                MessageText.PlanDay(
                    "Mo., 15. Dez.",
                    listOf(MessageText.PlanMeal(null, listOf(MessageText.Dish("Lasagne", "data:image/jpeg;base64,AAA", "1 Std")), column = "Abend")),
                    isToday = true,
                ),
                MessageText.PlanDay("Di., 16. Dez.", listOf(MessageText.PlanMeal(null, emptyList(), column = "Abend"))),
                MessageText.PlanDay("Mi., 17. Dez.", listOf(MessageText.PlanMeal(null, listOf(MessageText.Dish("Curry | scharf")), column = "Abend"))),
            ),
            MessageText.MarkdownMeta(summary = "Mo., 15. Dez. – Mi., 17. Dez.", note = "2 Gerichte"),
            tableLabels,
        )
        val lines = plan.lines()
        assertEquals("**Mo., 15. Dez. – Mi., 17. Dez.** · 2 Gerichte", lines[2])
        assertEquals("| | Tag | Gericht | Zeit |", lines[4])
        assertTrue(lines[6].startsWith("| <img src=\"data:image/jpeg;base64,AAA\" alt=\"Lasagne\" width=\"56\" height=\"56\""))
        assertTrue(lines[6].endsWith("| **Mo., 15. Dez.** · heute | **Lasagne** | 1 Std |"))
        // An empty day keeps its row; a pipe in a name must not split the cell.
        assertEquals("| | Di., 16. Dez. | *nichts geplant* | |", lines[7])
        assertEquals("|  | Mi., 17. Dez. | **Curry / scharf** |  |", lines[8])
    }

    @Test
    fun planMarkdownTurnsSeveralMealsIntoColumns() {
        val plan = MessageText.mealPlanMarkdown(
            "Essensplan",
            listOf(
                MessageText.PlanDay(
                    "Mo., 15. Dez.",
                    listOf(MessageText.PlanMeal("Mittag", listOf(MessageText.Dish("Linsensuppe"))), MessageText.PlanMeal("Abend", emptyList())),
                ),
                MessageText.PlanDay("Di., 16. Dez.", listOf(MessageText.PlanMeal("Abend", listOf(MessageText.Dish("Lasagne"))))),
            ),
            MessageText.MarkdownMeta(summary = "Mo. – Di."),
            tableLabels,
        )
        assertTrue(plan.contains("| Tag | Mittag | Abend |\n|---|---|---|\n| Mo., 15. Dez. | Linsensuppe | – |\n| Di., 16. Dez. | – | Lasagne |"))
    }

    private fun sampleWithHeadings() = sample().copy(
        ingredients = listOf(
            IngredientEntity("h-1", "recipe-1", 0, null, null, "Für den Teig:"),
            IngredientEntity("ing-1", "recipe-1", 1, 250.0, "g", "Mehl"),
            IngredientEntity("h-2", "recipe-1", 2, null, null, "Füllung:"),
            IngredientEntity("ing-2", "recipe-1", 3, 1.0, "kg", "Äpfel"),
        ),
    )

    @Test
    fun ingredientHeadingsStructureTheMessageAndTheMarkdown() {
        val text = MessageText.recipe(sampleWithHeadings(), servings = null, labels = messageLabels)
        assertTrue(text, text.contains("*Zutaten*\nFür den Teig:\n- 250 g Mehl\n\nFüllung:\n- 1 kg Äpfel\n\n"))

        val md = RecipeMarkdown.render(sampleWithHeadings(), labels, imageDataUri = null, exportDate = "22.07.2026")
        assertTrue(md, md.contains("\n\n### Für den Teig\n\n- **250 g** Mehl\n\n### Füllung\n\n- **1 kg** Äpfel\n"))
    }
}
