package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Re-audit CR fixes, batch 03 (push 2026-12-22), played: fuse (CR 702.102), bestow (CR 702.103) and tribute (CR 702.104) against the
 * Comprehensive Rules: a fuse card cast both halves under a permission, for an alternative cost or by an effect, and with a card spliced
 * onto it; a bestowed spell's costs, mana, targets and castability judged on the Aura spell; one alternative cost only; the bestow change
 * not copied; a copy of a bestowed spell resolving as a creature; a bestowed Aura ceasing to be bestowed as its host leaves; tribute on
 * a token copy and an entering copy, chosen by the player it enters under, its counters put by the opponent who pays it. The cards are
 * invented, with real cards' oracle wording.
 */
class ReauditCr03ScenariosTest {
    private val fuse = "Fuse (You may cast one or both halves of this card from your hand.)"
    private val cinderTide = Cards.inventFaces("Split",
        face("Cinderlash C03", "{2}{R}", "Instant", "Cinderlash C03 deals 3 damage to any target.\n$fuse", null, null, null),
        face("Tidegrasp C03", "{3}{U}", "Instant", "Gain control of target artifact until end of turn.\n$fuse", null, null, null),
    )
    private val fusedName = "Cinderlash C03 // Tidegrasp C03 (fused)"
    private val insight = Cards.invent("Boundless Insight C03", "{5}{U}{U}{U}", "Enchantment", "You may cast spells from your hand without paying their mana costs.")
    private val prism = Cards.invent("Prism of Fists C03", "{5}", "Artifact", "You may pay {W}{U}{B}{R}{G} rather than pay the mana cost for spells you cast.")
    private val riftSurge = Cards.invent("Rift Surge C03", "{X}{U}{R}", "Sorcery",
        "You may cast a spell with mana value X or less from your hand without paying its mana cost.")
    private val lens = Cards.invent("Gilded Lens C03", "{2}", "Artifact", "")
    private val mindweave = Cards.invent("Mindweave Trick C03", "{1}{U}", "Instant", "Draw a card.\nSplice onto instant or sorcery {1}{U} (As you cast " +
        "an instant or sorcery spell, you may reveal this card from your hand and pay its splice cost. If you do, add this card's effects to that spell.)")
    private val courser = Cards.invent("Dawnmane Courser C03", "{2}{W}", "Enchantment Creature — Horse", """
        Bestow {3}{W} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached to a creature.)
        Enchanted creature gets +3/+3.
    """, "3/3")
    private val grove = Cards.invent("Herdcaller's Grove C03", "{2}{G}", "Enchantment", "Creature spells you cast cost {1} less to cast.")
    private val loom = Cards.invent("Weaver's Loom C03", "{2}{W}", "Enchantment", "Aura spells you cast cost {1} less to cast.")
    private val hollow = Cards.invent("Stampede Hollow C03", null, "Land", "{T}: Add {G}{G}. Spend this mana only to cast creature spells.")
    private val monk = Cards.invent("Creature-Warded Monk C03", "{1}{W}", "Creature — Human Monk", "Protection from creatures", "2/2")
    private val drover = Cards.invent("Wildwood Drover C03", "{5}{G}", "Creature — Elf", "You may cast creature spells from the top of your library.", "5/5")
    private val veilwright = Cards.invent("Veilwright C03", "{2}{U}", "Creature — Wizard", "You may cast Aura spells as though they had flash.", "2/2")
    private val skyseer = Cards.invent("Skyseer Oracle C03", "{3}{U}", "Creature — Human Wizard", "You may cast noncreature spells from the top of your library.", "2/3")
    private val echo = Cards.invent("Echo Lattice C03", "{1}{U}", "Instant", "Copy target permanent spell you control.")
    private val mimic = Cards.invent("Glass Mimic C03", "{2}{U}", "Enchantment", "You may have this enchantment enter as a copy of any enchantment on the battlefield.")
    private val severance = Cards.invent("Grim Severance C03", "{3}{B}{B}", "Sorcery", "Destroy target creature. Then each opponent sacrifices a creature.")
    private val smite = Cards.invent("Sudden Smite C03", "{1}{B}", "Instant", "Destroy target creature.")
    private val bear = Cards.invent("Pasture Bear C03", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Plodding Ox C03", "{2}{G}", "Creature — Ox", "", "2/5")
    private val brute = Cards.invent("Thornmaw Brute C03", "{4}{R}", "Creature — Giant", """
        Tribute 2 (As this creature enters, an opponent of your choice may put two +1/+1 counters on it.)
        When this creature enters, if tribute wasn't paid, it deals 4 damage to target creature an opponent controls.
    """, "4/4")
    private val twinning = Cards.invent("Twinning Rite C03", "{2}{U}", "Instant", "Create a token that's a copy of target creature you control.")
    private val shade = Cards.invent("Mirror Shade C03", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val summons = Cards.invent("Tomb Summons C03", "{3}{B}", "Sorcery", "Put target creature card from a graveyard onto the battlefield under your control.")
    private val swell = Cards.invent("Swelling Tide C03", "{2}{G}{G}", "Enchantment",
        "If you would put one or more counters on a permanent or player, put twice that many of each of those kinds of counters on that permanent or player instead.")
    private val plusOne = CounterKind.PowerToughness(1, 1)

    private fun Scenario.ways(name: String) =
        Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }

    private fun Scenario.bestowed(name: String): CastWay = CastWay(alternative = view()[card(name)]!!.characteristics!!.abilities.first { inst ->
        (inst.ability as? Ability.Static)?.mechanics?.any { it is Mechanic.AlternativeCost && it.keyword == Keyword.Bestow.Kind } == true
    }.origin)

    private fun Scenario.tappedLands(player: ScenarioPlayer) = state.battlefield.mapNotNull { state.obj(it) }
        .count { it.controller == player.id && it.tapped && CardType.Land in it.definition.faces[it.face].types }

    // ---- Fuse (CR 702.102)

    // CR 702.102a, 118.9, 601.2f: cast from the hand under "you may cast spells from your hand without paying their mana costs", a fuse card
    // may be cast fused: both halves for nothing
    @Test
    fun aFuseCardIsCastFusedForFreeUnderAPermissionToCastFromTheHand() = scenario {
        alice.battlefield(insight)
        alice.hand(cinderTide)
        bob.battlefield(lens)
        val way = ways(cinderTide).singleOrNull { it.fused && it.permission != null } ?: fail("no fused cast under the permission: ${ways(cinderTide)}")
        alice.casts(cinderTide, targets = listOf("bob", lens), way = way)
        playOut()
        expect {
            bob.life shouldBe 17
            lens.controller shouldBe alice.id
            alice.graveyard has cinderTide
        }
    }

    // CR 702.102a, 702.102c, 118.9: an alternative cost another permanent grants replaces the fused spell's total mana cost ({2}{R} and {3}{U})
    @Test
    fun aGrantedAlternativeCostPaysForBothHalves() = scenario {
        alice.battlefield(prism, "Plains", "Island", "Swamp", "Mountain", "Forest")
        alice.hand(cinderTide)
        bob.battlefield(lens)
        val way = ways(cinderTide).singleOrNull { it.fused && it.alternative != null } ?: fail("no fused cast for the alternative cost: ${ways(cinderTide)}")
        alice.casts(cinderTide, targets = listOf("bob", lens), way = way)
        playOut()
        expect {
            bob.life shouldBe 17
            lens.controller shouldBe alice.id
        }
        assertEquals(5, tappedLands(alice))
    }

    // CR 702.102a, 709.4d, 608.2g: an effect that lets Alice cast a spell with mana value X or less from her hand lets her cast both halves
    // when the fused spell's mana value (7) is X or less, and not when only each half's is
    @Test
    fun anEffectCastsBothHalvesWhenTheFusedSpellsManaValueFits() = scenario {
        alice.hand(riftSurge, cinderTide)
        bob.battlefield(lens)
        alice.castsWithoutCosts(riftSurge, x = 7)
        playOut(cinderTide, "bob", lens, options = listOf(fusedName))
        expect {
            bob.life shouldBe 17
            lens.controller shouldBe alice.id
            alice.graveyard has cinderTide
        }
    }

    @Test
    fun anEffectDoesntCastBothHalvesAboveItsManaValue() = scenario {
        alice.hand(riftSurge, cinderTide)
        bob.battlefield(lens)
        alice.castsWithoutCosts(riftSurge, x = 6)
        playOut(cinderTide)
        val d = pending as? Decision.ChooseOption ?: fail("expected the choice of a half: $pending")
        assertEquals(listOf("Cinderlash C03", "Tidegrasp C03"), d.options)
    }

    // CR 601.3, 702.102a, 709.4d: a rule about spells of some mana value is held to the fused spell, not to each half: two halves of 2 are one spell of 4
    @Test
    fun aProhibitionByManaValueIsHeldToTheFusedSpell() {
        val twins = Cards.inventFaces("Split",
            face("Ashen Word C03", "{1}{R}", "Instant", "Ashen Word C03 deals 2 damage to any target.\n$fuse", null, null, null),
            face("Tidal Word C03", "{1}{U}", "Instant", "Draw a card.\n$fuse", null, null, null))
        val small = Cards.invent("Hushing Warden C03", "{1}{W}", "Creature — Human", "Your opponents can't cast spells with mana value 2 or less.", "2/2")
        val large = Cards.invent("Lowering Warden C03", "{1}{W}", "Creature — Human", "Your opponents can't cast spells with mana value 4 or greater.", "2/2")
        scenario {
            alice.hand(riftSurge, twins)
            alice.library("Swamp")
            bob.battlefield(small)
            alice.castsWithoutCosts(riftSurge, x = 7)
            playOut(twins, "bob")
            expect {
                bob.life shouldBe 18
                alice.hand has "Swamp"
                alice.graveyard has twins
            }
        }
        scenario {
            alice.hand(riftSurge, twins)
            bob.battlefield(large)
            alice.castsWithoutCosts(riftSurge, x = 7)
            playOut(twins)
            val d = pending as? Decision.ChooseOption ?: fail("expected the choice of a half: $pending")
            assertEquals(listOf("Ashen Word C03", "Tidal Word C03"), d.options)
        }
    }

    // CR 702.102b, 709.4d, 702.47a-c: a fused split spell of two instants is an instant spell: a card with "splice onto instant or sorcery"
    // may be spliced onto it, its effects following both halves'
    @Test
    fun aCardIsSplicedOntoAFusedSpell() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(cinderTide, mindweave)
        alice.library("Swamp")
        bob.battlefield(lens)
        perform(Input.Cast(alice.id, card(cinderTide), CastWay(fused = true)))
        assertTrue(pending is Decision.May, "a splice question: $pending")
        alice.answers(Answer.YesNo(true))
        playOut("bob", lens)
        expect {
            bob.life shouldBe 17
            lens.controller shouldBe alice.id
            alice.hand.names.filterNotNull().sorted() shouldBe listOf(mindweave, "Swamp")
        }
        assertEquals(9, tappedLands(alice))
    }

