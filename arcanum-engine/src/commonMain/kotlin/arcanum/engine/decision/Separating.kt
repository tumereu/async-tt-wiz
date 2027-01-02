package arcanum.engine.decision

import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlinx.serialization.Serializable

/** The [piles] [player] separated objects into (CR 700.3), in the order made; a pile can be empty (CR 700.3d). */
@Serializable
data class SeparatedPiles(val player: PlayerId, val piles: List<List<ObjectId>>)

/**
 * Objects being separated into [of] piles (CR 700.3), a pile a question and the last one what is left: the piles the players before made
 * ([made], in the order they made them), which every player sees, and those the player asked now has made so far ([now]).
 */
@Serializable
data class Separating(val made: List<SeparatedPiles>, val now: List<List<ObjectId>>, val of: Int)
