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

package com.food.opencook.data.export

import com.food.opencook.data.local.entity.IngredientHeading
import com.food.opencook.data.local.entity.isHeading
import com.food.opencook.data.local.relation.RecipeWithDetails
import com.food.opencook.util.DurationFormat
import com.food.opencook.util.Numbers

/**
 * A recipe or the shopping list as a plain chat message — what someone would type into
 * WhatsApp, Signal, an SMS or a mail by hand, so it reaches people on any phone without
 * openCook and without a file to open (GitHub #18: "copy it to send to my parents").
 *
 * Headings are wrapped in `*…*`: WhatsApp, Signal and Telegram show them bold, everywhere
 * else they read as harmless stars. No emoji, no Markdown headings or tables — those turn
 * into noise in a chat bubble. The lists also come as Markdown files for notes apps (the
 * shopping list as a `- [ ]` checklist), next to the recipe's own Markdown export. Pure
 * functions over plain labels, so tests need no Context.
 */
object MessageText {

    data class RecipeLabels(
        val ingredients: String,
        val instructions: String,
        /** "%1$s servings" — the scaled portion count. */
        val servingsTemplate: String,
    )

    /**
     * The recipe at [servings] portions (amounts scaled from the recipe's own servings, as the
     * page shows them): title, a servings/time line, ingredients, numbered steps, and the
     * original web page last — chat apps turn it into a preview card there.
     */
    fun recipe(details: RecipeWithDetails, servings: Int?, labels: RecipeLabels): String {
        val r = details.recipe
        val base = r.servings
        val factor = if (servings != null) Numbers.scaleFor(base, servings) else 1.0
        val shownServings = servings ?: base

        val meta = listOfNotNull(
            shownServings?.takeIf { it > 0 }?.let { labels.servingsTemplate.format(it.toString()) }
                ?: r.recipeYield?.takeIf { it.isNotBlank() },
            r.totalTime?.let(DurationFormat::toHuman)?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")

        val blocks = mutableListOf<String>()
        blocks += listOf(bold(r.name?.takeIf { it.isNotBlank() } ?: "—"), meta).filter { it.isNotEmpty() }.joinToString("\n")

        val ingredients = details.ingredients.sortedBy { it.position }
        if (ingredients.isNotEmpty()) {
            blocks += bold(labels.ingredients) + "\n" + ingredients.mapIndexed { i, it ->
                // A heading keeps its colon, so the list can be pasted back into the editor.
                if (it.isHeading) (if (i > 0) "\n" else "") + IngredientHeading.stored(it.name)
                else "- " + Numbers.displayIngredient(Numbers.scaleQuantity(it.quantity, factor), it.unit, it.name)
            }.joinToString("\n")
        }
        val steps = details.instructions.sortedBy { it.position }
        if (steps.isNotEmpty()) {
            blocks += bold(labels.instructions) + "\n" +
                steps.mapIndexed { i, step -> "${i + 1}. ${step.text.trim()}" }.joinToString("\n")
        }
        r.sourceUrl?.takeIf { it.isNotBlank() }?.let { blocks += it }
        return blocks.joinToString("\n\n")
    }

    /** One aisle of the shopping list: its label, its symbol (Markdown only) and the open
     *  lines in it. */
    data class Section(val title: String, val lines: List<Line>, val icon: String? = null)

    /** One shopping line: "500 g" + "Hähnchenbrust"; [amount] null for "Küchenrolle". */
    data class Line(val amount: String?, val name: String) {
        val text: String get() = listOfNotNull(amount, name).joinToString(" ")
    }

    /**
     * The head and foot of a Markdown list: [summary] in bold ("11 items" / the date range),
     * an optional [note] after it ("5 dishes"), an optional [extra] line below ("For: …"),
     * and a small [footer] ("Exported from openCook on …").
     */
    data class MarkdownMeta(
        val summary: String,
        val note: String? = null,
        val extra: String? = null,
        val footer: String? = null,
    )

    /** The plan table's column heads and fillers, localized by the caller. */
    data class PlanTableLabels(
        val day: String,
        val dish: String,
        val time: String,
        val nothingPlanned: String,
        val today: String,
    )

    /** The open shopping list under [title], one block per aisle, in the screen's order. */
    fun shoppingList(title: String, sections: List<Section>): String =
        (listOf(bold(title)) + sections.filter { it.lines.isNotEmpty() }.map { s ->
            bold(s.title) + "\n" + s.lines.joinToString("\n") { "- ${it.text}" }
        }).joinToString("\n\n")

    /** One meal of a planned day: its [label] ("Lunch"), or null when the household plans a
     *  single meal and naming it would only repeat itself, and the dishes in it. */
    data class PlanMeal(
        val label: String?,
        val dishes: List<Dish>,
        /** The meal's name for the Markdown table's columns — always set there, even where the
         *  chat message leaves [label] out. One column in all → no meal columns at all. */
        val column: String? = label,
    )

    /** A planned dish; [image] (thumbnail data URI) and [time] are for the Markdown file. */
    data class Dish(val name: String, val image: String? = null, val time: String? = null)

    data class PlanDay(val label: String, val meals: List<PlanMeal>, val isToday: Boolean = false)

    /**
     * The coming days' plan for the family chat. Days without a dish are left out. With one
     * unnamed meal a day it is one line per day ("Mo., 15. Dez.: Lasagne"); with several
     * meals each day becomes a small block with a line per meal.
     */
    fun mealPlan(title: String, days: List<PlanDay>): String {
        val filled = days.map { d -> d.copy(meals = d.meals.filter { it.dishes.isNotEmpty() }) }
            .filter { it.meals.isNotEmpty() }
        val compact = filled.all { d -> d.meals.size == 1 && d.meals[0].label == null }
        val body = if (compact) {
            listOf(filled.joinToString("\n") { d -> "${d.label}: ${d.meals[0].dishes.joinToString(", ") { it.name }}" })
        } else {
            filled.map { d ->
                bold(d.label) + "\n" + d.meals.joinToString("\n") { m ->
                    val dishes = m.dishes.joinToString(", ") { it.name }
                    if (m.label != null) "${m.label}: $dishes" else dishes
                }
            }
        }
        return (listOf(bold(title)) + body).joinToString("\n\n")
    }

    /** The open shopping list as a Markdown checklist — tickable in Obsidian & co. — with
     *  the aisle symbols of the app and the amounts in bold, like the recipe export. */
    fun shoppingListMarkdown(title: String, sections: List<Section>, meta: MarkdownMeta): String {
        val body = sections.filter { it.lines.isNotEmpty() }.map { s ->
            "### " + listOfNotNull(s.icon, s.title).joinToString(" ") + "\n\n" +
                s.lines.joinToString("\n") { l -> "- [ ] " + (l.amount?.let { "**$it** " } ?: "") + l.name }
        }
        return markdownDocument(title, meta, body)
    }

    /**
     * The coming days' plan as a Markdown week table, a row per day with a small photo, the
     * dish and its time — like a plan on the fridge. With several meals (lunch and dinner)
     * the meals become the columns instead. Days without a dish keep their row, marked as
     * such: a gap in the week is information, too.
     */
    fun mealPlanMarkdown(title: String, days: List<PlanDay>, meta: MarkdownMeta, labels: PlanTableLabels): String {
        fun dayCell(d: PlanDay) = if (d.isToday) "**${cell(d.label)}** · ${labels.today}" else cell(d.label)
        val columns = days.flatMap { d -> d.meals.filter { it.dishes.isNotEmpty() }.map { it.column } }.distinct()
        val rows = if (columns.size <= 1) {
            listOf("| | ${labels.day} | ${labels.dish} | ${labels.time} |", "|:-:|---|---|--:|") + days.map { d ->
                val dishes = d.meals.flatMap { it.dishes }
                if (dishes.isEmpty()) {
                    "| | ${dayCell(d)} | *${labels.nothingPlanned}* | |"
                } else {
                    val images = dishes.mapNotNull { it.image?.let { uri -> thumbnail(uri, it.name, 56) } }
                    "| ${images.joinToString("<br>")} | ${dayCell(d)} | " +
                        dishes.joinToString("<br>") { "**${cell(it.name)}**" } + " | " +
                        dishes.joinToString("<br>") { it.time.orEmpty() } + " |"
                }
            }
        } else {
            listOf(
                "| ${labels.day} | " + columns.joinToString(" | ") { cell(it.orEmpty()) } + " |",
                "|---|" + columns.joinToString("") { "---|" },
            ) + days.map { d ->
                "| ${dayCell(d)} | " + columns.joinToString(" | ") { col ->
                    val dishes = d.meals.filter { it.column == col }.flatMap { it.dishes }
                    if (dishes.isEmpty()) "–" else dishes.joinToString("<br>") { dish ->
                        listOfNotNull(dish.image?.let { thumbnail(it, dish.name, 40) }, cell(dish.name)).joinToString(" ")
                    }
                } + " |"
            }
        }
        return markdownDocument(title, meta, listOf(rows.joinToString("\n")))
    }

    /** Title, the bold summary line, the body blocks, then a quiet footer. */
    private fun markdownDocument(title: String, meta: MarkdownMeta, body: List<String>): String {
        val intro = listOfNotNull("**${meta.summary}**", meta.note).joinToString(" · ") +
            (meta.extra?.let { "  \n$it" } ?: "")
        val footer = meta.footer?.let { "---\n\n<sub>$it</sub>" }
        return (listOf("# $title", intro) + body + listOfNotNull(footer)).joinToString("\n\n") + "\n"
    }

    /** A table cell must not contain a pipe or a line break. */
    private fun cell(text: String) = text.replace("|", "/").replace("\n", " ").trim()

    /** Inline HTML: Markdown has no image size, and a full-width photo per dish would turn
     *  the plan into a gallery. Obsidian and most viewers honour width/height and style. */
    private fun thumbnail(dataUri: String, name: String, size: Int) =
        "<img src=\"$dataUri\" alt=\"${cell(name).replace("\"", "")}\" width=\"$size\" height=\"$size\" " +
            "style=\"vertical-align:middle;border-radius:8px\">"

    /** Chat bold. Stars inside the text would end it early, so they go. */
    private fun bold(text: String) = "*" + text.replace("*", "").trim() + "*"
}
