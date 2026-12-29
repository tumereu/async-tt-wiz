package org.asyncttwiz.android

import org.asyncttwiz.appui.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import org.asyncttwiz.protocol.*

/**
 * Inspect in a game (TBL-104): what holding a card (or an ability's entry on the Stack) shows while the finger stays: an
 * ability's tile alone (STK-050), else every face the viewer may see of the card (TBL-106) with what changed on it, then
 * the other members of its battlefield group held with it (TBL-111), each with its own changes. A face-down card stays
 * hidden from the opponent (TBL-109). [swipe]: its pinned mode, when the hold can pin it. [combat]: the combat the table shows,
 * whose costs of a declaration Inspect lists (CMB-044).
 */
@Composable
fun GameplayCardInspection(state: TableBoard, viewer: String, inspection: ManualInspection, close: () -> Unit,
    names: Map<String, String>, scroll: ScrollState? = null, swipe: InspectSwipe? = null,
    combat: org.asyncttwiz.automatum.CombatShown? = null) {
    if (inspection.gameId != state.gameId || inspection.playId != state.playId) return
    BackHandler(onBack = { if (swipe?.pinned == true) swipe.close() else close() })
    val card = inspection.snapshot ?: CombatStackRules.inspection(state.board, inspection.cardId) ?: run {
        // A pinned Inspect whose card is gone closes
        if (swipe?.pinned == true) LaunchedEffect(swipe) { swipe.close() }
        return
    }
    val groups = remember(state, viewer, inspection, names, combat) { gameInspectGroups(state, viewer, inspection, card, names, combat) }
    // TBL-241: holding a card linked to one shown inspects it on top, as a panel's card does (its own Inspect drawn here, never by
    // the table's host, so it lies over this one)
    val linked = remember(inspection.cardId) { ChoiceInspector() }
    InspectPopup(groups, scroll ?: rememberScrollState(), swipe, linked.takeIf { groups.any { it.links.isNotEmpty() } })
    // STK-220 (fault NWYSEB): the linked card's Inspect names the players as this one does
    CompositionLocalProvider(LocalInspectHost provides null, LocalPlayerNames provides names) { ChoiceInspection(linked, state, viewer) }
}

/** The pictures [GameplayCardInspection] shows of [card], held as [inspection] says. */
fun gameInspectTiles(state: TableBoard, viewer: String, inspection: ManualInspection, card: PlayCard,
    names: Map<String, String>): List<InspectTile> = gameInspectGroups(state, viewer, inspection, card, names).flatMap { it.tiles }

/** What [GameplayCardInspection] shows of [card], held as [inspection] says: one group per card, with its changes (and the
 * costs [combat]'s declaration asks of it, CMB-044). */
fun gameInspectGroups(state: TableBoard, viewer: String, inspection: ManualInspection, card: PlayCard,
    names: Map<String, String>, combat: org.asyncttwiz.automatum.CombatShown? = null): List<InspectGroup> {
    val entry = inspection.stackEntryId ?: inspection.cardId
    // STK-050 (owner playtest 2026-11-06): an ability on the Stack is its panel alone (the source's art crop, the
    // ability's text and what was chosen), not its source card's picture
    abilityGroup(state, viewer, entry, card, names)?.let { return listOf(it) }
    // TBL-111: holding a battlefield group shows each of its members in turn
    val below = if (inspection.snapshot == null) inspection.group.mapNotNull { id -> state.board.cards.firstOrNull { it.id == id } }
        else emptyList()
    val faceDown = CombatStackRules.faceDownEntry(state.board, inspection.cardId)
    val held = cardTiles(state, viewer, card, inspection, faceDown, inspection.cardId in CombatStackRules.projectionIds(state.board))
    val others = below.map { it to cardTiles(state, viewer, it, null, false, false) }
    // TBL-231 (owner playtest 2026-11-20): a face-down permanent hides only its face: its counters, damage, effects and
    // restrictions are listed for every player, its covered tile notwithstanding
    val changes = InspectChanges.of(state, viewer, (listOf(card to held) + others)
        .filter { (shown, tiles) -> tiles.none { it is InspectTile.Covered } || publicFaceDown(state.board, shown) }
        .map { it.first }, names).let { listed ->
            // CMB-037, CMB-044, TBL-240 (owner, 2026-11-26): the costs a staged creature pays to attack or block, one line each with
            // its source, after its other lines: its amber chips take no touch, holding one inspects the card
            val costs = combat?.let { CombatCosts.inspectLines(state.board, it) { id -> combatName(state, id) } }.orEmpty()
                .filterKeys { id -> id == card.id || below.any { it.id == id } }
            if (costs.isNotEmpty()) AppLog.info("inspect", "Inspect lists the costs of the declaration: " +
                costs.entries.joinToString { (id, lines) -> "$id ${lines.map { "${it.text} (${it.source ?: "no source"})" }}" })
            (listed.keys + costs.keys).associateWith { listed[it].orEmpty() + costs[it].orEmpty() }
        }
    // STK-050 (owner 2026-11-06): a spell on the Stack shows what was chosen for it (modes, X, targets), as abilities do
    val chosen = if (state.board.stackEffects.any { it.id == entry } && held.none { it is InspectTile.Covered })
        StackAbilities.details(state, entry, viewer, names).map { InspectChange(it) } else emptyList()
    // TBL-241, TBL-242: the cards linked to each, whatever the viewer may see of it (a link is public; each linked card shows as the
    // viewer may see it)
    val links = links(state, viewer, listOf(card.id) + below.map { it.id })
    // TBL-209: each card's rules reminders, from the faces the viewer may see of it
    return listOf(InspectGroup(card.id, held, chosen + changes[card.id].orEmpty(), reminders(state, viewer, card, inspection, held),
        links[card.id].orEmpty())) +
        others.map { (member, tiles) -> InspectGroup(member.id, tiles, changes[member.id].orEmpty(), reminders(state, viewer, member, null, tiles),
            links[member.id].orEmpty()) }
}

