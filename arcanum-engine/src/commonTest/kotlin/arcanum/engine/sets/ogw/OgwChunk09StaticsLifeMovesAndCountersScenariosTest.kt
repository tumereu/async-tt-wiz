package arcanum.engine.sets.ogw

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/*
 * OGW chunks 09 and 10, played: a land returned to be played again (CR 305.2), keywords and bonuses that come and go (CR 604.1), life and board
 * comparisons with one opponent (CR 603.4), a declined "instead" (CR 608.2c), a land that becomes a creature (CR 205.1b), a card taken from a hand
 * and untapping in every other player's untap step (CR 502.3).
 */
class OgwChunk09StaticsLifeMovesAndCountersScenariosTest {
    private val barren = OgwPlain.barren
    private val tessa = Cards.invent("Tessa and Brom, Wildkin", "{2}{R}{G}", "Legendary Creature — Elf Ally", """
        You may play an additional land on each of your turns.
        {R}{G}, Return a land you control to its owner's hand: Target creature gains trample until end of turn.
    """, "4/4")
    private val pup = Cards.invent("Thornmane Pup", "{1}{G}", "Creature — Beast",
        "This creature has trample as long as it has a +1/+1 counter on it.", "3/1")
    private val scytheblade = Cards.invent("Cliff Scytheblade", "{2}{W}", "Creature — Kor Soldier Ally",
        "This creature has first strike as long as it's attacking.", "3/1")
    private val selka = Cards.invent("Selka, Penitent of Dusk", "{W}{B}", "Legendary Creature — Kor Cleric", """
        Deathtouch
        {1}, Sacrifice another creature: You gain life equal to the sacrificed creature's toughness.
        {1}{W}{B}, Sacrifice another creature: Exile target nonland permanent. Activate only if you have at least 10 life more than your starting life total.
    """, "2/3")
    private val aurelith = Cards.invent("Aurelith, the Warden", "{4}{W}{W}", "Legendary Creature — Angel", """
        Flying
        When Aurelith enters, if an opponent has more life than you, you gain 5 life.
        When Aurelith enters, if an opponent controls more creatures than you, create a 3/3 white Angel creature token with flying.
    """, "5/5")
    private val vow = Cards.invent("Vow of the Canopy", "{G}", "Legendary Enchantment", """
        When Vow of the Canopy enters, look at the top three cards of your library. You may reveal a creature, land, or planeswalker card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
        You may spend mana as though it were mana of any color to cast planeswalker spells.
    """)
    private val memories = Cards.invent("Dredged Memories", "{1}{B}", "Instant",
        "Mill three cards, then you may return a creature card from your graveyard to your hand.")
    private val quartermaster = Cards.invent("Cliffhaven Quartermaster", "{1}{W}", "Creature — Kor Artificer Ally", """
        Equipped creatures you control get +1/+1.
        Whenever an equipped creature you control dies, draw a card.
    """, "2/2")
    private val blade = Cards.invent("Cliffhaven Blade", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+0.
        Equip {1}
    """)
    private val strider = Cards.invent("Strider of the Barrens", "{4}{C}", "Creature — Eldrazi", """
        Trample
        This creature gets +1/+1 for each land you control named Barrenfield.
    """, "4/4")
    private val pulse = Cards.invent("Pulse of the Rootlands", "{2}{G}", "Instant",
        "Return target creature or land card from a graveyard to its owner's hand. You gain 6 life.")
    private val breakers = Cards.invent("Churning Breakers", "{5}{U}{U}", "Sorcery",
        "Return up to two target creatures your opponents control to their owners' hands. Target player draws two cards.")
    private val dragUnder = Cards.invent("Drag Under Tide", "{2}{U}", "Instant",
        "Return target creature to its owner's hand. If that creature is attacking, you may put it on top of its owner's library instead.")
    private val shriek = Cards.invent("Reality Shriek", "{1}{C}", "Instant", """
        Choose one —
        • Exile target creature with power or toughness 1 or less.
        • Counter target sorcery spell.
        • Create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
    """)
    private val progenitor = Cards.invent("Tempest Progenitor", "{4}{U}", "Creature — Elemental", """
        Flying
        When this creature dies, you may put three +1/+1 counters on target land you control. If you do, that land becomes a 0/0 Elemental creature with haste that's still a land.
    """, "3/4")
    private val troll = Cards.invent("Reaping Troll", "{3}{G}", "Creature — Troll",
        "When this creature enters, you may sacrifice a creature or land. If you do, put two +1/+1 counters on this creature.", "2/3")
    private val oracle = Cards.invent("Mindsnarl Oracle", "{3}{C}", "Creature — Eldrazi", """
        When this creature enters, target opponent reveals their hand. You choose a nonland card from it and exile that card.
        When this creature leaves the battlefield, target opponent draws a card.
    """, "4/4")
    private val dawn = Cards.invent("Last Dawn Colossus", "{5}{C}", "Creature — Eldrazi", """
        Untap this creature during each other player's untap step.
        {T}: This creature deals 1 damage to any target.
        {C}, {T}: Target creature can't attack or block this turn.
        {C}{C}, {T}: Draw a card.
    """, "5/5")
    private val summoner = Cards.invent("Hollow Summoner", "{3}{B}", "Creature — Vampire Shaman",
        "{3}{B}, Exile a creature card from your graveyard: Create a tapped 2/2 black Zombie creature token.", "2/4")

    /** The names of the cards the open choice offers. */
    private fun Scenario.offered(): Set<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet()

    /** How many abilities of [name] Alice may activate now. */
    private fun Scenario.activatableOf(name: String): Int = activatable().count { it == name }

    // ---- Statics

    // CR 305.2, 305.2b: two land plays; the first land goes back as the cost and is played again as the second, then no third
    @Test
    fun aReturnedLandIsPlayedAgainAsTheAdditionalLand() = scenario {
        alice.battlefield(tessa, Plain.bear, "Mountain", "Forest")
        alice.hand("Plains", "Island")
        alice.plays("Plains")
        alice.activates(tessa, target = Plain.bear, choosing = listOf("Plains"))
        resolveAll()
        expect {
            Plain.bear hasKeyword Keyword.Trample
            alice.hand has "Plains"
            alice.battlefield lacks "Plains"
        }
        alice.plays("Plains")
        assertFailsWith<Throwable> { alice.plays("Island") }
        expect {
            alice.battlefield has "Plains"
            alice.hand.names shouldBe listOf("Island")
        }
    }

    // CR 604.1, 613.1f: trample comes with the +1/+1 counter
    @Test
    fun aCounterGivesThePupTrample() = scenario {
        alice.battlefield(pup, "Forest")
        alice.hand(Plain.growth)
        expect { pup lacksKeyword Keyword.Trample }
        alice.casts(Plain.growth, target = pup)
        resolveAll()
        expect {
            pup hasKeyword Keyword.Trample
            pup.power shouldBe 4
        }
    }

    // CR 508.1k, 702.7b, 511.3: first strike while attacking kills the blocker before it deals damage; gone when it isn't attacking any more
    @Test
    fun firstStrikeOnlyWhileAttacking() = scenario {
        alice.battlefield(scytheblade)
        bob.battlefield(Plain.ogre)
        expect { scytheblade lacksKeyword Keyword.FirstStrike }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scytheblade)
        expect { scytheblade hasKeyword Keyword.FirstStrike }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.ogre to scytheblade)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.graveyard has Plain.ogre
            scytheblade.zone shouldBe Zone.Battlefield
            scytheblade lacksKeyword Keyword.FirstStrike
        }
    }

    // CR 301.5, 603.10a: an unequipped creature dying draws nothing; an equipped one, looked at as it last was, draws
    @Test
    fun anEquippedCreatureDyingDrawsACard() = scenario {
        alice.battlefield(quartermaster, Plain.bear, Plain.ogre, blade, "Swamp", "Swamp")
        alice.hand(Plain.doom, Plain.doom)
        alice.library("Island", "Forest")
        attach(blade, Plain.bear)
        expect {
            Plain.bear.power shouldBe 4
            Plain.bear.toughness shouldBe 3
            Plain.ogre.power shouldBe 3
            quartermaster.power shouldBe 2
        }
        alice.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect { alice.library.size shouldBe 2 }
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Island")
            blade.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.10a: the creature with the ability itself, equipped, dies: it looks back at itself
    @Test
    fun theEquippedQuartermasterDyingDrawsForItself() = scenario {
        alice.battlefield(quartermaster, blade, "Swamp")
        alice.hand(Plain.doom)
        alice.library("Island", "Forest")
        attach(blade, quartermaster)
        expect {
            quartermaster.power shouldBe 4
            quartermaster.toughness shouldBe 3
        }
        alice.casts(Plain.doom, target = quartermaster)
        resolveAll()
        expect { alice.hand.names shouldBe listOf("Island") }
    }

    // CR 109.5: an opponent's creature wearing your Equipment is neither boosted by "creatures you control" nor drawn for
    @Test
    fun anOpponentsEquippedCreatureDoesNotCount() = scenario {
        alice.battlefield(quartermaster, blade, "Swamp")
        alice.hand(Plain.doom)
        alice.library("Island")
        bob.battlefield(Plain.ogre)
        attach(blade, Plain.ogre)
        expect {
            Plain.ogre.power shouldBe 4
            Plain.ogre.toughness shouldBe 3
        }
        alice.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect {
            bob.graveyard has Plain.ogre
            alice.hand.isEmpty()
        }
    }

    // CR 201.2, 604.1: only lands of that name its controller controls; one more as one is played
    @Test
    fun theStriderCountsOnlyItsControllersLandsOfThatName() = scenario {
        alice.battlefield(strider, barren, barren, "Swamp")
        alice.hand(barren)
        bob.battlefield(barren)
        expect {
            strider.power shouldBe 6
            strider.toughness shouldBe 6
        }
        alice.plays(barren)
        expect {
            strider.power shouldBe 7
            strider.toughness shouldBe 7
        }
    }

    // CR 502.3, three players: tapped on Alice's turn, untapped in Bob's untap step, tapped again on Bob's turn, untapped in Carol's
    @Test
    fun theColossusUntapsInEachOtherPlayersUntapStep() = scenario(players = 3) {
        alice.battlefield(dawn)
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        alice.activates(dawn, ability = 0, target = "bob")
        resolveAll()
        expect {
            dawn.tapped shouldBe true
            bob.life shouldBe 19
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { dawn.tapped shouldBe false }
        passPriority()
        passPriority()
        alice.activates(dawn, ability = 0, target = "carol")
        resolveAll()
        expect {
            dawn.tapped shouldBe true
            carol.life shouldBe 19
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { dawn.tapped shouldBe false }
    }

    // CR 107.4c: {C} takes colourless mana; CR 509.1b: that creature can't block, another can
    @Test
    fun colorlessManaStopsABlocker() = scenario {
        alice.battlefield(dawn, Plain.ogre, "Swamp")
        alice.hand(barren)
        bob.battlefield(Plain.bear, Plain.elf)
        assertEquals(1, activatableOf(dawn), "only the ability without {C}")
        alice.plays(barren)
        assertEquals(2, activatableOf(dawn), "{C}, but not {C}{C}")
        alice.activates(dawn, ability = 1, target = Plain.bear)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(Plain.bear to Plain.ogre) }
        bob.blocks(Plain.elf to Plain.ogre)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.graveyard.names shouldBe listOf(Plain.elf)
            bob.life shouldBe 20
        }
    }

    // ---- Life and comparisons

    // CR 602.5b, 608.2h: the life from the first ability (27 + a toughness of 4) reaches 10 more than the starting 20 for the second
    @Test
    fun theFirstAbilitysLifeAllowsTheSecond() = scenario {
        alice.battlefield(selka, Plain.wall, Plain.bear, "Plains", "Plains", "Plains", "Swamp")
        alice.life = 27
        bob.battlefield(Plain.golem)
        assertEquals(1, activatableOf(selka))
        alice.activates(selka, ability = 0, choosing = listOf(Plain.wall), paying = listOf("Plains"))
        resolveAll()
        expect { alice.life shouldBe 31 }
        assertEquals(2, activatableOf(selka))
        alice.activates(selka, ability = 1, target = Plain.golem, choosing = listOf(Plain.bear))
        resolveAll()
        expect {
            bob.exile.names shouldBe listOf(Plain.golem)
            alice.graveyard has Plain.wall
            alice.graveyard has Plain.bear
            selka.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.4, three players: Bob has more life, Carol more creatures: each "if" is about some one opponent
    @Test
    fun eachConditionLooksForOneOpponent() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(aurelith)
        alice.life = 15
        bob.life = 16
        carol.life = 5
        carol.battlefield(Plain.bear, Plain.elf)
        alice.casts(aurelith)
        playOut()
        expect {
            alice.life shouldBe 20
            "Angel Token".controller shouldBe alice.id
            "Angel Token".power shouldBe 3
            "Angel Token" hasKeyword Keyword.Flying
        }
        assertEquals(1, tokens("Angel Token").size)
    }

    // CR 603.4: as many creatures as Alice (the one entering counts) isn't more, and two opponents' creatures aren't added up
    @Test
    fun opponentsCreaturesAreNotAddedUp() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(aurelith)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.elf)
        alice.casts(aurelith)
        playOut()
        expect { alice.life shouldBe 20 }
        assertEquals(0, tokens("Angel Token").size)
    }

    // CR 603.4: checked again as it resolves: Alice has caught up by then, so nothing is gained
    @Test
    fun theLifeConditionIsCheckedAgainOnResolution() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(aurelith, Plain.heal)
        alice.life = 19
        alice.casts(aurelith)
        allPass()
        expect { stack.size shouldBe 1 }
        alice.casts(Plain.heal)
        resolveAll()
        expect {
            stack.isEmpty()
            alice.life shouldBe 21
        }
    }

    // ---- Libraries and graveyards

    // CR 701.20e, 401.4, 609.4b: only the planeswalker card may be taken; green mana then casts it, but not a white creature
    @Test
    fun theVowFindsAPlaneswalkerAndPaysForIt() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(vow, Plain.flyer)
        alice.library(Plain.study, Plain.walker, Plain.idol, "Swamp")
        alice.casts(vow)
        resolveAll()
        assertEquals(setOf<String?>(Plain.walker), offered())
        playOut(Plain.walker)
        expect {
            alice.hand has Plain.walker
            alice.library.names.first() shouldBe "Swamp"
            alice.library.size shouldBe 3
        }
        assertEquals(listOf<String?>(Plain.walker), castable())
        alice.casts(Plain.walker)
        resolveAll()
        expect { Plain.walker.zone shouldBe Zone.Battlefield }
    }

    // CR 701.17a, 608.2d: the creature cards just milled and the one there before, but no other card and none of an opponent's
    @Test
    fun theMemoriesReturnAnyCreatureCardOfYourGraveyard() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(memories)
        alice.graveyard(Plain.giant)
        alice.library(Plain.bear, "Island", Plain.elf, "Plains")
        bob.graveyard(Plain.ogre)
        alice.casts(memories)
        resolveAll()
        assertEquals(setOf<String?>(Plain.giant, Plain.bear, Plain.elf), offered())
        alice.chooses(Plain.giant)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(Plain.giant)
            alice.graveyard has Plain.bear
            alice.graveyard has Plain.elf
            alice.library.names shouldBe listOf("Plains")
        }
    }

    // CR 400.3, 115.1, three players: a card in any graveyard goes to its owner's hand; the caster gains the life
    @Test
    fun thePulseReturnsAnOpponentsLandToItsOwner() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(pulse)
        bob.graveyard("Island", Plain.study)
        carol.graveyard(Plain.elf)
        alice.casts(pulse)
        val options = decision<Decision.Targets>().options
        assertTrue(target("Island") in options, "a land card in an opponent's graveyard")
        assertTrue(target(Plain.elf) in options, "a creature card in an opponent's graveyard")
        assertFalse(target(Plain.study) in options, "a sorcery card")
        playOut("Island")
        expect {
            bob.hand.names shouldBe listOf("Island")
            alice.hand.isEmpty()
            alice.life shouldBe 26
            bob.life shouldBe 20
        }
    }

    // CR 602.2b, 118.3 (audit): the cost is paid from the payer's own graveyard: a creature card in an opponent's doesn't do
    @Test
    fun anOpponentsGraveyardDoesNotPayForTheZombie() = scenario {
        alice.battlefield(summoner, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(Plain.study)
        bob.graveyard(Plain.ogre)
        assertEquals(0, activatableOf(summoner))
        assertFailsWith<Throwable> { alice.activates(summoner) }
    }

    // CR 602.2b, 110.5b (audit), three players: only Alice's creature card is exiled; the token enters tapped
    @Test
    fun yourOwnCreatureCardPaysForATappedZombie() = scenario(players = 3) {
        alice.battlefield(summoner, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(Plain.study, Plain.bear)
        bob.graveyard(Plain.ogre)
        carol.graveyard(Plain.elf)
        alice.activates(summoner, choosing = listOf(Plain.bear))
        resolveAll()
        assertEquals(1, tokens("Zombie Token").size)
        expect {
            "Zombie Token".tapped shouldBe true
            alice.exile.names shouldBe listOf(Plain.bear)
            alice.graveyard.names shouldBe listOf(Plain.study)
            bob.graveyard.names shouldBe listOf(Plain.ogre)
            carol.graveyard.names shouldBe listOf(Plain.elf)
        }
    }

    // ---- Moves

    // CR 115.6, 400.3, three players: one creature of each opponent, never your own, and the player who draws
    @Test
    fun theBreakersReturnCreaturesOfTwoOpponents() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island", Plain.elf)
        alice.hand(breakers)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.ogre)
        alice.library("Forest", "Plains", "Swamp")
        alice.casts(breakers)
        assertFalse(target(Plain.elf) in decision<Decision.Targets>().options, "only opponents' creatures")
        playOut(Plain.bear, Plain.ogre, "alice")
        expect {
            bob.hand.names shouldBe listOf(Plain.bear)
            carol.hand.names shouldBe listOf(Plain.ogre)
            alice.hand.size shouldBe 2
            Plain.elf.zone shouldBe Zone.Battlefield
        }
    }

    // CR 115.6: with no creature chosen the player still draws
    @Test
    fun theBreakersWithoutACreatureStillDraw() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(breakers)
        bob.battlefield(Plain.bear)
        alice.library("Forest", "Plains", "Swamp")
        alice.casts(breakers)
        playOut("alice")
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 2
        }
    }

    /** Bob attacks Alice with an Ogre in his turn (his library is then one Elf), and Alice casts the spell on it. */
    private fun Scenario.dragUnderAnAttacker(may: Boolean) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(dragUnder)
        bob.battlefield(Plain.ogre)
        bob.library(Plain.bear, Plain.elf)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(Plain.ogre)
        bob.passes()
        alice.casts(dragUnder, target = Plain.ogre)
        playOut(may = may)
    }

    // CR 608.2c, 608.2d (audit): declining the library keeps the instruction it would have replaced: back to its owner's hand
    @Test
    fun decliningTheLibraryReturnsTheAttackerToItsOwnersHand() = scenario {
        dragUnderAnAttacker(may = false)
        expect {
            bob.battlefield lacks Plain.ogre
            bob.hand has Plain.ogre
            bob.library.names shouldBe listOf(Plain.elf)
        }
    }

    // CR 608.2c, 608.2d: the spell's controller may put the attacker on top of its owner's library, not into the hand
    @Test
    fun theAttackerGoesOnTopOfItsOwnersLibrary() = scenario {
        dragUnderAnAttacker(may = true)
        expect {
            bob.library.names shouldBe listOf(Plain.ogre, Plain.elf)
            bob.hand lacks Plain.ogre
            bob.battlefield lacks Plain.ogre
        }
    }

    // CR 608.2c: a creature that isn't attacking goes to the hand, and nothing is asked
    @Test
    fun aCreatureThatIsNotAttackingGoesToTheHand() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(dragUnder)
        bob.battlefield(Plain.ogre)
        bob.library(Plain.elf)
        alice.casts(dragUnder, target = Plain.ogre)
        resolveAll()
        assertTrue(pending == null, "no choice without an attack: $pending")
        expect {
            bob.hand.names shouldBe listOf(Plain.ogre)
            bob.library.names shouldBe listOf(Plain.elf)
        }
    }

    // CR 115.1, 208.1: either number is enough: a 1/4 and a 0/4 are legal targets, a 2/2 isn't
    @Test
    fun powerOrToughnessOneOrLessIsEnough() = scenario {
        alice.battlefield(barren, barren)
        alice.hand(shriek)
        bob.battlefield(Plain.turtle, Plain.wall, Plain.bear, pup)
        alice.casts(shriek, modes = listOf(0))
        val options = decision<Decision.Targets>().options
        assertEquals(listOf(true, true, true, false), listOf(Plain.turtle, Plain.wall, pup, Plain.bear).map { target(it) in options })
        playOut(pup)
        expect {
            bob.exile.names shouldBe listOf(pup)
            bob.battlefield has Plain.turtle
        }
    }

    // ---- Counters

    // CR 603.6c, 205.1b, 613.1d, 613.4b-c, 611.2a: a 0/0 with three +1/+1 counters, still an Island, and still so next turn
    @Test
    fun theLandBecomesAThreeThreeCreatureForGood() = scenario {
        alice.battlefield(progenitor, "Island", "Swamp")
        alice.hand(Plain.doom)
        alice.casts(Plain.doom, target = progenitor)
        playOut("Island")
        val land = card("Island")
        fun landIsACreature() = expect {
            val island = view()[land]!!.characteristics!!
            island.isType(CardType.Land) shouldBe true
            island.isType(CardType.Creature) shouldBe true
            island.hasSubtype(Subtype("Island")) shouldBe true
            island.hasSubtype(Subtype("Elemental")) shouldBe true
            "Island".counters(Plain.p1p1) shouldBe 3
            "Island".power shouldBe 3
            "Island".toughness shouldBe 3
            "Island" hasKeyword Keyword.Haste
        }
        landIsACreature()
        advanceTo(TurnStep.Upkeep, turn = 2)
        landIsACreature()
    }

    // CR 118.12: declined, no counters are put and the land stays only a land
    @Test
    fun decliningLeavesTheLandALand() = scenario {
        alice.battlefield(progenitor, "Island", "Swamp")
        alice.hand(Plain.doom)
        alice.casts(Plain.doom, target = progenitor)
        playOut("Island", may = false)
        expect {
            "Island".types shouldBe listOf(CardType.Land)
            "Island".counters(Plain.p1p1) shouldBe 0
        }
    }

    // CR 118.12, 701.21a: a land sacrificed gives the counters
    @Test
    fun theTrollGrowsForALand() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(troll)
        alice.casts(troll)
        playOut("Forest")
        expect {
            alice.graveyard.names shouldBe listOf("Forest")
            troll.power shouldBe 4
            troll.toughness shouldBe 5
        }
    }

    // CR 701.21a, 400.7: it may sacrifice itself; there is then nothing to put the counters on
    @Test
    fun theTrollMaySacrificeItself() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(troll)
        alice.casts(troll)
        playOut(troll)
        expect {
            alice.graveyard.names shouldBe listOf(troll)
            alice.battlefield.size shouldBe 4
        }
    }

    // ---- Hands

    // CR 701.20a, 701.13a, 603.6c, three players: Alice chooses a nonland card of Carol's; it stays exiled as the Oracle leaves, and then Bob draws
    @Test
    fun theOracleTakesACardForGoodAndAnotherOpponentDraws() = scenario(players = 3) {
        alice.battlefield(barren, barren, barren, barren, "Swamp")
        alice.hand(oracle, Plain.doom)
        bob.library("Island", "Forest")
        carol.hand(Plain.ogre, Plain.elf, "Mountain")
        carol.library("Island")
        alice.casts(oracle, paying = listOf(barren, barren, barren, barren))
        playOut("carol")
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        assertEquals(setOf<String?>(Plain.ogre, Plain.elf), offered())
        alice.chooses(Plain.ogre)
        resolveAll()
        expect { carol.exile.names shouldBe listOf(Plain.ogre) }
        alice.casts(Plain.doom, target = oracle)
        playOut("bob")
        expect {
            alice.graveyard has oracle
            bob.hand.names shouldBe listOf("Island")
            carol.exile.names shouldBe listOf(Plain.ogre)
            carol.hand.size shouldBe 2
        }
    }
}
