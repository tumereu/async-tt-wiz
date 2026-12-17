package org.asyncttwiz.android

import org.asyncttwiz.protocol.*
import org.asyncttwiz.appui.BigInteger

// A change flash on the table (TBL-022): what changed (life, a counter, a corner value, ...) and by how much; the engine
// side works them out with each transition ([EngineGame.Transition.changes]), the table shows them ([TableChanges]).

/** HIS-031: what changed; [UNLOCK]: a Room's door was unlocked (pulsed as a control change is); [SPECIAL]: the other
 * player's special action shown landed in its card (HIS-112, pulsed the same way); [DIES]: TBL-038 (playtest Q): the card died
 * (put into a graveyard from the battlefield, CR 700.4): its death's marker shows before it flies there. HIS-284, HIS-285 (owner,
 * 2026-12-14): [COUNTER] a card's counter bubble (its [TableChangeKey.name]) and [PLAYER_COUNTER] a player's counter chip changed
 * by a number; [TEXT_MARK] a card's state word appeared ("Unlocked", "Level 2"), [PLAYER_STATE] (HIS-286) a player became the monarch or
 * took the initiative, [DAY_NIGHT] it became day or night: their chips say it in words ([TableChange.text]). */
enum class TableChangeKind { LIFE, PLAYER_COUNTER, CORNER, COUNTER, NOTE, OWNER, FACE, LINK, TEXT_MARK, STEP, UNLOCK, SPECIAL, DIES,
    PLAYER_STATE, DAY_NIGHT }
/** [name] (HIS-285): which counter ("+1/+1", "poison", as players read it) or player state ("Monarch") of [target] changed. */
data class TableChangeKey(val target: String, val kind: TableChangeKind, val color: CounterColor? = null,
    val line: Int? = null, val name: String? = null)
/** [text] (HIS-284): a chip's words in place of a delta tag ("Unlocked", "Monarch", "It became night"). [bubblesBefore] (HIS-285,
 * owner 2026-12-15): a card's last counter of a kind removed: the card's counter bubbles before it (name and count, in order), so its
 * chip shows where that bubble was. [chipBefore] (HIS-285, owner 2026-12-17): a player's counter fallen to 0: where its chip was
 * among the player's state chips before ([org.asyncttwiz.automatum.PlayerStates.of]), so it shows 0 there while its tag shows. */
data class TableChange(val key: TableChangeKey, val delta: List<BigInteger> = emptyList(), val owner: String? = null,
    val link: PlayLink? = null, val projectionLink: ProjectionLink? = null, val text: String? = null,
    val bubblesBefore: List<Pair<String, Int>>? = null, val chipBefore: Int? = null)
data class ActiveTableChange(val change: TableChange, val started: Long, val serial: Long) {
    val tag: String get() = change.text ?: change.delta.joinToString("/") {
        when { it.signum() < 0 -> it.toString()
            it.signum() == 0 && change.delta.any { n -> n.signum() < 0 } -> "-0"
            else -> "+$it" }
    }
}
