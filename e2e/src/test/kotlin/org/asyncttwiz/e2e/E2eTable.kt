package org.asyncttwiz.e2e

import org.asyncttwiz.android.await
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import arcanum.api.TurnStep
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.android.EngineGame
import org.asyncttwiz.android.EngineWorker
import org.asyncttwiz.android.TableProbes
import org.asyncttwiz.protocol.game.GameDevice
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/*
 * What a player does on their table and what it shows, through the app's own UI (the table's semantics nodes: every
 * card, pile and control the screen draws), and the app's own state behind it for assertions ([shown]: the board the
 * table shows; [engine]: the engine thread's game).
 */

/** The table's last published snapshot (what the screen shows). */
internal val E2ePlayer.shown: EngineGame.Shown get() = requireNotNull(game?.shown) { "$name's table isn't loaded" }

/** The engine state the table shows. */
internal val E2ePlayer.state: GameState get() = shown.engine

/** The device's status as the table shows it. */
internal val E2ePlayer.status: GameDevice.Status get() = shown.status

/** Reads the engine thread's game (the device's whole state) on the engine thread. */
internal fun <T> E2ePlayer.engine(read: EngineGame.() -> T): T {
    val open = requireNotNull(game ?: last) { "$name has no game open" }
    return engineWorker.await { open.read() }
}

internal val E2ePlayer.me: PlayerId get() = PlayerId(id)

/** The name of the card [id] on [s]. */
internal fun cardName(s: GameState, id: ObjectId): String? = s.obj(id)?.definition?.faces?.first()?.name

/** The ATW card id of an engine card object. */
internal fun atw(id: ObjectId): String = (id as ObjectId.Card).card.value

/** [player]'s cards named [name] in [ids] (a zone) on the shown state. */
internal fun E2ePlayer.named(ids: Collection<ObjectId>, name: String, s: GameState = state): List<ObjectId> =
    ids.filter { cardName(s, it) == name }

internal fun E2ePlayer.hand(name: String): List<ObjectId> = state.let { s -> named(s.player(me).hand, name, s) }
internal fun E2ePlayer.field(name: String, owner: PlayerId = me): List<ObjectId> =
    state.let { s -> s.battlefield.filter { s.obj(it)?.controller == owner && cardName(s, it) == name } }

/**
 * Whether this player's game has settled for a tap: the board shown is the newest ([E2ePlayer.current]), while the game
 * reaches the server nothing of theirs is still on its way to it, and nothing is on its way between the phones
 * ([E2e.quiet]). Until then their device's own passes may still lose their race with the other device's assumptions about
 * them (HIS-096, SYS-077), and the board taken back by that comes after the tap instead of before it.
 * [forTap]: for a helper about to tap by itself ([stageAttacker], [pickBlocker], [declare]): the board is the newest after
 * the Automatum worker's queued work was let in ([E2ePlayer.currentForTap]), so a press of this phone's still on its way
 * through it (a staging, the main button's declaration) reaches the board before the helper reads and taps it.
 */
internal fun E2ePlayer.settled(e2e: E2e, forTap: Boolean = false): Boolean {
    if (!(if (forTap) currentForTap() else current())) return false
    val id = game?.gameId ?: return false
    return (id !in lobby.state.connectedGames || engine { device.session.pending.isEmpty() }) && e2e.quiet()
}

/** The player's own Main 1 with priority and the Stack empty, as the table shows it. */
internal fun E2ePlayer.inOwnMain(main: TurnStep = TurnStep.PrecombatMain): Boolean = game?.shown?.let { shown ->
    val s = shown.engine
    shown.status == GameDevice.Status.YourMove && s.turn.active == me && s.turn.step == main && s.stack.isEmpty() &&
        s.priority.holder == me
} == true

// ---- The screen's nodes

private fun SemanticsNode.description(): String = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
private fun byId(node: SemanticsNode) = SemanticsMatcher("node #${node.id}") { it.id == node.id }

