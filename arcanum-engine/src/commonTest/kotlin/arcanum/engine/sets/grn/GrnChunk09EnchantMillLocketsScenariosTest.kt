package arcanum.engine.sets.grn

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** GRN chunk 09, played: a flash Aura cast on an opponent's turn that taps a creature which then stays tapped through its
 * controller's untap step; an Aura that stops blocking and every activated ability, mana abilities included; an Aura on a land
 * of any player granting its controller a mana ability; a cast trigger milling a target player (3 players, a hybrid spell is
 * blue); a spell hitting each opponent once and its caster gaining 1 life (3 players); a wand milling and shuffling up to five
 * cards of your own graveyard back; a Locket whose mana ability and draw ability share its {T}. The cards are invented, with
 * the real cards' oracle text. */
class GrnChunk09EnchantMillLocketsScenariosTest {
    private val tidelockOrb = Cards.invent("Tidelock Orb", "{3}{U}", "Enchantment — Aura", """
        Flash (You may cast this spell any time you could cast an instant.)
        Enchant creature
        When this Aura enters, tap enchanted creature.
        Enchanted creature doesn't untap during its controller's untap step.
    """)
    private val strippedOfRank = Cards.invent("Stripped of Rank", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't block, and its activated abilities can't be activated.
    """)
    private val gardenBloom = Cards.invent("Garden District Bloom", "{1}{G}", "Enchantment — Aura", """
        Enchant land
        When this Aura enters, draw a card.
        Enchanted land has "{T}: Add one mana of any color."
    """)
    private val sunkenWhispers = Cards.invent("Sunken Whispers", "{1}{U}", "Enchantment", "Whenever you cast a blue spell, target player mills two cards.")
    private val spitefulGossip = Cards.invent("Spiteful Gossip", "{B}", "Sorcery",
        "Spiteful Gossip deals 1 damage to each opponent. Each opponent discards a card, then mills a card. You gain 1 life.")
    private val rodOfKnuckles = Cards.invent("Rod of Knuckles", "{1}", "Artifact", """
        {T}: Mill a card.
        {2}, {T}, Exile this artifact: Shuffle up to five target cards from your graveyard into your library.
    """)
    private val flamesunPendant = Cards.invent("Flamesun Pendant", "{3}", "Artifact", """
        {T}: Add {R} or {W}.
        {R/W}{R/W}{R/W}{R/W}, {T}, Sacrifice this artifact: Draw two cards.
    """)

    private val bear = Cards.invent("Grn Aura Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Grn Aura Ox", "{1}{W}", "Creature — Ox", "", "2/4")
    private val elf = Cards.invent("Grn Aura Mana Elf", "{G}", "Creature — Elf", "{T}: Add {G}.", "1/1")
    private val musing = Cards.invent("Grn Mill Musing", "{U}", "Instant", "Draw a card.")
    private val hybridMusing = Cards.invent("Grn Mill Hybrid Musing", "{U/R}", "Instant", "Draw a card.")
    private val spark = Cards.invent("Grn Mill Spark", "{R}", "Instant", "Grn Mill Spark deals 1 damage to any target.")
    private val bone = Cards.invent("Grn Wand Bone", "{B}", "Sorcery", "Draw a card.")
    private val skull = Cards.invent("Grn Wand Skull", "{B}", "Sorcery", "Draw a card.")
    private val rib = Cards.invent("Grn Wand Rib", "{B}", "Sorcery", "Draw a card.")

    // CR 702.8a (cast on an opponent's turn), 603.2 (tapped as it enters), 502.3 (it stays tapped in its controller's untap step,
    // their other permanents untap)
    @Test
    fun tidelockOrbTapsOnTheOpponentsTurnAndHoldsItThroughTheirUntapStep() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(tidelockOrb)
        alice.library("Plains", "Plains")
        bob.battlefield(bear)
        bob.battlefield(ox, tapped = true)
        bob.library("Swamp", "Swamp")
        turn(number = 2, active = bob, priority = alice)
        alice.casts(tidelockOrb, target = bear)
        resolveAll()
        expect { bear.tapped shouldBe true; tidelockOrb.zone shouldBe Zone.Battlefield }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { bear.tapped shouldBe true; ox.tapped shouldBe false }
    }

    // CR 509.1a: it can't block; CR 602.5, 605.1a: "its activated abilities" include its mana ability, so none can be activated
    // (audit: cant-be-activated(true) is the text's meaning)
    @Test
    fun strippedOfRankStopsBlockingAndTheManaAbility() = scenario {
        alice.battlefield(bear, strippedOfRank)
        bob.battlefield(elf, "Forest")
        attach(strippedOfRank, elf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        alice.passes()
        val bobs = Engine.options(state, bob.id).filterIsInstance<Input.Activate>()
        assertTrue(bobs.none { it.source == card(elf) })
        assertTrue(bobs.any { it.source == card("Forest") })
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(elf to bear) }
    }

    // CR 303.4a, 613.1f: the Aura's controller draws; the land she enchanted taps for any color and pays a blue spell
    @Test
    fun gardenBloomDrawsAndItsForestPaysBlue() = scenario {
        alice.battlefield("Forest", "Forest", "Plains")
        alice.hand(gardenBloom, musing)
        alice.library("Mountain", "Swamp")
        alice.casts(gardenBloom, target = "Plains", paying = listOf("Forest", "Forest#1"))
        resolveAll()
        expect { alice.hand has "Mountain"; gardenBloom.zone shouldBe Zone.Battlefield }
        alice.casts(musing, paying = listOf("Plains:U"))
        resolveAll()
        expect { alice.hand has "Swamp"; alice.graveyard has musing }
    }

    // CR 303.4e, 613.1f, 602.2: on another player's land the granted ability is that land's controller's, not the Aura's
    @Test
    fun gardenBloomOnAnOpponentsLandGivesThemTheAbility() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest")
        alice.hand(gardenBloom)
        alice.library("Plains")
        bob.battlefield("Mountain")
        alice.casts(gardenBloom, target = "Mountain")
        resolveAll()
        expect { alice.hand has "Plains"; bob.hand.size shouldBe 0 }
        val mountainAbilities = { p: arcanum.engine.scenario.ScenarioPlayer ->
            Engine.options(state, p.id).filterIsInstance<Input.Activate>().filter { it.source == card("Mountain") } }
        assertTrue(mountainAbilities(alice).isEmpty())
        alice.passes()
        assertEquals(2, mountainAbilities(bob).size)
        assertTrue(mountainAbilities(carol).isEmpty())
    }

    // CR 603.2, 601.2i: the trigger resolves before the blue spell and mills the target player (3 players); a hybrid {U/R} spell
    // is blue even when paid with red (CR 105.2, 107.4e)
    @Test
    fun sunkenWhispersMillsTheTargetPlayerBeforeTheSpell() = scenario(players = 3) {
        alice.battlefield(sunkenWhispers)
        alice.battlefield("Mountain")
        alice.hand(hybridMusing)
        alice.library("Plains")
        carol.library("Island", "Swamp", "Forest")
        alice.casts(hybridMusing, paying = listOf("Mountain"))
        targets("carol")
        resolve()
        expect { carol.graveyard.size shouldBe 2; carol.library.size shouldBe 1; stack.size shouldBe 1; alice.hand.size shouldBe 0 }
        resolveAll()
        expect { alice.hand has "Plains" }
    }

    // CR 603.2: a red spell isn't blue, and another player's blue spell isn't one "you cast": no trigger
    @Test
    fun sunkenWhispersIgnoresARedSpellAndAnOpponentsBlueSpell() = scenario(players = 3) {
        alice.battlefield(sunkenWhispers)
        alice.battlefield("Mountain")
        alice.hand(spark)
        bob.battlefield("Island")
        bob.hand(musing)
        bob.library("Plains", "Plains")
        carol.library("Island", "Swamp", "Forest")
        alice.casts(spark, target = "carol")
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect { carol.life shouldBe 19 }
        alice.passes()
        bob.casts(musing)
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect { carol.library.size shouldBe 3; bob.library.size shouldBe 1; alice.graveyard.size shouldBe 1 }
    }

    // CR 120.3a (1 damage to each opponent), 101.4 (each opponent discards, then mills), 119.1: the caster gains 1 life once
    @Test
    fun spitefulGossipHitsEachOpponentOnce() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(spitefulGossip)
        alice.library("Plains")
        bob.hand("Island")
        bob.library("Forest", "Mountain")
        carol.hand("Swamp")
        carol.library("Mountain", "Forest")
        alice.casts(spitefulGossip)
        resolveAll()
        expect {
            alice.life shouldBe 21; bob.life shouldBe 19; carol.life shouldBe 19
            bob.hand.size shouldBe 0; bob.graveyard has "Island"; bob.graveyard has "Forest"; bob.library.size shouldBe 1
            carol.hand.size shouldBe 0; carol.graveyard has "Swamp"; carol.graveyard has "Mountain"; carol.library.size shouldBe 1
            alice.hand.size shouldBe 0; alice.library.size shouldBe 1
        }
    }

    // CR 701.17a: {T} mills one card
    @Test
    fun rodOfKnucklesMillsACard() = scenario {
        alice.battlefield(rodOfKnuckles)
        alice.library("Island", "Plains")
        alice.activates(rodOfKnuckles, ability = 0)
        resolveAll()
        expect { alice.graveyard has "Island"; alice.library.size shouldBe 1; rodOfKnuckles.tapped shouldBe true }
    }

    // CR 115.6 (up to five), 115.1 (only cards in your own graveyard), 602.2b (exiling it is part of the cost), 701.24a: the
    // chosen cards go into the library, which is shuffled; the others stay
    @Test
    fun rodOfKnucklesShufflesUpToFiveOfYourGraveyardCards() = scenario {
        alice.battlefield(rodOfKnuckles)
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(bone, skull, rib, "Plains", "Island", "Forest")
        alice.library("Mountain")
        bob.graveyard(musing)
        alice.activates(rodOfKnuckles, ability = 1)
        val slot = decision<Decision.Targets>()
        assertEquals(5, slot.max)
        assertEquals(0, slot.min)
        assertEquals(6, slot.options.size)
        assertTrue(target(musing) !in slot.options)
        answer(Answer.Targets(listOf(target(bone), target(skull), target("Plains"))))
        playOut()
        resolveAll()
        expect {
            alice.exile has rodOfKnuckles
            alice.library.size shouldBe 4; alice.library has bone; alice.library has skull; alice.library has "Plains"
            alice.graveyard.size shouldBe 3; bob.graveyard has musing
        }
    }

    // CR 107.4e: each {R/W} is paid with red or white; CR 602.2b, 118.3: the draw ability taps it, so its own mana can't help pay
    @Test
    fun flamesunPendantDrawsTwoForHybridManaButNotWithItsOwnMana() = scenario {
        alice.battlefield(flamesunPendant)
        alice.battlefield("Mountain", "Mountain", "Plains", "Plains")
        alice.library("Island", "Swamp", "Forest")
        alice.activates(flamesunPendant, ability = 1)
        playOut()
        expect {
            alice.graveyard has flamesunPendant; alice.hand has "Island"; alice.hand has "Swamp"; alice.library.size shouldBe 1
        }
    }

    // CR 118.3, 602.2b: with three lands the fourth mana would have to come from the Pendant itself, which its own {T} cost taps
    @Test
    fun flamesunPendantCantPayItsDrawWithItsOwnMana() = scenario {
        alice.battlefield(flamesunPendant)
        alice.battlefield("Mountain", "Mountain", "Plains")
        alice.library("Island", "Swamp")
        alice.activates(flamesunPendant, ability = 1)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 602.2b, 118.3: tapped for mana, it can't pay the {T} of its draw ability this turn
    @Test
    fun flamesunPendantTappedForManaCantDraw() = scenario {
        alice.battlefield(flamesunPendant)
        alice.battlefield("Mountain", "Mountain", "Plains", "Plains")
        alice.library("Island", "Swamp")
        alice.activates(flamesunPendant, ability = 0, color = Color.Red)
        expect { flamesunPendant.tapped shouldBe true; alice.pool.size shouldBe 1 }
        assertFails { alice.activates(flamesunPendant, ability = 1) }
    }
}
