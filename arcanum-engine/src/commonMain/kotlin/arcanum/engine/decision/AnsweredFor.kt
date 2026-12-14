package arcanum.engine.decision

import arcanum.engine.state.ObjectId
import kotlinx.serialization.Serializable

/**
 * A decision a "for each" step asked once per object, answered (CR 608.2c: "For each creature, its controller sacrifices it
 * unless they pay X life" asks each creature's controller about that creature, in turn order, CR 101.4): the repetition's
 * objects it was asked [about], the [decision] and its [answer]; [secret] when it was a secret choice ("secretly choose", known
 * only to its chooser until revealed). [arcanum.engine.Pending.answered] lists those its step answered before its open
 * decision, so a host can show each object's answer while the step still asks, and once it is done.
 */
@Serializable
data class AnsweredFor(val about: List<ObjectId>, val decision: Decision, val answer: Answer, val secret: Boolean = false)
