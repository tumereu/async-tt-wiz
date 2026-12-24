package arcanum.engine.sets.ogw

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/*
 * OGW chunk 03: the second half of the devoid cards (CR 702.114): colourless spells and sources against protection from a colour (CR 702.16),
 * abilities that cost {C} (CR 107.4c), a mana ability paid with life once each turn (CR 119.4, 602.5b), a trigger that exiles its own card from
 * the graveyard (CR 113.6m) and a cast trigger that outlives its countered spell (CR 113.7a).
 */
class OgwChunk03DevoidScenariosTest {
    private val barren = OgwPlain.barren
    private val planter = Cards.invent("Mayhem Planter", "{3}{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {1}{C}: This creature gets +2/+1 until end of turn.
    """, "3/3")
    private val homecoming = Cards.invent("Butcher's Homecoming", "{2}{R}", "Instant", """
        Devoid (This card has no color.)
        Butcher's Homecoming deals 2 damage to each creature.
        Whenever you cast an Eldrazi creature spell with mana value 7 or greater, you may exile this card from your graveyard. If you do, this card deals 5 damage to each creature.
    """)
    private val butcherspawn = Cards.invent("Wailing Butcherspawn", "{2}{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {C}: This creature gets +1/+0 and gains menace until end of turn.
    """, "3/2")
    private val interpreter = Cards.invent("Butcher's Interpreter", "{4}{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Pay 1 life: Add {C}. Activate only once each turn.
    """, "3/5")
    private val maw = Cards.invent("Maw of the Butcher", "{3}{R}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {C}: This creature gets +2/-2 until end of turn.
    """, "2/5")
    private val melter = Cards.invent("Thoughtmelter", "{1}{U}{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        This creature can't be blocked.
        {3}{C}: Target opponent exiles a card from their hand. Activate only as a sorcery.
    """, "2/2")
    private val strike = Cards.invent("Nullity Strike", "{3}{B}", "Sorcery", """
        Devoid (This card has no color.)
        Exile target creature.
    """)
    private val seer = Cards.invent("Seer of Warping", "{U}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {3}{C}: Draw a card.
    """, "1/2")
    private val rupture = Cards.invent("Actuality Rupture", "{1}{R}", "Instant", """
        Devoid (This card has no color.)
        Actuality Rupture deals 2 damage to any target.
    """)
    private val plunderer = Cards.invent("Plunderer Drone", "{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        At the beginning of your upkeep, you lose 1 life unless you control another colorless creature.
    """, "2/1")
    private val summoner = Cards.invent("Offspring Summoner", "{2}{G}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        When this creature enters, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
    """, "2/2")
    private val sorter = Cards.invent("Sorter of Skulls", "{3}{B}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        Whenever another nontoken creature you control dies, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
    """, "4/3")
    private val scourer = Cards.invent("Cloud Scourer", "{1}{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Flying
        Whenever you cast a colorless spell, this creature gets +1/+0 until end of turn.
    """, "1/2")
    private val carnage = Cards.invent("Carnage Drone", "{1}{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {C}: This creature gains deathtouch until end of turn.
    """, "2/2")
    private val slide = Cards.invent("Slide Through the Void", "{U}", "Sorcery", """
        Devoid (This card has no color.)
        Target creature can't be blocked this turn.
        Draw a card.
    """)
    private val prowler = Cards.invent("Prowling Drone", "{1}{G}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {C}: This creature gets +1/+2 until end of turn. Activate only once each turn.
    """, "2/2")
    private val stamina = Cards.invent("Unearthly Stamina", "{B}", "Instant", """
        Devoid (This card has no color.)
        Target creature gets +2/+0 until end of turn. Regenerate it.
    """)
    private val grafter = Cards.invent("Hollow Grafter", "{1}{G}{U}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Flash
        When this creature enters, another target creature you control gains hexproof until end of turn.
    """, "2/4")
    private val shatter = Cards.invent("Hollow Shatter", "{1}{U}{U}", "Instant", """
        Devoid (This card has no color.)
        Counter target spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.
    """)
    private val finish = Cards.invent("Behold the Finish", "{3}{B}", "Sorcery", """
        Devoid (This card has no color.)
        Target opponent exiles two cards from their hand and loses 2 life.
    """)
    private val breaker = Cards.invent("Continent Breaker", "{6}{G}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        When you cast this spell, exile target artifact, enchantment, or land.
        Reach
        {2}{C}, Sacrifice a land: Return this card from your graveyard to your hand.
    """, "5/7")
    private val warden = Cards.invent("Wastemarch Warden", "{1}{W}", "Creature — Human Knight", "Protection from black and from red", "2/2")
    private val titan = Cards.invent("Wastemarch Titan", "{7}", "Artifact Creature — Golem", "", "7/7")
    private val cull = Cards.invent("Wastemarch Cull", "{2}{B}{B}", "Sorcery", "Destroy all creatures.")

