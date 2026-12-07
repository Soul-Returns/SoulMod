package com.soulreturns.features.search.forge

/** A lower form in a Still to gather fold: [per] of it make one [of] (the form above it). */
class GatherForm(val step: ForgeStep, val per: Long, val of: String)

/**
 * One Still to gather row: [top] is the form the goal's recipes consume (Enchanted Gold Block for a Golden Plate),
 * [forms] the lower forms it can be crafted from, closest to [top] first (Enchanted Gold, then Gold Ingot). Every
 * number is the tree step's own: owned lower forms count only in their own rows, never in [top]'s Have. Its fold
 * starts closed (owner 2026-11-29); the player's toggles live in `ForgeSession.gatherOpen` for the session.
 *
 * The bar counts every form (owner 2026-12-07): [found] is what Soul found per id (top first, then its forms),
 * converted into [top] units (1,224 Enchanted Redstone Dust allocated to 6 missing blocks = 6), [marked] the
 * player's marks on any of them, converted the same way.
 */
class GatherRow(val top: ForgeStep, val forms: List<GatherForm>, val found: Map<String, Double>, val marked: Double) {
    /** [found] of the lower forms only, in [top] units. */
    val lower: Double get() = found.entries.sumOf { if (it.key == top.id) 0.0 else it.value }
}

/**
 * Still to gather's rows. A compacted form is an item the goal's tree makes by a crafting step whose only
 * ingredient type is a base material or another form of it (Enchanted Mithril from Mithril, Enchanted Diamond
 * Block from Enchanted Diamond). Forge processes are never forms. Derived from the recipe book alone, so no item
 * list or name pattern is involved.
 */
object ForgeCompacted {
    /** True when [id] is crafted along a single-ingredient chain that ends at a base material. */
    fun compactable(id: String, book: ForgeRecipeBook): Boolean {
        var cur = id
        var level = 0
        val seen = HashSet<String>()
        while (true) {
            val recipe = book.recipeOf(cur)
            if (recipe == null) return level > 0 && cur != ForgeEngine.COINS
            if (recipe.kind != StepKind.CRAFT || !seen.add(cur)) return false
            cur = recipe.inputs.map { it.first }.distinct().singleOrNull() ?: return false
            level++
        }
    }

    /**
     * The rows of [root]'s tree ([agg] its aggregate): every base material, coin and compacted form that some
     * recipe consumes directly (a place whose parent is not itself a compacted form), in [ForgeEngine.GATHER_ORDER].
     * A material that is only crafted into a higher form appears in that form's fold instead. A covered top has no
     * forms (the tree never expands it).
     */
    fun gatherRows(root: ForgeNode, agg: List<ForgeStep>, book: ForgeRecipeBook): List<GatherRow> {
        val byId = agg.associateBy { it.id }
        val compact = HashMap<String, Boolean>()
        fun isForm(id: String) = compact.getOrPut(id) { byId[id]?.kind == StepKind.CRAFT && compactable(id, book) }
        class Credit { val found = LinkedHashMap<String, Double>(); var marked = 0.0 }
        val credits = LinkedHashMap<String, Credit>()
        // A place's own count plus its lower forms' allocated counts, each in the top's units: a form's children are
        // all the one ingredient (a recipe may list it in several slots), so one craft takes their pers summed.
        fun credit(n: ForgeNode, scale: Double, into: Credit) {
            into.found.merge(n.id, n.found * scale, Double::plus)
            into.marked += n.marked * scale
            if (!isForm(n.id) || n.children.isEmpty()) return
            val per = n.children.sumOf { it.per }
            for (c in n.children) credit(c, scale * n.recipe!!.count / per, into)
        }
        fun walk(n: ForgeNode) {
            for (c in n.children) {
                val material = c.kind == StepKind.BASE || c.kind == StepKind.COINS || isForm(c.id)
                if (material && !isForm(n.id)) credit(c, 1.0, credits.getOrPut(c.id) { Credit() })
                walk(c)
            }
        }
        walk(root)
        return credits.map { (id, credit) ->
            val top = byId.getValue(id)
            val forms = ArrayList<GatherForm>()
            var cur = top
            while (cur.kind == StepKind.CRAFT && isForm(cur.id)) {
                val (input, per) = cur.recipe?.inputs?.singleOrNull() ?: break
                val step = byId[input] ?: break
                forms += GatherForm(step, per, cur.id)
                cur = step
            }
            GatherRow(top, forms, credit.found, credit.marked)
        }.sortedWith { a, b -> ForgeEngine.GATHER_ORDER.compare(a.top, b.top) }
    }
}
