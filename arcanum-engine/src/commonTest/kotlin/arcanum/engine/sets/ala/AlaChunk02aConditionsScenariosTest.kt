package arcanum.engine.sets.ala

import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * ALA chunk 02a in play: the invented names carry the oracle text of Qasali Ambusher, Immortal Coil, Windwright Mage, Lich's Mirror, Prince of Thralls
 * and Sigil Blessing.
 */
class AlaChunk02aConditionsScenariosTest {
    private val ambusher = Cards.invent("Ivywall Ambusher", "{1}{G}{W}", "Creature — Cat Warrior", """
        Reach
        If a creature is attacking you and you control a Forest and a Plains, you may cast this creature without paying its mana cost and as though it had flash.
    """, "2/3")
    private val coil = Cards.invent("Coil of Waning Days", "{2}{B}{B}", "Artifact", """
        {T}, Exile two cards from your graveyard: Draw a card.
        If damage would be dealt to you, prevent that damage. Exile a card from your graveyard for each 1 damage prevented this way.
        When there are no cards in your graveyard, you lose the game.
    """)
    private val savant = Cards.invent("Galewright Savant", "{W}{U}{B}", "Artifact Creature — Human Wizard", """
        Lifelink (Damage dealt by this creature also causes you to gain that much life.)
        This creature has flying as long as an artifact card is in your graveyard.
    """, "2/2")
    private val mirror = Cards.invent("Mirror of Second Dawns", "{5}", "Artifact",
        "If you would lose the game, instead shuffle your hand, your graveyard, and all permanents you own into your library, then draw seven cards and your life total becomes 20.")
    private val archfiend = Cards.invent("Tithe Archfiend", "{4}{U}{B}{B}{R}", "Creature — Demon",
        "Whenever a permanent an opponent controls is put into a graveyard, put that card onto the battlefield under your control unless that opponent pays 3 life.", "7/7")
    private val crest = Cards.invent("Crest Benediction", "{G}{W}", "Instant",
        "Until end of turn, target creature you control gets +3/+3 and other creatures you control get +1/+1.")

    private val cub = Cards.invent("Ala02 Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val mauler = Cards.invent("Ala02 Mauler", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val harrier = Cards.invent("Ala02 Harrier", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    private val golem = Cards.invent("Ala02 Cudgel Golem", "{1}", "Artifact Creature — Golem", "", "1/1")
    private val trinket = Cards.invent("Ala02 Trinket", "{1}", "Artifact", "")
    private val thicket = Cards.invent("Ala02 Thicket", null, "Land — Forest Plains", "")
    private val spark = Cards.invent("Ala02 Spark", "{R}", "Instant", "Ala02 Spark deals 2 damage to any target.")
    private val truth = Cards.invent("Ala02 Searing Truth", "{R}", "Instant", "Damage can't be prevented this turn. Ala02 Searing Truth deals 3 damage to any target.")
    private val hex = Cards.invent("Ala02 Hex", "{B}", "Instant", "Destroy target permanent.")
    private val sweep = Cards.invent("Ala02 Sweep", "{B}", "Sorcery", "Destroy all creatures.")
    private val drain = Cards.invent("Ala02 Drain", "{B}", "Sorcery", "Target player loses 20 life.")
    private val venom = Cards.invent("Ala02 Venom", "{B}", "Sorcery", "Target player gets a poison counter.")
    private val insight = Cards.invent("Ala02 Insight", "{U}", "Sorcery", "Draw a card.")

    private fun Scenario.lost(player: ScenarioPlayer) = state.player(player.id).lost

    /** The others pass until [player] has priority. */
    private fun Scenario.untilPriority(player: ScenarioPlayer) {
        while (state.priority.holder != player.id) passPriority()
    }

    /** Answers the open "may pay" as [player], who has to be the one asked. */
    private fun Scenario.pays(player: ScenarioPlayer, yes: Boolean) {
        assertEquals(player.id, decision<Decision.May>().player)
        answer(Answer.YesNo(yes))
    }

    /** [thief] gains control of [name]. */
    private fun Scenario.stolenBy(thief: ScenarioPlayer, name: String) {
        effect(thief, Mechanic.ControlledBy(Players.You), on = listOf(name), duration = Duration.Indefinitely)
    }

    /** Bob attacks [defender] with [attackers] in turn 2, and has priority in the declare attackers step. */
    private fun Scenario.bobAttacks(defender: String, vararg attackers: String) {
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(*attackers, defender = defender)
    }

    // ---- Ivywall Ambusher

    // CR 118.9, 601.3c, 702.17b: attacked, she casts it for nothing with her lands tapped, and it blocks the flier
    @Test
    fun ambusherIsFreeWhileItsCasterIsAttackedAndBlocks() = scenario(players = 3) {
        alice.battlefield("Forest", "Plains", tapped = true)
        alice.hand(ambusher)
        bob.battlefield(harrier)
        bobAttacks("alice", harrier)
        untilPriority(alice)
        assertTrue(ambusher in castable())
        alice.casts(ambusher, way = alternativeOf(ambusher, null))
        resolveAll()
        expect { alice.battlefield has ambusher }
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(ambusher to harrier)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has harrier
            alice.battlefield has ambusher
            alice.life shouldBe 20
        }
    }

