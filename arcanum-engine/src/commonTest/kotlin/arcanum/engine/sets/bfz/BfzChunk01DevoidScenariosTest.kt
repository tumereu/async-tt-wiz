package arcanum.engine.sets.bfz

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/*
 * BFZ chunk 01: Eldrazi Processors, which put cards opponents own from exile into their graveyards as a cost (CR 118.12, 404.1), also ones face
 * down there (CR 406.4), and other devoid cards (CR 702.114).
 */
class BfzChunk01DevoidScenariosTest {
    private val trawler = Cards.invent("Husk Trawler", "{3}{U}", "Creature — Eldrazi Processor", """
        Devoid (This card has no color.)
        {2}{U}, Put a card an opponent owns from exile into that player's graveyard: Tap target creature.
    """, "3/3")
    private val larder = Cards.invent("Larder of Minds", "{U}{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Deathtouch
        Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
        {3}{U}{B}: Draw a card. Each opponent exiles the top card of their library.
    """, "1/1")
    private val grasp = Cards.invent("Grasp of the Barrens", "{4}{B}{B}", "Instant", """
        Devoid (This card has no color.)
        Exile target creature and target land.
    """)
    private val rasper = Cards.invent("Thought Rasper", "{3}{B}", "Creature — Eldrazi Processor", """
        Devoid (This card has no color.)
        When this creature enters, you may put a card an opponent owns from exile into that player's graveyard. If you do, each opponent discards a card.
    """, "3/3")
    private val assault = Cards.invent("Rendering Assault", "{1}{R}", "Sorcery", """
        Devoid (This card has no color.)
        As an additional cost to cast this spell, put a card an opponent owns from exile into that player's graveyard.
        Rendering Assault deals 5 damage to target creature.
    """)
    private val barbs = Cards.invent("Writhing Barbs", "{5}{R}{R}", "Sorcery", """
        Devoid (This card has no color.)
        Writhing Barbs deals 2 damage to target creature, 3 damage to another target creature, and 4 damage to a third target creature. If a creature dealt damage this way would die this turn, exile it instead.
    """)
    private val pluck = Cards.invent("Pluck the Notion", "{1}{B}", "Sorcery", """
        Devoid (This card has no color.)
        Target player reveals their hand. You choose a card from it with mana value 3 or greater and exile that card.
    """)
    private val envoy = Cards.invent("Envoy of Denial", "{2}{U}{B}", "Creature — Eldrazi Processor", """
        Devoid (This card has no color.)
        Flash
        Flying
        When this creature enters, you may put two cards your opponents own from exile into their owners' graveyards. If you do, counter target spell.
    """, "2/3")
    private val belligerence = Cards.invent("Warped Belligerence", "{2}{G}", "Instant", """
        Devoid (This card has no color.)
        Target creature you control fights target creature an opponent controls. If the creature an opponent controls would die this turn, exile it instead.
    """)
    private val despot = Cards.invent("Salvo Despot", "{4}{R}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        {2}{R}, Sacrifice another colorless creature: This creature deals damage equal to the sacrificed creature's power to any target.
    """, "5/3")
    private val ban = Cards.invent("Barrens Prohibition", "{2}{B}{B}", "Enchantment",
        "If a card would be put into an opponent's graveyard from anywhere, exile it instead.")
    private val raid = Cards.invent("Barrens Raid", "{U}", "Sorcery",
        "Exile the top two cards of target opponent's library face down. You may look at and play those cards for as long as they remain exiled.")