    // ---- Bestow (CR 702.103)

    // CR 118.9a, 601.2b, 702.103a: bestow and "without paying its mana cost" are both alternative costs: under the permission the card is
    // cast as a creature for nothing, or bestowed for its bestow cost, never bestowed for nothing
    @Test
    fun bestowIsntCombinedWithCastingWithoutPayingTheManaCost() = scenario {
        alice.battlefield(insight, bear)
        alice.hand(courser)
        val ways = ways(courser)
        assertTrue(ways.any { it.permission != null && it.alternative == null }, "as a creature for nothing: $ways")
        assertTrue(ways.none { it.permission != null && it.alternative != null }, "never bestowed for nothing: $ways")
        val permission = ways.first { it.permission != null }.permission
        assertFailsWith<IllegalArgumentException> { alice.casts(courser, target = bear, way = bestowed(courser).copy(permission = permission)) }
    }

    // CR 702.103b, 601.2f: cast bestowed it is an Aura spell as its total cost is determined: "creature spells cost {1} less" doesn't reduce
    // its bestow cost, "Aura spells cost {1} less" does
    @Test
    fun aBestowedSpellsCostIsReducedAsAnAuraSpellNotACreatureSpell() = scenario {
        alice.battlefield(grove, bear, "Plains", "Plains", "Plains", "Plains")
        alice.hand(courser)
        alice.casts(courser, target = bear, way = bestowed(courser))
        playOut()
        assertEquals(4, tappedLands(alice), "{3}{W}, not reduced")
        expect { bear.power shouldBe 5 }
    }