    // CR 506.3, 802.2: a creature attacking Carol isn't attacking Alice
    @Test
    fun ambusherIsntFreeWhileAnotherPlayerIsAttacked() = scenario(players = 3) {
        alice.battlefield("Forest", "Plains")
        alice.hand(ambusher)
        bob.battlefield(harrier)
        bobAttacks("carol", harrier)
        untilPriority(alice)
        assertFalse(ambusher in castable())
        assertFails { alice.casts(ambusher, way = alternativeOf(ambusher, null)) }
    }

    // CR 305.6: a Forest and a Plains, which may be one land with both types; a Forest alone isn't enough
    @Test
    fun ambusherNeedsAForestAndAPlains() {
        scenario {
            alice.battlefield("Forest", "Forest")
            alice.hand(ambusher)
            bob.battlefield(harrier)
            bobAttacks("alice", harrier)
            untilPriority(alice)
            assertFalse(ambusher in castable())
            assertFails { alice.casts(ambusher, way = alternativeOf(ambusher, null)) }
        }
        scenario {
            alice.battlefield(thicket)
            alice.hand(ambusher)
            bob.battlefield(harrier)
            bobAttacks("alice", harrier)
            untilPriority(alice)
            alice.casts(ambusher, way = alternativeOf(ambusher, null))
            resolveAll()
            expect { alice.battlefield has ambusher }
        }
    }

    // CR 601.3c, 302.1: only the free way has flash: for its mana cost it is a creature spell of the main phase
    @Test
    fun ambusherHasNoFlashForItsManaCost() = scenario {
        alice.battlefield("Forest", "Plains", "Plains")
        alice.hand(ambusher)
        bob.battlefield(harrier)
        bobAttacks("alice", harrier)
        untilPriority(alice)
        assertFails { alice.casts(ambusher) }
    }

    // ---- Coil of Waning Days

    // CR 615.5, 608.2d: the damage is prevented and Alice chooses as many cards as damage was prevented
    @Test
    fun coilPreventsDamageAndExilesThatManyCards() = scenario {
        alice.battlefield(coil)
        alice.graveyard(cub, golem, harrier, mauler)
        bob.battlefield("Mountain")
        bob.hand(spark)
        turn(number = 2, active = bob)
        bob.casts(spark, target = "alice")
        resolveAll()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(listOf<Any?>(alice.id, 2, 2, 4), listOf(asked.player, asked.min, asked.max, asked.options.size))
        alice.chooses(golem, mauler)
        resolveAll()
        expect {
            alice.life shouldBe 20
            alice.exile.names.toSet() shouldBe setOf(golem, mauler)
            alice.graveyard.names.toSet() shouldBe setOf(cub, harrier)
        }
        assertFalse(lost(alice))
    }