/** The bounds of [owner]'s battlefield on this player's table. */
internal fun E2ePlayer.battlefieldBounds(owner: E2ePlayer = this): Rect =
    nodes(hasContentDescription("${owner.name} Battlefield,", substring = true)).fetchSemanticsNodes().single().boundsInRoot

/** The bounds of each node of [owner]'s battlefield on this player's table (none while it is out of view). */
internal fun E2ePlayer.battlefieldNodes(owner: E2ePlayer): List<Rect> =
    nodes(hasContentDescription("${owner.name} Battlefield,", substring = true)).fetchSemanticsNodes().map { it.boundsInRoot }

/** This player's table's own camera step [label] ("Zoom in", "Pan down", "Fit table"), as its accessibility action takes it
 * (the wheel, the middle button, a pinch and a double tap make the same camera changes). */
internal fun E2ePlayer.tableStep(label: String) {
    described("Shared table").fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }.action()
}

/**
 * TBL-010, TBL-011, TBL-012 (found 2026-11-24 by the desktop battlefield worker): [viewer]'s table's semantics nodes (what
 * screen readers and these tests read) follow its camera, which only redraws the table: zoomed in and panned until [other]'s
 * battlefield leaves the view, that battlefield's node goes with it, and Fit table brings it back at once, all without
 * composing the whole table again for each step. Before, the battlefields' nodes were made only as the table composed: the
 * node of a battlefield out of view stayed, and one that left the view while the table composed stayed away after Fit table.
 */
internal fun E2e.battlefieldNodesFollowTheCamera(viewer: E2ePlayer, other: E2ePlayer) {
    waitUntil("${viewer.name}'s game settled") { viewer.settled(this) }
    var composed = 0
    TableProbes.composed = { me -> if (me == viewer.id) composed++ }
    try {
        frameByFrame {
            fun step(label: String) { viewer.tableStep(label); frame(); frame() }
            fun shown() = viewer.battlefieldNodes(other)
            assertTrue(shown().singleOrNull()?.let { it.height > 0f } == true, "${other.name}'s battlefield in view: ${shown()}")
            // Zoomed in to the most, then panned on until that battlefield is out of view (or its node is left with nothing
            // in view: stale)
            var steps = 0
            while (steps < 40 && shown().any { it.height > 0f && it.width > 0f }) {
                step(if (steps < 5) "Zoom in" else "Pan down")
                steps++
            }
            assertEquals(emptyList(), shown(), "${other.name}'s battlefield out of view after $steps steps, its node gone with it")
            assertTrue(viewer.battlefieldNodes(viewer).singleOrNull()?.let { it.height > 0f } == true,
                "${viewer.name}'s own battlefield still in view: ${viewer.battlefieldNodes(viewer)}")
            step("Fit table")
            steps++
            assertTrue(shown().singleOrNull()?.let { it.height > 0f } == true,
                "${other.name}'s battlefield back in view after Fit table, its node with it: ${shown()}")
            assertTrue(composed < steps / 2.0, "the table recomposed $composed times for $steps camera steps")
        }
    } finally { TableProbes.composed = null }
}

/** This player's card nodes named [name] owned by [owner] (each card the table draws: hand, battlefield, Stack). */
private fun E2ePlayer.cardNodes(name: String, owner: E2ePlayer): List<SemanticsNode> =
    nodes(hasContentDescription("$name, owner ${owner.name}, ", substring = true)).fetchSemanticsNodes()
        .filter { it.description().startsWith("$name, owner ${owner.name}, ") }

/** The card [name] in this player's hand on the screen (the [index]th from the left). */
internal fun E2ePlayer.handCard(name: String, index: Int = 0): SemanticsNodeInteraction {
    val field = battlefieldBounds()
    val cards = cardNodes(name, this).filter { it.boundsInRoot.center.y > field.bottom }.sortedBy { it.boundsInRoot.left }
    check(cards.size > index) { "$name has no ${name} in hand on the screen: ${screen()}" }
    return node(byId(cards[index]))
}

