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

package com.food.opencook.ui.mealplan

import com.food.opencook.data.local.relation.RecipeSummary
import com.food.opencook.data.local.relation.foods
import com.food.opencook.util.DurationFormat
import com.food.opencook.util.IngredientMatch
import com.food.opencook.util.IngredientStaples
import com.food.opencook.util.ProteinGroups
import com.food.opencook.util.RecipeCategories
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.random.Random

/**
 * Pure meal-plan scoring — no Android/Room/IO, so it's directly unit-testable.
 *
 * [generateWeek] fills the free (non-skipped, non-pinned) days greedily, each day
 * picking the highest-scoring recipe. The score balances **variety** (penalise
 * recently-planned recipes and the same category as a neighbouring day) against
 * **shoppability** (reward reusing ingredients already in the week, penalise each
 * new ingredient the recipe forces onto the shopping list), with small nudges
 * for time-fit (quicker on weekdays) and pantry coverage, plus seeded jitter so
 * "re-roll" yields a different — but still good — plan. A big-batch recipe
 * (servings ≥ 2× household) is also placed on the next free day as leftovers.
 *
 * Staples (salt, pepper, oil, broth, …) are filtered out before reuse/cardinality
 * are measured — see [IngredientStaples] — so "salt in Mon + Wed" stops dominating
 * the reuse signal.
 *
 * The result carries a [PickedRecipe] per day with the per-factor score
 * breakdown so the UI can explain *why* a dish was chosen instead of just
 * surfacing a recipe id.
 */
object MealPlanner {

    data class Weights(
        val recencyPenalty: Double = 6.0,   // for a same-day repeat; decays over the window
        val recencyWindowDays: Long = 21,
        val sameCategoryPenalty: Double = 3.0,
        val newItemPenalty: Double = 1.2,    // per non-staple ingredient new to the week
        val weekReuseBonus: Double = 1.5,    // per non-staple ingredient the week already plans
        val monotonyPenalty: Double = 2.0,   // per repeat beyond [maxReuseCount] of the same ingredient
        val maxReuseCount: Int = 1,          // an ingredient may appear in this many *additional* days as a bonus
                                             // (so total = 1 first occurrence + maxReuseCount reuses = 2 days max by default)
        val pantryReuseBonus: Double = 1.5,  // per non-staple ingredient available in pantry
        val timeFitBonus: Double = 1.5,
        val jitter: Double = 0.6,            // tie-breaker only; below the smallest soft signal
        val likedBonus: Double = 2.0,            // recipe liked by ≥1 member
        val cookedRecentlyPenalty: Double = 4.0, // cooked within the window; decays
        val cookedWindowDays: Long = 10,
        val sameProteinPenalty: Double = 4.0,    // per prior use of the same main protein in the week
        val proteinRecencyWindowDays: Long = 3,  // also avoid repeating a protein right across the week boundary
    ) {
        companion object {
            /**
             * Per-meal tuning. The defaults are written for the hot meals, where a repeat
             * within the week reads as a planning failure. Breakfast and snack are the
             * opposite: they are habitual, the same porridge four mornings running is what
             * people actually eat, and their ingredients are *meant* to repeat (one pack of
             * oats covers the week). So there the variety machinery is turned down — and
             * the category/protein penalties off entirely, since "twice something sweet"
             * is not a problem at breakfast.
             */
            fun forSlot(slot: String): Weights = when (slot) {
                "breakfast", "snack" -> Weights(
                    recencyPenalty = 1.5,
                    recencyWindowDays = 5,
                    sameCategoryPenalty = 0.0,
                    monotonyPenalty = 0.5,
                    maxReuseCount = 4,
                    cookedRecentlyPenalty = 1.0,
                    sameProteinPenalty = 0.0,
                )
                else -> Weights()
            }
        }
    }

    /** Leftovers are only carried to a free day at most this many days later. */
    private const val LEFTOVER_MAX_GAP_DAYS = 2L

