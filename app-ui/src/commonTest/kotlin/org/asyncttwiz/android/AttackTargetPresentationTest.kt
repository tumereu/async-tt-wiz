package org.asyncttwiz.android

import org.asyncttwiz.protocol.*
import kotlin.test.Test
import kotlin.test.*

/** Defender (8) has a planeswalker (80), a creature (82) and a Siege (83, protected by the attacker, so not a target);
 * the attacker (7) has its own Siege (81) on its battlefield. */
internal fun attackTargetState(): PlayState {
    val base = combatState()
    val definitions = listOf("Legendary Planeswalker — Test", "Battle — Siege", "Creature", "Battle — Siege").mapIndexed { n, type ->
        val definition = CardDefinition("Target $n", listOf(DefinitionFace(combatId(90 + n), "Target $n", typeLine = type)))
        SubmittedDefinition(DeckJson.digest(definition), definition)
    }
    val targets = definitions.mapIndexed { n, definition -> PlayCard(combatId(80 + n), definition.digest,
        if (n == 1) combatId(7) else combatId(8), if (n == 1) combatId(10) else combatId(70), combatId(90 + n), covered = false,
        placement = PlayPlacement(BoardPosition(if (n == 1) 6 else n, 0), combatId(100 + n))) }
    val initial = base.copy(definitions = base.definitions + definitions, board = base.board.copy(cards = base.board.cards + targets,
        containers = base.board.containers.map { if (it.id == combatId(10)) it.copy(cards = it.cards + combatId(81)) else it } +
            PlayContainer(combatId(70), PlayZone.BATTLEFIELD, combatId(8), targets.filter { it.containerId == combatId(70) }.map { it.id })))
    val boards = CombatBoards(combatId(7))
    val declared = boards.declare(initial, (20..22).map { CombatStackController.bind(initial.board, combatId(it)) }, false)
    val area = declared.board.combat!!
    return boards.place(declared, listOf(combatId(23)), CombatDestination(area.id, CombatRole.BLOCKER, area.pairs.first().id))
}

class AttackTargetPresentationTest {
    // CMB-013, CMB-062 (owner gallery review 2026-11-06): a target's chip keeps its own size whatever the card and title sizes (it
    // zooms with the band), as wide as its name and value; the chip row sits above the area's cards
    @Test fun chipsKeepTheirSizeAboveTheCards() {
        val initial = TableFixture.play(board = 1, library = 0)
        val state = initial.copy(board = initial.board.copy(combat = CombatArea("combat", listOf(
            CombatPair("pair", attackers = listOf(CombatOccurrence("attacker", "a/BATTLEFIELD/0")),
                attackTarget = "b/BATTLEFIELD/0")))))
        for (landscape in listOf(false, true)) for (cardScale in listOf(.65f, 1f, 2f)) for (textScale in listOf(.5f, 1f, 2f)) {
            val appearance = CardAppearance(cardSize = cardScale, customizeText = true,
                text = mapOf(CardTextScalePart.TITLE to textScale))
            val scene = TablePresentation.scene(TableFixture.game, tableBoard(state), "a",
                if (landscape) 892f else 412f, if (landscape) 412f else 892f, landscape, appearance = appearance)
            val lane = scene.combatLabels.single { it.cardId == "b/BATTLEFIELD/0" }
            val zoom = scene.camera.zoom
            assertEquals(CombatStackPresentation.CHIP_FONT * zoom, lane.fontSize, .001f)
            assertEquals(CombatStackPresentation.CHIP_HEIGHT * zoom, lane.chip.height, .001f)
            assertEquals(CombatStackPresentation.chipWidth(lane.label, lane.value) * zoom, lane.chip.width, .01f)
            assertTrue(lane.chip.x >= lane.bounds.x && lane.chip.right <= lane.bounds.right + .001f)
            assertTrue(lane.chip.bottom <= lane.bounds.bottom + .001f)
            // The preview's "3 → 3" still fits the lane
            assertTrue(CombatStackPresentation.chipWidth(lane.label, "${lane.value} → ${lane.value}") * zoom <= lane.bounds.width + .01f)
            val card = scene.items.single { it.cardId == "attacker" }
            assertTrue(lane.bounds.bottom < card.bounds.y)
        }
    }

