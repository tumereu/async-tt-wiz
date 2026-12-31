package arcanum.engine.sets.m13

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.setup.GameResult
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Magic 2013 chunk 03, first part, in play: the invented names carry the oracle text of Primal Clay, Worldfire, Xathrid Gorgon, Mutilate, Akroma's Memorial,
 * Battle of Wits and Master of the Pearl Trident.
 */
class M13Chunk03aFormsAndSweepsScenariosTest {
    private val loam = Cards.invent("Mutable Loam", "{4}", "Artifact Creature — Shapeshifter",
        "As this creature enters, it becomes your choice of a 3/3 artifact creature, a 2/2 artifact creature with flying, or a 1/6 Wall artifact creature " +
            "with defender in addition to its other types. (A creature with defender can't attack.)", "*/*")
    private val pyre = Cards.invent("Skyfall Pyre", "{6}{R}{R}{R}", "Sorcery",
        "Exile all permanents. Exile all cards from all hands and graveyards. Each player's life total becomes 1.")
    private val gorgon = Cards.invent("Cragwarren Gorgon", "{5}{B}", "Creature — Gorgon", """
        Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
        {2}{B}, {T}: Put a petrification counter on target creature. It gains defender and becomes a colorless artifact in addition to its other types. Its activated abilities can't be activated. (A creature with defender can't attack.)
    """, "3/6")
    private val wither = Cards.invent("Wither the Field", "{2}{B}{B}", "Sorcery", "All creatures get -1/-1 until end of turn for each Swamp you control.")
    private val reliquary = Cards.invent("Seraph's Reliquary", "{7}", "Legendary Artifact",
        "Creatures you control have flying, first strike, vigilance, trample, haste, and protection from black and from red.")
    private val contest = Cards.invent("Contest of Scholars", "{3}{U}{U}", "Enchantment",
        "At the beginning of your upkeep, if you have 200 or more cards in your library, you win the game.")
    private val regent = Cards.invent("Regent of the Coral Crown", "{U}{U}", "Creature — Merfolk",
        "Other Merfolk creatures you control get +1/+1 and have islandwalk. (They can't be blocked as long as defending player controls an Island.)", "2/2")