/** The card [name] on [owner]'s battlefield on this player's screen (the [index]th from the left); [on]: whose battlefield it lies on when
 * another player controls it. */
internal fun E2ePlayer.battlefieldCard(name: String, owner: E2ePlayer = this, index: Int = 0, on: E2ePlayer = owner): SemanticsNodeInteraction {
    val field = battlefieldBounds(on)
    val cards = cardNodes(name, owner).filter { field.contains(it.boundsInRoot.center) }.sortedBy { it.boundsInRoot.left }
    check(cards.size > index) { "$name: no ${name} of ${owner.name}'s on ${on.name}'s battlefield on the screen: ${screen()}" }
    return node(byId(cards[index]))
}

/** The combat copy of [owner]'s card [name] (the other player's) in the combat band between the battlefields (CMB-007) on this player's
 * screen (the [index]th from the left). */
internal fun E2ePlayer.bandCard(name: String, owner: E2ePlayer, index: Int = 0): SemanticsNodeInteraction {
    require(owner !== this) { "the other player's copies" }
    val fields = listOf(battlefieldBounds(owner), battlefieldBounds()).sortedBy { it.top }
    val top = fields.first().bottom
    val bottom = fields.last().top
    // A combat copy is a projection of its real card
    val cards = nodes(hasContentDescription("Projection, $name, owner ${owner.name}, ", substring = true)).fetchSemanticsNodes()
        .filter { it.boundsInRoot.center.y in top..bottom }.sortedBy { it.boundsInRoot.left }
    check(cards.size > index) { "$name: no copy of ${owner.name}'s in the combat band on the screen: ${screen()}" }
    return node(byId(cards[index]))
}

/** Whether the combat band is open (CMB-001): it holds lanes with combat copies, not only the collapsed row of chips. */
internal fun E2ePlayer.bandOpen(): Boolean = shows(hasContentDescription("Projection, ", substring = true))

/**
 * Taps this player's [index]th [name] on their battlefield to stage it as an attacker (CMB-028), once their table has
 * worked out what combat allows on the board it shows: until then a tap only says Automatum is still working the combat
 * out (CombatController.WORKING_OUT) and stages nothing.
 */
internal fun E2ePlayer.stageAttacker(name: String, e2e: E2e, index: Int = 0) {
    e2e.waitUntil("${this.name}'s table working out the combat") {
        settled(e2e, forTap = true) && (org.asyncttwiz.android.AutomatumBoards.cachedCombat(shown.board) != null && stepArrow()?.startsWith("No attack") == true ||
            stepArrow()?.startsWith("Attack (") == true)
    }
    battlefieldCard(name, index = index).performClick()
}

/**
 * Taps this player's [index]th [name] on their battlefield to pick it as a blocker (CMB-034), once their table has worked
 * out what combat allows on the board it shows ([stageAttacker]'s wait: until then a tap only says Automatum is still
 * working the combat out and picks nothing).
 */
internal fun E2ePlayer.pickBlocker(name: String, e2e: E2e, index: Int = 0) {
    e2e.waitUntil("${this.name}'s table working out the blocks") {
        settled(e2e, forTap = true) && org.asyncttwiz.android.AutomatumBoards.cachedCombat(shown.board) != null &&
            stepArrow()?.let { it == "No blocks" || it.startsWith("Block (") } == true
    }
    battlefieldCard(name, index = index).performClick()
}

/**
 * Taps the main button's declaration [label] ("Attack (2)", "Block (1)", CMB-028, CMB-034, CMB-079) once the game has [settled]
 * (the staging that made it on the server) and the table has worked out the combat on the board it shows.
 */
internal fun E2ePlayer.declare(label: String, e2e: E2e) {
    e2e.waitUntil("${this.name}'s $label ready") {
        settled(e2e, forTap = true) && org.asyncttwiz.android.AutomatumBoards.cachedCombat(shown.board) != null && stepArrow() == label
    }
    tap(label)
}

