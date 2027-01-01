package arcanum.engine.sets.bng

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Outcome
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.BngPlain.bear
import arcanum.engine.sets.bng.BngPlain.goblin
import arcanum.engine.sets.bng.BngPlain.golem
import arcanum.engine.sets.bng.BngPlain.hawk
import arcanum.engine.sets.bng.BngPlain.jolt
import arcanum.engine.sets.bng.BngPlain.ogre
import arcanum.engine.sets.bng.BngPlain.ox
import arcanum.engine.sets.bng.BngPlain.rat
import arcanum.engine.sets.bng.BngPlain.slay
import arcanum.engine.sets.bng.BngPlain.wolf
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.soi.offeredNumbers
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/** Born of the Gods chunk 05c in play: creatures of one name shrunk together, damage when the creature dies this turn, X creatures for X creature cards,
 * a prevention shield that deals back what it prevents, and three piles of which one is sacrificed at random. */
class BngChunk05cPreventionAndPilesScenariosTest {
    private val blight = Cards.invent("Withering Kinship", "{B}{B}", "Instant",
        "Target creature and all other creatures with the same name as that creature get -3/-3 until end of turn.")
    private val veins = Cards.invent("Boiling Veins", "{R}{R}", "Instant",
        "Boiling Veins deals 2 damage to target creature. When that creature dies this turn, Boiling Veins deals 3 damage to the creature's controller.")
    private val marshal = Cards.invent("Marshal of Lost Bones", "{4}{B}{B}", "Creature — Skeleton Warrior", """
        {3}{B}{B}, {T}, Sacrifice X other creatures: Return X target creature cards from your graveyard to the battlefield.
        {5}{B}{B}: Put this card from your graveyard on top of your library.
    """, "4/4")
    private val reward = Cards.invent("Zealot's Recompense", "{1}{W}", "Instant",
        "Prevent the next X damage that would be dealt to target creature this turn, where X is your devotion to white. If damage is prevented this way, " +
            "Zealot's Recompense deals that much damage to any target. (Each {W} in the mana costs of permanents you control counts toward your devotion to white.)")
    private val caprice = Cards.invent("Caprice of the Spinners", "{5}{R}", "Sorcery",
        "Starting with you, each player separates all permanents they control into three piles. Then each player chooses one of their piles at random " +
            "and sacrifices those permanents. (Piles can be empty.)")

    private val pilgrims = Cards.invent("Polisward Pilgrims", "{W}{W}{W}", "Creature — Human Cleric", "", "0/6")
    private val certainty = Cards.invent("Polisward Certainty", "{R}", "Instant", "Damage can't be prevented this turn.")
    private val hush = Cards.invent("Polisward Hush", "{W}", "Instant", "Prevent all damage that would be dealt to creatures this turn.")
    private val banish = Cards.invent("Polisward Banishing", "{W}", "Instant", "Exile target creature.")
    private val tithe = Cards.invent("Polisward Tithe", "{2}", "Artifact", "Whenever an opponent loses life, you gain that much life.")
    private val bell = Cards.invent("Polisward Dirge Bell", "{2}", "Artifact", "Whenever one or more creatures die, you gain 1 life.")

    private fun Scenario.powerOf(player: ScenarioPlayer, name: String): Int? =
        view()[state.battlefield.first { state.obj(it)!!.owner == player.id && nameOf(state.obj(it)!!) == name }]!!.characteristics!!.power

    private fun Scenario.count(name: String): Int = state.battlefield.count { nameOf(state.obj(it)!!) == name }

    /** Casts [spell] and resolves everything; its choices are made with [targets] only. */
    private fun Scenario.play(player: ScenarioPlayer, spell: String, vararg targets: String) {
        player.castsWithoutCosts(spell, targets = targets.toList())
        playOut()
    }

    private fun Scenario.damageOn(name: String): Int = state.obj(card(name))!!.damage

    /** What is left of each prevention shield with an amount. */
    private fun Scenario.shields(): List<Int> = state.effects.values.mapNotNull { it.amountLeft }