    // ---- Colourless spells (CR 702.114a, 105.2c)

    // CR 702.114a, 702.16b, 702.16e: a devoid spell is neither red nor black, so protection from those colours stops nothing
    @Test
    fun protectionFromTheManaCostsColorsStopsNoDevoidSpell() =
        listOf(rupture to Zone.Graveyard, homecoming to Zone.Graveyard, strike to Zone.Exile).forEach { (spell, zone) ->
            scenario {
                alice.battlefield("Mountain", "Swamp", "Swamp", "Swamp")
                alice.hand(spell)
                bob.battlefield(warden)
                alice.casts(spell, target = if (spell == homecoming) null else warden)
                resolveAll()
                expect { warden.zone shouldBe zone }
            }
        }

    // CR 603.2, 105.2c: a blue spell isn't colourless, a devoid one is, whatever its mana cost
    @Test
    fun devoidSpellPumpsTheScourer() = scenario {
        alice.battlefield(scourer, "Island", "Island", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(Plain.turtle, strike)
        bob.battlefield(Plain.ogre)
        alice.casts(Plain.turtle, paying = listOf("Island", "Island#1"))
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect { scourer.power shouldBe 1 }
        alice.casts(strike, target = Plain.ogre)
        expect { stack.size shouldBe 2 }
        resolveAll()
        expect {
            scourer.power shouldBe 2
            scourer.toughness shouldBe 2
            bob.exile.names shouldBe listOf(Plain.ogre)
        }
    }

    // ---- The trigger that works in the graveyard (CR 113.6m)

    // CR 113.6m, 118.12, 603.3: both triggers resolve before the Eldrazi, which isn't dealt damage; CR 702.114a, 604.3: the card is colourless in
    // exile too. Declined, it stays where it is and deals nothing
    @Test
    fun exiledFromTheGraveyardItDealsFiveToEachCreature() = listOf(true, false).forEach { yes ->
        scenario(players = 3) {
            alice.battlefield(*Array(7) { "Forest" }, Plain.bear)
            alice.graveyard(homecoming)
            alice.hand(breaker)
            bob.battlefield(Plain.giant, Plain.idol)
            carol.battlefield(warden)
            alice.casts(breaker)
            playOut(Plain.idol, may = yes)
            val creatures = if (yes) Zone.Graveyard else Zone.Battlefield
            expect {
                homecoming.zone shouldBe (if (yes) Zone.Exile else Zone.Graveyard)
                listOf(Plain.bear, Plain.giant, warden).map { it.zone } shouldBe listOf(creatures, creatures, creatures)
                Plain.idol.zone shouldBe Zone.Exile
                breaker.zone shouldBe Zone.Battlefield
            }
        }
    }

    // CR 603.2, 202.3: an Eldrazi creature spell of mana value 4 doesn't trigger it, nor does a Golem of mana value 7
    @Test
    fun otherCreatureSpellsDontTriggerIt() = scenario {
        alice.battlefield(*Array(11) { "Swamp" })
        alice.graveyard(homecoming)
        alice.hand(sorter, titan)
        listOf(sorter, titan).forEach { spell ->
            alice.casts(spell)
            expect { stack.names shouldBe listOf(spell) }
            resolveAll()
        }
        expect { homecoming.zone shouldBe Zone.Graveyard }
    }

    // ---- {C} (CR 107.4c)

    // CR 107.4c, 118.3: four Islands can't pay {3}{C}
    @Test
    fun drawingNeedsColorlessMana() {
        scenario {
            alice.battlefield(seer, "Island", "Island", "Island", "Island")
            assertFalse(seer in activatable())
        }
        scenario {
            alice.battlefield(seer, barren, "Island", "Island", "Island")
            alice.library(Plain.bear, Plain.elf)
            alice.activates(seer)
            resolveAll()
            expect { alice.hand.names shouldBe listOf(Plain.bear) }
        }
    }

    // CR 602.5b, 613.4c, 514.2: once each turn for the one, as often as it is paid for the other; the opponent's turn is another turn
    @Test
    fun onceEachTurnAndAsOftenAsPaid() = scenario {
        alice.battlefield(prowler, planter, barren, barren, barren, barren, barren, barren)
        alice.activates(prowler)
        resolveAll()
        assertFalse(prowler in activatable())
        assertFailsWith<IllegalArgumentException> { alice.activates(prowler) }
        repeat(2) {
            alice.activates(planter)
            resolveAll()
        }
        expect {
            listOf(prowler.power, prowler.toughness) shouldBe listOf(3, 4)
            listOf(planter.power, planter.toughness) shouldBe listOf(7, 5)
        }
        advanceTo(TurnStep.Upkeep, turn = state.turn.number + 1)
        bob.passes()
        expect {
            listOf(prowler.power, prowler.toughness) shouldBe listOf(2, 2)
            listOf(planter.power, planter.toughness) shouldBe listOf(3, 3)
        }
        assertTrue(prowler in activatable(), "a sixth land is still untapped")
    }

    // CR 613.4c, 704.5f: the third -2 leaves it no toughness
    @Test
    fun theMawShrinksItselfToDeath() = scenario {
        alice.battlefield(maw, barren, barren, barren)
        repeat(2) {
            alice.activates(maw)
            resolveAll()
        }
        expect { listOf(maw.power, maw.toughness) shouldBe listOf(6, 1) }
        alice.activates(maw)
        resolveAll()
        expect { alice.graveyard.names shouldBe listOf(maw) }
    }

    // CR 702.111b, 509.1b: one creature can't block it, two can
    @Test
    fun menaceForTheTurn() = scenario {
        alice.battlefield(butcherspawn, barren)
        bob.battlefield(Plain.bear, Plain.ogre)
        alice.activates(butcherspawn)
        resolveAll()
        expect {
            butcherspawn.power shouldBe 4
            butcherspawn hasKeyword Keyword.Menace
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(butcherspawn)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.bear to butcherspawn) }
        bob.blocks(Plain.bear to butcherspawn, Plain.ogre to butcherspawn)
    }