    @Test
    fun anAuraSpellReductionReducesABestowedSpell() = scenario {
        alice.battlefield(loom, bear, "Plains", "Plains", "Plains", "Plains")
        alice.hand(courser)
        alice.casts(courser, target = bear, way = bestowed(courser))
        playOut()
        assertEquals(3, tappedLands(alice), "{2}{W}")
        expect { bear.power shouldBe 5 }
    }

    // CR 702.103b, 601.2g-h, 106.6: mana spendable only to cast creature spells can't pay for a bestowed spell, an Aura spell
    @Test
    fun creatureOnlyManaDoesntPayForABestowedSpell() = scenario {
        alice.battlefield(hollow, bear, "Plains", "Plains")
        alice.hand(courser)
        val ways = ways(courser)
        assertTrue(ways.any { it.alternative == null }, "as a creature, with the Hollow's mana: $ways")
        assertTrue(ways.none { it.alternative != null }, "not bestowed: $ways")
    }

    // CR 702.103b, 601.2c, 702.16b: the bestowed spell is an Aura spell, not a creature: it may target a creature with protection from
    // creatures, and enchants it
    @Test
    fun aBestowedSpellTargetsACreatureWithProtectionFromCreatures() = scenario {
        alice.battlefield(monk, "Plains", "Plains", "Plains", "Plains")
        alice.hand(courser)
        alice.casts(courser, target = monk, way = bestowed(courser))
        playOut()
        expect {
            monk.power shouldBe 5
            courser.zone shouldBe Zone.Battlefield
        }
    }