    // CMB-046 (fault report GL2H6A): a target that no longer exists anywhere (a planeswalker token the combat damage killed) keeps
    // its lane, named as it last was, "(gone)", without a value; nothing is reported. Without its last name it is the reported stand-in
    @Test fun aTargetThatCeasedToExistKeepsItsLaneByItsLastName() {
        val initial = TableFixture.play(board = 1, library = 0)
        val reported = mutableListOf<Fault>()
        val sink = Faults.sink
        Faults.sink = { reported += it }
        try {
            fun lane(gone: Map<String, String>): CombatLaneLabel {
                val state = initial.copy(board = initial.board.copy(combat = CombatArea("combat", listOf(
                    CombatPair("pair", attackers = listOf(CombatOccurrence("attacker", "a/BATTLEFIELD/0")), attackTarget = "token-1")),
                    goneTargets = gone)))
                return TablePresentation.scene(TableFixture.game, tableBoard(state), "a", 412f, 892f, false)
                    .combatLabels.single { it.cardId == "token-1" }
            }
            val named = lane(mapOf("token-1" to "Jace Token"))
            assertEquals("Jace Token (gone)", named.label)
            assertEquals("", named.value)
            assertEquals(emptyList(), reported)
            assertEquals("Card (gone)", lane(emptyMap()).label)
            assertEquals(listOf("CombatStackPresentation: attack target without its card's name"), reported.map { it.key }.distinct())
            assertEquals("token-1", reported.first().details["card"])
        } finally { Faults.sink = sink }
    }

    // CMB-046 (fault reports 2LK8Q4, 47JVMQ): a defeated battle cast transformed: its card is on the Stack showing its back face,
    // or off the board while its cast flies there; either way its lane reads the name it had on the battlefield, no fault
    @Test fun aGoneTargetWhoseCardIsElsewhereKeepsTheNameItHadOnTheBattlefield() {
        val base = TableFixture.play(board = 1, library = 0)
        val definition = CardDefinition("Siege of Emberfall // Emberfall Warden", listOf(
            DefinitionFace("front", "Siege of Emberfall", typeLine = "Battle — Siege"),
            DefinitionFace("back", "Emberfall Warden", typeLine = "Creature — Elemental")))
        val submitted = SubmittedDefinition(DeckJson.digest(definition), definition)
        val reported = mutableListOf<Fault>()
        val sink = Faults.sink
        Faults.sink = { reported += it }
        try {
            fun lane(onStack: Boolean): CombatLaneLabel {
                val cards = base.board.cards + listOfNotNull(PlayCard("siege", submitted.digest, "b", "stack", "back", covered = false).takeIf { onStack })
                val containers = base.board.containers.map { if (it.id == "stack" && onStack) it.copy(cards = listOf("siege")) else it }
                val state = base.copy(definitions = base.definitions + submitted, board = base.board.copy(cards = cards, containers = containers,
                    combat = CombatArea("combat", listOf(CombatPair("pair", attackers = listOf(CombatOccurrence("attacker", "a/BATTLEFIELD/0")),
                        attackTarget = "siege")), goneTargets = mapOf("siege" to "Siege of Emberfall"))))
                return TablePresentation.scene(TableFixture.game, tableBoard(state), "a", 412f, 892f, false)
                    .combatLabels.single { it.cardId == "siege" }
            }
            assertEquals("Siege of Emberfall (gone)", lane(onStack = true).label)
            assertEquals("Siege of Emberfall (gone)", lane(onStack = false).label)
            assertEquals(emptyList(), reported)
        } finally { Faults.sink = sink }
    }

