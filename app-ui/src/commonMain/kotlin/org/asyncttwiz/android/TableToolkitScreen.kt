package org.asyncttwiz.android

import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.protocol.*

/** The production overlay tree, mounted once alongside the Canvas and using its captured IDs. */
@Composable
fun TableToolkitScreen(toolkit: TableToolkitController, play: TableBoard, game: GameSummary,
    landscape: Boolean,
    peekScroll: ScrollState? = null, scene: TableScene? = null, peekSwipe: InspectSwipe? = null,
    onTimeline: (() -> Unit)? = null, onLog: (() -> Unit)? = null, reviewing: Boolean = false, gameActionsBlocked: Boolean = false) {
    val names = mapOf(game.inviter.accountId to game.inviter.username, game.recipient.accountId to game.recipient.username)
    // TBL-118: the names a shake's reason may say ("Bob holds priority now.")
    SideEffect { toolkit.playerNames = names }
    val enabled = toolkit.enabled()
    val endingColor = if (play.board.turn.accountId == toolkit.viewer) OwnTableColor else OpponentTableColor
    val bound = toolkit.capture
    val popup = toolkit.popupItem
    // Autoplay (owner 2026-12-06): the viewer's remembered answers in this game, for the Remember switches and Table actions
    val autoplay = rememberAutoplayAccess(LocalEngineRoutes.current)
    // Macros (owner 2026-12-06): recording and the saved macros, for Table actions
    val macros = rememberMacroAccess(LocalEngineRoutes.current)
    // STK-220 (fault NWYSEB): every panel's Inspect on this table names the players
    // STK-262: the Stack list's taps flash a source on the battlefield as the panels' do
    CompositionLocalProvider(LocalPlayerNames provides names, LocalAutoplay provides autoplay, LocalBoardLocate provides toolkit.locate) {
    CompositionLocalProvider(LocalInlinePopupAnchor provides InlinePopupAnchor(popup?.id ?: "table",
        popup?.bounds, popup?.owner == null || popup.owner == toolkit.viewer),
        LocalPlayerAccounts provides listOf(game.inviter, game.recipient).associateBy { it.accountId }) {
    if (bound != null && toolkit.panel == null) EngineCardMenu(toolkit, play, bound, names, enabled)
    toolkit.player?.let { PlayerPanel(play, it, toolkit.account, toolkit::dismiss) }

    // STK-048: picking a target on the Stack, its list opens in place with the legal entries glowing
    if (toolkit.stackTargeting) ManageStackDialog(play, toolkit.viewer, toolkit::closeStackTargets, names = names,
        targets = toolkit.stackTargets(play), pick = toolkit::pickStackTarget)
    when (val panel = toolkit.panel) {
        "manageStack" -> ManageStackDialog(play, toolkit.viewer, toolkit::dismiss, names = names)
        "table" -> {
            TableActionMenu(play, toolkit.table, toolkit::dismiss, perform = toolkit::perform, names = names, onTimeline = onTimeline, onLog = onLog,
                suggestionWaits = gameActionsBlocked, settings = toolkit.assumeReveals?.let { change -> GameSettingsAccess(game, toolkit.account, change) }, autoplay = autoplay,
                macros = macros)
        }
        "deck" -> DeckViewPanel(play, toolkit.viewer, toolkit::dismiss)
        "phase" -> PhaseStepPicker(play, toolkit.viewer, endingColor, toolkit::dismiss, names = names)
        else -> if (panel?.startsWith("library/") == true) {
            val id = panel.substringAfter('/')
            val own = play.board.containers.singleOrNull { it.id == id }?.accountId == toolkit.viewer
            InlinePopupPanel(toolkit::dismiss, "Library", width = 264.dp, key = panel) {
                // ZON-093: your own Library's menu always has View deck (the opponent's never)
                ZoneMenu(rows = libraryTopRows(toolkit, play, id, names, enabled), kept = {
                    if (own) InlinePopupCell(MenuControl("View deck", DeckView.deck(play, toolkit.viewer).isNotEmpty()) { toolkit.openDeckView() })
                })
            }
        }
    }
    }
    // HIS-112: a play shown is inspected on the board with its entry (the table's has it off until it lands)
    // CMB-044 (owner, 2026-11-26): with the costs of the declaration the table shows
    toolkit.peek?.let { GameplayCardInspection(LocalUnhiddenPlay.current ?: play, toolkit.viewer, it, { toolkit.peek(null) }, names, peekScroll, peekSwipe,
        combat = toolkit.combat.readyOrLast(play)) }
    // TBL-104: the panels' Inspect is drawn here, outside their layout
    val inspectHost = remember { InspectHost() }
    CompositionLocalProvider(LocalInspectHost provides inspectHost, LocalMainSlot provides toolkit.mainSlot, LocalBoardLocate provides toolkit.locate) {
    // Macros (owner 2026-12-06): the recording, the own repeat and the other player's, docked above the hand under the chips there and
    // out of any other panel's way
    val engine = LocalEngineRoutes.current
    if (engine != null && scene != null && !reviewing) MacroBandsHost(engine, play, scene, names)
    // TBL-124: a battlefield card's ability chips when it has two or more abilities, one usable now
    PermanentAbilityChips(toolkit, play, scene, names)
    // WEB-027: on the desktop table, the hovered battlefield card's chips, faded
    HoveredAbilityChips(toolkit, play, scene, names)
    // Automatum (I2a): the open cast's panel by the Stack, over the table
    CastPanelHost(toolkit, play, scene, names)
    // I-D50: the raised hand card's chips, over the cast panel while they flash as it opens (ZON-080)
    RaisedCardChips(toolkit, play, scene)
    // WEB-027: on the desktop table, the hovered hand card's chips, faded
    HoveredCardChips(toolkit, play, scene)
    // Automatum (I2b): priority, resolution and trigger choices by the Stack
    SharedFlowHost(toolkit, play, scene, names, reviewing)
    // I-D49: the opening's Keep / Bottom screen
    OpeningKeepHost(toolkit, play, scene)
    GameCompanionHost(toolkit, play)
    // I-D56 §14: the async play panels of a game on engine state
    if (engine != null) EngineAsyncHost(toolkit, engine, play, scene, names, LocalOpponentPresence.current, game, peekScroll, peekSwipe)
    // Automatum (I3): what combat allows and would do on this board, worked out in the background
    AutomatumCombatHost(toolkit, play)
    }
    HostedInspectionView(inspectHost, names)
    }
}

