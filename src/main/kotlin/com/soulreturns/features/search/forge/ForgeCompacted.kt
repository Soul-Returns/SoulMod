package com.soulreturns.features.search.forge

/** A lower form in a Still to gather fold: [per] of it make one [of] (the form above it). */
class GatherForm(val step: ForgeStep, val per: Long, val of: String)

/**
 * One Still to gather row: [top] is the form the goal's recipes consume (Enchanted Gold Block for a Golden Plate),
 * [forms] the lower forms it can be crafted from, closest to [top] first (Enchanted Gold, then Gold Ingot). Every
 * number is the tree step's own: owned lower forms count only in their own rows, never in [top]'s Have.
 */
class GatherRow(val top: ForgeStep, val forms: List<GatherForm>) {
    /** Default fold state (approved mock `forge-planner`): open while [top] is missing and has lower forms. */
    val defaultOpen: Boolean get() = top.missing > 0 && forms.isNotEmpty()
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
        val tops = LinkedHashSet<String>()
        fun walk(n: ForgeNode) {
            for (c in n.children) {
                val material = c.kind == StepKind.BASE || c.kind == StepKind.COINS || isForm(c.id)
                if (material && !isForm(n.id)) tops += c.id
                walk(c)
            }
        }
        walk(root)
        return tops.map { id ->
            val top = byId.getValue(id)
            val forms = ArrayList<GatherForm>()
            var cur = top
            while (cur.kind == StepKind.CRAFT && isForm(cur.id)) {
                val (input, per) = cur.recipe?.inputs?.singleOrNull() ?: break
                val step = byId[input] ?: break
                forms += GatherForm(step, per, cur.id)
                cur = step
            }
            GatherRow(top, forms)
        }.sortedWith { a, b -> ForgeEngine.GATHER_ORDER.compare(a.top, b.top) }
    }
}