    // CR 702.103d, 601.3e (the Garruk's Horde example): "you may cast creature spells from the top of your library" lets a bestow card on
    // top be cast as a creature, not bestowed
    @Test
    fun aCreatureSpellPermissionDoesntLetACardBeCastBestowed() = scenario {
        alice.battlefield(drover, bear, "Plains", "Plains", "Plains", "Plains")
        alice.library(courser, "Island")
        val ways = ways(courser)
        assertTrue(ways.any { it.alternative == null }, "as a creature: $ways")
        assertTrue(ways.none { it.alternative != null }, "not bestowed: $ways")
    }

    // CR 702.103d, 601.3e: "you may cast noncreature spells from the top of your library" lets it be cast bestowed, not as a creature
    @Test
    fun aNoncreatureSpellPermissionLetsACardBeCastBestowed() = scenario {
        alice.battlefield(skyseer, bear, "Plains", "Plains", "Plains", "Plains")
        alice.library(courser, "Island")
        val ways = ways(courser)
        assertTrue(ways.any { it.alternative != null }, "bestowed: $ways")
        assertTrue(ways.none { it.alternative == null }, "not as a creature: $ways")
    }

    // CR 702.103d, 601.3b (the example of an effect letting Aura spells be cast as though they had flash): in another player's turn the card
    // may be cast bestowed, not as a creature
    @Test
    fun anAuraFlashGrantLetsACardBeCastBestowedAtInstantSpeed() = scenario(players = 3) {
        alice.battlefield(veilwright, bear, "Plains", "Plains", "Plains", "Plains")
        alice.hand(courser)
        turn(2, active = bob, priority = alice)
        val ways = ways(courser)
        assertTrue(ways.any { it.alternative != null }, "bestowed: $ways")
        assertTrue(ways.none { it.alternative == null }, "not as a creature: $ways")
        alice.casts(courser, target = bear, way = bestowed(courser))
        playOut()
        expect { bear.power shouldBe 5 }
    }

    // CR 707.2, 702.103b: the bestow change isn't a copiable value: an enchantment entering as a copy of a bestowed Aura is a copy of the
    // enchantment creature card, a 3/3 Horse, not attached
    @Test
    fun aCopyOfABestowedAuraIsTheEnchantmentCreature() = scenario {
        alice.battlefield(bear, "Plains", "Plains", "Plains", "Plains", "Island", "Island", "Island")
        alice.hand(courser, mimic)
        alice.casts(courser, target = bear, way = bestowed(courser))
        playOut()
        alice.casts(mimic)
        playOut(courser)
        val copy = state.battlefield.mapNotNull { state.obj(it) }.single { it.definition.faces.first().name == mimic }
        val c = view()[copy.id]?.characteristics
        assertTrue(c?.isType(CardType.Creature) == true, "a creature: ${c?.types}")
        assertFalse(c?.subtypes.orEmpty().any { it.name == "Aura" }, "not an Aura: ${c?.subtypes}")
        assertEquals(3, view()[copy.id]?.power)
        assertEquals(null, copy.attachedTo)
        expect { bear.power shouldBe 5 }
    }