    // CR 510.2, 615.5: two attackers' damage is dealt at once: one choice, for all of it
    @Test
    fun coilAsksOnceForAllTheCombatDamage() = scenario(players = 3) {
        alice.battlefield(coil)
        alice.graveyard("Island", "Island", "Island", "Island", "Island", "Island", cub)
        bob.battlefield(mauler, harrier)
        bobAttacks("alice", mauler, harrier)
        var guard = 20
        while (pending !is Decision.ChooseObjects && guard-- > 0) if (state.priority.holder == null) declareNone() else passPriority()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(listOf<Any?>(6, 6), listOf(asked.min, asked.max))
        answer(Answer.Objects(asked.options.filter { it != card(cub) }))
        resolveAll()
        expect {
            alice.life shouldBe 20
            alice.graveyard.names shouldBe listOf(cub)
        }
        assertFalse(lost(alice))
    }

    // CR 609.3, 603.8, 104.3e, 800.4a: fewer cards than damage: all of them; then the state trigger makes her lose and the others play on
    @Test
    fun coilWithTooFewCardsLosesTheGame() = scenario(players = 3) {
        alice.battlefield(coil)
        alice.graveyard(cub)
        bob.battlefield("Mountain")
        bob.hand(spark)
        turn(number = 2, active = bob)
        bob.casts(spark, target = "alice")
        allPass()
        if (pending is Decision.ChooseObjects) alice.chooses(cub)
        expect {
            alice.exile has cub
            alice.life shouldBe 20
            stack.size shouldBe 1
        }
        assertFalse(lost(alice))
        allPass()
        assertTrue(lost(alice))
        assertFalse(lost(bob) || lost(carol))
    }

    // CR 603.8, 603.3, 405.5: the last two cards exiled as a cost: the trigger goes on the Stack above the ability and resolves first
    @Test
    fun coilPaidWithTheLastCardsLosesBeforeDrawing() = scenario(players = 3) {
        alice.battlefield(coil)
        alice.graveyard(cub, golem)
        alice.library("Island", "Island")
        alice.activates(coil, choosing = listOf(cub, golem))
        expect { stack.size shouldBe 2 }
        allPass()
        assertTrue(lost(alice))
    }

