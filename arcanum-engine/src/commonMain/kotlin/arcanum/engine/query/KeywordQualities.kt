package arcanum.engine.query

import arcanum.api.ColorRef
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.ObjectFilter
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.view.AbilityInstance

/** m15 sweep: a keyword named by its quality ([Keyword.quality]): "protection from black", "islandwalk", "hexproof from red" (CR 702.16a, 702.14a, 702.11d). */
internal object KeywordQualities {
    /** [quality] with a colour chosen or remembered as that colour, and without whether the text writes it ([ColorRef.Literal.word]), so two that are
     * the same quality now are equal. */
    fun read(e: Evaluator, quality: ObjectFilter): ObjectFilter = when (quality) {
        is ObjectFilter.OfColor -> e.colors(quality.color).singleOrNull()?.let { ObjectFilter.OfColor(it) } ?: quality
        else -> quality
    }

    /** Whether [inst], an ability of [id] ([controller]'s), is of keyword [kind] and of [quality], itself [read]. Its own quality is read as the
     * ability does: "the chosen color" is the choice of what gave it (CR 607.2d). */
    fun isOf(board: Board, state: GameState, id: ObjectId, controller: PlayerId, inst: AbilityInstance, kind: KeywordKind, quality: ObjectFilter): Boolean {
        val keyword = inst.ability as? Keyword ?: return false
        if (keyword.kind != kind) return false
        val own = keyword.quality ?: return false
        return read(Evaluator(board, Context(you = controller, self = id, names = GrantedMemory.names(state, id, inst.origin), origin = inst.origin)), own) == quality
    }

    /** Whether one of the printed [keywords] is of keyword [kind] and of [quality]; null when that depends on a colour chosen in the game. */
    fun printed(keywords: List<Keyword>, kind: KeywordKind, quality: ObjectFilter): Boolean? {
        fun open(q: ObjectFilter) = q is ObjectFilter.OfColor && q.color !is ColorRef.Literal
        fun plain(q: ObjectFilter) = ((q as? ObjectFilter.OfColor)?.color as? ColorRef.Literal)?.let { ObjectFilter.OfColor(it.color) } ?: q
        val own = keywords.filter { it.kind == kind }.mapNotNull { it.quality }
        return when {
            own.isEmpty() -> false
            !open(quality) && own.any { plain(it) == plain(quality) } -> true
            open(quality) || own.any(::open) -> null
            else -> false
        }
    }
}