    // CR 605.3a, 107.4c, 702.2b: with the lands tapped, the Scion's mana pays {C} after blocks; 2 damage with deathtouch destroys a 5/5
    @Test
    fun scionPaysForDeathtouch() = scenario {
        alice.battlefield(carnage, "Forest", "Forest", "Forest")
        alice.hand(summoner)
        bob.battlefield(Plain.giant)
        alice.casts(summoner)
        resolveAll()
        assertEquals(1, tokens(OgwPlain.SCION).size)
        expect {
            OgwPlain.SCION.colors shouldBe emptyList<Color>()
            listOf(OgwPlain.SCION.power, OgwPlain.SCION.toughness) shouldBe listOf(1, 1)
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(carnage)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.giant to carnage)
        alice.activates(carnage)
        assertEquals(0, tokens(OgwPlain.SCION).size)
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        expect {
            bob.graveyard.names shouldBe listOf(Plain.giant)
            alice.graveyard.names shouldBe listOf(carnage)
        }
    }

    // ---- "Pay 1 life: Add {C}. Activate only once each turn." (CR 119.4, 602.5b, 605.3a)

    @Test
    fun lifeForManaOnceEachTurn() = scenario {
        alice.battlefield(interpreter)
        alice.activates(interpreter)
        expect {
            alice.life shouldBe 19
            stack.isEmpty()
        }
        assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
        assertFailsWith<IllegalArgumentException> { alice.activates(interpreter) }
        advanceTo(TurnStep.Upkeep, turn = state.turn.number + 1)
        bob.passes()
        alice.activates(interpreter)
        expect { alice.life shouldBe 18 }
    }