    // CMB-012
    @Test fun groupingKeepsOneRowPerRoleAndReservedLabelsAndBoldLaneBoundaries() {
        val original = attackTargetState()
        val area = original.board.combat!!
        val state = original.copy(board = original.board.copy(combat = area.copy(pairs = area.pairs.mapIndexed { n, pair ->
            pair.copy(attackTarget = if (n == 1) null else combatId(80))
        })))
        val scene = CombatStackPresentation.combat(state.board, 48f, 68f, state.definitions, mapOf(combatId(8) to "Bob"))
        // The player lane first, then every possible target in battlefield order (the empty battle lane too).
        assertEquals(listOf(null, combatId(80), combatId(81)), scene.lanes.map { it.cardId })
        assertEquals(listOf("Bob", "Target 0"), scene.lanes.take(2).map { it.label })
        assertEquals(2, scene.laneDividers.size)
        val displayed = scene.cards.filter { CombatStackRules.location(state.board.combat!!, it.viewId)!!.role == CombatRole.ATTACKER }
        assertEquals(listOf(combatId(21), combatId(20), combatId(22)), displayed.map { it.card.id })
        assertEquals(1, displayed.map { it.bounds.y }.distinct().size)
        assertTrue(scene.cards.all { it.bounds.y >= scene.labelHeight })
        assertTrue(scene.lanes.all { it.bounds.bottom <= scene.cards.minOf { it.bounds.y } })
        assertEquals(area.pairs.map { it.id }, state.board.combat!!.pairs.map { it.id })
        // Visual neighbors can differ from recorded order: all insertion gaps must still be usable.
        for (drop in scene.destinations.filter { it.destination.pairId == null }) {
            val boards = CombatBoards(combatId(7))
            boards.place(state, listOf(combatId(24)), drop.destination)
            assertTrue(boards.applied.isNotEmpty())
        }
    }

    // CMB-013, CMB-059, CMB-062 (owner playtest 2026-11-06): every chip shows the swords, the round avatar (the player's, or the card's
    // art) and the name cut to its letters with "…" (the full name is kept for holding it); it fits its lane, which
    // widens rather than the chip shrinking
    @Test fun everyChipFitsItsLaneWithTheNameCutToItsLetters() {
        val original = attackTargetState()
        val area = original.board.combat!!
        val long = "Nicol Bolas, Dragon-God of the Multiverse Who Walks Very Far"
        val state = original.copy(definitions = original.definitions.map { submitted ->
            if (submitted.definition.faces.any { it.faceId == combatId(90) }) submitted.copy(definition = submitted.definition.copy(
                faces = submitted.definition.faces.map { it.copy(name = long) })) else submitted
        }, board = original.board.copy(combat = area.copy(pairs = area.pairs.mapIndexed { n, pair ->
            pair.copy(attackTarget = if (n == 1) null else combatId(80)) })))
        val bob = "Bob the Exceedingly Long-Named Defender"
        for (cardWidth in listOf(28f, 48f)) {
            val plain = CombatStackPresentation.combat(state.board, cardWidth, cardWidth * 1.4f, state.definitions,
                mapOf(combatId(8) to bob))
            assertEquals(listOf(bob, long), plain.lanes.take(2).map { it.label })
            assertEquals(listOf("Bob the Exc…", "Nicol Bolas…"), plain.lanes.take(2).map { it.chipText })
            assertNull(plain.lanes.first().artwork)
            assertEquals(combatId(8), plain.lanes.first().accountId, "the player's round avatar (their initial without art)")
            val avatar = Avatar("scryfall-avatar", 0)
            val scene = CombatStackPresentation.combat(state.board, cardWidth, cardWidth * 1.4f, state.definitions,
                mapOf(combatId(8) to bob), avatars = mapOf(combatId(8) to avatar))
            val player = scene.lanes.first()
            assertEquals(bob, player.label)
            assertEquals(combatId(8), player.accountId)
            assertEquals("scryfall-avatar", player.artwork?.printing)
            for (lanes in listOf(plain.lanes, scene.lanes)) for (lane in lanes) {
                assertTrue(lane.chipText.length <= CombatStackPresentation.CHIP_LETTERS)
                assertTrue(lane.bounds.width + .001f >= CombatStackPresentation.laneWidth(lane))
                assertTrue(lane.chip.x >= lane.bounds.x + lane.inset - .001f && lane.chip.right <= lane.bounds.right - lane.inset + .001f)
                assertEquals(CombatStackPresentation.CHIP_HEIGHT, lane.chip.height)
            }
            // Lanes tile the whole area without shrinking: the area widens (and pans) instead.
            assertEquals(scene.width, scene.lanes.sumOf { it.bounds.width.toDouble() }.toFloat(), .01f)
            assertTrue(scene.lanes.zipWithNext().all { (a, b) -> kotlin.math.abs(a.bounds.right - b.bounds.x) < .01f })
            assertEquals(CombatStackPresentation.CHIP_ROW, scene.labelHeight)
        }
        // A name up to the chip's letters shows whole
        assertEquals("Ember Herald", CombatStackPresentation.chipText("Ember Herald"))
        // Wider text needs a wider estimate; narrow glyphs need less than wide ones.
        assertTrue(CombatStackPresentation.laneTextWidth("WWWW", 10f) > CombatStackPresentation.laneTextWidth("iiii", 10f))
        assertTrue(CombatStackPresentation.laneTextWidth(long, 10f) > CombatStackPresentation.laneTextWidth("Bob", 10f))
    }