    // CR 702.103c, 707.10f, 702.103f, 707.2: the copy of a bestowed spell is a bestowed Aura spell and becomes a bestowed Aura token; when the
    // creature it enchants dies it ceases to be bestowed and stays as a 3/3 enchantment creature token, as the card does
    @Test
    fun aTokenFromACopiedBestowedSpellStaysAsACreatureWhenItsHostDies() = scenario {
        alice.battlefield(bear, "Plains", "Plains", "Plains", "Plains", "Island", "Island", "Swamp", "Swamp")
        alice.hand(courser, echo, smite)
        alice.casts(courser, target = bear, way = bestowed(courser))
        alice.casts(echo, target = courser)
        playOut()
        expect { bear.power shouldBe 8 }
        alice.casts(smite, target = bear)
        playOut()
        val coursers = state.battlefield.mapNotNull { state.obj(it) }.filter { view()[it.id]?.characteristics?.name == courser }
        assertEquals(2, coursers.size, "the card and the token")
        coursers.forEach { o ->
            assertTrue(view()[o.id]?.characteristics?.isType(CardType.Creature) == true, "${o.id} is a creature")
            assertEquals(3, view()[o.id]?.power)
        }
    }

    // CR 702.103c, 702.103e, 608.3b, 608.3f: a copy of a bestowed Aura spell whose target died resolves as a creature spell and becomes a 3/3
    // token, as the original resolves as the creature
    @Test
    fun aCopyOfABestowedSpellWithAnIllegalTargetBecomesACreatureToken() = scenario {
        alice.battlefield(bear, "Plains", "Plains", "Plains", "Plains", "Island", "Island", "Swamp", "Swamp")
        alice.hand(courser, echo, smite)
        alice.casts(courser, target = bear, way = bestowed(courser))
        alice.casts(echo, target = courser)
        resolve()
        alice.casts(smite, target = bear)
        playOut()
        val coursers = state.battlefield.mapNotNull { state.obj(it) }.filter { view()[it.id]?.characteristics?.name == courser }
        assertEquals(listOf(false, true), coursers.map { it.token }.sorted(), "the card and the token")
        coursers.forEach { o -> assertTrue(view()[o.id]?.characteristics?.isType(CardType.Creature) == true, "${o.id} is a creature") }
    }

    // CR 702.103f, 701.3d: the bestowed Aura becomes unattached as the creature it enchants is destroyed, and is a creature at once: Bob's
    // only creature left, it's the one he sacrifices
    @Test
    fun aBestowedAuraIsACreatureAsSoonAsItsHostLeaves() = scenario(players = 3) {
        turn(1, active = bob)
        bob.battlefield(bear, "Plains", "Plains", "Plains", "Plains")
        bob.hand(courser)
        carol.battlefield(ox)
        alice.hand(severance)
        bob.casts(courser, target = bear, way = bestowed(courser))
        playOut()
        alice.castsWithoutCosts(severance, target = bear)
        playOut(courser, ox)
        expect {
            bob.graveyard has bear
            bob.graveyard has courser
            carol.graveyard has ox
        }
    }

    // ---- Tribute (CR 702.104)

    // CR 702.104a, 614.12, 707.2: a token copy of a creature with tribute has tribute as it enters: Alice chooses an opponent (Carol), who
    // may put the counters; she does, so the token's "if tribute wasn't paid" doesn't trigger
    @Test
    fun aTokenCopyOfACreatureWithTributeGetsTribute() = scenario(players = 3) {
        alice.battlefield(brute, "Island", "Island", "Island")
        alice.hand(twinning)
        bob.battlefield(ox)
        alice.casts(twinning, target = brute)
        playOut()
        val choice = pending as? Decision.ChoosePlayer ?: fail("Alice chooses an opponent: $pending")
        assertEquals(alice.id, choice.player)
        assertEquals(setOf(bob.id, carol.id), choice.options.toSet())
        alice.answers(Answer.Player(carol.id))
        val may = pending as? Decision.May ?: fail("Carol may pay tribute: $pending")
        assertEquals(carol.id, may.player)
        carol.answers(Answer.YesNo(true))
        playOut()
        val token = state.battlefield.mapNotNull { state.obj(it) }.single { it.token }
        assertEquals(6, view()[token.id]?.power)
        expect { ox.zone shouldBe Zone.Battlefield }
    }