fun toolkitQuickContext(play: TableBoard, viewer: String? = null): QuickContext =
    QuickContext(combatAreaId = play.board.combat?.id, viewer = viewer)

/**
 * Automatum on (§3 I4): what the engine offers for the card a menu was opened on (a combat copy's real card), as rows
 * above the menu's cells: casts, a land play, each activated ability with its text, mana abilities and special actions,
 * those it doesn't allow now greyed with the reason on tap. A card in the other player's hand shows only a greyed Cast
 * (I-D27: nothing about it is read). Until Automatum has worked the board out (SYS-025) one greyed row says so.
 */
fun automatumRows(toolkit: TableToolkitController, play: TableBoard, bound: ToolkitCapture, names: Map<String, String>,
    enabled: Boolean): List<EngineRow> {
    val cardId = CombatStackRules.liveSource(play.board, bound.contextViewId)?.id ?: bound.contextViewId
    val card = play.board.cards.singleOrNull { it.id == cardId } ?: return emptyList()
    val zone = play.board.containers.singleOrNull { it.id == card.containerId }?.zone
    if (zone == PlayZone.HAND && !CastController.ownHand(play, cardId, toolkit.viewer))
        return listOf(EngineRow(MenuControl("Cast", false, refused = CastController.NOT_YOURS) {}, Icons.Outlined.AutoAwesome))
    val plays = toolkit.cardPlays(play)
        ?: return listOf(EngineRow(MenuControl(WORKING_OUT, false) {}, Icons.Outlined.HourglassTop))
    return engineRows(toolkit, play, cardId, plays.of(cardId), names, enabled)
}

/**
 * Automatum on (ZON-078, final cast review #8): what the engine offers for the top card of the Library [libraryId] (cast
 * or play it from the top, Seer of Harvestide-like), as the Library menu's rows; none when it offers
 * nothing, or for a top card the viewer may not see (CardPlays lists nothing of hidden cards, I-D27).
 */
fun libraryTopRows(toolkit: TableToolkitController, play: TableBoard, libraryId: String, names: Map<String, String>,
    enabled: Boolean): List<EngineRow> {
    val top = play.board.containers.singleOrNull { it.id == libraryId && it.zone == PlayZone.LIBRARY }?.cards?.firstOrNull()
        ?: return emptyList()
    val offered = toolkit.cardPlays(play)?.of(top)?.filter { it.legal || it.refusal == org.asyncttwiz.automatum.CardPlay.Refusal.CantEnter }.orEmpty()
    if (offered.isEmpty()) return emptyList()
    val name = CastController.cardName(play, top)
    return engineRows(toolkit, play, top, offered, names, enabled).map { it.copy(control = it.control.copy(name = "${it.control.name} · $name")) }
}