    private fun Scenario.offered(): List<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }
    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })

    // ---- Processing as a cost of an ability or a spell

    // CR 602.2b, 404.1: any opponent's card, never the payer's own; it goes to its owner's graveyard as the cost is paid, before the ability resolves
    @Test
    fun anyOpponentsExiledCardPaysTheCost() = scenario(players = 3) {
        alice.battlefield(trawler)
        alice.lands("Island", 3)
        alice.exile(Plain.elf)
        bob.battlefield(Plain.giant)
        bob.exile(Plain.ogre)
        carol.exile(Plain.idol)
        alice.activates(trawler, target = Plain.giant)
        expect { offered().toSet() shouldBe setOf(Plain.ogre, Plain.idol) }
        alice.chooses(Plain.idol)
        playOut()
        expect {
            carol.graveyard.names shouldBe listOf(Plain.idol)
            bob.exile.names shouldBe listOf(Plain.ogre)
            alice.exile.names shouldBe listOf(Plain.elf)
            Plain.giant.tapped shouldBe true
        }
    }

    // CR 118.3: with no opponent's card in exile, the payer's own there doesn't pay
    @Test
    fun ownExiledCardCantPay() {
        fun offered(opponents: Boolean) = mutableListOf<Boolean>().also { seen ->
            scenario {
                alice.battlefield(trawler, "Mountain", "Mountain")
                alice.lands("Island", 3)
                alice.hand(assault)
                alice.exile(Plain.elf)
                bob.battlefield(Plain.giant)
                if (opponents) bob.exile(Plain.ogre)
                seen += trawler in activatable()
                seen += assault in castable()
            }
        }
        assertEquals(listOf(true, true), offered(opponents = true))
        assertEquals(listOf(false, false), offered(opponents = false))
    }

    // CR 601.2h, 118.8: paid as the spell is cast
    @Test
    fun additionalCostIsPaidAsTheSpellIsCast() = scenario {
        alice.lands("Mountain", 2)
        alice.hand(assault)
        bob.battlefield(Plain.giant)
        bob.exile(Plain.ogre)
        alice.casts(assault, target = Plain.giant)
        playOutPayment()
        expect {
            stack.names shouldBe listOf(assault)
            bob.graveyard.names shouldBe listOf(Plain.ogre)
        }
        resolveAll()
        expect { Plain.giant.zone shouldBe Zone.Graveyard }
    }

    private fun Scenario.playOutPayment() {
        while (pending != null) when (val d = decision<Decision>()) {
            is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
            is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(d.min)))
            else -> error("Unexpected $d")
        }
    }

    // ---- "You may put ... If you do" (CR 118.12)

    // CR 118.12, 101.4: done, each opponent discards; declined, or with no such card in exile, nobody does
    @Test
    fun eachOpponentDiscardsOnlyWhenACardWasPut() = listOf(true to true, true to false, false to true).forEach { (card, yes) ->
        scenario(players = 3) {
            alice.lands("Swamp", 4)
            alice.hand(rasper, Plain.elf)
            alice.exile(Plain.idol)
            bob.hand(Plain.bear)
            carol.hand(Plain.turtle)
            if (card) carol.exile(Plain.ogre)
            alice.casts(rasper)
            playOut(Plain.ogre, may = yes)
            val done = card && yes
            expect {
                stack.isEmpty()
                bob.graveyard.names shouldBe (if (done) listOf(Plain.bear) else emptyList())
                carol.graveyard.names.toSet() shouldBe (if (done) setOf(Plain.ogre, Plain.turtle) else emptySet())
                alice.hand.names shouldBe listOf(Plain.elf)
                alice.exile.names shouldBe listOf(Plain.idol)
            }
        }
    }

    // CR 118.11, 118.12, 614.6: a replacement effect that exiles the card instead changes what happens, not that the cost was paid
    @Test
    fun aCardExiledInsteadStillPays() = scenario {
        alice.battlefield(ban)
        alice.lands("Swamp", 4)
        alice.hand(rasper)
        bob.hand(Plain.bear)
        bob.exile(Plain.ogre)
        alice.casts(rasper)
        playOut(Plain.ogre)
        expect {
            bob.hand.isEmpty()
            bob.graveyard.isEmpty()
            bob.exile.names.toSet() shouldBe setOf(Plain.ogre, Plain.bear)
        }
    }

    // CR 118.12, 701.6a: the two cards may be different opponents'; one alone isn't enough (CR 118.3)
    @Test
    fun twoCardsOfDifferentOpponentsCounterTheSpell() = listOf(true, false).forEach { both ->
        scenario(players = 3) {
            turn(number = 2, active = bob)
            alice.lands("Island", 2)
            alice.lands("Swamp", 2)
            alice.hand(envoy)
            bob.lands("Forest", 2)
            bob.hand(Plain.bear)
            bob.exile(Plain.ogre)
            if (both) carol.exile(Plain.idol)
            bob.casts(Plain.bear)
            while (state.priority.holder != alice.id) passPriority()
            alice.casts(envoy)
            allPass()
            playOut(Plain.bear, Plain.ogre, Plain.idol)
            expect {
                Plain.bear.zone shouldBe (if (both) Zone.Graveyard else Zone.Battlefield)
                Plain.ogre.zone shouldBe (if (both) Zone.Graveyard else Zone.Exile)
                carol.graveyard.names shouldBe (if (both) listOf(Plain.idol) else emptyList())
            }
        }
    }

    // ---- Cards face down in exile (CR 406.3, 406.4)

    // CR 406.4: who may look at them chooses the very card; nothing is random
    @Test
    fun aPlayerWhoMayLookChoosesTheFaceDownCard() = scenario(players = 3) {
        random({ _: RandomKind -> error("Nothing is random here") })
        alice.battlefield(trawler)
        alice.lands("Island", 4)
        alice.hand(raid)
        bob.library(Plain.ogre, Plain.idol)
        bob.battlefield(Plain.giant)
        alice.casts(raid, target = "bob")
        resolveAll()
        alice.activates(trawler, target = Plain.giant, choosing = listOf(Plain.idol))
        playOut()
        expect {
            bob.graveyard.names shouldBe listOf(Plain.idol)
            Plain.ogre.zone shouldBe Zone.Exile
        }
    }

    // CR 406.4: who may not look chooses a pile, the cards exiled together, and the card is picked at random from it: for a cost of an ability
    // as for one paid while something resolves
    @Test
    fun anotherPlayerGetsARandomCardOfThePile() = listOf(true, false).forEach { ability ->
        scenario(players = 3) {
            val asked = mutableListOf<Set<String?>>()
            random({ kind: RandomKind ->
                asked += (kind as RandomKind.Objects).among.map { nameOf(state.objOrThrow(it)) }.toSet()
                Answer.RandomObjects(listOf(card(Plain.elf)))
            })
            alice.lands("Island", 2)
            alice.hand(raid, raid)
            bob.library(Plain.ogre, Plain.idol, Plain.elf, Plain.turtle, "Mountain", "Mountain")
            bob.hand(Plain.shock)
            alice.battlefield(Plain.giant)
            carol.battlefield(trawler)
            carol.lands("Island", 3)
            carol.lands("Swamp", 4)
            carol.library(*Array(3) { "Swamp" })
            carol.hand(rasper)
            repeat(2) {
                alice.casts(raid, target = "bob")
                resolveAll()
            }
            if (ability) {
                while (state.priority.holder != carol.id) passPriority()
                carol.activates(trawler, target = Plain.giant, choosing = listOf(Plain.turtle))
                playOut()
            } else {
                advanceTo(arcanum.api.TurnStep.PrecombatMain, turn = 3)
                carol.casts(rasper)
                playOut(Plain.turtle, Plain.shock)
            }
            assertEquals(listOf(setOf<String?>(Plain.elf, Plain.turtle)), asked)
            expect {
                Plain.elf.zone shouldBe Zone.Graveyard
                listOf(Plain.ogre, Plain.idol, Plain.turtle).map { it.zone }.toSet() shouldBe setOf(Zone.Exile)
            }
        }
    }

    // ---- Exiling

    // CR 702.115a, 701.13a: ingest exiles the damaged player's top card, the ability every opponent's; the drone's own player only draws
    @Test
    fun ingestAndEachOpponentsTopCard() = scenario(players = 3) {
        alice.battlefield(larder)
        alice.lands("Island", 3)
        alice.lands("Swamp", 2)
        alice.library("Island", "Swamp")
        bob.library(Plain.ogre, Plain.bear)
        carol.library(Plain.idol, Plain.turtle)
        alice.activates(larder)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Island")
            alice.exile.isEmpty()
            bob.exile.names shouldBe listOf(Plain.ogre)
            carol.exile.names shouldBe listOf(Plain.idol)
        }
        advanceTo(arcanum.api.TurnStep.DeclareAttackers)
        alice.attacks(larder, defender = "carol")
        advanceTo(arcanum.api.TurnStep.EndOfCombat)
        expect {
            carol.exile.names shouldBe listOf(Plain.idol, Plain.turtle)
            bob.exile.names shouldBe listOf(Plain.ogre)
        }
    }

    // CR 608.2b: with one target gone, the other is still exiled
    @Test
    fun theLandIsExiledWithoutTheCreature() = listOf(true, false).forEach { killed ->
        scenario {
            alice.lands("Swamp", 6)
            alice.hand(grasp)
            bob.battlefield(Plain.bear, "Mountain")
            bob.hand(Plain.shock)
            alice.casts(grasp, targets = listOf(Plain.bear, "Mountain"))
            alice.passes()
            if (killed) {
                bob.casts(Plain.shock, target = Plain.bear, paying = listOf("Mountain"))
                resolve()
            }
            resolveAll()
            expect {
                "Mountain".zone shouldBe Zone.Exile
                Plain.bear.zone shouldBe (if (killed) Zone.Graveyard else Zone.Exile)
            }
        }
    }

    // CR 701.20a, 202.3: only a card with mana value 3 or greater; with none, nothing is exiled
    @Test
    fun theChosenCardHasManaValueThreeOrMore() {
        scenario {
            alice.lands("Swamp", 2)
            alice.hand(pluck)
            bob.hand(Plain.bear, Plain.ogre, Plain.giant)
            alice.casts(pluck, target = "bob")
            resolve()
            expect { offered().toSet() shouldBe setOf(Plain.ogre, Plain.giant) }
            alice.chooses(Plain.giant)
            expect {
                bob.exile.names shouldBe listOf(Plain.giant)
                bob.hand.names.toSet() shouldBe setOf(Plain.bear, Plain.ogre)
            }
        }
        scenario {
            alice.lands("Swamp", 2)
            alice.hand(pluck)
            bob.hand(Plain.bear)
            alice.casts(pluck, target = "bob")
            resolveAll()
            expect {
                bob.exile.isEmpty()
                bob.hand.names shouldBe listOf(Plain.bear)
            }
        }
    }

    // ---- Damage and dying (CR 608.2f, 614.1a)

    // CR 601.2c, 115.3, 608.2f: 2, 3 and 4 damage in the order the targets were chosen; one that dies later this turn is exiled too, one not
    // dealt this damage isn't
    @Test
    fun threeTargetsDealtDamageAreExiledIfTheyDie() = scenario {
        alice.lands("Mountain", 9)
        alice.hand(barbs, Plain.shock, Plain.shock)
        bob.battlefield(Plain.bear, Plain.ogre, Plain.giant, Plain.flyer)
        alice.casts(barbs, targets = listOf(Plain.bear, Plain.ogre, Plain.giant))
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Exile
            Plain.ogre.zone shouldBe Zone.Exile
            Plain.giant.view.obj?.damage shouldBe 4
        }
        alice.casts(Plain.shock, target = Plain.giant)
        resolveAll()
        alice.casts(Plain.shock, target = Plain.flyer)
        resolveAll()
        expect {
            Plain.giant.zone shouldBe Zone.Exile
            Plain.flyer.zone shouldBe Zone.Graveyard
        }
    }

    // CR 601.2c, 115.3: three different creatures are needed
    @Test
    fun twoCreaturesAreTooFew() = scenario {
        alice.lands("Mountain", 7)
        alice.hand(barbs)
        bob.battlefield(Plain.bear, Plain.ogre)
        assertFalse(barbs in castable())
    }

    // CR 701.14a, 614.1a: both die; only the opponent's creature is exiled
    @Test
    fun onlyTheOpponentsCreatureIsExiled() = scenario {
        alice.battlefield(Plain.golem)
        alice.lands("Forest", 3)
        alice.hand(belligerence)
        bob.battlefield(Plain.ogre)
        alice.casts(belligerence, targets = listOf(Plain.golem, Plain.ogre))
        resolveAll()
        expect {
            Plain.golem.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Exile
        }
    }

    // CR 105.2c, 702.114a, 608.2h: another devoid creature is colourless and can be sacrificed, a green one or the source can't
    @Test
    fun onlyAnotherColorlessCreatureIsSacrificed() = scenario {
        alice.battlefield(despot, trawler, Plain.bear, Plain.golem)
        alice.lands("Mountain", 3)
        alice.activates(despot, target = "bob")
        expect { offered().toSet() shouldBe setOf(trawler, Plain.golem) }
        assertFails { alice.chooses(Plain.bear) }
        alice.chooses(trawler)
        playOut()
        expect {
            bob.life shouldBe 17
            trawler.zone shouldBe Zone.Graveyard
        }
        assertTrue(Plain.golem in alice.battlefield.names)
    }
}