    private val mimicry = Cards.invent("Loamshape Mimicry", "{2}{U}", "Instant", "Each other creature becomes a copy of target nonlegendary creature until end of turn.")
    private val borrower = Cards.invent("Loamshape Borrower", "{3}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val cage = Cards.invent("Lawkeeper's Cage", "{2}{W}", "Enchantment",
        "When this enchantment enters, exile target creature an opponent controls until this enchantment leaves the battlefield.")
    private val tender = Cards.invent("Glassbark Tender", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")
    private val grower = Cards.invent("Glassbark Grower", "{1}{G}", "Creature — Elf Druid", "{T}: Add {G}.", "2/2")
    private val imp = Cards.invent("Tallybreaker Imp", "{1}{B}", "Creature — Imp", "Sacrifice this creature: Remove all counters from target permanent.", "1/1")
    private val verge = Cards.invent("Mirefield Verge", null, "Land — Plains Swamp", "({T}: Add {W} or {B}.)")
    private val rebuke = Cards.invent("Chalkdust Rebuke", "{W}", "Instant", "Destroy target creature.")
    private val leash = Cards.invent("Cinderleash", "{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't block.
    """)
    private val wash = Cards.invent("Emberfall Wash", "{1}{R}", "Sorcery", "Emberfall Wash deals 1 damage to each creature.")
    private val slip = Cards.invent("Slipping Memory", "{U}", "Instant", "Target player mills a card.")
    private val runner = Cards.invent("Coralreef Runner", "{U}", "Creature — Merfolk", "", "1/1")

    private val petrification = CounterKind.Named("petrification")

    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })
    private fun Scenario.threeLibraries() = listOf(alice, bob, carol).forEach { it.library("Plains", "Plains", "Plains") }
    private fun refused(block: () -> Unit) { assertFailsWith<IllegalArgumentException> { block() } }

    /** Alice's Mutable Loam enters as the option starting with [form]. */
    private fun Scenario.loamAs(form: String) {
        alice.hand(loam)
        alice.castsWithoutCosts(loam)
        resolveAll()
        option(form)
        resolveAll()
    }

    // ---- Mutable Loam (Primal Clay)

    // CR 208.2b, 614.12a, 205.1b: chosen as it enters, with the words of the card; still a Shapeshifter
    @Test
    fun loamEntersAsAPlainBody() = scenario {
        alice.lands("Island", 4)
        alice.hand(loam)
        alice.casts(loam)
        resolveAll()
        assertEquals(listOf("a 3/3 artifact creature", "a 2/2 artifact creature with flying", "a 1/6 Wall artifact creature with defender"),
            decision<Decision.ChooseOption>().options)
        option("a 3/3")
        resolveAll()
        expect {
            loam.power shouldBe 3
            loam.toughness shouldBe 3
            loam lacksKeyword Keyword.Flying
            loam lacksKeyword Keyword.Defender
            loam.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            loam.subtypes.map { it.name } shouldBe listOf("Shapeshifter")
        }
    }

    // CR 205.1b, 702.3b: a Wall besides a Shapeshifter, and for good: it can't attack on its controller's next turn
    @Test
    fun loamAsAWallCantAttack() = scenario(players = 3) {
        threeLibraries()
        alice.battlefield(Plain.bear)
        loamAs("a 1/6")
        expect {
            loam.power shouldBe 1
            loam.toughness shouldBe 6
            loam.subtypes.map { it.name }.toSet() shouldBe setOf("Shapeshifter", "Wall")
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        refused { alice.attacks(loam, defender = "bob") }
        alice.attacks(Plain.bear, defender = "bob")
        advanceTo(TurnStep.EndOfCombat, turn = 4)
        expect {
            bob.life shouldBe 18
            loam hasKeyword Keyword.Defender
        }
    }

    // CR 707.2, 613.2a: the chosen form is copiable, its types too: every player's creature that becomes a copy is that Wall
    @Test
    fun aCreatureBecomingACopyOfLoamHasTheChosenForm() = scenario(players = 3) {
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.flyer)
        loamAs("a 1/6")
        alice.hand(mimicry)
        alice.castsWithoutCosts(mimicry, target = loam)
        resolveAll()
        assertNull(pending)
        expect {
            for (name in listOf(Plain.bear, Plain.flyer)) {
                name.power shouldBe 1
                name.toughness shouldBe 6
                name.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
                name.subtypes.map { it.name }.toSet() shouldBe setOf("Shapeshifter", "Wall")
                name hasKeyword Keyword.Defender
                name lacksKeyword Keyword.Flying
            }
        }
    }

    // CR 707.2, 614.12a, 616.1f: a creature entering as a copy has the original's form and its controller chooses again: that form's power and toughness
    // replace the copied ones, its types and abilities are added
    @Test
    fun aCopyOfLoamThatEntersChoosesItsOwnForm() = scenario(players = 3) {
        loamAs("a 2/2")
        bob.hand(borrower)
        bob.castsWithoutCosts(borrower)
        resolveAll()
        playOut(loam, options = listOf("a 1/6"))
        assertNull(pending)
        expect {
            borrower.controller shouldBe bob.id
            borrower.power shouldBe 1
            borrower.toughness shouldBe 6
            borrower.subtypes.map { it.name }.toSet() shouldBe setOf("Shapeshifter", "Wall")
            borrower hasKeyword Keyword.Defender
            borrower hasKeyword Keyword.Flying
            loam.power shouldBe 2
            loam.toughness shouldBe 2
            loam.subtypes.map { it.name } shouldBe listOf("Shapeshifter")
            loam lacksKeyword Keyword.Defender
        }
    }

    // ---- Skyfall Pyre (Worldfire)

    // CR 608.2c, 119.5: everyone's permanents, hands and graveyards, not the libraries; the spell itself, on the Stack meanwhile, goes to the graveyard
    @Test
    fun pyreLeavesOnlyLibraries() = scenario(players = 3) {
        threeLibraries()
        alice.lands("Mountain", 9)
        alice.hand(pyre, "Island")
        alice.graveyard(Plain.bear)
        bob.battlefield(Plain.ogre, Plain.idol, "Plains")
        bob.hand("Forest", Plain.elf)
        carol.graveyard(Plain.giant, "Swamp")
        carol.battlefield(Plain.charm)
        carol.life = 1
        alice.casts(pyre)
        resolveAll()
        expect {
            for (player in listOf(alice, bob, carol)) {
                player.battlefield.isEmpty()
                player.hand.isEmpty()
                player.library.size shouldBe 3
                player.life shouldBe 1
                state.player(player.id).lost shouldBe false
            }
            alice.graveyard.names shouldBe listOf(pyre)
            bob.graveyard.isEmpty()
            carol.graveyard.isEmpty()
            alice.exile.size shouldBe 11
            bob.exile.size shouldBe 5
            carol.exile.size shouldBe 3
        }
    }

    // CR 610.3, 608.2c: a creature exiled until the Cage leaves comes back right after the first instruction, which has already exiled the permanents
    @Test
    fun pyreReturnsWhatACageHeld() = scenario(players = 3) {
        bob.battlefield(Plain.ogre, Plain.idol)
        alice.hand(cage, pyre)
        alice.castsWithoutCosts(cage)
        resolveAll()
        targetsIfAsked(Plain.ogre)
        resolveAll()
        expect { bob.exile has Plain.ogre }
        alice.castsWithoutCosts(pyre)
        resolveAll()
        expect {
            bob.battlefield.names shouldBe listOf(Plain.ogre)
            bob.exile.names shouldBe listOf(Plain.idol)
            alice.battlefield.isEmpty()
            carol.life shouldBe 1
        }
    }

    // ---- Cragwarren Gorgon (Xathrid Gorgon)

    // CR 611.2a, 205.1b, 602.5, 605.1a, 702.3b: with the counter and the Gorgon gone it is still a colorless artifact creature that can't attack or tap for mana
    @Test
    fun gorgonPetrifiesForGood() = scenario(players = 3) {
        threeLibraries()
        alice.battlefield(gorgon, imp)
        alice.lands("Swamp", 3)
        bob.battlefield(tender, grower)
        alice.activates(gorgon, target = tender)
        resolveAll()
        expect {
            gorgon.tapped shouldBe true
            tender.counters(petrification) shouldBe 1
            grower.counters(petrification) shouldBe 0
        }
        alice.activates(imp, target = tender)
        resolveAll()
        move(gorgon, Zone.Graveyard)
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            tender.counters(petrification) shouldBe 0
            tender.colors shouldBe emptyList()
            tender.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            tender.subtypes.map { it.name }.toSet() shouldBe setOf("Elf", "Druid")
            tender.power shouldBe 1
            tender hasKeyword Keyword.Defender
            grower.colors shouldBe listOf(Color.Green)
            grower lacksKeyword Keyword.Defender
        }
        assertEquals(listOf<String?>(grower), activatable(bob))
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        refused { bob.attacks(tender, defender = "alice") }
        bob.attacks(grower, defender = "alice")
        advanceTo(TurnStep.EndOfCombat, turn = 2)
        expect { alice.life shouldBe 18 }
    }

    // CR 400.7: returned to its owner's hand and cast again it is a new object
    @Test
    fun gorgonForgetsACreatureThatLeft() = scenario(players = 3) {
        alice.battlefield(gorgon)
        alice.lands("Swamp", 3)
        bob.battlefield(tender)
        alice.activates(gorgon, target = tender)
        resolveAll()
        move(tender, Zone.Hand)
        bob.castsWithoutCosts(tender)
        resolveAll()
        expect {
            bob.battlefield has tender
            tender.colors shouldBe listOf(Color.Green)
            tender.types shouldBe listOf(CardType.Creature)
            tender lacksKeyword Keyword.Defender
        }
    }

    // ---- Wither the Field (Mutilate)

    // CR 611.2c, 608.2h, 613.4c: every player's creatures there as it resolves, for the caster's three Swamps (one nonbasic), counted once
    @Test
    fun witherShrinksEveryCreatureByTheCastersSwamps() = scenario(players = 3) {
        threeLibraries()
        alice.lands("Swamp", 2)
        alice.battlefield(verge, "Plains", Plain.ogre)
        alice.hand(wither, Plain.bear)
        bob.battlefield("Swamp", Plain.giant)
        carol.battlefield("Swamp", Plain.golem, Plain.dragon)
        alice.casts(wither)
        resolveAll()
        expect {
            alice.graveyard has Plain.ogre
            carol.graveyard has Plain.golem
            Plain.giant.power shouldBe 2
            Plain.giant.toughness shouldBe 2
            Plain.dragon.power shouldBe 1
            Plain.dragon.toughness shouldBe 1
        }
        alice.castsWithoutCosts(Plain.bear)
        resolveAll()
        move(verge, Zone.Graveyard)
        expect {
            Plain.bear.toughness shouldBe 2
            Plain.giant.toughness shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { Plain.giant.toughness shouldBe 5 }
    }

    @Test
    fun witherWithoutSwampsDoesNothing() = scenario(players = 3) {
        alice.battlefield("Plains", Plain.elf)
        alice.hand(wither)
        bob.battlefield("Swamp", Plain.elf)
        alice.castsWithoutCosts(wither)
        resolveAll()
        expect {
            alice.battlefield has Plain.elf
            bob.battlefield has Plain.elf
        }
    }

    // ---- Seraph's Reliquary (Akroma's Memorial)

    // CR 611.3a, 702.10b, 702.20b, 702.9b: also a creature that comes later; nobody else's
    @Test
    fun reliquaryLetsNewCreaturesAttackAtOnce() = scenario(players = 3) {
        alice.battlefield(reliquary)
        alice.battlefield(Plain.bear, sick = true)
        alice.hand(Plain.elf)
        bob.battlefield(Plain.ogre)
        alice.castsWithoutCosts(Plain.elf)
        resolveAll()
        expect {
            for (keyword in listOf<KeywordKind>(Keyword.Flying, Keyword.FirstStrike, Keyword.Vigilance, Keyword.Trample, Keyword.Haste)) {
                Plain.bear hasKeyword keyword
                Plain.elf hasKeyword keyword
                Plain.ogre lacksKeyword keyword
            }
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, Plain.elf, defender = "bob")
        expect { Plain.bear.tapped shouldBe false }
        advanceTo(TurnStep.DeclareBlockers)
        refused { bob.blocks(Plain.ogre to Plain.bear) }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 702.16b, 702.16g: protection from each of the two colors, against your own spells too; a white spell can target the creature
    @Test
    fun reliquaryStopsBlackAndRedSpells() {
        for ((spell, land, legal) in listOf(Triple(Plain.shock, "Mountain", false), Triple(Plain.doom, "Swamp", false), Triple(rebuke, "Plains", true))) scenario(players = 3) {
            alice.battlefield(reliquary, Plain.bear, land)
            alice.hand(spell)
            bob.battlefield(Plain.ogre, Plain.giant)
            alice.casts(spell)
            val options = decision<Decision.Targets>().options
            assertEquals(legal, TargetRef.Object(card(Plain.bear)) in options, spell)
            assertTrue(TargetRef.Object(card(Plain.ogre)) in options, spell)
        }
    }

    // CR 702.16c, 704.5m: a red Aura falls off; CR 702.16e: damage from a red source that doesn't target is prevented; CR 611.3a: gone with the Reliquary
    @Test
    fun reliquaryShedsARedAuraAndRedDamage() = scenario(players = 3) {
        alice.battlefield(Plain.elf, leash)
        attach(leash, Plain.elf)
        alice.hand(reliquary, wash)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.looter)
        alice.castsWithoutCosts(reliquary)
        resolveAll()
        expect { leash.zone shouldBe Zone.Graveyard }
        alice.castsWithoutCosts(wash)
        resolveAll()
        expect {
            alice.battlefield has Plain.elf
            card(Plain.ogre).view.obj!!.damage shouldBe 1
            carol.graveyard has Plain.looter
        }
        move(reliquary, Zone.Graveyard)
        expect {
            Plain.elf lacksKeyword Keyword.Haste
            Plain.elf lacksKeyword Keyword.Flying
        }
    }

    // ---- Contest of Scholars (Battle of Wits)

    private fun ScenarioPlayer.bigLibrary(count: Int) = library(*Array(count) { "Forest" })

    // CR 603.4, 104.2b: with 200 cards before the draw its controller wins, and only in their own upkeep
    @Test
    fun contestIsWonWithTwoHundredCards() = scenario(players = 3) {
        alice.battlefield(contest)
        alice.bigLibrary(200)
        bob.library("Island", "Island", "Island")
        carol.library("Island", "Island", "Island")
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { stack.isEmpty() }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { stack.size shouldBe 1 }
        resolve()
        assertEquals(GameResult.Won(alice.id), Engine.result(state))
    }

    // CR 603.4: 199 cards don't trigger it, a graveyard doesn't count
    @Test
    fun contestNeedsAllTwoHundred() = scenario(players = 3) {
        alice.battlefield(contest)
        alice.bigLibrary(199)
        alice.graveyard("Forest", "Forest")
        bob.library("Island", "Island", "Island")
        carol.library("Island", "Island", "Island")
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { stack.isEmpty() }
    }

    // CR 603.4: checked again as it resolves: a card milled in response leaves 199
    @Test
    fun contestIsStoppedByMillingACard() = scenario(players = 3) {
        alice.battlefield(contest)
        alice.bigLibrary(200)
        bob.library("Island", "Island", "Island")
        bob.battlefield("Island")
        bob.hand(slip)
        carol.library("Island", "Island", "Island")
        advanceTo(TurnStep.Upkeep, turn = 4)
        alice.passes()
        bob.casts(slip, target = "alice")
        resolveAll()
        assertNull(Engine.result(state))
        expect {
            stack.isEmpty()
            alice.library.size shouldBe 199
        }
    }

    // ---- Regent of the Coral Crown (Master of the Pearl Trident)

    // CR 702.14c, 613.4c: each Regent helps the other and the Runner; only a defending player with an Island can't block them
    @Test
    fun regentsHelpOtherMerfolkOnly() {
        for (defended in listOf("bob", "carol")) scenario(players = 3) {
            alice.battlefield(regent, regent, runner, Plain.bear)
            bob.battlefield("Island", Plain.giant)
            carol.battlefield("Plains", Plain.wall)
            expect {
                card(regent, 0).power shouldBe 3
                card(regent, 1).toughness shouldBe 3
                runner.power shouldBe 3
                Plain.bear.power shouldBe 2
            }
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(runner, defender = defended)
            advanceTo(TurnStep.DeclareBlockers)
            if (defended == "bob") refused { bob.blocks(Plain.giant to runner) } else carol.blocks(Plain.wall to runner)
            advanceTo(TurnStep.EndOfCombat)
            expect { bob.life shouldBe if (defended == "bob") 17 else 20; carol.life shouldBe 20 }
        }
    }

    // CR 702.14c: a lone Regent has no islandwalk itself
    @Test
    fun aLoneRegentCanBeBlocked() = scenario {
        alice.battlefield(regent)
        bob.battlefield("Island", Plain.giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(regent)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.giant to regent)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 20
            alice.graveyard has regent
        }
    }
}