/** The menu rows of [offered], what the engine offers for [cardId]. */
private fun engineRows(toolkit: TableToolkitController, play: TableBoard, cardId: String,
    offered: List<org.asyncttwiz.automatum.CardPlay>, names: Map<String, String>, enabled: Boolean): List<EngineRow> {
    val name = CastController.cardName(play, cardId)
    val busy = when {
        toolkit.cast.open -> CastController.BUSY
        toolkit.revealing() -> REVEAL_BUSY
        play.flowOpen -> SharedFlowController.BUSY
        else -> null
    }
    return offered.map { offered ->
        val label = when (offered.kind) {
            org.asyncttwiz.automatum.CardPlay.Kind.Cast -> if (offered.text == "Cast") "Cast" else "Cast · ${offered.text}"
            else -> offered.text
        }
        val reason = busy ?: offered.refusal?.let { engineRefusal(it, offered.kind, name, names, cardId, offered.text) }
        EngineRow(MenuControl(label, enabled && offered.legal && busy == null, refused = reason) {
            if (toolkit.play(cardId, offered)) toolkit.dismiss()
        }, engineIcon(offered.kind))
    }
}

const val WORKING_OUT = "Automatum is working out what this card can do…"

/** The reason shown for something the engine doesn't allow now (§3 I4), in plain words; an ability's catch-all is also
 * reported ([catchAllRefusal], with [cardId] and the ability's [text]). */
fun engineRefusal(refusal: org.asyncttwiz.automatum.CardPlay.Refusal, kind: org.asyncttwiz.automatum.CardPlay.Kind,
    name: String, names: Map<String, String>, cardId: String? = null, text: String? = null): String =
    refusalWords(refusal, kind, name, names, cardId, text).also { RefusalLog.said(refusal, kind, name, cardId, text, it) }