    // ---- Withering Kinship (Bile Blight)

    // CR 201.2a, 704.5f: every player's creatures of that name, and no other creature
    @Test
    fun kinshipKillsEveryCreatureOfTheName() = scenario(players = 3) {
        alice.battlefield(bear)
        bob.battlefield(bear, golem)
        carol.battlefield(bear, ogre)
        alice.hand(blight)
        play(alice, blight, bear)
        expect {
            count(bear) shouldBe 0
            golem.toughness shouldBe 3
            ogre.toughness shouldBe 4
        }
    }

    // CR 611.2c: the creatures are those on the battlefield as the spell resolves, not one that enters later this turn
    @Test
    fun kinshipLeavesALaterCreatureOfTheNameAlone() = scenario(players = 3) {
        alice.hand(blight, ogre)
        bob.battlefield(ogre)
        carol.battlefield(ogre)
        play(alice, blight, ogre)
        play(alice, ogre)
        assertEquals(1, powerOf(bob, ogre))
        assertEquals(1, powerOf(carol, ogre))
        assertEquals(4, powerOf(alice, ogre))
    }

    // CR 201.2a, 708.2a: a face-down creature has no name, so only the target itself gets -3/-3, not another face-down one
    @Test
    fun kinshipOnANamelessCreatureIsForThatOneOnly() = scenario {
        bob.battlefield(golem, faceDown = true)
        alice.battlefield(ogre, faceDown = true)
        alice.hand(blight)
        play(alice, blight, golem)
        expect {
            golem.zone shouldBe Zone.Graveyard
            ogre.zone shouldBe Zone.Battlefield
            ogre.toughness shouldBe 2
        }
    }

    // ---- Boiling Veins (Searing Blood)