    // CR 601.2g, 602.5b: activated while paying {C}; that was its one time this turn, so {C} can't be paid again
    @Test
    fun lifeForManaPaysOneColorlessCost() = scenario {
        alice.battlefield(maw, interpreter, "Mountain")
        assertTrue(maw in activatable())
        alice.activates(maw)
        resolveAll()
        expect {
            alice.life shouldBe 19
            listOf(maw.power, maw.toughness) shouldBe listOf(4, 3)
            "Mountain".tapped shouldBe false
        }
        assertFalse(maw in activatable())
    }

    // ---- Creatures that enter, die or are there (CR 603)

    // CR 503.1a, 105.2c: only another colourless creature you control counts: not itself, a green one, a colourless artifact or an opponent's
    @Test
    fun lifeLostWithoutAnotherColorlessCreature() =
        listOf(Plain.bear to 19, Plain.idol to 19, Plain.golem to 20, seer to 20).forEach { (other, life) ->
            scenario {
                alice.battlefield(plunderer, other)
                bob.battlefield(Plain.golem)
                aliceUpkeep()
                playOut()
                expect { alice.life shouldBe life }
            }
        }

    // CR 608.2c, 608.2h: "unless" is no intervening "if": it is looked at as the ability resolves
    @Test
    fun theOtherColorlessCreatureIsLookedForOnResolution() = scenario {
        alice.battlefield(plunderer, Plain.golem)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        turn(number = 2, active = bob, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { stack.size shouldBe 1 }
        alice.passes()
        bob.casts(Plain.doom, target = Plain.golem)
        resolveAll()
        expect {
            alice.graveyard.names shouldBe listOf(Plain.golem)
            alice.life shouldBe 19
        }
    }

    // CR 603.10a, 603.2: dying together with others, it sees them die: one for the Bear, none for itself, the token or an opponent's creature
    @Test
    fun aScionForEachOtherNontokenCreatureOfYours() = scenario(players = 3) {
        alice.battlefield(sorter, Plain.bear)
        alice.hand(Blb.rabbitCall, cull)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.elf)
        alice.castsWithoutCosts(Blb.rabbitCall)
        resolveStack()
        alice.castsWithoutCosts(cull)
        resolveStack()
        assertEquals(1, tokens(OgwPlain.SCION).size)
        expect {
            alice.battlefield.names shouldBe listOf(OgwPlain.SCION)
            sorter.zone shouldBe Zone.Graveyard
        }
    }