    // CMB-014
    @Test fun separatorsKeepClearOfCardsAndLaneNamesAtEveryCardSize() {
        val p = CombatStackPresentation
        // At the default 28dp card: 2dp lane lines over 1dp slot lines, each with 2dp free on both sides.
        assertEquals(2f, p.laneDividerStroke(28f), .001f)
        assertEquals(1f, p.slotDividerStroke(28f), .001f)
        assertEquals(2f, p.dividerClearance(28f), .001f)
        assertTrue(p.LANE_DIVIDER_ALPHA > p.SLOT_DIVIDER_ALPHA)
        val original = attackTargetState()
        val area = original.board.combat!!
        // Pairs 0 and 2 attack the player, pair 1 the Siege (81); the planeswalker lane (80) between them is empty.
        val state = original.copy(board = original.board.copy(combat = area.copy(pairs = area.pairs.mapIndexed { n, pair ->
            pair.copy(attackTarget = if (n == 1) combatId(81) else null) })))
        for (cardWidth in listOf(14f, 28f, 48f, 84f)) for (viewer in listOf(combatId(7), combatId(8))) {
            val scene = p.combat(state.board, cardWidth, cardWidth * 40 / 28, state.definitions, mapOf(combatId(8) to "Bob"), viewer)
            assertEquals(listOf(null, combatId(80), combatId(81)), scene.lanes.map { it.cardId })
            assertEquals(scene.lanes.drop(1).map { it.bounds.x }, scene.laneDividers)
            assertEquals(1, scene.slotDividers.size)
            assertTrue(scene.slotDividers.none { x -> scene.laneDividers.any { kotlin.math.abs(it - x) < .01f } })
            val clearance = p.dividerClearance(cardWidth)
            fun assertClear(lines: List<Float>, stroke: Float) {
                for (x in lines) for (card in scene.cards) {
                    val outer = card.bounds.copy(x = card.bounds.x - p.cardOutline(cardWidth) / 2,
                        width = card.bounds.width + p.cardOutline(cardWidth))
                    val gap = if (outer.center.x < x) x - stroke / 2 - outer.right else outer.x - (x + stroke / 2)
                    assertTrue(gap >= clearance - .001f, "card ${card.viewId} is $gap from the line at $x")
                }
            }
            assertClear(scene.slotDividers, p.slotDividerStroke(cardWidth))
            assertClear(scene.laneDividers, p.laneDividerStroke(cardWidth))
            // Icon and name start and end the stroke half plus the clearance away from the lane edges.
            for (lane in scene.lanes) {
                assertEquals(p.laneDividerStroke(cardWidth) / 2 + clearance, lane.inset, .001f)
                assertTrue(lane.chip.x >= lane.bounds.x + lane.inset - .001f && lane.chip.right <= lane.bounds.right - lane.inset + .001f)
            }
        }
    }