/** Waits until this player's game has [settled] and their table has worked out what combat allows on the board it shows
 * (before, a tap on a card for the combat lanes only says Automatum is still working it out): say, before placing the
 * other player's blockers to assume (CMB-040). */
internal fun E2ePlayer.combatWorkedOut(e2e: E2e) = e2e.waitUntil("${this.name}'s table working out the combat") {
    settled(e2e) && org.asyncttwiz.android.AutomatumBoards.cachedCombat(shown.board) != null
}

/** Whether the screen shows a card [name] of [owner]'s on their battlefield. */
internal fun E2ePlayer.showsOnBattlefield(name: String, owner: E2ePlayer = this): Boolean = runCatching {
    val field = battlefieldBounds(owner)
    cardNodes(name, owner).any { field.contains(it.boundsInRoot.center) }
}.getOrDefault(false)

/** A control (button, quick action, the step arrow) by what it says; the step arrow also by its kind ([stepArrow]: "Next",
 * "Pass", "End step"), whatever destination it names (TRN-063, TRN-112). */
internal fun E2ePlayer.control(label: String): SemanticsNodeInteraction = node(saying(label) and hasClickAction())
internal fun E2ePlayer.showsControl(label: String): Boolean = shows(saying(label) and hasClickAction())
/** Whether the control [label] shows and takes a tap now: a greyed one (as the opening's Mulligan and Keep while the other
 * player's events play back on this table) shows, yet a tap on it does nothing. */
internal fun E2ePlayer.showsEnabledControl(label: String): Boolean = shows(saying(label) and hasClickAction() and isEnabled())
private fun saying(label: String) =
    hasContentDescription(label) or androidx.compose.ui.test.SemanticsMatcher.expectValue(org.asyncttwiz.android.MainButtonStep, label)

/** Taps the control [label]. A main button press within [org.asyncttwiz.android.MainButtonGuard.MILLIS] of this phone's last one is
 * ignored as the second tap of a double tap (TRN-063, TRN-117): the phone's clock first moves past it, as a player's finger would be later. */
internal fun E2ePlayer.tap(label: String) { pastMainGuard(); tapDecided { control(label).performClick() } }

/** HIS-110, HIS-151, TRN-063, TRN-114 (owner playtest 2026-11-09): the reveal panel's OK, the main button while the panel is open. */
internal val REVEAL_OK = hasTestTag("main-button") and hasContentDescription("OK")
internal fun E2ePlayer.showsRevealOk(): Boolean = game?.shown?.reveal != null && shows(REVEAL_OK)
internal fun E2ePlayer.revealOk() { pastMainGuard(); tapDecided { node(REVEAL_OK).performClick() } }

/** Moves this phone's clock past the main button's guard against a quick second tap (TRN-063, TRN-117), when its last press was that recent. */
internal fun E2ePlayer.pastMainGuard() {
    val pressed = (game ?: last)?.lastPressAt ?: return
    val wait = pressed + org.asyncttwiz.android.MainButtonGuard.MILLIS - android.os.SystemClock.uptimeMillis()
    if (wait > 0) org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(wait))
}

/** Holds the control [label] (a long press: the step arrow's End turn, Undo's earlier points). */
internal fun E2ePlayer.hold(label: String) { tapDecided { control(label).performTouchInput { longClick() } } }

/** What the main button says now (its words, TRN-063, TRN-112, TRN-114: "To draw step", "Cast"), null while none shows. */
internal fun E2ePlayer.mainWords(): String? = nodes(hasTestTag("main-button")).fetchSemanticsNodes().firstOrNull()?.description()

/** The step arrow's kind now ([org.asyncttwiz.android.AutomatumStep] labels, the main button's
 * [org.asyncttwiz.android.MainButtonStep]: "Next" or "Pass" whatever destination it names, TRN-063), null while it isn't shown. */