    // CR 603.8, 603.4: the condition isn't an "if": a card put into the graveyard afterwards doesn't stop the trigger
    @Test
    fun coilEnteringWithAnEmptyGraveyardLosesWhateverFillsItAfterwards() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(coil, spark)
        alice.castsWithoutCosts(coil)
        allPass()
        expect { alice.battlefield has coil; stack.size shouldBe 1 }
        alice.casts(spark, target = "bob")
        allPass()
        expect { alice.graveyard has spark; stack.size shouldBe 1 }
        assertFalse(lost(alice))
        allPass()
        assertTrue(lost(alice))
    }

    // CR 615.12: damage that can't be prevented is dealt, and nothing is exiled for it
    @Test
    fun coilExilesNothingForUnpreventableDamage() = scenario {
        alice.battlefield(coil)
        alice.graveyard(cub, golem, harrier, mauler)
        bob.battlefield("Mountain")
        bob.hand(truth)
        turn(number = 2, active = bob)
        bob.casts(truth, target = "alice")
        resolveAll()
        assertEquals(null, pending)
        expect {
            alice.life shouldBe 17
            alice.graveyard.size shouldBe 4
        }
    }

    // ---- Galewright Savant

    // CR 611.3a, 205.2b, 404.1: an artifact creature card in Alice's own graveyard, as long as it is there
    @Test
    fun savantFliesWhileAnArtifactCardIsInItsControllersGraveyard() = scenario {
        alice.battlefield(savant)
        alice.hand(golem)
        alice.graveyard(cub)
        bob.graveyard(trinket)
        expect { savant lacksKeyword Keyword.Flying.kind }
        move(golem, Zone.Graveyard)
        expect { savant hasKeyword Keyword.Flying.kind }
        move(golem, Zone.Exile)
        expect { savant lacksKeyword Keyword.Flying.kind }
    }

    // ---- Mirror of Second Dawns

    // CR 614.6, 108.3, 701.24a, 119.5: hand, graveyard and the permanents she owns, the Cub Bob controls too; Bob's Mauler she controls stays
    @Test
    fun mirrorShufflesInWhatItsControllerOwnsAndDrawsSeven() = scenario(players = 3) {
        alice.battlefield(mirror, "Swamp", cub)
        alice.hand(harrier)
        alice.graveyard(insight)
        alice.library(*Array(5) { "Island" })
        bob.battlefield("Swamp", mauler)
        bob.hand(drain)
        stolenBy(bob, cub)
        stolenBy(alice, mauler)
        turn(number = 2, active = bob)
        bob.casts(drain, target = "alice")
        resolveAll()
        assertFalse(lost(alice))
        expect {
            alice.life shouldBe 20
            alice.hand.size shouldBe 7
            alice.library.size shouldBe 3
            alice.graveyard.size shouldBe 0
            alice.battlefield.names shouldBe listOf(mauler)
            bob.battlefield.names shouldBe listOf("Swamp")
            bob.graveyard has drain
        }
    }

    // CR 108.3, 110.2: a Mirror Bob owns and Alice controls stays, and replaces her next loss too
    @Test
    fun mirrorOwnedByAnotherPlayerStaysAndWorksAgain() = scenario(players = 3) {
        alice.library(*Array(10) { "Island" })
        bob.battlefield(mirror, "Swamp", "Swamp")
        bob.hand(drain, drain)
        stolenBy(alice, mirror)
        turn(number = 2, active = bob)
        repeat(2) {
            bob.casts(drain, target = "alice")
            resolveAll()
            assertFalse(lost(alice))
            expect {
                alice.life shouldBe 20
                alice.hand.size shouldBe 7
                alice.library.size shouldBe 3
                alice.battlefield.names shouldBe listOf(mirror)
            }
        }
    }

    // CR 704.5c: the ten poison counters stay and the Mirror is in the library or hand: she loses at the next check
    @Test
    fun mirrorDoesntSaveAPlayerWithTenPoisonCounters() = scenario(players = 3) {
        alice.battlefield(mirror)
        alice.counters(arcanum.api.CounterKind.Poison, 9)
        alice.library(*Array(10) { "Island" })
        bob.battlefield("Swamp")
        bob.hand(venom)
        turn(number = 2, active = bob)
        bob.casts(venom, target = "alice")
        resolveAll()
        assertTrue(lost(alice))
        assertFalse(lost(bob) || lost(carol))
    }

    // CR 704.5b, 704.3, 121.4: losing for an empty library, her seven draws empty it again: that attempt came after this check, so the next one sees it
    @Test
    fun mirrorDrawingFromAnEmptyLibraryAgainLosesAtTheNextCheck() = scenario(players = 3) {
        alice.battlefield(mirror, "Island")
        alice.hand(insight)
        alice.casts(insight)
        resolveAll()
        assertTrue(lost(alice))
        assertFalse(lost(bob) || lost(carol))
    }

    // CR 704.5b: with seven cards to draw, the one attempt that was replaced isn't counted again
    @Test
    fun mirrorWithEnoughCardsSavesAPlayerFromAnEmptyLibrary() = scenario(players = 3) {
        alice.battlefield(mirror, "Island", "Island", "Island")
        alice.hand(insight)
        alice.graveyard(cub, golem)
        alice.casts(insight)
        resolveAll()
        assertFalse(lost(alice))
        expect {
            alice.hand.size shouldBe 7
            alice.library.size shouldBe 0
            alice.life shouldBe 20
        }
    }

    // ---- Tithe Archfiend

    // CR 118.12a, 119.3, 110.2a: Bob, whose permanents they were, is asked each time: unpaid, Alice gets the card; paid, it stays in his graveyard
    @Test
    fun archfiendTakesWhatItsControllerDoesntPayFor() = scenario(players = 3) {
        alice.battlefield(archfiend, "Swamp", "Swamp")
        alice.hand(hex, hex)
        bob.battlefield(cub, "Mountain")
        alice.casts(hex, target = cub)
        resolveAll()
        pays(bob, false)
        resolveAll()
        expect {
            alice.battlefield has cub
            cub.controller shouldBe alice.id
            bob.life shouldBe 20
        }
        alice.casts(hex, target = "Mountain")
        resolveAll()
        pays(bob, true)
        resolveAll()
        expect {
            bob.graveyard has "Mountain"
            bob.life shouldBe 17
            carol.life shouldBe 20
        }
    }

    // CR 119.4: with 2 life he can't pay 3
    @Test
    fun archfiendsTollCantBePaidWithTooLittleLife() = scenario {
        alice.battlefield(archfiend, "Swamp")
        alice.hand(hex)
        bob.battlefield(cub)
        bob.life = 2
        alice.casts(hex, target = cub)
        resolveAll()
        (pending as? Decision.May)?.let { d ->
            assertFalse(d.payable)
            answer(Answer.YesNo(false))
        }
        resolveAll()
        expect {
            alice.battlefield has cub
            bob.life shouldBe 2
        }
    }

    // CR 603.10a, 404.1: Carol controlled Bob's Cub as it died: she is asked, and the card comes from Bob's graveyard
    @Test
    fun archfiendAsksTheOpponentWhoControlledThePermanent() = scenario(players = 3) {
        alice.battlefield(archfiend, "Swamp")
        alice.hand(hex)
        bob.battlefield(cub)
        stolenBy(carol, cub)
        alice.casts(hex, target = cub)
        resolveAll()
        pays(carol, false)
        resolveAll()
        expect {
            alice.battlefield has cub
            bob.graveyard.size shouldBe 0
        }
    }

    // CR 603.10a, 603.2c: the Archfiend dies with two of Bob's creatures and sees both; each has its own payment; Alice's own creature doesn't count
    @Test
    fun archfiendSeesWhatDiesWithIt() = scenario(players = 3) {
        alice.battlefield(archfiend, mauler, "Swamp")
        alice.hand(sweep)
        bob.battlefield(cub, golem)
        alice.casts(sweep)
        resolveAll()
        pays(bob, true)
        resolveAll()
        pays(bob, false)
        resolveAll()
        assertEquals(null, pending)
        expect {
            bob.life shouldBe 17
            bob.graveyard.size shouldBe 1
            alice.battlefield.size shouldBe 2
            alice.graveyard.names.toSet() shouldBe setOf(archfiend, mauler, sweep)
        }
    }

    // ---- Crest Benediction

    // CR 611.2c, 613.4c, 514.2: the target gets +3/+3 only, her other creatures +1/+1, a later one nothing, until end of turn
    @Test
    fun crestPumpsTheTargetAndTheOthers() = scenario(players = 3) {
        alice.battlefield(cub, golem, "Forest", "Plains")
        alice.hand(crest, harrier)
        bob.battlefield(mauler)
        for (p in listOf(alice, bob, carol)) p.library("Island", "Island")
        alice.casts(crest, target = cub)
        resolveAll()
        alice.castsWithoutCosts(harrier)
        resolveAll()
        expect {
            cub.power shouldBe 5
            cub.toughness shouldBe 5
            golem.power shouldBe 2
            golem.toughness shouldBe 2
            mauler.power shouldBe 4
            harrier.power shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            cub.power shouldBe 2
            golem.power shouldBe 1
        }
    }

    // CR 608.2b: its only target gone, none of it happens
    @Test
    fun crestWithoutItsTargetDoesNothing() = scenario {
        alice.battlefield(cub, golem, "Forest", "Plains")
        alice.hand(crest)
        bob.battlefield("Swamp")
        bob.hand(hex)
        alice.casts(crest, target = cub)
        alice.passes()
        bob.casts(hex, target = cub)
        resolveAll()
        expect {
            alice.graveyard has crest
            golem.power shouldBe 1
        }
    }
}