    // CMB-012, CMB-014
    @Test fun tableSceneEmptyLaneBetweenOccupiedLanesIsOneWholeDropAndItsSeparatorsCrossTheLabels() {
        val initial = TableFixture.play(board = 2, library = 0)
        val definition = TableFixture.definition.copy(faces = listOf(TableFixture.definition.faces.single().copy(
            name = "Ajani, the Exceedingly Long-Named Walker", typeLine = "Planeswalker")))
        val submitted = SubmittedDefinition(DeckJson.digest(definition), definition)
        val state = initial.copy(definitions = listOf(submitted), board = initial.board.copy(
            cards = initial.board.cards.map { it.copy(definition = submitted.digest) },
            combat = CombatArea("combat", listOf(
                CombatPair("p0", attackers = listOf(CombatOccurrence("o0", "a/BATTLEFIELD/0"))),
                CombatPair("p1", attackers = listOf(CombatOccurrence("o1", "a/BATTLEFIELD/1")), attackTarget = "b/BATTLEFIELD/1")))))
        for (landscape in listOf(false, true)) for (viewer in listOf("a", "b")) {
            val scene = TablePresentation.scene(TableFixture.game, tableBoard(state), viewer,
                if (landscape) 900f else 412f, if (landscape) 412f else 820f, landscape)
            assertEquals(listOf(null, "b/BATTLEFIELD/0", "b/BATTLEFIELD/1"), scene.combatLabels.map { it.cardId })
            val empty = scene.combatLabels[1]
            assertEquals("Ajani, the Exceedingly Long-Named Walker", empty.label)
            val drops = scene.combatDrops.filter { it.emptyLane }
            assertEquals(2, drops.size)
            for (drop in drops) {
                assertEquals("b/BATTLEFIELD/0", drop.destination.attackTarget)
                assertEquals(empty.bounds.x, drop.bounds.x, .01f)
                assertEquals(empty.bounds.width, drop.bounds.width, .01f)
            }
            assertEquals(2, scene.combatLaneDividers.size)
            assertTrue(scene.combatDividers.isEmpty())
            val cards = scene.items.filter { it.viewport == "combat" }
            assertEquals(2, cards.size)
            for ((from, to) in scene.combatLaneDividers) {
                assertTrue(from.y <= minOf(empty.bounds.y, cards.minOf { it.bounds.y }) + .01f)
                assertTrue(to.y >= maxOf(empty.bounds.bottom, cards.maxOf { it.bounds.bottom }) - .01f)
                assertTrue(scene.combatLabels.any { kotlin.math.abs(it.bounds.x - from.x) < .01f })
            }
        }
    }

    @Test fun tableScenePassesProfileAvatarsToThePlayerLane() {
        val initial = TableFixture.play(board = 1, library = 0)
        val state = initial.copy(board = initial.board.copy(combat = CombatArea("combat", listOf(
            CombatPair("pair", attackers = listOf(CombatOccurrence("attacker", "a/BATTLEFIELD/0")))))))
        val defender = CombatStackRules.defendingPlayer(state.board)
        val game = TableFixture.game.let { g -> if (g.inviter.accountId == defender)
            g.copy(inviter = g.inviter.copy(avatar = Avatar("avatar-print", 1)))
            else g.copy(recipient = g.recipient.copy(avatar = Avatar("avatar-print", 1))) }
        val lane = TablePresentation.scene(game, tableBoard(state), "a", 412f, 892f, false).combatLabels.single()
        assertEquals(defender, lane.accountId)
        assertEquals(org.asyncttwiz.storage.ArtworkReference("avatar-print", 1, "art_crop"), lane.artwork)
        val plain = TablePresentation.scene(TableFixture.game, tableBoard(state), "a", 412f, 892f, false).combatLabels.single()
        // CMB-013 (owner playtest 2026-11-06): without a profile avatar the chip shows the player's initial in their colour
        assertEquals(defender, plain.accountId)
        assertNull(plain.artwork)
    }

    // CMB-013, CMB-061 (owner gallery review 2026-11-07): each lane keeps room for the widest damage preview its chip can show,
    // negative results included ("3 → −2", "5 → −12", "20 → −88"), so the chip never outgrows its lane and nothing moves
    // when the preview appears
    @Test fun lanesKeepRoomForNegativePreviews() {
        val original = attackTargetState()
        val empty = original.copy(board = original.board.copy(combat = original.board.combat!!.copy(pairs = emptyList())))
        val lanes = CombatStackPresentation.combat(empty.board, 28f, 40f, empty.definitions, mapOf(combatId(8) to "Bob")).lanes
        val player = lanes.first()
        assertEquals("20", player.value)
        val walker = lanes.single { it.cardId == combatId(80) }
        for (lane in lanes) {
            val now = lane.value.toInt()
            // Results down to minus 99, and up to one digit more than the target has now
            for (change in listOf(-1, -now, -now - 2, -now - 12, -now - 99, 10 - now % 10)) {
                val shown = chipValue(lane, change)
                assertTrue(CombatStackPresentation.chipWidth(lane.label, shown) + 2 * lane.inset <= lane.bounds.width + .001f,
                    "${lane.label}: $shown")
            }
        }
        assertEquals("20 → −5", chipValue(player, -25))
        assertEquals("0 → −12", chipValue(walker.copy(value = "0"), -12))
        assertEquals("20 → −88", CombatStackPresentation.previewRoom("20"))
        assertEquals("3 → −88", CombatStackPresentation.previewRoom("3"))
        assertEquals("", CombatStackPresentation.previewRoom(""))
    }