/** TBL-241, TBL-242: the sections of cards linked to each of [cardIds] ([org.asyncttwiz.automatum.ComputedBoard.links]), each linked
 * card as [viewer] may see it: a face-down card they may not look at is a card back. */
private fun links(state: TableBoard, viewer: String, cardIds: List<String>): Map<String, List<InspectLink>> {
    val found = AutomatumBoards.compute(state, viewer).links(cardIds, viewer)
    if (found.isEmpty()) return emptyMap()
    val shown = found.mapValues { (_, sections) -> sections.map { section ->
        InspectLink(section.title, section.cardIds.mapNotNull { id -> linkedCard(state, viewer, id) })
    }.filter { it.cards.isNotEmpty() } }.filterValues { it.isNotEmpty() }
    // TBL-241 (logging rule): what Inspect links, each card as shown to the viewer, for a problem report
    AppLog.info("inspect", "Inspect links for ${viewer.take(8)}: " + shown.entries.joinToString { (card, sections) ->
        "$card " + sections.joinToString { s -> "${s.title} [${s.cards.joinToString { c -> "${c.cardId}${if (c.shown) " ${c.name}" else " (back)"}" }}]" } })
    return shown
}

/** TBL-241, TBL-242: the board's card [id] as a small linked card in Inspect, as [viewer] may see it: a face-down card they may not
 * look at is a card back (hidden information, ZON-073); null when the board has no such card. */
internal fun linkedCard(state: TableBoard, viewer: String, id: String): ChoiceCardData? {
    val linked = state.board.cards.firstOrNull { it.id == id } ?: return null
    val visible = state.inspectableFaces(linked, viewer).isNotEmpty()
    return choiceCard(state, viewer, "linked/$id", id, visible, "a card")
}

/** STK-050: the panel of the ability on the Stack [entry] (its source [card]), null when [entry] is no ability there. */
private fun abilityGroup(state: TableBoard, viewer: String, entry: String, card: PlayCard, names: Map<String, String>): InspectGroup? {
    val shown = StackAbilities.of(state, entry, viewer) ?: return null
    val definition = state.definitions.firstOrNull { it.digest == card.definition }?.definition?.takeIf { it.faces.isNotEmpty() }
    val face = definition?.faces?.indexOfFirst { it.faceId == card.faceId }?.takeIf { it >= 0 } ?: 0
    val art = definition?.let { InspectedCard.retained(it).artwork.getOrNull(face) }?.forTable()
    // (owner 2026-11-07) its text names its targets in place; the details list only the targets it doesn't name
    val text = StackAbilities.text(state, entry, viewer, names)
    return InspectGroup("ability/$entry", listOf(InspectTile.Ability("ability/$entry", shown,
        StackAbilities.details(state, entry, viewer, names, text), CombatStackRules.controller(state.board, entry) == viewer, art,
        text?.pieces?.tinted(viewer))))
}

/**
 * WEB-026: the pictures the quick look shows of [card] held as [inspection] says: the first group's tiles of
 * [gameInspectGroups] (an ability on the Stack its panel, a card its faces), without working out what changed on it, which
 * the quick look never shows (worked out on the page from the board's engine state, a hover took about 12 ms in the browser).
 */