internal val STEP_LABELS = listOf("Pass", "Next", "To combat", "End turn", "End step", "Resolve", "No attack", "No blocks")
internal fun E2ePlayer.stepArrow(): String? =
    nodes(hasClickAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(org.asyncttwiz.android.MainButtonStep))
        .fetchSemanticsNodes().firstNotNullOfOrNull { it.config.getOrNull(org.asyncttwiz.android.MainButtonStep) }

/** HIS-094: the centre text that starts or resumes catch-up playback ("<name> has made moves · Tap to watch"). */
internal fun E2ePlayer.watchText(): String? = nodes(hasTestTag("centre-action")).fetchSemanticsNodes().firstOrNull()?.description()
internal fun E2ePlayer.showsWatch(): Boolean = shows(hasTestTag("centre-action"))
internal fun E2ePlayer.tapToWatch() { tapDecided { node(hasTestTag("centre-action")).performClick() } }

/** HIS-185 (owner, 2026-11-22): a branch shows no note; this phone's device logged it ("note Branched"). */
internal fun E2ePlayer.branchLogged(): Boolean = engine { device.repro(codec).log }.any { it.startsWith("note Branched") }

/** How many take-backs this phone's device logged so far: branches and the other player's undos ("note TakenBack"). */
internal fun E2ePlayer.takeBacksLogged(): Int =
    engine { device.repro(codec).log }.count { it.startsWith("note Branched") || it.startsWith("note TakenBack") }

/** HIS-185, HIS-168, HIS-236 (owner, 2026-11-22): whether the table showed a note that no longer shows: a branch's
 * ("<name> responded — your … was taken back", "<name> blocked differently", "<name> took a mulligan — …"), or the other
 * player's ([by]'s) undo's "<name> undid: <action>" or its "library reshuffled" line. */
internal fun E2ePlayer.toldATakeBack(by: E2ePlayer): Boolean = shownTexts.any { text ->
    listOf("${by.name} responded", "${by.name} blocked differently", "${by.name} took a mulligan —", "${by.name} undid",
        "taken back", "library reshuffled", "libraries reshuffled").any { it in text }
}

/** HIS-168, HIS-236 (owner, 2026-11-23): whether the table showed a text of the player's own undo ("Undid: …", or its
 * "library reshuffled" line), which no longer shows. */
internal fun E2ePlayer.toldOwnUndo(): Boolean = shownTexts.any { text ->
    listOf("Undid", "library reshuffled", "libraries reshuffled").any { it in text }
}

/** HIS-168, HIS-236 (owner, 2026-11-23): whether a device logged the player's own undo, shown with no text at the top, with
 * every one of [words] in its line ("Undid: cast Storm Spark", the reshuffle line joined on). */
internal fun ownUndoLogged(vararg words: String): Boolean = org.asyncttwiz.android.AppLog.text().lines().any { line ->
    "Your own undo, shown without a top text: " in line && words.all { it in line }
}

/**
 * HIS-106, HIS-190 (owner 2026-11-08): a branch's rewind stops at the branch point as playback stops: this player's table waits
 * there, live, without timeline mode's look, with "<[by]> responded differently from here · Tap to continue", and their
 * new events ([theirsShown]) don't play while it waits. The caller taps the centre text next.
 */
internal fun E2ePlayer.waitsAtBranchStop(e2e: E2e, by: E2ePlayer, theirsShown: () -> Boolean) {
    e2e.waitUntil("$name's table stopped at the branch point") { game?.shown?.branchStop == true && showsWatch() }
    kotlin.test.assertEquals("${by.name} responded differently from here · Tap to continue", watchText())
    repeat(3) { e2e.run(skip = java.time.Duration.ofMillis(600)) }
    kotlin.test.assertTrue(!theirsShown(), "${by.name}'s new events wait for $name's tap")
    kotlin.test.assertEquals(GameDevice.Status.CatchUp, status, "waiting at the branch point")
    kotlin.test.assertTrue(showsWatch() && !showsTimelineLook(), "stopped at the branch point: the centre text, no timeline look")
}