private fun refusalWords(refusal: org.asyncttwiz.automatum.CardPlay.Refusal, kind: org.asyncttwiz.automatum.CardPlay.Kind,
    name: String, names: Map<String, String>, cardId: String?, text: String?): String = when (refusal) {
    is org.asyncttwiz.automatum.CardPlay.Refusal.Priority ->
        refusal.holder?.let { "${org.asyncttwiz.automatum.PlayerNames.of(names, it, "The other player", "engineRefusal")} holds priority now." }
            // CMB-047 (owner, 2026-12-01): during a declaration, which one
            ?: when (refusal.declaring) {
                org.asyncttwiz.automatum.CardPlay.Declaring.Attackers -> "Not while attackers are being declared."
                org.asyncttwiz.automatum.CardPlay.Declaring.Blockers -> "Not while blockers are being declared."
                null -> "Nobody holds priority now."
            }
    org.asyncttwiz.automatum.CardPlay.Refusal.Timing -> "Only in your main phase while the Stack is empty."
    org.asyncttwiz.automatum.CardPlay.Refusal.Loyalty -> "A loyalty ability: once each turn, in your main phase while the Stack is empty."
    // Each limit in its own period (owner, 2026-11-29: a once-per-game special action said "this turn")
    is org.asyncttwiz.automatum.CardPlay.Refusal.Used -> when (refusal.per) {
        org.asyncttwiz.automatum.CardPlay.UsePeriod.Turn -> "Already used as often as allowed this turn."
        org.asyncttwiz.automatum.CardPlay.UsePeriod.Game -> "Already used this game."
        org.asyncttwiz.automatum.CardPlay.UsePeriod.Ever -> "Already used: it can be used only once."
    }
    // TBL-252 (owner, 2026-12-24)
    org.asyncttwiz.automatum.CardPlay.Refusal.LandPlayed -> "You've already played a land this turn."
    // TBL-123 (prod faults 2VLVQG, NNJWE3, S2AJML, 8M35M6, WCT9GA, HMZSXN, T3CN7C): the engine's own reason, not the catch-all
    org.asyncttwiz.automatum.CardPlay.Refusal.Tapped -> "$name is tapped."
    org.asyncttwiz.automatum.CardPlay.Refusal.Untapped -> "$name is untapped."
    org.asyncttwiz.automatum.CardPlay.Refusal.SummoningSick -> "$name came under your control this turn (summoning sickness)."
    org.asyncttwiz.automatum.CardPlay.Refusal.Mana -> "Not enough mana."
    org.asyncttwiz.automatum.CardPlay.Refusal.NoTarget -> "Nothing it can target now."
    org.asyncttwiz.automatum.CardPlay.Refusal.FaceUp -> "$name is face up already."
    org.asyncttwiz.automatum.CardPlay.Refusal.Condition -> "Its condition isn't met now."
    // TBL-123 (prod faults BQHYNK, YNLNTX, 2026-11-29): the engine's other specific reasons, each in plain words
    org.asyncttwiz.automatum.CardPlay.Refusal.LoyaltyCounters -> "Not enough loyalty."
    org.asyncttwiz.automatum.CardPlay.Refusal.AsCast -> "Only when $name could be cast."
    is org.asyncttwiz.automatum.CardPlay.Refusal.NotHere -> refusal.zone?.let { "It doesn't work from $it." } ?: "It doesn't work from where $name is."
    org.asyncttwiz.automatum.CardPlay.Refusal.NotTheirs -> "You can't activate it."
    org.asyncttwiz.automatum.CardPlay.Refusal.Stopped -> "An effect stops it now."
    // TBL-252 (owner, 2026-12-31): the engine's words for a land that can't be played for that (CR 116.2a)
    org.asyncttwiz.automatum.CardPlay.Refusal.CantEnter -> "It can't enter the battlefield."
    org.asyncttwiz.automatum.CardPlay.Refusal.OffBattlefield -> "$name isn't on the battlefield."
    org.asyncttwiz.automatum.CardPlay.Refusal.CantSacrifice -> "$name can't be sacrificed."
    org.asyncttwiz.automatum.CardPlay.Refusal.Life -> "You can't pay that life."
    org.asyncttwiz.automatum.CardPlay.Refusal.Cost -> "Its cost can't be paid now."
    is org.asyncttwiz.automatum.CardPlay.Refusal.CostObjects -> "Not enough to ${refusal.what}."
    org.asyncttwiz.automatum.CardPlay.Refusal.NoMode -> "No mode can be chosen now."
    org.asyncttwiz.automatum.CardPlay.Refusal.CantTurnFaceUp -> "$name can't be turned face up."
    org.asyncttwiz.automatum.CardPlay.Refusal.NotYours -> when (kind) {
        org.asyncttwiz.automatum.CardPlay.Kind.Cast, org.asyncttwiz.automatum.CardPlay.Kind.Play -> CastController.NOT_YOURS
        else -> "Only its controller can do that."
    }
    is org.asyncttwiz.automatum.CardPlay.Refusal.Other -> when (kind) {
        org.asyncttwiz.automatum.CardPlay.Kind.Cast -> "$name can't be cast now."
        // SYS-207 (owner playtest 2026-11-19, N24): a prepared permanent's spell, by the spell's name ("{G}: Cast Mending")
        org.asyncttwiz.automatum.CardPlay.Kind.Prepared -> "${text?.substringAfter("Cast ", "")?.substringBefore(" · ")?.ifEmpty { null } ?: "The spell"} can't be cast now."
        org.asyncttwiz.automatum.CardPlay.Kind.Play -> "$name can't be played now."
        // TBL-123, LOB-090 (owner, 2026-11-17): the catch-all, reported
        else -> catchAllRefusal("menu", "$name: Automatum doesn't allow that now (a cost it can't pay, or nothing to target).", refusal,
            kind, name, cardId, text)
    }
}

private fun engineIcon(kind: org.asyncttwiz.automatum.CardPlay.Kind) = when (kind) {
    // UI review round 2 N12: a cast has the cast panel's sparkle, a land play the card placed on the table
    org.asyncttwiz.automatum.CardPlay.Kind.Cast, org.asyncttwiz.automatum.CardPlay.Kind.Prepared -> Icons.Outlined.AutoAwesome
    org.asyncttwiz.automatum.CardPlay.Kind.Play -> PlayCardIcon
    org.asyncttwiz.automatum.CardPlay.Kind.Mana -> Icons.Outlined.WaterDrop
    org.asyncttwiz.automatum.CardPlay.Kind.Special -> Icons.Outlined.AutoFixHigh
    org.asyncttwiz.automatum.CardPlay.Kind.Ability -> Icons.Outlined.Bolt
}

/**
 * A zone menu (Library, Graveyard, Exile; §3 I4, I-D28, I-D46): only the engine's [rows] (the Library's top card cast or
 * played from the top, ZON-078) and what has no game effect ([kept], looking).
 */
@Composable
fun ZoneMenu(kept: @Composable () -> Unit = {}, rows: List<EngineRow> = emptyList()) {
    Column(verticalArrangement = Arrangement.spacedBy(InlinePopupStyle.cellGap.dp)) {
        for (row in rows) EngineActionRow(row, LocalInlinePopupColor.current)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { kept() }
    }
}