    /** A code for each kind of score contribution so the UI can render it in plain
     *  German via a single mapper. Negative codes (penalties) and positive codes
     *  (boni) live in the same list — the UI separates them by sign. */
    enum class ReasonCode {
        WEEK_REUSE,              // overlaps with ingredients of another planned day
        PANTRY_REUSE,            // overlaps with the pantry
        LIKED,                   // a household member liked it
        QUICK_WEEKDAY,           // short total time, scheduled on a weekday
        BIG_BATCH_LEFTOVER,      // recipe serves ≥2× household → carried as leftover

        NEW_INGREDIENTS_NEEDED,  // adds new items to the shopping list
        RECENTLY_PLANNED,        // already planned within the recency window
        RECENTLY_COOKED,         // actually cooked within the cooked window
        SAME_CATEGORY_NEIGHBOUR, // same real category as the day before/after
        MONOTONY,                // a main ingredient (e.g. chicken) is already used 2+ times this week
        SAME_PROTEIN,            // same main protein (poultry/beef/fish/…) as another day or just-cooked week
    }

    /** One factor's contribution to a recipe's score. [detail] carries optional
     *  context (e.g. the concrete ingredient names that overlap with the week).
     *  `@Serializable` so the repository can persist the reasons across app restarts
     *  without re-running the planner (which couldn't reproduce the same state anyway). */
    @Serializable
    data class ReasonContribution(
        val code: ReasonCode,
        val weight: Double,
        val detail: String? = null,
    )

    /** A picked recipe with its score and the per-factor breakdown that produced it. */
    data class PickedRecipe(
        val recipeId: String,
        val score: Double,
        val reasons: List<ReasonContribution>,
    )

    fun generateWeek(
        dates: List<LocalDate>,
        skipped: Set<LocalDate>,
        pinned: Map<LocalDate, String>,
        candidates: List<RecipeSummary>,
        recentlyPlanned: Map<String, LocalDate>,
        pantry: Set<String>,
        householdSize: Int,
        today: LocalDate,
        seed: Long,
        liked: Set<String> = emptySet(),
        lastCookedAt: Map<String, LocalDate> = emptyMap(),
        weights: Weights = Weights(),
        coreByRecipe: Map<String, Set<String>>? = null,
        proteinByRecipe: Map<String, String?>? = null,
        minRepeatGapDays: Long = 0L,
    ): Map<LocalDate, PickedRecipe> {
        if (candidates.isEmpty()) {
            return pinned.mapValues { (_, id) ->
                PickedRecipe(id, score = 0.0, reasons = emptyList())
            }
        }

        val byId = candidates.associateBy { it.recipe.id }
        // Pre-filter staples once per recipe — without this every score() re-filtered the
        // same ~15 names through the ~30 staples list, multiplied by candidates × days ×
        // restarts. On larger libraries that's millions of String compares.
        val core: Map<String, Set<String>> = coreByRecipe ?: candidates.associate { rwd ->
            rwd.recipe.id to rwd.ingredientNames().filterNot { IngredientStaples.isStaple(it) }.toSet()
        }
        // Main protein per recipe (poultry/beef/fish/…), computed once — drives the variety
        // penalty that stops the week filling up with the same protein.
        val proteinOf: Map<String, String?> = proteinByRecipe ?: candidates.associate { it.recipe.id to mainProtein(it) }
        // Most recent past date each protein group was planned, so a protein isn't repeated
        // right across the week boundary (chicken Sunday → not chicken again Monday).
        val recentProteins: Map<String, LocalDate> = recentlyPlanned.entries
            .mapNotNull { (id, date) -> proteinOf[id]?.let { it to date } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, dates) -> dates.max() }
        val result = LinkedHashMap<LocalDate, PickedRecipe>()
        pinned.forEach { (date, id) ->
            if (id in byId) result[date] = PickedRecipe(id, score = 0.0, reasons = emptyList())
        }

        val used = result.values.map { it.recipeId }.toMutableSet()
        val maxMinutes = 90.0