/** HIS-106, HIS-190 (owner 2026-11-08): after a branch's note, taps the centre text of its stop at the branch point when the table
 * stops there (the other player's new events follow it), so they play on; nothing when the branch made no stop. */
internal fun E2ePlayer.continuesPastBranchStop(e2e: E2e) {
    e2e.waitUntil("$name's table stopped at the branch point, or past it") {
        game?.shown?.let { s -> !s.takingBack || (s.branchStop && showsWatch()) } == true
    }
    if (game?.shown?.branchStop == true) tapToWatch()
}

/** A tap on the middle of this player's own battlefield (HIS-095, HIS-165: while playback runs it pauses it). */
internal fun E2ePlayer.tapTable() { table().performClick() }

/** This player's own battlefield, to touch (its middle). */
internal fun E2ePlayer.table() = node(hasContentDescription("$name Battlefield,", substring = true))

/** A double tap on the middle of this player's own battlefield (HIS-148: it never skips a combat's hold). */
internal fun E2ePlayer.doubleTapTable() { table().performTouchInput { doubleClick() } }

/** Whether the table has timeline mode's look (HIS-008: grey bars, the dimmed board's "Timeline mode" label). */
internal fun E2ePlayer.showsTimelineLook(): Boolean = showsText("Timeline mode")

/** HIS-004: enters timeline mode the only way there is, Table actions → Timeline. */
internal fun E2ePlayer.openTimeline(e2e: E2e) {
    tap("Table actions")
    e2e.waitUntil("${name}'s table actions") { showsText("Timeline") }
    text("Timeline").performClick()
}

/** HIS-239: opens the game log from Table actions → Game log. */
internal fun E2ePlayer.openGameLog(e2e: E2e) {
    tap("Table actions")
    e2e.waitUntil("${name}'s table actions") { showsText("Game log") }
    text("Game log").performClick()
    e2e.waitUntil("${name}'s game log") { shows(androidx.compose.ui.test.hasTestTag("game-log")) }
}

/** HIS-239: the game log's lines as they read, top to bottom. */
internal fun E2ePlayer.gameLogLines(): List<String> = nodes(androidx.compose.ui.test.hasTestTag("game-log-line")).fetchSemanticsNodes()
    .sortedBy { it.boundsInRoot.top }
    .map { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString().orEmpty() }

/** HIS-246: the game log's lines and the indented lines under them as they read, top to bottom; an indented line starts
 * with two spaces. */
internal fun E2ePlayer.gameLogRows(): List<String> = (nodes(androidx.compose.ui.test.hasTestTag("game-log-line")).fetchSemanticsNodes().map { it to "" } +
    nodes(androidx.compose.ui.test.hasTestTag("game-log-consequence")).fetchSemanticsNodes().map { it to "  " })
    .sortedBy { it.first.boundsInRoot.top }
    .map { (node, indent) -> indent + node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString().orEmpty() }

/** Plays (or casts) the hand card [name]: a tap raises it, a tap on the raised card plays it (ZON-079, ZON-102). */
internal fun E2ePlayer.playFromHand(name: String, e2e: E2e) {
    // On a settled game: a board taken back between the two taps lowers the raised card, and the second tap only raises it.
    // Except while they hold priority over their own spell or ability (Control, STK-036): then they cast on at once, as a
    // player does; waiting for the first to reach the server would give the other device time to assume their pass there
    // (it assumes it at once, HIS-096)
    fun ready() = if (holdsOverOwn()) current() else settled(e2e)
    e2e.waitUntil("${this.name}'s game settled") { ready() }
    handCard(name).performClick()
    e2e.waitUntil("$name raised in ${this.name}'s hand") { raisedInHand() == name && ready() }
    handCard(name).performClick()
}

/** Whether this player holds priority with their own spell or ability on top of the Stack, as the table shows it. */
private fun E2ePlayer.holdsOverOwn(): Boolean = game?.shown?.engine?.let { s ->
    s.priority.holder == me && s.stack.lastOrNull()?.let { top -> s.stackItems[top]?.controller ?: s.obj(top)?.controller } == me
} == true