    // CR 702.8a, 702.11b, 608.2b: cast in response, its trigger makes the Bear an illegal target; it can't choose itself ("another")
    @Test
    fun hexproofInResponseSavesTheOtherCreature() = scenario {
        alice.battlefield(Plain.bear, "Forest", "Island", "Island")
        alice.hand(grafter)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.bear)
        bob.passes()
        alice.casts(grafter)
        playOut(Plain.bear)
        expect {
            alice.battlefield has Plain.bear
            Plain.bear hasKeyword Keyword.Hexproof
            grafter lacksKeyword Keyword.Hexproof
            bob.graveyard.names shouldBe listOf(Plain.doom)
        }
    }

    // ---- Spells

    // CR 701.19a: the target gets the shield, which taps it instead of its destruction
    @Test
    fun pumpedAndRegenerated() = scenario {
        alice.battlefield(Plain.bear, "Swamp")
        alice.hand(stamina)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.bear)
        bob.passes()
        alice.casts(stamina, target = Plain.bear)
        resolveAll()
        expect {
            bob.graveyard.names shouldBe listOf(Plain.doom)
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.tapped shouldBe true
            Plain.bear.power shouldBe 4
        }
    }

    // CR 509.1b, 514.2, 121.1; CR 608.2b: with its only target gone it doesn't resolve, so no card is drawn
    @Test
    fun noCardWithoutTheTarget() = listOf(false, true).forEach { killed ->
        scenario {
            alice.battlefield(Plain.bear, "Island")
            alice.library(Plain.elf, Plain.ogre)
            alice.hand(slide)
            bob.battlefield("Swamp")
            bob.hand(Plain.doom)
            alice.casts(slide, target = Plain.bear)
            if (killed) {
                alice.passes()
                bob.casts(Plain.doom, target = Plain.bear)
            }
            resolveAll()
            expect {
                alice.hand.names shouldBe (if (killed) emptyList<String?>() else listOf<String?>(Plain.elf))
                alice.graveyard has slide
                if (!killed) Plain.bear hasMechanic { it == Mechanic.CantBeBlocked }
            }
        }
    }

    // CR 113.7a, 603.3: the trigger is on the Stack on its own and resolves though the spell was countered; CR 701.6a, 614.6: the spell is exiled
    @Test
    fun theCastTriggerOutlivesTheCounteredSpell() = scenario {
        alice.battlefield(*Array(7) { "Forest" })
        alice.hand(breaker)
        bob.battlefield(Plain.idol, "Island", "Island", "Island")
        bob.hand(shatter)
        alice.casts(breaker, target = Plain.idol)
        alice.passes()
        bob.casts(shatter, target = breaker)
        resolveAll()
        expect {
            alice.exile.names shouldBe listOf(breaker)
            alice.graveyard.isEmpty()
            bob.exile.names shouldBe listOf(Plain.idol)
            bob.graveyard.names shouldBe listOf(shatter)
        }
    }

    // CR 113.6m, 601.2g–h, 602.2b: from the graveyard; the land sacrificed may be tapped for the ability's mana first
    @Test
    fun theBreakerReturnsFromTheGraveyard() = scenario {
        alice.battlefield(barren, "Forest", "Forest")
        alice.graveyard(breaker)
        alice.activates(breaker, choosing = listOf("Forest"))
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(breaker)
            alice.graveyard.names shouldBe listOf("Forest")
            alice.battlefield.names shouldBe listOf(barren, "Forest")
        }
    }

    // CR 701.13a, 119.3: the opponent targeted chooses the two cards and loses the life; CR 609.3: with one card they exile that one
    @Test
    fun theOpponentChoosesTheCardsExiled() {
        scenario(players = 3) {
            alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
            alice.hand(finish)
            bob.hand(Plain.giant)
            carol.hand(Plain.bear, Plain.ogre, Plain.elf)
            alice.casts(finish, target = "carol")
            resolveAll()
            assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
            carol.chooses(Plain.bear, Plain.elf)
            resolveAll()
            expect {
                carol.hand.names shouldBe listOf(Plain.ogre)
                carol.exile.names.toSet() shouldBe setOf(Plain.bear, Plain.elf)
                carol.life shouldBe 18
                bob.hand.names shouldBe listOf(Plain.giant)
                bob.life shouldBe 20
            }
        }
        scenario {
            alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
            alice.hand(finish)
            bob.hand(Plain.bear)
            alice.casts(finish, target = "bob")
            playOut(Plain.bear)
            expect {
                bob.exile.names shouldBe listOf(Plain.bear)
                bob.life shouldBe 18
            }
        }
    }

    // CR 602.5d: only in her main phase with the Stack empty, though the mana is there; the opponent chooses the card
    @Test
    fun exilingFromTheHandOnlyAsASorcery() = scenario(players = 3) {
        alice.battlefield(melter, barren, barren, "Island", "Island", "Island", "Island", "Island", "Island")
        carol.hand(Plain.bear, Plain.ogre)
        alice.activates(melter, target = "carol", paying = listOf(barren, "Island", "Island#1", "Island#2"))
        assertFalse(melter in activatable(), "the Stack isn't empty")
        resolveAll()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(Plain.ogre)
        resolveAll()
        expect {
            carol.exile.names shouldBe listOf(Plain.ogre)
            carol.hand.names shouldBe listOf(Plain.bear)
        }
        assertTrue(melter in activatable())
        advanceTo(TurnStep.BeginningOfCombat)
        assertFalse(melter in activatable())
    }
}