        for (date in dates) {
            if (date in skipped || result.containsKey(date)) continue

            var pool = candidates.filter { it.recipe.id !in used }

            if (minRepeatGapDays > 0L) {
                // Hard cool-down: a dish planned or cooked less than [minRepeatGapDays] before
                // this date is out of the question, and if that empties the pool the day stays
                // **empty**. The rolling planner runs unattended, so a small library would
                // otherwise settle into a visible short loop; an empty row is the honest signal
                // that there aren't enough recipes to plan automatically.
                pool = pool.filter { rwd ->
                    val id = rwd.recipe.id
                    val last = listOfNotNull(recentlyPlanned[id], lastCookedAt[id]).maxOrNull()
                    last == null || ChronoUnit.DAYS.between(last, date) >= minRepeatGapDays
                }
                if (pool.isEmpty()) continue
            } else if (pool.isEmpty()) {
                // Fair rotation: when every recipe has been used, start a fresh cycle but keep
                // yesterday's dish out, so a small library never repeats back-to-back. Only the
                // attended paths (single-cell suggestion) take this branch — they must always
                // return something.
                val yesterday = result[date.minusDays(1)]?.recipeId
                used.clear()
                if (yesterday != null) used += yesterday
                pool = candidates.filter { it.recipe.id !in used }.ifEmpty { candidates }
            }

            val rng = Random(seed xor date.toEpochDay() * 1_000_003L)
            val placedIds = result.mapValues { it.value.recipeId }
            // Per-ingredient *counts* across the week (not just presence) so we can
            // saturate the reuse bonus and penalise monotony when a main ingredient
            // (chicken, salmon …) starts dominating the whole week.
            val weekCoreCounts: Map<String, Int> = placedIds.values
                .mapNotNull { core[it] }
                .flatten()
                .groupingBy { it }
                .eachCount()
            // How many already-placed days share each protein group this week.
            val weekProteinCounts: Map<String, Int> = placedIds.values
                .mapNotNull { proteinOf[it] }
                .groupingBy { it }
                .eachCount()
            val best = pool
                .map { it to score(it, date, placedIds, byId, recentlyPlanned, pantry, core, weekCoreCounts, proteinOf, weekProteinCounts, recentProteins, maxMinutes, liked, lastCookedAt, weights, rng) }
                .maxByOrNull { it.second.first }
                ?: continue
            val (recipe, scored) = best
            val (s, reasons) = scored

            result[date] = PickedRecipe(recipe.recipe.id, s, reasons)
            used += recipe.recipe.id

            // Big batch → eat it again as leftovers, but only on a nearby free day
            // (a leftover days later would be stale → skip it instead).
            val servings = recipe.recipe.servings
            if (servings != null && servings >= householdSize * 2) {
                dates.firstOrNull { it.isAfter(date) && it !in skipped && it !in pinned && !result.containsKey(it) }
                    ?.takeIf { ChronoUnit.DAYS.between(date, it) <= LEFTOVER_MAX_GAP_DAYS }
                    ?.let { leftoverDay ->
                        val leftoverReason = ReasonContribution(ReasonCode.BIG_BATCH_LEFTOVER, weight = 0.0)
                        result[leftoverDay] = PickedRecipe(recipe.recipe.id, score = s, reasons = listOf(leftoverReason))
                    }
            }
        }
        return result
    }

    /**
     * Runs [generateWeek] [restarts] times with derived seeds and returns the plan with
     * the best **weekly aggregate**: sum of per-day scores minus a Cardinality
     * surcharge for the total number of distinct non-staple ingredients the week
     * needs to buy. Greedy alone can be locally optimal on day 1 (no week-reuse to
     * lean on yet) — Multi-Restart compensates by trying several starting points.
     *
     * Re-rolls (single day) bypass this; they want a predictable jitter from the
     * user-chosen seed, not a sweep.
     */
    fun generateWeekBest(
        dates: List<LocalDate>,
        skipped: Set<LocalDate>,
        pinned: Map<LocalDate, String>,
        candidates: List<RecipeSummary>,
        recentlyPlanned: Map<String, LocalDate>,
        pantry: Set<String>,
        householdSize: Int,
        today: LocalDate,
        seed: Long,
        liked: Set<String> = emptySet(),
        lastCookedAt: Map<String, LocalDate> = emptyMap(),
        weights: Weights = Weights(),
        restarts: Int = 4,
        minRepeatGapDays: Long = 0L,
    ): Map<LocalDate, PickedRecipe> {
        // Compute staple-filtered ingredient sets once for the whole sweep — the same
        // recipes are scored [restarts] × [days] times, no point re-filtering each pass.
        val coreByRecipe: Map<String, Set<String>> = candidates.associate { rwd ->
            rwd.recipe.id to rwd.ingredientNames().filterNot { IngredientStaples.isStaple(it) }.toSet()
        }
        val proteinByRecipe: Map<String, String?> = candidates.associate { it.recipe.id to mainProtein(it) }
        var bestPlan: Map<LocalDate, PickedRecipe>? = null
        var bestAggregate = Double.NEGATIVE_INFINITY
        repeat(restarts) { i ->
            val plan = generateWeek(
                dates, skipped, pinned, candidates, recentlyPlanned, pantry,
                householdSize, today, seed = seed + i, liked = liked,
                lastCookedAt = lastCookedAt, weights = weights,
                coreByRecipe = coreByRecipe, proteinByRecipe = proteinByRecipe,
                minRepeatGapDays = minRepeatGapDays,
            )
            val scoreSum = plan.values.sumOf { it.score }
            // Aggregate Cardinality: count distinct non-staple ingredients across all
            // planned dishes that aren't in the pantry. Higher = more shopping → worse.
            val needs = plan.values.flatMap { picked -> coreByRecipe[picked.recipeId].orEmpty() }
                .toSet()
                .filterNot { IngredientMatch.containsLike(pantry, it) }
            val aggregate = scoreSum - needs.size * weights.newItemPenalty * 0.5
            if (aggregate > bestAggregate) {
                bestAggregate = aggregate
                bestPlan = plan
            }
        }
        return bestPlan ?: emptyMap()
    }

    private fun score(
        recipe: RecipeSummary,
        date: LocalDate,
        placed: Map<LocalDate, String>,
        byId: Map<String, RecipeSummary>,
        recentlyPlanned: Map<String, LocalDate>,
        pantry: Set<String>,
        coreByRecipe: Map<String, Set<String>>,
        weekCoreCounts: Map<String, Int>,
        proteinByRecipe: Map<String, String?>,
        weekProteinCounts: Map<String, Int>,
        recentProteins: Map<String, LocalDate>,
        maxMinutes: Double,
        liked: Set<String>,
        lastCookedAt: Map<String, LocalDate>,
        w: Weights,
        rng: Random,
    ): Pair<Double, List<ReasonContribution>> {
        var s = 0.0
        val reasons = mutableListOf<ReasonContribution>()
        // Only a real dish-kind category drives the variety penalty — two uncategorised
        // dishes ("Sonstiges") are unrelated, and a shared diet key (vegetarian) is no repeat.
        val categories = RecipeCategories.varietyKeys(recipe.recipe.category)
        val coreIngredients = coreByRecipe[recipe.recipe.id].orEmpty()

        // Variety: recency penalty (closer = larger).
        recentlyPlanned[recipe.recipe.id]?.let { last ->
            val days = ChronoUnit.DAYS.between(last, date).coerceAtLeast(0)
            if (days < w.recencyWindowDays) {
                val d = -w.recencyPenalty * (1.0 - days.toDouble() / w.recencyWindowDays)
                s += d
                reasons += ReasonContribution(ReasonCode.RECENTLY_PLANNED, d, detail = days.toString())
            }
        }
        // Feedback: penalise recently *cooked* dishes (decays over the window).
        lastCookedAt[recipe.recipe.id]?.let { cooked ->
            val days = ChronoUnit.DAYS.between(cooked, date).coerceAtLeast(0)
            if (days < w.cookedWindowDays) {
                val d = -w.cookedRecentlyPenalty * (1.0 - days.toDouble() / w.cookedWindowDays)
                s += d
                reasons += ReasonContribution(ReasonCode.RECENTLY_COOKED, d, detail = days.toString())
            }
        }
        // Feedback: boost dishes a household member liked.
        if (recipe.recipe.id in liked) {
            s += w.likedBonus
            reasons += ReasonContribution(ReasonCode.LIKED, w.likedBonus)
        }
        // Variety: same (real) category as a neighbouring day.
        if (categories.isNotEmpty()) {
            listOf(date.minusDays(1), date.plusDays(1)).forEach { neighbour ->
                val shared = categories intersect RecipeCategories.varietyKeys(
                    placed[neighbour]?.let { byId[it]?.recipe?.category },
                )
                if (shared.isNotEmpty()) {
                    s -= w.sameCategoryPenalty
                    reasons += ReasonContribution(
                        ReasonCode.SAME_CATEGORY_NEIGHBOUR, -w.sameCategoryPenalty,
                        detail = RecipeCategories.toStored(shared),
                    )
                }
            }
        }
        // Variety: don't repeat the same main protein. Chicken on Monday AND Friday reads as
        // monotonous even when the sides differ, so penalise each prior appearance this week
        // (strong enough to overpower the reuse bonus the protein would otherwise earn). When
        // the protein is new to the week, still avoid it if a recently-planned week just used
        // it — that stops poultry bleeding across the week boundary.
        proteinByRecipe[recipe.recipe.id]?.let { protein ->
            val inWeek = weekProteinCounts[protein] ?: 0
            if (inWeek > 0) {
                val d = -w.sameProteinPenalty * inWeek
                s += d
                reasons += ReasonContribution(ReasonCode.SAME_PROTEIN, d, detail = protein)
            } else recentProteins[protein]?.let { last ->
                val days = ChronoUnit.DAYS.between(last, date).coerceAtLeast(0)
                if (days < w.proteinRecencyWindowDays) {
                    val d = -w.sameProteinPenalty * (1.0 - days.toDouble() / w.proteinRecencyWindowDays)
                    s += d
                    reasons += ReasonContribution(ReasonCode.SAME_PROTEIN, d, detail = protein)
                }
            }
        }
        // Shoppability split into two halves on the same non-staple ingredient set:
        //  + Reuse-Bonus per ingredient the week already plans (so the user opens one
        //    bunch of parsley and uses it twice).
        //  − Cardinality-Penalty per ingredient the week doesn't yet plan and the pantry
        //    doesn't have either (each extra unique item is one more thing to buy).
        if (coreIngredients.isNotEmpty()) {
            // Bucket each non-staple ingredient based on (a) how often the week already
            // contains it (plural-aware) and (b) whether the pantry has it. One bucket
            // per ingredient — no double counting between reuse/pantry/cardinality.
            val reusedDetail = mutableListOf<String>()
            val monotonyDetail = mutableListOf<String>()
            val pantryDetail = mutableListOf<String>()
            val needsDetail = mutableListOf<String>()
            var reuseScore = 0.0
            var monotonyScore = 0.0
            var pantryScore = 0.0
            var needsScore = 0.0
            for (ing in coreIngredients) {
                val countSoFar = countLike(weekCoreCounts, ing)
                val inPantry = IngredientMatch.containsLike(pantry, ing)
                when {
                    countSoFar in 1..w.maxReuseCount -> {
                        // Bonus only for the first [maxReuseCount] week-appearances. After that
                        // an ingredient stops paying — that's how we stop the planner from
                        // glueing 5 chicken dishes together because every chicken-shaped recipe
                        // looked locally optimal.
                        reuseScore += w.weekReuseBonus
                        reusedDetail += ing
                    }
                    countSoFar > w.maxReuseCount -> {
                        // 3+ already → adding another is monotonous; penalise it stronger
                        // the more it's been used. With monotonyPenalty=2.0 and bonus=1.5
                        // a 4th chicken-day nets ~-3 vs. the lure of cardinality.
                        val pen = -w.monotonyPenalty * (countSoFar - w.maxReuseCount).toDouble()
                        monotonyScore += pen
                        monotonyDetail += ing
                    }
                    inPantry -> {
                        pantryScore += w.pantryReuseBonus
                        pantryDetail += ing
                    }
                    else -> {
                        needsScore -= w.newItemPenalty
                        needsDetail += ing
                    }
                }
            }
            if (reuseScore != 0.0) {
                s += reuseScore
                reasons += ReasonContribution(ReasonCode.WEEK_REUSE, reuseScore, detail = reusedDetail.joinToString(", "))
            }
            if (monotonyScore != 0.0) {
                s += monotonyScore
                reasons += ReasonContribution(ReasonCode.MONOTONY, monotonyScore, detail = monotonyDetail.joinToString(", "))
            }
            if (pantryScore != 0.0) {
                s += pantryScore
                reasons += ReasonContribution(ReasonCode.PANTRY_REUSE, pantryScore, detail = pantryDetail.joinToString(", "))
            }
            if (needsScore != 0.0) {
                s += needsScore
                reasons += ReasonContribution(ReasonCode.NEW_INGREDIENTS_NEEDED, needsScore, detail = needsDetail.joinToString(", "))
            }
        }
        // Time-fit: prefer quicker meals on weekdays.
        if (date.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) {
            effectiveMinutes(recipe)?.let { mins ->
                val bonus = w.timeFitBonus * (1.0 - (mins / maxMinutes).coerceIn(0.0, 1.0))
                if (bonus > 0) {
                    s += bonus
                    reasons += ReasonContribution(ReasonCode.QUICK_WEEKDAY, bonus, detail = mins.toInt().toString())
                }
            }
        }
        s += rng.nextDouble() * w.jitter
        return s to reasons
    }

    /**
     * Recipes cookable from [available] ingredient names, best coverage first.
     * Powers the shopping "ingredient not found → suggest an alternative" flow.
     */
    fun <T : RecipeSummary> cookableFrom(available: Set<String>, candidates: List<T>): List<T> =
        candidates
            .map { it to coverage(it, available) }
            .filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .map { it.first }

    private fun coverage(recipe: RecipeSummary, available: Set<String>): Double {
        val names = recipe.ingredientNames()
        if (names.isEmpty()) return 0.0
        return names.count { IngredientMatch.containsLike(available, it) }.toDouble() / names.size
    }

    /** Plural-aware count: how often does any key in [counts] match [name]? Sums all
     *  hits so plural and singular forms ("Zwiebel" + "Zwiebeln") contribute together. */
    private fun countLike(counts: Map<String, Int>, name: String): Int =
        counts.entries.filter { IngredientMatch.matches(it.key, name) }.sumOf { it.value }

    /** The dish's main protein group (poultry/beef/fish/…) or null. The title usually names the
     *  hero ("Hähnchenbrust …"); fall back to the first protein-bearing ingredient. */
    private fun mainProtein(recipe: RecipeSummary): String? =
        ProteinGroups.groupOf(recipe.recipe.name.orEmpty())
            ?: recipe.foods.firstNotNullOfOrNull { ProteinGroups.groupOf(it.name) }

    /** Total time in minutes, falling back to prep + cook when totalTime is absent. */
    private fun effectiveMinutes(recipe: RecipeSummary): Double? {
        DurationFormat.minutes(recipe.recipe.totalTime)?.let { return it.toDouble() }
        val prep = DurationFormat.minutes(recipe.recipe.prepTime)
        val cook = DurationFormat.minutes(recipe.recipe.cookTime)
        return if (prep != null || cook != null) ((prep ?: 0) + (cook ?: 0)).toDouble() else null
    }
}

private fun RecipeSummary.ingredientNames(): Set<String> =
    foods.map { it.name.lowercase().trim() }.filter { it.isNotEmpty() }.toSet()