    // CMB-012, CMB-013
    @Test fun emptyCombatHasDefaultPlayerLabelAndChoicesOnlyIncludeDefendingWalkersAndOwnSieges() {
        val original = attackTargetState()
        val empty = original.copy(board = original.board.copy(combat = original.board.combat!!.copy(pairs = emptyList())))
        val labels = CombatStackPresentation.combat(empty.board, 48f, 68f, empty.definitions, mapOf(combatId(8) to "Bob")).lanes
        assertEquals(listOf(null, combatId(80), combatId(81)), labels.map { it.cardId })
        assertEquals("Bob", labels.first().label)
        assertTrue(labels.drop(1).all { it.label.startsWith("Tar") })
        // Empty lanes are at least one card slot wide and always hold their whole chip,
        // widening the area (which then pans) rather than shrinking the chip.
        val long = CombatStackPresentation.combat(empty.board, 28f, 40f, empty.definitions,
            mapOf(combatId(8) to "Bartholomew the Long-Named"))
        val slot = 28f + 2 * CombatStackPresentation.slotMargin(28f)
        assertEquals("Bartholomew the Long-Named", long.lanes.first().label)
        assertEquals("Bartholomew…", long.lanes.first().chipText)
        assertTrue(long.lanes.first().bounds.width > slot)
        for (lane in long.lanes) {
            assertFalse(lane.label.endsWith("…"))
            assertEquals(maxOf(slot, CombatStackPresentation.laneWidth(lane)), lane.bounds.width, .001f)
            assertTrue(lane.chip.right <= lane.bounds.right - lane.inset + .001f)
        }
        assertEquals(long.lanes.sumOf { it.bounds.width.toDouble() }.toFloat(), long.width, .001f)
        // Each empty lane's drop covers that whole (widened) lane in both card rows.
        for (lane in long.lanes) {
            val drops = long.destinations.filter { it.destination.attackTarget == lane.cardId }
            assertEquals(2, drops.size)
            assertTrue(drops.all { it.emptyLane && it.bounds.x == lane.bounds.x && it.bounds.width == lane.bounds.width })
        }
        // Each empty lane is one whole drop per row, creating a pair attacking that lane's target.
        val attackerDrops = long.destinations.filter { it.destination.role == CombatRole.ATTACKER }
        assertEquals(listOf(null, combatId(80), combatId(81)), attackerDrops.map { it.destination.attackTarget })
        assertEquals(long.lanes.map { it.bounds.x + it.bounds.width / 2 }, attackerDrops.map { it.landing.x })
        for (drop in long.destinations) {
            val result = CombatBoards(combatId(7)).place(empty, listOf(combatId(24)), drop.destination)
            assertEquals(drop.destination.attackTarget, result.board.combat!!.pairs.single().attackTarget)
        }
    }

    /** The targets of the lanes the viewer sees on [state] (the defending player first, null). */
    private fun laneTargets(state: PlayState, viewer: String): List<String?> =
        listOf(null) + CombatStackPresentation.attackTargets(state.board, state.definitions, viewer)