    // CR 603.10a, 608.2h: the player who last controlled the creature, not its owner
    @Test
    fun veinsBurnTheLastControllerNotTheOwner() = scenario(players = 3) {
        carol.battlefield(bear)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(bear), duration = Duration.Indefinitely)
        alice.hand(veins)
        play(alice, veins, bear)
        expect {
            carol.graveyard has bear
            alice.life shouldBe 20
            bob.life shouldBe 17
            carol.life shouldBe 20
        }
    }

    // CR 603.7c: it survives the 2 damage and dies later this turn of something else
    @Test
    fun veinsWaitForTheCreatureToDie() = scenario {
        bob.battlefield(ogre)
        alice.hand(veins, slay)
        play(alice, veins, ogre)
        expect { bob.life shouldBe 20 }
        play(alice, slay, ogre)
        expect { bob.life shouldBe 17 }
    }

    // CR 700.4: exiled, it didn't die; CR 514.2, 603.7c: dying next turn is too late
    @Test
    fun veinsDoNothingWhenItIsExiledOrDiesNextTurn() {
        scenario {
            bob.battlefield(ogre)
            alice.hand(veins, banish)
            play(alice, veins, ogre)
            play(alice, banish, ogre)
            expect { bob.life shouldBe 20 }
        }
        scenario {
            libraries()
            bob.battlefield(ogre)
            alice.hand(veins, slay)
            play(alice, veins, ogre)
            advanceTo(TurnStep.Upkeep, turn = 2)
            play(alice, slay, ogre)
            expect {
                ogre.zone shouldBe Zone.Graveyard
                bob.life shouldBe 20
            }
        }
    }

    // ---- Marshal of Lost Bones (Champion of Stray Souls)

    private fun swamps(count: Int): Array<String> = Array(count) { "Swamp" }

    // CR 107.3a, 601.2b, 602.2b: X = 2 other creatures sacrificed, two creature cards returned
    @Test
    fun marshalTradesTwoCreaturesForTwoCards() = scenario {
        alice.battlefield(marshal, ox, goblin, *swamps(5))
        alice.graveyard(ogre, golem, bear)
        alice.activates(marshal, x = 2, targets = listOf(ogre, golem), choosing = listOf(ox, goblin))
        playOut()
        expect {
            alice.battlefield has ogre
            alice.battlefield has golem
            alice.graveyard has ox
            alice.graveyard has goblin
            alice.graveyard has bear
            marshal.tapped shouldBe true
        }
    }

    // CR 601.2c, h, 602.2b: the targets are chosen before the costs are paid, so a creature sacrificed for them isn't one yet
    @Test
    fun marshalCantReturnWhatItSacrifices() = scenario {
        alice.battlefield(marshal, ox, *swamps(5))
        alice.graveyard(ogre, golem)
        assertFails { alice.activates(marshal, x = 1, targets = listOf(ox), choosing = listOf(ox)) }
    }

    // CR 601.2c, 601.2h, 118.3: X is at most the other creatures it can sacrifice, and the creature cards it can target
    @Test
    fun marshalsXIsBoundedByBothSides() {
        scenario {
            alice.battlefield(marshal, ox, *swamps(5))
            alice.graveyard(ogre, golem, bear)
            alice.activates(marshal)
            assertEquals(listOf(0, 1), offeredNumbers())
        }
        scenario {
            alice.battlefield(marshal, ox, goblin, *swamps(5))
            alice.graveyard(ogre, "Swamp")
            alice.activates(marshal)
            assertEquals(listOf(0, 1), offeredNumbers())
        }
    }

    // CR 113.6m: activated in the graveyard
    @Test
    fun marshalReturnsToTheTopOfTheLibrary() = scenario {
        alice.battlefield(*swamps(7))
        alice.library("Plains")
        alice.graveyard(marshal)
        alice.activates(marshal, ability = 1)
        playOut()
        expect { alice.library.names shouldBe listOf(marshal, "Plains") }
    }

    // ---- Zealot's Recompense (Acolyte's Reward)

    // CR 615.7, 615.5: a shield of 3 against 2 damage twice: 2, then 1 prevented and dealt to Carol, at once and without the Stack; CR 608.2h: X is
    // the devotion as the spell resolved, whatever white permanent comes later
    @Test
    fun recompenseDealsWhatItPreventsUntilItIsUsedUp() = scenario(players = 3) {
        alice.battlefield(pilgrims)
        alice.hand(reward, hawk)
        bob.hand(jolt, jolt)
        play(alice, reward, pilgrims, "carol")
        assertEquals(listOf(3), shields())
        play(bob, jolt, pilgrims)
        assertEquals(listOf(1), shields())
        assertEquals(0, damageOn(pilgrims))
        expect { carol.life shouldBe 18 }
        play(alice, hawk)
        play(bob, jolt, pilgrims)
        assertEquals(emptyList(), shields())
        assertEquals(1, damageOn(pilgrims))
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 20
            carol.life shouldBe 17
        }
    }

    // CR 615.7, 615.13: two attackers deal 4 at once: 3 of it prevented, divided by the creature's controller, and dealt back once, 3 in one event
    @Test
    fun recompenseDealsOnceForDamageDealtAtOnce() = scenario(players = 3) {
        alice.battlefield(pilgrims, tithe)
        bob.battlefield(bear, wolf)
        alice.hand(reward)
        play(alice, reward, pilgrims, "carol")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pilgrims, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to pilgrims, wolf to pilgrims)
        var guard = 20
        while (pending == null && state.turn.step != TurnStep.CombatDamage && guard-- > 0) if (state.priority.holder == null) declareNone() else passPriority()
        val shares = decision<Decision.Divide>()
        assertEquals(alice.id, shares.player)
        assertEquals(3, shares.amount)
        divideAsSuggested()
        assertEquals(1, damageOn(pilgrims))
        assertEquals(1, state.stack.size, "one loss of life, one trigger")
        playOut()
        expect {
            carol.life shouldBe 17
            alice.life shouldBe 23
        }
    }

    // CR 615.12: damage that can't be prevented is dealt, none is dealt back, and the shield is left as it was
    @Test
    fun recompensePreventsNothingOfUnpreventableDamage() = scenario(players = 3) {
        alice.battlefield(pilgrims)
        alice.hand(reward, certainty)
        bob.hand(jolt)
        play(alice, reward, pilgrims, "carol")
        play(alice, certainty)
        play(bob, jolt, pilgrims)
        assertEquals(2, damageOn(pilgrims))
        assertEquals(listOf(3), shields())
        expect { carol.life shouldBe 20 }
    }

    // CR 608.2b: the creature gone before the spell resolves: no shield, whoever else is a target; CR 400.7: the other target gone later: the damage is
    // prevented, and dealt to nothing
    @Test
    fun recompenseWithOneOfItsTargetsGone() {
        scenario(players = 3) {
            alice.battlefield(pilgrims)
            alice.hand(reward)
            bob.hand(slay)
            alice.castsWithoutCosts(reward, targets = listOf(pilgrims, "carol"))
            play(bob, slay, pilgrims)
            assertEquals(emptyList(), shields())
            expect { carol.life shouldBe 20 }
        }
        scenario {
            alice.battlefield(pilgrims)
            bob.battlefield(ogre)
            alice.hand(reward, slay)
            bob.hand(jolt)
            play(alice, reward, pilgrims, ogre)
            play(alice, slay, ogre)
            play(bob, jolt, pilgrims)
            assertEquals(0, damageOn(pilgrims))
            assertEquals(listOf(1), shields())
            expect { bob.life shouldBe 20 }
        }
    }

    // CR 115.3: one creature as both targets: 2 prevented and dealt to it, 1 of that prevented by what is left and dealt to it again, 1 and 1 dealt in all
    @Test
    fun recompenseOnOneCreatureTwice() = scenario {
        alice.battlefield(pilgrims)
        alice.hand(reward)
        bob.hand(jolt)
        play(alice, reward, pilgrims, pilgrims)
        play(bob, jolt, pilgrims)
        assertEquals(2, damageOn(pilgrims))
        assertEquals(emptyList(), shields())
    }

    // CR 616.1e: with another effect that would prevent it all, which one does matters: the creature's controller chooses
    @Test
    fun recompenseOrAnotherPreventionIsTheControllersChoice() {
        for (byShield in listOf(true, false)) scenario {
            alice.battlefield(pilgrims)
            alice.hand(reward, hush)
            bob.hand(jolt)
            play(alice, reward, pilgrims, "bob")
            play(alice, hush)
            play(bob, jolt, pilgrims)
            val choice = decision<Decision.ChooseReplacement>()
            assertEquals(alice.id, choice.player)
            answer(Answer.Replacement(choice.options.single { it.text.orEmpty().startsWith("Prevent the next 3 damage") == byShield }.index))
            assertNull(pending)
            assertEquals(0, damageOn(pilgrims))
            assertEquals(listOf(if (byShield) 1 else 3), shields())
            expect { bob.life shouldBe if (byShield) 18 else 20 }
        }
    }

    // ---- Caprice of the Spinners (Whims of the Fates)

    /** The pile the open question is about, of the permanents named, all asked for, none necessary; then [player] makes it of [chosen]. */
    private fun Scenario.piles(player: ScenarioPlayer, text: String, offered: List<String>, vararg chosen: String): Outcome {
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(player.id, asked.player)
        assertEquals(text, asked.text)
        assertEquals(offered, asked.options.map { nameOf(state.obj(it)!!)!! })
        assertEquals(0, asked.min)
        return player.chooses(*chosen)
    }

    private val noneMade = emptyList<Pair<PlayerId, List<List<String>>>>()

    /** The piles every player sees while one is asked for, by name: those of the players before, and those the player asked now has made. */
    private fun Scenario.made(): Pair<List<Pair<PlayerId, List<List<String>>>>, List<List<String>>> {
        val now = state.pending!!.separating!!
        assertEquals(3, now.of)
        fun names(piles: List<List<ObjectId>>) = piles.map { pile -> pile.map { nameOf(state.obj(it)!!)!! } }
        return now.made.map { it.player to names(it.piles) } to names(now.now)
    }

    // CR 700.3a, 608.2f: each player's own three piles, in turn order; then the piles picked at random are sacrificed together, one event for them all
    @Test
    fun capriceTakesARandomPileOfEachPlayers() = scenario(players = 3) {
        alice.battlefield(ox, golem, bell)
        bob.battlefield(bear, hawk, wolf)
        carol.battlefield(goblin, rat)
        alice.hand(caprice)
        random(Answer.DieRolls(listOf(1)), Answer.DieRolls(listOf(3)), Answer.DieRolls(listOf(2)))
        alice.castsWithoutCosts(caprice)
        resolve()
        assertEquals(noneMade to emptyList(), made())
        piles(alice, "First of three piles", listOf(ox, golem, bell), ox)
        assertEquals(noneMade to listOf(listOf(ox)), made())
        piles(alice, "Second of three piles", listOf(golem, bell), golem)
        // Each player's piles are open to everyone as soon as they are made
        val hers = alice.id to listOf(listOf(ox), listOf(golem), listOf(bell))
        assertEquals(listOf(hers) to emptyList(), made())
        piles(bob, "First of three piles", listOf(bear, hawk, wolf), bear)
        assertEquals(listOf(hers) to listOf(listOf(bear)), made())
        piles(bob, "Second of three piles", listOf(hawk, wolf), hawk)
        assertEquals(listOf(hers, bob.id to listOf(listOf(bear), listOf(hawk), listOf(wolf))) to emptyList(), made())
        piles(carol, "First of three piles", listOf(goblin, rat))
        val outcome = piles(carol, "Second of three piles", listOf(goblin, rat), goblin)
        // Each pick with the player's piles, by name, before the one sacrifice; a host's record, no event of the turn
        val picks = outcome.changes.filterIsInstance<Change.Happened>().map { it.event }.filterIsInstance<GameEvent.PilePicked>()
        assertEquals(listOf(Triple(alice.id, 0, listOf(ox, golem, bell)), Triple(bob.id, 2, listOf(bear, hawk, wolf)), Triple(carol.id, 1, listOf(goblin, rat))),
            picks.map { Triple(it.separated.player, it.picked, it.names) })
        assertEquals(listOf(listOf(1, 1, 1), listOf(1, 1, 1), listOf(0, 1, 1)), picks.map { p -> p.separated.piles.map { it.size } })
        assertEquals(listOf<String?>(goblin), picks.last().pile.map(picks.last()::nameOf))
        assertEquals(0, state.log.count { ((it.change as? Change.Happened)?.event) is GameEvent.PilePicked })
        playOut()
        expect {
            alice.battlefield.names shouldBe listOf(golem, bell)
            bob.battlefield.names shouldBe listOf(bear, hawk)
            carol.battlefield.names shouldBe listOf(rat)
            alice.graveyard has ox
            bob.graveyard has wolf
            carol.graveyard has goblin
            alice.life shouldBe 21
        }
    }

    // CR 101.4, 608.2d: in Carol's turn you still separate first, then Bob: she controls nothing and is asked nothing; CR 700.3d: an empty pile picked,
    // nothing is sacrificed; a player with nothing left after the first pile isn't asked for the second
    @Test
    fun capriceStartsWithItsControllerAndMayFindEmptyPiles() = scenario(players = 3) {
        alice.battlefield(ox)
        bob.battlefield(bear)
        alice.hand(caprice)
        turn(3, active = carol)
        random(Answer.DieRolls(listOf(1)), Answer.DieRolls(listOf(2)), Answer.DieRolls(listOf(3)))
        alice.castsWithoutCosts(caprice)
        resolve()
        piles(alice, "First of three piles", listOf(ox))
        piles(alice, "Second of three piles", listOf(ox))
        piles(bob, "First of three piles", listOf(bear), bear)
        assertNull(pending)
        expect {
            alice.battlefield has ox
            bob.battlefield has bear
            alice.graveyard has caprice
        }
    }
}