fun gameQuickLookTiles(state: TableBoard, viewer: String, inspection: ManualInspection, card: PlayCard,
    names: Map<String, String>): List<InspectTile> {
    val entry = inspection.stackEntryId ?: inspection.cardId
    // STK-220 (fault NWYSEB): an ability's text names the players as Inspect's does ("you (Alice)")
    abilityGroup(state, viewer, entry, card, names)?.let { return it.tiles }
    val faceDown = CombatStackRules.faceDownEntry(state.board, inspection.cardId)
    return cardTiles(state, viewer, card, inspection, faceDown, inspection.cardId in CombatStackRules.projectionIds(state.board))
}

/** TBL-209: the rules reminders of the faces of [card] its inspection shows [viewer] ([tiles]); none for a covered card. */
private fun reminders(state: TableBoard, viewer: String, card: PlayCard, inspection: ManualInspection?, tiles: List<InspectTile>) =
    if (tiles.any { it is InspectTile.Covered }) emptyList()
    else state.definitions.singleOrNull { it.digest == card.definition }?.definition?.let { definition ->
        shownFaces(state, viewer, card, inspection, definition).takeIf { it.isNotEmpty() }?.let { cardReminders(definition.copy(faces = it)) }
    }.orEmpty()

/**
 * The faces of [card] on this board an ordinary Inspect shows [viewer]. TBL-255, TBL-109 (CR 708.5): a face-down card's to each player the rules
 * let look at it as the board stands ([org.asyncttwiz.protocol.game.EngineView.visible]: its controller, one an effect lets look at any
 * time, a card exiled face down only where an effect lets, CR 406.3), and to nobody else, a merged creature's cards each by itself (CR 731.2e); without engine state (a table alone) to its zone's holder.
 */
fun TableBoard.inspectableFaces(card: PlayCard, viewer: String): List<DefinitionFace> {
    if (ManualDisclosure.faceDownOutsideHiddenZones(board, card)) {
        val mayLook = engine?.takeIf { it.viewer.value == viewer }
            ?.pictureVisible(arcanum.engine.state.ObjectId.Card(arcanum.engine.state.CardId(card.id), card.zoneChanges))
            ?: !ManualDisclosure.faceDownFrontHidden(board, card, viewer)
        return if (mayLook) definitions.singleOrNull { it.digest == card.definition }?.definition?.faces.orEmpty() else emptyList()
    }
    return ManualDisclosure.permittedFaces(board, definitions, card, viewer, inspecting = true)
}

/** The faces of [card] ([definition]) its inspection shows [viewer]. Only a deliberate inspection of a choice's card
 * ([ManualInspection.explicit]) names its faces itself; an ordinary one never shows an opponent a face-down front. */
private fun shownFaces(state: TableBoard, viewer: String, card: PlayCard, inspection: ManualInspection?,
    definition: CardDefinition): List<DefinitionFace> {
    val allowed = if (inspection?.explicit == true) inspection.faceIds
        else state.inspectableFaces(card, viewer).map { it.faceId }
            .filter { inspection == null || it in inspection.faceIds }
    return definition.faces.filter { it.faceId in allowed }
}

/** [card]'s faces as its inspection shows them to [viewer], or one covered tile when they may see none of it. */
private fun cardTiles(state: TableBoard, viewer: String, card: PlayCard, inspection: ManualInspection?, faceDownEntry: Boolean,
    projection: Boolean): List<InspectTile> {
    val definition = state.definitions.singleOrNull { it.digest == card.definition }?.definition
        ?: return listOf(InspectTile.Covered(card.id, Faults.placeholder("CardInspection", "card without its card data",
            "Card data unavailable", mapOf("card" to card.id, "definition" to card.definition))))
    val faces = shownFaces(state, viewer, card, inspection, definition)
    if (faces.isEmpty()) return listOf(InspectTile.Covered(card.id, "Covered card"))
    // The full name only when every face is permitted: a partial view never names a face it hides.
    val filtered = definition.copy(name = if (faces.size == definition.faces.size) definition.name else faces.first().name, faces = faces)
    val full = InspectedCard.retained(definition)
    val shown = InspectedCard(filtered, faces.map { face -> full.artwork[definition.faces.indexOf(face)] })
    // The holder's own face-down card (or face-down entry, STK-005) shows its front marked "Face down"
    val faceDown = ManualDisclosure.faceDownOutsideHiddenZones(state.board, card) || faceDownEntry
    return inspectFaces(shown, faces.indexOfFirst { it.faceId == card.faceId }, flippedOnTable(definition, card.faceId), card.id,
        if (card.owner == viewer) OwnTableColor else OpponentTableColor, card.token, projection, faceDown)
}