    // CMB-012
    @Test fun lanesListPlayerThenDefenderWalkersThenAttackerSiegesInBattlefieldOrder() {
        val original = attackTargetState()
        val battlemage = CardDefinition("Battlemage", listOf(DefinitionFace(combatId(96), "Battlemage", typeLine = "Creature — Human Battlemage")))
        val submitted = SubmittedDefinition(DeckJson.digest(battlemage), battlemage)
        val cards = original.board.cards.associateBy { it.id }
        val walker2 = cards.getValue(combatId(80)).copy(id = combatId(84), placement = PlayPlacement(BoardPosition(7, 0), combatId(104)))
        val siege2 = cards.getValue(combatId(81)).copy(id = combatId(85), placement = PlayPlacement(BoardPosition(7, 0), combatId(105)))
        val mage = PlayCard(combatId(86), submitted.digest, combatId(7), combatId(10), combatId(96), covered = false,
            placement = PlayPlacement(BoardPosition(8, 0), combatId(106)))
        val state = original.copy(definitions = original.definitions + submitted, board = original.board.copy(
            cards = original.board.cards + walker2 + siege2 + mage,
            containers = original.board.containers.map { when (it.id) {
                combatId(70) -> it.copy(cards = listOf(combatId(83), combatId(84)) + (it.cards - combatId(83)))
                combatId(10) -> it.copy(cards = listOf(combatId(86), combatId(85)) + it.cards)
                else -> it
            } }))
        val expected = listOf(null, combatId(84), combatId(80), combatId(85), combatId(81))
        val names = mapOf(combatId(8) to "Bob")
        for (viewer in listOf(combatId(7), combatId(8))) {
            assertEquals(expected, CombatStackPresentation.combat(state.board, 48f, 68f, state.definitions, names, viewer).lanes.map { it.cardId })
            assertEquals(expected, laneTargets(state, viewer))
        }
        // The opponent's Siege, a Battlemage and creatures are never targets, and the reducer agrees.
        for (id in listOf(combatId(83), combatId(86), combatId(82))) assertFalse(CombatStackRules.canAttack(state.board, state.definitions, id))
        for (id in expected.filterNotNull()) assertTrue(CombatStackRules.canAttack(state.board, state.definitions, id))
        // On the other player's turn the roles swap: their walkers are safe, the old attacker's Siege is protected.
        val swapped = state.copy(board = state.board.copy(turn = state.board.turn.copy(accountId = combatId(8))))
        assertEquals(listOf(null, combatId(83)), laneTargets(swapped, combatId(7)))
    }

    // CMB-012
    @Test fun laneTargetsExcludeFaceDownWalkersAndBattlesEvenWhenKnown() {
        val original = attackTargetState()
        for (known in listOf(false, true)) {
            val hidden = original.copy(board = original.board.copy(cards = original.board.cards.map { card ->
                if (card.id in listOf(combatId(80), combatId(81)))
                    card.copy(covered = true, explicitlyCovered = true, knownToAll = known) else card
            }))
            for (viewer in listOf(combatId(7), combatId(8))) {
                assertEquals(listOf(null), laneTargets(hidden, viewer))
            }
        }
        // Legacy covered flags in public zones are not explicit face-down state.
        val legacy = original.copy(board = original.board.copy(cards = original.board.cards.map { it.copy(covered = true) }))
        assertEquals(listOf(null, combatId(80), combatId(81)), laneTargets(legacy, combatId(7)))
    }