    // CR 702.104a, 614.12, 707.2: a creature entering as a copy of a creature with tribute has tribute too; not paid, it triggers
    @Test
    fun aCreatureEnteringAsACopyOfOneWithTributeGetsTribute() = scenario(players = 3) {
        alice.battlefield(brute, "Island", "Island", "Island", "Island")
        alice.hand(shade)
        bob.battlefield(ox)
        alice.casts(shade)
        playOut(brute)
        val choice = pending as? Decision.ChoosePlayer ?: fail("Alice chooses an opponent: $pending")
        assertEquals(alice.id, choice.player)
        alice.answers(Answer.Player(bob.id))
        val may = pending as? Decision.May ?: fail("Bob may pay tribute: $pending")
        assertEquals(bob.id, may.player)
        bob.answers(Answer.YesNo(false))
        playOut(ox)
        expect {
            shade.power shouldBe 4
            ox.zone shouldBe Zone.Battlefield
        }
        assertEquals(4, state.objOrThrow(card(ox)).damage)
    }

    // CR 702.104a, b: Bob pays the tribute: the Brute enters with two +1/+1 counters and "if tribute wasn't paid" doesn't hold, so its trigger
    // doesn't trigger (fixed along the way: the "tribute paid" mark was never set)
    @Test
    fun paidTributeStopsTheTrigger() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(brute)
        bob.battlefield(ox)
        alice.casts(brute)
        playOut()
        alice.answers(Answer.Player(bob.id))
        bob.answers(Answer.YesNo(true))
        playOut(ox)
        expect { brute.counters(plusOne) shouldBe 2 }
        assertEquals(0, state.objOrThrow(card(ox)).damage)
    }

    // CR 702.104a, 614.12: put onto the battlefield under Alice's control from Bob's graveyard, the creature with tribute has Alice choose the
    // opponent (of hers), and that player decides
    @Test
    fun theTributeOpponentIsChosenByThePlayerItEntersUnder() = scenario(players = 3) {
        bob.graveyard(brute)
        alice.hand(summons)
        alice.castsWithoutCosts(summons, target = brute)
        playOut()
        val choice = pending as? Decision.ChoosePlayer ?: fail("an opponent is chosen: $pending")
        assertEquals(alice.id, choice.player)
        assertEquals(setOf(bob.id, carol.id), choice.options.toSet())
        alice.answers(Answer.Player(carol.id))
        val may = pending as? Decision.May ?: fail("Carol may pay tribute: $pending")
        assertEquals(carol.id, may.player)
        carol.answers(Answer.YesNo(true))
        playOut()
        expect {
            brute.controller shouldBe alice.id
            brute.counters(plusOne) shouldBe 2
        }
    }

    // CR 702.104a, 122.6a, 614.1: the opponent who pays tribute puts the counters: their own "if you would put counters, put twice that many"
    // applies
    @Test
    fun theOpponentPayingTributePutsTheCounters() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(brute)
        bob.battlefield(swell)
        alice.casts(brute)
        playOut()
        alice.answers(Answer.Player(bob.id))
        bob.answers(Answer.YesNo(true))
        playOut()
        expect { brute.counters(plusOne) shouldBe 4 }
    }

    // CR 122.6a, 614.1: and the creature's controller doesn't: Alice's own doubling doesn't apply to the counters Bob puts
    @Test
    fun theControllersDoublingDoesntApplyToCountersTheOpponentPuts() = scenario(players = 3) {
        alice.battlefield(swell, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(brute)
        alice.casts(brute)
        playOut()
        alice.answers(Answer.Player(bob.id))
        bob.answers(Answer.YesNo(true))
        playOut()
        expect { brute.counters(plusOne) shouldBe 2 }
    }
}