/** The name of the hand card drawn raised above the hand row (ZON-079), if any. On the desktop table's fan (WEB-015, WEB-074, WEB-103) its turned
 * cards' tops differ a little, a raised (or hovered) card's by much more: a sixth of a card's height tells them apart. */
internal fun E2ePlayer.raisedInHand(): String? = runCatching {
    val field = battlefieldBounds()
    val cards = nodes(hasContentDescription(", owner $name, ", substring = true)).fetchSemanticsNodes()
        .filter { it.boundsInRoot.center.y > field.bottom }
    val row = cards.maxOf { it.boundsInRoot.top }
    val step = if (desktop) cards.maxOf { it.boundsInRoot.height } / 6 else 4f
    cards.filter { it.boundsInRoot.top < row - step }.singleOrNull()?.description()?.substringBefore(", owner ")
}.getOrNull()

/**
 * The other player playing along by themselves, as the interim simulations' Bob did: on their table they keep their
 * opening hand, pass (the main button's Pass / Next / Resolve), declare no attacks and no blocks, end their own turn
 * (holding the main button) in their main phases, tap the centre text on a catch-up, answer at a playback stop as the
 * main button says and tap OK on the other player's reveal (HIS-110). One action per board shown; nothing while the app is away.
 */
internal fun E2ePlayer.playAlong() {
    val shown = game?.shown ?: return
    // Played and shown, nothing more of theirs going out: their next action waits for the board after it
    if (engine { device.session.pending.isNotEmpty() }) return
    // A press of theirs still on its way through the Automatum worker (a declaration) reaches the board first
    if (!foreground || shown.version == alongAt || !currentForTap()) return
    // Its tap only on the board it was decided on ([E2ePlayer.onDecidedBoard]): one that moved on is looked at next round
    var acted = false
    onDecidedBoard(shown.version) { acted = alongOn(shown) }
    if (acted) alongAt = shown.version
}

/** [playAlong]'s action on the board [shown]: whether it acted. */
private fun E2ePlayer.alongOn(shown: EngineGame.Shown): Boolean = try {
    run {
        // HIS-110: the other player's reveal panel: they look and tap OK
        if (showsRevealOk()) { revealOk(); return@run true }
        when (val status = shown.status) {
            GameDevice.Status.CatchUp -> { tapToWatch(); true }
            is GameDevice.Status.Stopped ->
                if (showsControl("Keep")) { tap("Keep"); true }
                else stepArrow()?.let { tap(it); true } ?: false
            GameDevice.Status.YourMove -> when {
                showsControl("Keep") -> { tap("Keep"); true }
                // Their own Main 1: a Mountain first (a double tap plays it), so the hand stays at seven
                shown.engine.let { s -> s.turn.active == me && s.turn.step == TurnStep.PrecombatMain && (s.turn.landsPlayed[me] ?: 0) == 0 &&
                    s.stack.isEmpty() && hand("Mountain").isNotEmpty() } -> {
                    tapDecided { handCard("Mountain").performTouchInput { doubleClick() } }; true
                }
                else -> when (val arrow = stepArrow()) {
                    null -> false
                    "To combat", "End turn", "End step" -> { hold(arrow); true }
                    "Pass", "Next", "Resolve", "No attack", "No blocks" ->
                        if (shown.engine.turn.active == me && shown.engine.turn.step.let { it == TurnStep.PrecombatMain || it == TurnStep.PostcombatMain })
                            { hold(arrow); true } else { tap(arrow); true }
                    // STK-033 (owner 2026-11-19): a division of combat damage opens whenever it could go another way, prefilled:
                    // they accept the suggestion
                    "OK" -> if (shows(androidx.compose.ui.test.hasContentDescription("Division of combat damage"))) { tap(arrow); true } else false
                    else -> false
                }
            }
            else -> false
        }
    }
} catch (moved: E2ePlayer.BoardMoved) { throw moved } catch (_: Throwable) { false }