    // CMB-013
    @Test fun laneLabelsAndArtFollowViewerVisibilityWithoutExposingHiddenFaces() {
        val initial = TableFixture.play(board = 1, library = 0)
        val definition = TableFixture.definition.copy(faces = listOf(TableFixture.definition.faces.single().copy(
            typeLine = "Planeswalker", imageUri = "https://cards.scryfall.io/normal/front/a/b/test.jpg")))
        val submitted = SubmittedDefinition(DeckJson.digest(definition), definition)
        val targetId = "b/BATTLEFIELD/0"
        val original = initial.copy(definitions = listOf(submitted), board = initial.board.copy(
            cards = initial.board.cards.map { it.copy(definition = submitted.digest) },
            combat = CombatArea("combat", listOf(CombatPair("pair",
                attackers = listOf(CombatOccurrence("attacker", "a/BATTLEFIELD/0")), attackTarget = targetId)))))
        // A target that left the battlefield is "(gone)" (combat review #3), so only battlefield targets are drawn here
        for (zone in listOf(PlayZone.BATTLEFIELD)) {
            for (faceDown in listOf(false, true)) for (known in listOf(false, true)) {
                val destination = TableFixture.container("b", zone)
                val state = original.copy(board = original.board.copy(
                    cards = original.board.cards.map { if (it.id == targetId) it.copy(containerId = destination,
                        covered = faceDown, explicitlyCovered = faceDown, knownToAll = known) else it },
                    containers = original.board.containers.map { container -> container.copy(
                        cards = (container.cards - targetId) + if (container.id == destination) listOf(targetId) else emptyList()) }))
                for (viewer in listOf("a", "b")) for (landscape in listOf(false, true)) {
                    val visible = !faceDown && (known || zone == PlayZone.BATTLEFIELD || zone == PlayZone.HAND && viewer == "b")
                    val scene = TablePresentation.scene(TableFixture.game, tableBoard(state), viewer,
                        if (landscape) 900f else 412f, if (landscape) 412f else 820f, landscape)
                    val lane = scene.combatLabels.single { it.cardId == targetId }
                    assertEquals(if (visible) "Secret face" else "Face-down card", lane.label)
                    assertEquals(!visible, lane.hidden)
                    if (visible) assertNotNull(lane.artwork) else assertNull(lane.artwork)
                }
            }
        }
    }

    // CMB-015: staged attackers moved into another lane retarget their whole pairs, each pair one change, blockers staying
    @Test fun multiAttackerRetargetsAreOneChangePerPairKeepingBlockers() {
        val original = attackTargetState()
        val pairs = original.board.combat!!.pairs
        val selected = pairs.take(2).flatMap { it.attackers }.map { it.id }
        val retarget = CombatBoards(combatId(7))
        val plan = retarget.attackTarget(original, selected, combatId(80))
        assertEquals(2, retarget.applied.size)
        assertTrue(plan.board.combat!!.pairs.take(2).all { it.attackTarget == combatId(80) })
        assertEquals(pairs.map { it.blockers }, plan.board.combat!!.pairs.map { it.blockers })
        val dragging = CombatBoards(combatId(7))
        val drag = dragging.attackTarget(plan, selected, pairs.last().attackTarget)
        assertEquals(2, dragging.applied.size)
        assertEquals(original.board.combat, drag.board.combat)
        assertEquals(original.board.cards, drag.board.cards)
    }

    // CMB-058, CMB-028 (owner, 2026-11-17: "Shift should not happen even for 2+ lanes"): with attackers in two lanes (the player's
    // and a planeswalker's) none of them moves when the declaration ends and the slots go: each lane keeps its room, so the band
    // keeps its width and the table centres it at the same place (TablePresentation: (width of the table - band) / 2), and every
    // copy keeps its place
    @Test fun attackersInTwoLanesStayPutWhenTheSlotsGo() {
        val original = attackTargetState()
        val area = original.board.combat!!
        val state = original.copy(board = original.board.copy(combat = area.copy(pairs = area.pairs.mapIndexed { n, pair ->
            pair.copy(attackTarget = if (n == 1) null else combatId(80)) })))
        val attacker = combatId(7)
        fun band(slots: Boolean) = CombatStackPresentation.combat(state.board, 48f, 68f, state.definitions,
            mapOf(combatId(8) to "Bob"), viewer = attacker, attackerSlots = slots)
        val staging = band(true)
        val declared = band(false)
        assertEquals(2, state.board.combat!!.pairs.map { it.attackTarget }.distinct().size, "attackers in two lanes")
        assertTrue(staging.slots.any { it.role == CombatRole.ATTACKER })
        assertTrue(declared.slots.none { it.role == CombatRole.ATTACKER })
        assertEquals(staging.width, declared.width, .001f, "the band keeps its width")
        assertEquals(staging.lanes.map { it.bounds }, declared.lanes.map { it.bounds })
        assertEquals(staging.cards.associate { it.viewId to it.bounds }, declared.cards.associate { it.viewId to it.bounds })
        // The defender's band is the same, mirrored (CMB-007)
        val defender = CombatStackPresentation.combat(state.board, 48f, 68f, state.definitions, mapOf(combatId(8) to "Bob"),
            viewer = combatId(8))
        assertEquals(declared.width, defender.width, .001f)
    }
}
