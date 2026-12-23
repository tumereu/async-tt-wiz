package arcanum.engine.sets.reaudit2

import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.casting.Legality
import arcanum.engine.casting.Snapshot
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PaidCost
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 02 (push 2026-12-22): flashback (CR 702.34), madness (CR 702.35) and morph (CR 702.37),
 * played; each scenario fails before its fix unless its comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes02ScenariosTest {
    private val breach = Cards.invent("Cinder Breach C02", "{1}{R}", "Enchantment",
        "Each nonland card in your graveyard has escape. The escape cost is equal to the card's mana cost plus exile three other cards from your graveyard.")
    private val insight = Cards.invent("Twice-Told Insight C02", "{U}{U}", "Instant", "Draw two cards.\nFlashback {3}{U}")
    private val lash = Cards.invent("Smolder Lash C02", "{R}", "Instant", "Smolder Lash C02 deals 2 damage to target creature.\nFlashback {4}{R}")
    private val doom = Cards.invent("Swift Doom C02", "{B}", "Instant", "Destroy target creature.")
    private val brute = Cards.invent("Fen Brute C02", "{2}{G}", "Creature — Beast", "", "3/3")
    private val halves = Cards.inventFaces("Split",
        face("Dawn C02", "{W}", "Sorcery", "You gain 2 life.", null, null, null),
        face("Dusk C02", "{B}", "Sorcery", "Aftermath (Cast this spell only from your graveyard. Then exile it.)\nEach opponent loses 2 life.", null, null, null))
    private val stalker = Cards.invent("Cowled Stalker C02", "{3}{B}{B}", "Creature — Assassin",
        "Morph {2}{B} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)", "5/4")
    private val scout = Cards.invent("Cowled Scout C02", "{2}{G}", "Creature — Elf Scout",
        "Morph {G} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)", "3/2")

    private fun Scenario.castsOf(name: String, player: ScenarioPlayer = alice): List<Input.Cast> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }

    /** The ways [player] may cast [name] now under a permission the keyword [kind] gives it. */
    private fun Scenario.waysBy(name: String, kind: KeywordKind, player: ScenarioPlayer = alice): List<CastWay> {
        val abilities = view()[card(name)]!!.characteristics!!.abilities
        return castsOf(name, player).map { it.way }.filter { way ->
            val by = (way.permission?.ability as? AbilityOrigin.Expansion)?.keyword
            (abilities.firstOrNull { it.origin == by }?.ability as? Keyword)?.kind == kind
        }
    }

    private fun Scenario.faceDownWays(name: String, player: ScenarioPlayer = alice): List<CastWay> {
        val snap = Snapshot(state)
        return castsOf(name, player).map { it.way }.filter { Legality.alternative(snap, card(name), it, player.id)?.second?.faceDown == true }
    }

    /** The way to cast [name] face down, whether or not it may be used now. */
    private fun Scenario.morphWay(name: String, player: ScenarioPlayer = alice): CastWay =
        CastWay(alternative = Legality.alternativeCosts(Snapshot(state), card(name), player.id).single { it.second.faceDown }.first.origin)

    private fun Scenario.turnUps(name: String, player: ScenarioPlayer = alice): List<Input.Activate> =
        Engine.options(state, player.id).filterIsInstance<Input.Activate>().filter { it.source == card(name) }

    private fun Scenario.lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })

    // ---- 1. Flashback's exile only when it was cast with flashback

    // CR 702.34a, 702.138a: a flashback card cast with escape goes to its owner's graveyard as it resolves, and can escape again
    @Test
    fun aFlashbackCardThatEscapedGoesToTheGraveyard() = scenario {
        alice.battlefield(breach)
        lands(alice, "Island", 4)
        alice.graveyard(insight, "Plains", "Plains", "Plains", "Swamp", "Swamp", "Swamp")
        alice.library("Forest", "Forest", "Forest", "Forest", "Forest")
        repeat(2) { round ->
            val land = if (round == 0) "Plains" else "Swamp"
            alice.casts(insight, way = waysBy(insight, Keyword.Escape.Kind).first(), choosing = listOf(land, land, land))
            playOut(land, land, land)
            expect {
                alice.graveyard has insight
                alice.hand.size shouldBe 2 * (round + 1)
            }
        }
    }

    // CR 702.34a: cast with flashback, the same card is exiled (right before the fix too)
    @Test
    fun aFlashbackCardCastWithFlashbackIsExiled() = scenario {
        alice.battlefield(breach)
        lands(alice, "Island", 4)
        alice.graveyard(insight, "Plains", "Plains", "Plains")
        alice.library("Forest", "Forest", "Forest")
        alice.casts(insight, way = waysBy(insight, Keyword.Flashback.Kind).single())
        playOut()
        expect { alice.exile has insight }
    }

    // CR 608.2b, 702.34a: so with one that escaped and doesn't resolve, its target gone
    @Test
    fun aFlashbackCardThatEscapedAndFizzlesGoesToTheGraveyard() = scenario {
        alice.battlefield(breach, "Mountain")
        alice.graveyard(lash, "Plains", "Plains", "Plains")
        bob.battlefield(brute, "Swamp")
        bob.hand(doom)
        alice.casts(lash, way = waysBy(lash, Keyword.Escape.Kind).first(), target = brute, choosing = listOf("Plains", "Plains", "Plains"))
        alice.passes()
        bob.casts(doom, target = brute)
        playOut()
        expect {
            bob.graveyard has brute
            alice.graveyard has lash
        }
    }

    // CR 702.127a: an aftermath half cast from a graveyard is exiled whatever let it be cast from there; the other half isn't
    @Test
    fun anAftermathHalfThatEscapedIsExiledTheOtherHalfIsnt() = scenario(players = 3) {
        alice.battlefield(breach, "Plains", "Swamp", "Plains", "Swamp")
        alice.graveyard(halves, *Array(6) { "Forest" })
        val three = listOf("Forest", "Forest", "Forest")
        alice.casts(halves, way = waysBy(halves, Keyword.Escape.Kind).first { it.face == 0 }, choosing = three)
        playOut("Forest", "Forest", "Forest")
        expect {
            alice.life shouldBe 22
            alice.graveyard has halves
        }
        alice.casts(halves, way = waysBy(halves, Keyword.Escape.Kind).first { it.face == 1 }, choosing = three)
        playOut("Forest", "Forest", "Forest")
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.exile has halves
        }
    }

    // ---- 2 and 6. One alternative cost

    private val adept = Cards.invent("Echoing Adept C02", "{1}{U}", "Creature — Human Wizard",
        "Flash\nWhen this creature enters, target instant or sorcery card in your graveyard gains flashback until end of turn. The flashback cost is equal to its mana cost.", "2/1")
    private val resolve = Cards.invent("Spite of Tides C02", "{3}{U}{U}", "Instant",
        "You may pay 1 life and exile a blue card from your hand rather than pay this spell's mana cost.\nCounter target spell.")
    private val drowse = Cards.invent("Azure Drowse C02", "{U}", "Instant", "Draw a card.")

    // CR 118.9a, 601.2b, 702.34a: flashback's cost is an alternative cost, so the card can't be cast from the graveyard for another one
    @Test
    fun flashbackGoesWithNoOtherAlternativeCost() = scenario {
        lands(alice, "Island", 7)
        alice.graveyard(resolve)
        alice.hand(adept, drowse, drowse)
        alice.casts(adept)
        playOut(resolve)
        alice.casts(drowse)
        val pitch = Legality.alternativeCosts(Snapshot(state), card(resolve), alice.id).single().first.origin
        val ways = castsOf(resolve).map { it.way }
        assertTrue(ways.none { it.alternative != null }, "$ways")
        assertFailsWith<IllegalArgumentException> { perform(Input.Cast(alice.id, card(resolve), CastWay(alternative = pitch))) }
    }

    // CR 702.34a: with the mana, it is cast for the flashback cost
    @Test
    fun theFlashbackCostIsStillPaid() = scenario {
        lands(alice, "Island", 8)
        alice.graveyard(resolve)
        alice.hand(adept, drowse)
        alice.casts(adept)
        playOut(resolve)
        alice.casts(drowse)
        val way = waysBy(resolve, Keyword.Flashback.Kind).single()
        assertEquals(null, way.alternative)
        alice.casts(resolve, way = way, target = drowse)
        expect { (0 until 8).all { card("Island", it).tapped } shouldBe true }
        playOut()
        expect {
            alice.life shouldBe 20
            alice.exile has resolve
            alice.graveyard has drowse
        }
    }

    private val hollow = Cards.invent("Verdant Hollow C02", "{2}{G}{G}", "Enchantment",
        "Any player may cast creature spells with mana value 3 or less without paying their mana costs and as though they had flash.")

    // CR 118.9a, 702.37c: morph's {3} is an alternative cost, so "without paying its mana cost" doesn't cast the card face down; each
    // player still casts it face up for nothing, or face down for {3}
    @Test
    fun noFaceDownSpellForNothing() = scenario(players = 3) {
        alice.battlefield(hollow)
        bob.hand(scout)
        turn(number = 2, active = bob)
        assertEquals(emptyList(), faceDownWays(scout, bob))
        assertTrue(castsOf(scout, bob).any { it.way.permission != null })
        val free = castsOf(scout, bob).first { it.way.permission != null }.way.permission
        assertFailsWith<IllegalArgumentException> { perform(Input.Cast(bob.id, card(scout), morphWay(scout, bob).copy(permission = free))) }
    }

    @Test
    fun theFaceDownWayForThreeStays() = scenario {
        alice.battlefield(hollow)
        lands(alice, "Forest", 3)
        alice.hand(scout)
        assertEquals(listOf(null), faceDownWays(scout).map { it.permission })
    }

    // CR 118.9a, 702.138a: a morph card given escape isn't cast face down from the graveyard: escape's cost is the one alternative cost
    @Test
    fun escapeDoesntCastFaceDown() = scenario {
        alice.battlefield(breach)
        lands(alice, "Forest", 3)
        alice.graveyard(scout, "Plains", "Plains", "Plains")
        assertEquals(1, castsOf(scout).size)
        assertEquals(emptyList(), faceDownWays(scout))
        alice.casts(scout, way = castsOf(scout).single().way, choosing = listOf("Plains", "Plains", "Plains"))
        playOut("Plains", "Plains", "Plains")
        expect {
            scout.power shouldBe 3
            alice.exile.size shouldBe 3
        }
    }

    private val golem = Cards.invent("Clockwork Golem C02", "{7}", "Artifact Creature — Golem", "Prototype {1}{G} — 2/2", "6/6")

    // CR 702.160a, 719.3a, 118.9a: prototype is no alternative cost: the prototyped spell is cast for the escape cost
    @Test
    fun aPrototypedSpellMayEscape() = scenario {
        alice.battlefield(breach)
        lands(alice, "Forest", 7)
        alice.graveyard(golem, "Plains", "Plains", "Plains")
        val ways = castsOf(golem).map { it.way }
        val prototyped = ways.single { it.alternative != null }
        alice.casts(golem, way = prototyped, choosing = listOf("Plains", "Plains", "Plains"))
        playOut("Plains", "Plains", "Plains")
        expect {
            golem.power shouldBe 2
            alice.exile.size shouldBe 3
        }
    }

    // ---- 3. Madness and miracle are recorded as the cost paid

    private val outlet = Cards.invent("Restless Outlet C02", "{1}", "Artifact", "Discard a card: You gain 1 life.")
    private val recall = Cards.invent("Frenzied Recall C02", "{1}{U}", "Sorcery",
        "Draw two cards. If this spell's madness cost was paid, draw three cards instead.\nMadness {U}")

    // CR 702.35a-b, 601.2b: cast for its madness cost, "if this spell's madness cost was paid" is true
    @Test
    fun aSpellCastForItsMadnessCostKnowsIt() = scenario {
        alice.battlefield(outlet, "Island")
        alice.hand(recall)
        alice.library(*Array(5) { "Forest" })
        alice.activates(outlet, choosing = listOf(recall))
        playOut()
        expect {
            alice.graveyard has recall
            alice.hand.size shouldBe 3
        }
    }

    // CR 702.35a: cast from the hand for its mana cost it is false (right before the fix too)
    @Test
    fun aMadnessCardCastFromTheHandDrawsTwo() = scenario {
        lands(alice, "Island", 2)
        alice.hand(recall)
        alice.library(*Array(5) { "Forest" })
        alice.casts(recall)
        playOut()
        expect { alice.hand.size shouldBe 2 }
    }

    private val seer = Cards.invent("Patient Seer C02", "{0}", "Artifact", "{0}: Draw a card.")
    private val wonder = Cards.invent("Bright Wonder C02", "{5}{U}", "Sorcery", "You gain 3 life.\nMiracle {U}")

    // CR 702.94a: so for a miracle cost
    @Test
    fun aSpellCastForItsMiracleCostKnowsIt() = scenario {
        alice.battlefield(seer, "Island")
        alice.library(wonder, "Forest")
        alice.activates(seer)
        var guard = 20
        while (guard-- > 0 && state.obj(card(wonder))?.zone != Zone.Stack) {
            when (val d = pending) {
                // war fixes: the reveal as it is drawn (CR 702.94a)
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options))
                is Decision.May -> answer(Answer.YesNo(true))
                is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                null -> allPass()
                else -> error("$d")
            }
        }
        assertEquals(PaidCost(Keyword.Miracle.Kind, 1), state.objOrThrow(card(wonder)).cast?.alternative)
    }

    // ---- 4. Prohibitions and permissions judge the face-down spell

    private val hushing = Cards.invent("Hushing Magus C02", "{W}{U}", "Creature — Human Wizard",
        "As this creature enters, choose a nonland card name.\nYour opponents can't cast spells with the chosen name.", "2/2")
    private val warden = Cards.invent("Quelling Warden C02", "{2}{W}", "Creature — Angel", "Your opponents can't cast spells with mana value 3 or less.", "3/3")

    // CR 702.37c, 708.4, 101.2: a face-down spell has no name, so a prohibition on its card's name doesn't stop it
    @Test
    fun aNamedCardMayBeCastFaceDown() = scenario(players = 3) {
        bob.hand(hushing)
        lands(carol, "Swamp", 5)
        carol.hand(stalker)
        turn(number = 3, active = carol)
        bob.castsWithoutCosts(hushing)
        allPass()
        answer(Answer.CardName(stalker))
        assertEquals(castsOf(stalker, carol).map { it.way }, faceDownWays(stalker, carol))
        carol.casts(stalker, way = morphWay(stalker, carol))
        playOut()
        expect { stalker.power shouldBe 2 }
    }

    // CR 702.37c, 708.4, 202.3a: a face-down spell's mana value is 0, so "can't cast spells with mana value 3 or less" stops it, though
    // its card's is 5
    @Test
    fun aFaceDownSpellHasManaValueZeroForAProhibition() = scenario(players = 3) {
        bob.battlefield(warden)
        lands(alice, "Swamp", 5)
        alice.hand(stalker)
        assertEquals(1, castsOf(stalker).size)
        assertEquals(emptyList(), faceDownWays(stalker))
        assertFailsWith<IllegalArgumentException> { alice.casts(stalker, way = morphWay(stalker)) }
    }

    private val dreamden = Cards.invent("Dreamden Keeper C02", "{1}{W}{B}", "Legendary Creature — Cat Nightmare",
        "Lifelink\nOnce during each of your turns, you may cast a permanent spell with mana value 2 or less from your graveyard.", "3/2")

    // CR 601.3e, 708.4: the same for a permission: a mana value 5 card is cast face down with one for mana value 2 or less (right before
    // this batch: reaudit fixes 22)
    @Test
    fun aPermissionJudgesTheFaceDownSpell() = scenario {
        alice.battlefield(dreamden)
        lands(alice, "Swamp", 5)
        alice.graveyard(stalker)
        assertEquals(1, faceDownWays(stalker).size)
        assertEquals(1, castsOf(stalker).size)
    }

    private val ambusher = Cards.invent("Cowled Oathkeeper C02", "{1}{G}", "Creature — Elf", """
        Cast this spell only during combat.
        Morph {G} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)
    """, "2/2")

    // CR 702.37c: the face-down spell has no text, so its card's own "Cast this spell only …" doesn't hold for it
    @Test
    fun theCardsOwnRestrictionDoesntHoldFaceDown() = scenario {
        lands(alice, "Forest", 5)
        alice.hand(ambusher)
        assertEquals(1, faceDownWays(ambusher).size)
        assertEquals(1, castsOf(ambusher).size)
    }

    // ---- 5. A face-down spell at instant speed

    private val leyline = Cards.invent("Foreseen Leyline C02", "{2}{U}{U}", "Enchantment", "You may cast spells as though they had flash.")
    private val pounce = Cards.invent("Cowled Pouncer C02", "{1}{G}", "Creature — Cat", """
        Flash
        Morph {G} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)
    """, "2/2")

    // CR 702.37c, 601.3b: "You may cast spells as though they had flash" lets a face-down spell be cast in another player's end step
    @Test
    fun anEffectLetsAFaceDownSpellBeCastAtInstantSpeed() = scenario(players = 3) {
        alice.battlefield(leyline)
        lands(alice, "Swamp", 3)
        alice.hand(stalker)
        turn(number = 2, active = bob, step = TurnStep.End, priority = alice)
        assertEquals(1, faceDownWays(stalker).size)
        alice.casts(stalker, way = morphWay(stalker))
        playOut()
        expect { stalker.power shouldBe 2 }
    }

    // CR 702.37c, 702.8a: the card's own flash doesn't: the face-down spell has no text (right before the fix too)
    @Test
    fun theCardsOwnFlashDoesntCastItFaceDown() = scenario {
        lands(alice, "Forest", 3)
        alice.hand(pounce)
        turn(number = 2, active = bob, step = TurnStep.End, priority = alice)
        assertEquals(1, castsOf(pounce).size)
        assertEquals(emptyList(), faceDownWays(pounce))
    }

    private val beastcaller = Cards.invent("Beast Summoner C02", "{2}{G}", "Creature — Elf Druid", "You may cast Beast spells as though they had flash.", "2/2")
    private val hidden = Cards.invent("Cowled Beast C02", "{3}{G}", "Creature — Beast",
        "Morph {G} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)", "4/4")

    // CR 702.37c, 601.3b: an effect for Beast spells doesn't apply to the face-down spell, which has no creature type
    @Test
    fun anEffectForBeastSpellsDoesntApplyFaceDown() = scenario {
        alice.battlefield(beastcaller)
        lands(alice, "Forest", 4)
        alice.hand(hidden)
        turn(number = 2, active = bob, step = TurnStep.End, priority = alice)
        assertEquals(1, castsOf(hidden).size)
        assertEquals(emptyList(), faceDownWays(hidden))
    }

    // ---- 7. Turning up only for a morph cost it would have face up

    private val hex = Cards.invent("Croaking Hex C02", "{1}{U}", "Instant",
        "Until end of turn, target creature loses all abilities and becomes a blue Frog with base power and toughness 1/1.")
    private val hush = Cards.invent("Smothering Hush C02", "{2}{U}", "Enchantment", "Creatures lose all abilities.")
    private val mimicry = Cards.invent("Sudden Mimicry C02", "{U}", "Instant", "Target creature you control becomes a copy of another target creature until end of turn.")

    // CR 702.37e, 708.8: having lost all abilities until end of turn, face up it wouldn't have morph, so it isn't turned face up this turn
    @Test
    fun aPermanentThatWouldHaveNoMorphFaceUpStaysFaceDown() = scenario {
        lands(alice, "Swamp", 3)
        lands(bob, "Island", 2)
        bob.hand(hex)
        put(alice, listOf(stalker), Zone.Battlefield, faceDown = true)
        val turnUp = turnUps(stalker).single()
        alice.passes()
        bob.casts(hex, target = stalker)
        allPass()
        assertEquals(emptyList(), turnUps(stalker))
        assertFailsWith<IllegalArgumentException> { perform(turnUp) }
    }

    // CR 702.37e, 708.8: so while a static ability takes creatures' abilities
    @Test
    fun aStaticAbilityThatTakesAbilitiesKeepsItFaceDown() = scenario(players = 3) {
        lands(alice, "Swamp", 3)
        put(alice, listOf(stalker), Zone.Battlefield, faceDown = true)
        assertEquals(1, turnUps(stalker).size)
        carol.battlefield(hush)
        assertEquals(emptyList(), turnUps(stalker))
    }

    // CR 708.10, 702.37e: a face-down copy of a creature without morph has no morph cost; a copy of one with morph has that one's cost
    @Test
    fun aFaceDownCopyTurnsUpForTheCopiedMorphCost() = scenario {
        lands(alice, "Island", 2)
        lands(alice, "Swamp", 3)
        alice.battlefield("Forest", brute)
        bob.battlefield(scout)
        alice.hand(mimicry, mimicry)
        put(alice, listOf(stalker), Zone.Battlefield, faceDown = true)
        alice.casts(mimicry, targets = listOf(stalker, brute))
        playOut()
        val face = state.battlefield.single { state.objOrThrow(it).faceDown }
        fun up() = Engine.options(state, alice.id).filterIsInstance<Input.Activate>().filter { it.source == face }
        assertEquals(emptyList(), up())
        alice.casts(mimicry, targets = listOf(stalker, scout))
        playOut()
        perform(up().single())
        playOut()
        assertFalse(state.objOrThrow(face).faceDown)
        expect { card("Forest").tapped shouldBe true }
        assertEquals(3, view()[face]!!.characteristics!!.power)
    }
}
