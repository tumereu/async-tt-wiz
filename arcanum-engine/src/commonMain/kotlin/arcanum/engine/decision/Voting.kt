package arcanum.engine.decision

import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlinx.serialization.Serializable

/** One vote (CR 701.38a): [voter] voted for [choice]. */
@Serializable
data class Vote(val voter: PlayerId, val choice: ObjectId)

/** A vote being taken (CR 701.38): its [voters] in the order they vote, and the [votes] given so far, in that order; votes are open. */
@Serializable
data class Voting(val voters: List<PlayerId>, val votes: List<Vote>)
