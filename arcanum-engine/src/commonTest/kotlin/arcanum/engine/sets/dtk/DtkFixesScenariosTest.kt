package arcanum.engine.sets.dtk

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DTK fixes: creatures put in for a turn, a creature turning itself face down, spells named like a card in the graveyard, and lower blitz and evoke costs. */
class DtkFixesScenariosTest {
    private val skiff = Cards.invent("Harbor Survey Skiff", "{6}", "Artifact Creature — Construct",
        "Landfall — Whenever a land you control enters, you may put a creature card from your hand onto the battlefield. That creature gains haste. " +
            "At the beginning of the next end step, put it on the bottom of your library. When you do, draw a card.", "4/4")
    private val call = Cards.invent("Call the Fallen King", "{1}{B}", "Instant — Arcane", """
        Return target legendary creature card from your graveyard to the battlefield. That creature gains haste. Exile it at the beginning of the next end step.
        Splice onto Arcane {2}{B} (As you cast an Arcane spell, you may reveal this card from your hand and pay its splice cost. If you do, add this card's effects to that spell.)
    """.trimIndent())
    private val rite = Cards.invent("Rite of Fleeting Embers", "{3}{R/G}", "Enchantment",
        "{2}{R/G}: Reveal the top card of your library. If it isn't a creature card, put it into your graveyard. Otherwise, put that card onto the battlefield. " +
            "That creature gains haste. Sacrifice it at the beginning of the next end step.")
    private val ascent = Cards.invent("Echoing Ascent", "{1}{R}", "Enchantment", """
        Whenever you cast an instant or sorcery spell that has the same name as a card in your graveyard, you may put a quest counter on this enchantment.
        Whenever you cast an instant or sorcery spell while this enchantment has two or more quest counters on it, you may copy that spell. You may choose new targets for the copy.
    """.trimIndent())
    private val ravager = Cards.invent("Moody Ravager", "{6}{R}", "Creature — Beast", """
        At the beginning of your upkeep, flip a coin. If you lose the flip, turn this creature face down.
        Morph {5}{R} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)
    """.trimIndent(), "5/5")
    private val wall = Cards.invent("Wall of Half-Truths", "{1}{U}", "Creature — Wall", """
        Defender (This creature can't attack.)
        {3}: Turn this creature face down.
        Morph {U} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)
    """.trimIndent(), "0/5")
    private val foreman = Cards.invent("Alley Foreman", "{2}{R}", "Creature — Devil Citizen", """
        Blitz costs you pay cost {2} less (as long as this creature is on the battlefield).
        Blitz {2}{R}
    """.trimIndent(), "2/2")
    private val herald = Cards.invent("Tidal Herald", "{2}{U}", "Creature — Merfolk Wizard", "Evoke costs you pay cost {2} less.", "2/2")

    private val runner = Cards.invent("DtkFix Tavern Runner", "{4}{R}", "Creature — Devil Warrior", "Blitz {1}{R}{R}", "4/2")
    private val visitor = Cards.invent("DtkFix Tidal Visitor", "{4}{U}", "Creature — Elemental", "Flying\nEvoke {1}{U}{U}", "3/3")
    private val bear = Cards.invent("DtkFix Steppe Bear", "{0}", "Creature — Bear", "", "2/2")
    private val king = Cards.invent("DtkFix Barrow King", "{4}{B}", "Legendary Creature — Zombie Noble", "", "5/4")
    private val slay = Cards.invent("DtkFix Slaying", "{0}", "Instant", "Destroy target creature.")
    private val balm = Cards.invent("DtkFix Quick Balm", "{0}", "Instant", "You gain 2 life.")
    private val tonic = Cards.invent("DtkFix Quick Tonic", "{0}", "Instant", "You gain 3 life.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.stock() = players.forEach { it.library(*lands("Island", 4)) }
    private fun Scenario.faceDown(name: String): Boolean = state.objOrThrow(card(name)).faceDown

    /** Turns [name] face up for its morph cost, the only thing it can do (CR 702.37e). */
    private fun Scenario.turnUp(name: String) {
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(name) })
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    /** The ways [player] can pay for casting [name], as the engine offers them. */
    private fun Scenario.waysToCast(name: String, player: ScenarioPlayer = alice): List<CastWay> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }.distinct()

    // ---- A creature put onto the battlefield for a turn

    // CR 603.7a, 603.12: the card is drawn at the end step, once the creature is on the bottom of the library, not as it is put onto the battlefield
    @Test
    fun theCardIsDrawnOnlyOnceTheCreatureIsInTheLibrary() = scenario(players = 3) {
        stock()
        alice.battlefield(skiff)
        alice.hand("Forest", bear)
        alice.plays("Forest")
        playOut(bear)
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear hasKeyword Keyword.Haste.kind
            skiff lacksKeyword Keyword.Haste.kind
            alice.hand.size shouldBe 0
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.hand.size shouldBe 1
            alice.hand has "Island"
        }
        assertEquals(card(bear), state.player(alice.id).library.toList().last())
    }

    // CR 603.7c, 603.12: a creature that died, or none put in, isn't put into the library, so nothing is drawn
    @Test
    fun nothingIsDrawnWhenNothingIsPutIntoTheLibrary() = listOf(true, false).forEach { putIn -> scenario(players = 3) {
        stock()
        alice.battlefield(skiff)
        alice.hand("Forest", bear, slay)
        alice.plays("Forest")
        if (putIn) playOut(bear) else playOut()
        expect { bear.zone shouldBe if (putIn) Zone.Battlefield else Zone.Hand }
        if (putIn) {
            alice.casts(slay, target = bear)
            playOut()
        }
        val inHand = state.player(alice.id).hand.toList().size
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.hand.size shouldBe inHand
            bear.zone shouldBe if (putIn) Zone.Graveyard else Zone.Hand
        }
    } }

    // CR 611.2a, 603.7c: the returned creature can attack at once and is exiled at the end step, unless it died before
    @Test
    fun theReturnedLegendIsExiledUnlessItDied() = listOf(false, true).forEach { died -> scenario(players = 3) {
        stock()
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(king)
        alice.hand(call, slay)
        alice.casts(call, target = king)
        playOut()
        expect {
            king.zone shouldBe Zone.Battlefield
            king hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(king, defender = "carol")
        if (died) {
            alice.casts(slay, target = king)
            playOut()
        }
        advanceTo(TurnStep.End)
        playOut()
        expect { king.zone shouldBe if (died) Zone.Graveyard else Zone.Exile }
    } }

    // CR 608.2c, 701.21a: a creature comes with haste and is sacrificed; another card is only put into the graveyard
    @Test
    fun theRevealedCreatureIsSacrificedAtTheEndStep() = listOf(bear, tonic).forEach { top -> scenario {
        alice.battlefield(rite, *lands("Mountain", 3))
        alice.library(top, *lands("Island", 3))
        bob.library(*lands("Island", 4))
        alice.activates(rite)
        playOut()
        expect { top.zone shouldBe if (top == bear) Zone.Battlefield else Zone.Graveyard }
        if (top == bear) expect { bear hasKeyword Keyword.Haste.kind }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            top.zone shouldBe Zone.Graveyard
            rite.zone shouldBe Zone.Battlefield
        }
    } }

    // ---- Spells named like a card in the graveyard

    // CR 603.2, 707.10: only names in its controller's graveyard count; the spell that brings the second counter isn't copied, the next one is
    @Test
    fun theThirdSpellOfThatNameIsCopied() = scenario(players = 3) {
        alice.battlefield(ascent)
        alice.graveyard(balm)
        carol.graveyard(tonic)
        alice.hand(tonic, balm, balm, balm)
        val quest = CounterKind.Named("quest")
        alice.casts(tonic)
        playOut()
        expect {
            ascent.counters(quest) shouldBe 0
            alice.life shouldBe 23
        }
        for ((counters, life) in listOf(1 to 25, 2 to 27, 3 to 31)) {
            alice.casts(balm)
            playOut()
            expect {
                ascent.counters(quest) shouldBe counters
                alice.life shouldBe life
            }
        }
    }

    // ---- Creatures turned face down

    // CR 705.2, 708.2a: only a lost flip turns it over, into a 2/2
    @Test
    fun aLostFlipTurnsItFaceDown() = listOf(true, false).forEach { won -> scenario(players = 3) {
        alice.battlefield(ravager)
        random(Answer.CoinFlip(won))
        beginStep(TurnStep.Upkeep)
        settle()
        playOut()
        assertEquals(!won, faceDown(ravager))
        expect { ravager.power shouldBe if (won) 5 else 2 }
    } }

    // CR 708.2a, 702.37e: face down it is a 2/2 without defender or its own ability, and its morph cost turns it up again
    @Test
    fun theWallTurnsDownAttacksAndTurnsUpAgain() = scenario {
        stock()
        alice.battlefield(wall, *lands("Island", 4))
        alice.activates(wall)
        playOut()
        assertTrue(faceDown(wall))
        expect {
            wall.power shouldBe 2
            wall.toughness shouldBe 2
            wall lacksKeyword Keyword.Defender.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wall)
        turnUp(wall)
        assertFalse(faceDown(wall))
        expect {
            wall.power shouldBe 0
            wall.toughness shouldBe 5
            wall hasKeyword Keyword.Defender.kind
        }
    }

    // ---- What blitz and evoke cost you pay

    // CR 118.9d, 601.2f, 118.7a: {1}{R}{R} less {2} is {R}{R}: not one red mana, nor other colours
    @Test
    fun onlyTheGenericManaOfABlitzCostFalls() {
        for ((lands, offered) in listOf(listOf("Mountain", "Mountain") to true, listOf("Mountain", "Forest", "Forest") to false, listOf("Mountain") to false)) scenario {
            alice.battlefield(foreman, *lands.toTypedArray())
            alice.hand(runner)
            assertEquals(if (offered) listOf(alternativeOf(runner, Keyword.Blitz.Kind)) else emptyList(), waysToCast(runner))
        }
    }

    // CR 118.7, 702.152a: paying the lowered cost is paying the blitz cost: haste, sacrificed at the end step, and a card drawn
    @Test
    fun aCheaperBlitzIsStillABlitz() = scenario(players = 3) {
        stock()
        alice.battlefield(foreman, "Mountain", "Mountain")
        alice.hand(runner)
        alice.casts(runner, way = alternativeOf(runner, Keyword.Blitz.Kind))
        playOut()
        expect {
            runner.zone shouldBe Zone.Battlefield
            runner hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            runner.zone shouldBe Zone.Graveyard
            alice.hand.size shouldBe 1
        }
    }

    // CR 118.9d, 601.2f, 118.7a: likewise {1}{U}{U} is {U}{U}
    @Test
    fun onlyTheGenericManaOfAnEvokeCostFalls() {
        for ((lands, offered) in listOf(listOf("Island", "Island") to true, listOf("Island", "Forest", "Forest") to false, listOf("Island") to false)) scenario {
            alice.battlefield(herald, *lands.toTypedArray())
            alice.hand(visitor)
            assertEquals(if (offered) listOf(alternativeOf(visitor, Keyword.Evoke.Kind)) else emptyList(), waysToCast(visitor))
        }
    }

    // CR 118.7, 702.74a: evoked for less it is still sacrificed as it enters
    @Test
    fun aCheaperEvokeIsStillAnEvoke() = scenario(players = 3) {
        alice.battlefield(herald, "Island", "Island")
        alice.hand(visitor)
        alice.casts(visitor, way = alternativeOf(visitor, Keyword.Evoke.Kind))
        playOut()
        expect { visitor.zone shouldBe Zone.Graveyard }
    }

    // CR 118.9a, 601.2f: cast for its mana cost the spell isn't cheaper: with four lands only the keyword's cost can be paid
    @Test
    fun theManaCostStaysAsItIs() {
        for ((reducer, land, spell) in listOf(Triple(foreman, "Mountain", runner), Triple(herald, "Island", visitor)))
            for ((count, ways) in listOf(4 to 1, 5 to 2)) scenario {
                alice.battlefield(reducer, *lands(land, count))
                alice.hand(spell)
                assertEquals(ways, waysToCast(spell).size)
                assertEquals(ways == 2, CastWay() in waysToCast(spell))
            }
    }

    // CR 109.5, 601.2f, 702.74a, 702.152a: each lowers only its own keyword's cost, and only what its controller pays
    @Test
    fun anotherKeywordsAndAnotherPlayersCostsStay() {
        for ((reducer, land, spell) in listOf(Triple(herald, "Mountain", runner), Triple(foreman, "Island", visitor))) scenario {
            alice.battlefield(reducer, land, land)
            alice.hand(spell)
            assertEquals(emptyList(), waysToCast(spell))
        }
        for ((reducer, land, spell) in listOf(Triple(foreman, "Mountain", runner), Triple(herald, "Island", visitor))) scenario(players = 3) {
            alice.battlefield(reducer)
            carol.battlefield(land, land)
            carol.hand(spell)
            turn(number = 3, active = carol)
            assertEquals(emptyList(), waysToCast(spell, carol))
        }
    }

    // ---- An ability on the Stack stays its keyword's whatever its source has lost since (CR 113.7a)

    private val hush = Cards.invent("DtkFix Hush", "{0}", "Instant", "Target creature loses all abilities until end of turn.")
    private val hatchling = Cards.invent("DtkFix Hatchling", "{G}", "Creature — Lizard", "Evolve", "1/1")
    private val watcher = Cards.invent("DtkFix Brood Watcher", "{G}", "Creature — Elf", "Whenever a creature you control evolves, you gain 1 life.", "1/1")
    private val drillmaster = Cards.invent("DtkFix Drillmaster", "{W}", "Creature — Human Soldier", "Other creatures you control have training.", "1/1")
    private val trainee = Cards.invent("DtkFix Trainee", "{W}", "Creature — Human", "Whenever this creature trains, you gain 1 life.", "1/1")
    private val sponsor = Cards.invent("DtkFix Sponsor", "{2}{W}", "Creature — Human Soldier", "Backup 1\nFlying", "2/2")
    private val echoer = Cards.invent("DtkFix Echoer", "{W}", "Creature — Human Wizard",
        "Whenever a creature you control becomes the target of a backup ability, copy that ability. You may choose new targets for the copy. This ability triggers only once each turn.", "2/2")
    private val listener = Cards.invent("DtkFix Listener", "{W}", "Creature — Human Cleric",
        "Whenever a creature you control becomes the target of a backup ability, you gain 1 life.", "2/2")
    private val exploiter = Cards.invent("DtkFix Exploiter", "{0}", "Creature — Zombie", "Exploit", "2/2")
    private val ghoulkeeper = Cards.invent("DtkFix Ghoulkeeper", "{B}", "Creature — Zombie Wizard",
        "Whenever a creature you control exploits a nontoken creature, you gain 1 life.", "1/1")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 113.7a, 702.100b: the creature evolves as its evolve ability resolves, though it has lost evolve
    @Test
    fun aCreatureEvolvesThoughItLostTheAbility() = scenario(players = 3) {
        alice.battlefield(hatchling, watcher)
        alice.hand(bear)
        carol.hand(hush)
        alice.casts(bear)
        resolve()
        alice.passes()
        bob.passes()
        carol.casts(hush, target = hatchling)
        playOut()
        expect {
            hatchling.counters(p1p1) shouldBe 1
            hatchling lacksKeyword Keyword.Evolve
            alice.life shouldBe 21
        }
    }

    // CR 113.7a, 702.149c: so does it train, though what gave it training has left the battlefield
    @Test
    fun aCreatureTrainsThoughItLostTheAbility() = scenario {
        alice.battlefield(drillmaster, trainee, king)
        bob.hand(slay)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(trainee, king, defender = "bob")
        alice.passes()
        bob.casts(slay, target = drillmaster)
        playOut()
        expect {
            trainee.counters(p1p1) shouldBe 1
            trainee lacksKeyword Keyword.Training
            alice.life shouldBe 21
        }
    }

    // CR 113.7a, 702.165a, 707.10: a copy of a backup ability is one too, though the creature with backup lost it before the copy was made: bear
    // and echoer each became the target of one
    @Test
    fun aCopiedBackupAbilityIsOneThoughItsSourceLostBackup() = scenario {
        alice.battlefield(echoer, listener, bear)
        alice.hand(sponsor)
        bob.hand(hush)
        alice.castsWithoutCosts(sponsor)
        resolve()
        answer(Answer.Targets(listOf(target(bear))))
        (pending as? Decision.OrderTriggers)?.let { d -> answer(Answer.Order(d.triggers.map { it.index })) }
        alice.passes()
        bob.casts(hush, target = sponsor)
        playOut(echoer)
        expect {
            sponsor lacksKeyword Keyword.Flying
            bear.counters(p1p1) shouldBe 1
            echoer.counters(p1p1) shouldBe 1
            alice.life shouldBe 22
        }
    }

    // CR 113.7a, 702.110b: a creature exploits as its exploit ability resolves, though it has lost exploit
    @Test
    fun aCreatureExploitsThoughItLostTheAbility() = scenario {
        alice.battlefield(ghoulkeeper, bear)
        alice.hand(exploiter)
        bob.hand(hush)
        alice.casts(exploiter)
        resolve()
        alice.passes()
        bob.casts(hush, target = exploiter)
        playOut(bear)
        expect {
            alice.graveyard has bear
            alice.life shouldBe 21
        }
    }

    // ---- "Exile target creature …, then return it …. If that creature is a Bird, …"

    private val gate = Cards.invent("DtkFix Feather Gate", "{0}", "Sorcery",
        "Exile target creature you control, then return it to the battlefield under its owner's control. If that creature is a Bird, Frog, Otter, or Rat, draw a card.")
    private val mimic = Cards.invent("DtkFix Mimic", "{0}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val heron = Cards.invent("DtkFix Heron", "{1}{U}", "Creature — Bird", "", "1/3")
    private val hatch = Cards.invent("DtkFix Egg Hatching", "{0}", "Sorcery", "Create a 1/1 blue Bird creature token.")

    // CR 400.7j, 608.2c, 608.2h: "that creature" is the permanent the card became as it returned: what it is a copy of now counts, not what it copied
    // before it was exiled nor what the card in exile was
    @Test
    fun thatCreatureIsJudgedAsItReturned() {
        for ((before, after, drawn) in listOf(Triple(bear, heron, 1), Triple(heron, bear, 0))) scenario {
            stock()
            alice.battlefield(bear, heron)
            alice.hand(mimic, gate)
            alice.casts(mimic)
            playOut(before)
            alice.casts(gate, target = mimic)
            playOut(after)
            assertEquals(after, view()[card(mimic)]!!.characteristics!!.name)
            expect { alice.hand.size shouldBe drawn }
        }
    }

    // CR 111.8, 608.2h: a token doesn't return: it is judged as it was in exile
    @Test
    fun aTokenThatDoesntReturnIsJudgedAsItWas() = scenario {
        stock()
        alice.hand(hatch, gate)
        alice.casts(hatch)
        playOut()
        alice.casts(gate, target = "Bird Token")
        playOut()
        expect { alice.hand.size shouldBe 1 }
        assertTrue(state.battlefield.isEmpty())
    }

    // ---- "Those creatures" are the ones counted, as they were then

    private val muster = Cards.invent("Muster the Tended", "{0}", "Instant",
        "Draw a card for each creature you control with a +1/+1 counter on it. Those creatures gain indestructible until end of turn.")
    private val growth = Cards.invent("Hoard of Second Growth", "{2}{G}", "Enchantment", "If you would draw a card, put a +1/+1 counter on each creature you control instead.")
    private val withering = Cards.invent("Font of Withering", "{2}{B}", "Enchantment", "If you would draw a card, remove a +1/+1 counter from each creature you control instead.")
    private val spoils = Cards.invent("Spoils for the Host", "{0}", "Sorcery", "Create a Treasure token for each creature you control. Those creatures gain haste until end of turn.")
    private val warren = Cards.invent("Warren of Plenty", "{2}{G}", "Enchantment",
        "If one or more tokens would be created under your control, those tokens plus that many 1/1 green Squirrel creature tokens are created instead.")
    private val elk = Cards.invent("DtkFix Tended Elk", "{1}{G}", "Creature — Elk", "", "2/2")

    // CR 608.2c, 608.2h, 614.6: the bear has no counter as the creatures are counted; the replaced draw gives it one, but it isn't one of those creatures
    @Test
    fun aCreatureGivenACounterByTheReplacedDrawIsNotOneOfThose() = scenario(players = 3) {
        stock()
        alice.battlefield(growth, bear)
        alice.battlefield(elk, counters = listOf(p1p1 to 1))
        alice.hand(muster)
        alice.casts(muster)
        playOut()
        expect {
            alice.hand.size shouldBe 0
            elk.counters(p1p1) shouldBe 2
            bear.counters(p1p1) shouldBe 1
            elk hasKeyword Keyword.Indestructible.kind
            bear lacksKeyword Keyword.Indestructible.kind
        }
    }

    // CR 608.2c, 608.2h, 614.6: the elk was counted, so it gains indestructible though the replaced draw took its only counter
    @Test
    fun aCreatureWhoseCounterTheReplacedDrawTookIsStillOneOfThose() = scenario(players = 3) {
        stock()
        alice.battlefield(withering, bear)
        alice.battlefield(elk, counters = listOf(p1p1 to 1))
        alice.hand(muster)
        alice.casts(muster)
        playOut()
        expect {
            alice.hand.size shouldBe 0
            elk.counters(p1p1) shouldBe 0
            elk hasKeyword Keyword.Indestructible.kind
            bear lacksKeyword Keyword.Indestructible.kind
        }
    }

    // CR 608.2c, 614.1a: a creature created along with the Treasures wasn't counted for them
    @Test
    fun aCreatureCreatedWithTheTokensIsNotOneOfThose() = scenario(players = 3) {
        stock()
        alice.battlefield(warren, bear)
        alice.hand(spoils)
        alice.casts(spoils)
        playOut()
        expect {
            bear hasKeyword Keyword.Haste.kind
            "Squirrel Token" lacksKeyword Keyword.Haste.kind
        }
    }

    // ---- One "where X is the number of ..." for several instructions: X is counted once

    private val pact = Cards.invent("Pact of the Mustered", "{0}", "Sorcery", "You draw X cards and you lose X life, where X is the number of creatures you control.")
    private val tithe = Cards.invent("Tithe of the Mustered", "{0}", "Sorcery", "You draw X cards and each opponent loses X life, where X is the number of creatures you control.")
    private val tally = Cards.invent("Tally of the Mustered", "{0}", "Sorcery", "You draw a card for each creature you control. You lose 1 life for each creature you control.")
    private val barracks = Cards.invent("Barracks of Second Thoughts", "{2}{W}", "Enchantment", "If you would draw a card, create a 1/1 white Soldier creature token instead.")
    private val dirge = Cards.invent("Dirge of the Buried", "{0}", "Sorcery", "You draw X cards and you gain X life, where X is the number of creature cards in your graveyard.")
    private val sinkhole = Cards.invent("Sinkhole of Lost Pages", "{2}{B}", "Enchantment", "If you would draw a card, mill two cards instead.")
    private val cub = Cards.invent("DtkFix Fused Cub", "{3}{G}", "Creature — Beast", "Mutate {0}", "4/4")

    // CR 107.3i, 608.2h, 614.6: X is 2 as the draw is followed; the two Soldiers the replaced draws create don't make it 4 for the life lost
    @Test
    fun theCreaturesAReplacedDrawCreatesDontChangeXForTheLifeLost() = scenario(players = 3) {
        stock()
        alice.battlefield(barracks, bear, elk)
        alice.hand(pact)
        alice.casts(pact)
        playOut()
        expect {
            alice.hand.size shouldBe 0
            alice.life shouldBe 18
        }
    }

    // CR 107.3i, 608.2h, 614.6: the same X for every opponent, whatever the replaced draws created
    @Test
    fun theCreaturesAReplacedDrawCreatesDontChangeXForTheOpponents() = scenario(players = 3) {
        stock()
        alice.battlefield(barracks, bear, elk)
        alice.hand(tithe)
        alice.casts(tithe)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 608.2c, 608.2h: two instructions that each count do so as each is followed: the Soldiers count for the second
    @Test
    fun separateInstructionsEachCountOnTheirOwn() = scenario(players = 3) {
        stock()
        alice.battlefield(barracks, bear, elk)
        alice.hand(tally)
        alice.casts(tally)
        playOut()
        expect {
            alice.hand.size shouldBe 0
            alice.life shouldBe 16
        }
    }

    // CR 107.3i, 608.2h: cards milled by the replaced draw don't count
    @Test
    fun theCardsAReplacedDrawMillsDontChangeXForTheLifeGained() = scenario(players = 3) {
        stock()
        alice.battlefield(sinkhole)
        alice.library(elk, elk, elk, elk)
        alice.graveyard(bear)
        alice.hand(dirge)
        alice.casts(dirge)
        playOut()
        expect {
            alice.hand.size shouldBe 0
            alice.life shouldBe 21
        }
    }

    // CR 731.3, 608.2h: the two cards of a merged creature that died are two cards in the graveyard for both instructions
    @Test
    fun bothCardsOfAMergedCreatureCountForX() = scenario(players = 3) {
        stock()
        alice.battlefield(bear)
        alice.hand(cub, slay, dirge)
        alice.casts(cub, way = alternativeOf(cub, Keyword.Mutate.Kind), target = bear)
        playOut(options = listOf(Mutate.ON_TOP))
        alice.casts(slay, target = cub)
        playOut()
        alice.casts(dirge)
        playOut()
        expect {
            alice.hand.size shouldBe 2
            alice.life shouldBe 22
        }
    }

    // ---- The same for an X that is a number of objects, not how many there are: X itself is named

    private val yard = Cards.invent("Yard of Endless Drills", "{2}{W}", "Enchantment", "If you would draw a card, put a +1/+1 counter on each creature you control instead.")
    private val court = Cards.invent("Court of Endless Drills", "{2}{W}", "Enchantment", "If you would draw a card, put a +1/+1 counter on each legendary creature you control instead.")
    private val exhumer = Cards.invent("Exhumer of Second Thoughts", "{2}{B}", "Enchantment", "If you would draw a card, return a creature card from your graveyard to your hand instead.")
    private val nursery = Cards.invent("Nursery of Second Thoughts", "{2}{W}", "Enchantment", "If you would draw a card, create a 1/1 green Elf creature token instead.")
    private val ode = Cards.invent("Ode to the Mightiest", "{0}", "Sorcery", "You draw X cards and you gain X life, where X is the greatest power among creatures you control.")
    private val mismatch = Cards.invent("Lesson of the Mismatched", "{0}", "Sorcery",
        "Choose exactly two creatures you control. You draw X cards and the chosen creatures get +X/+X and gain vigilance until end of turn, " +
            "where X is the difference between the chosen creatures' powers.")
    private val prism = Cards.invent("Hymn of Many Banners", "{0}", "Sorcery", "You draw X cards and you gain X life, where X is the number of colors among permanents you control.")
    private val omen = Cards.invent("Omen of the Mustered", "{0}", "Sorcery",
        "At the beginning of the next end step, you draw X cards and you lose X life, where X is the number of creatures you control.")
    private val piper = Cards.invent("DtkFix Grove Piper", "{0}", "Creature — Elf Druid",
        "{T}: Add X mana of any one color and you gain X life, where X is the number of creatures you control.", "1/1")

    // CR 107.3i, 608.2h, 614.6: X is the Bear's power as the draw is followed, not with the counters the replaced draws put on it
    @Test
    fun theCountersAReplacedDrawPutsDontChangeAnXThatIsAPower() = scenario(players = 3) {
        stock()
        alice.battlefield(yard, bear)
        alice.hand(ode)
        alice.casts(ode)
        playOut()
        expect {
            bear.power shouldBe 4
            alice.life shouldBe 22
        }
    }

    // CR 107.3i, 608.2h, 614.6: X is 3 (5 less 2) for both: the three counters put on the King don't make it 6
    @Test
    fun theCountersAReplacedDrawPutsDontChangeAnXThatIsADifferenceOfPowers() = scenario(players = 3) {
        stock()
        alice.battlefield(court, king, bear)
        alice.hand(mismatch)
        alice.casts(mismatch)
        playOut(king, bear)
        expect {
            king.power shouldBe 11
            bear.power shouldBe 5
        }
    }

    // CR 107.3i, 608.2h, 614.6: the counted cards that left the graveyard still count
    @Test
    fun theCardsAReplacedDrawReturnsDontChangeXForTheLifeGained() = scenario(players = 3) {
        stock()
        alice.battlefield(exhumer)
        alice.graveyard(bear, elk)
        alice.hand(dirge)
        alice.casts(dirge)
        playOut(bear, elk)
        expect {
            alice.hand has bear
            alice.hand has elk
            alice.life shouldBe 22
        }
    }

    // CR 107.3i, 608.2h, 614.6: one colour, white, as the draw is followed; the green Elf it creates instead doesn't make it two
    @Test
    fun theColorAReplacedDrawAddsDoesntChangeXForTheLifeGained() = scenario(players = 3) {
        stock()
        alice.battlefield(nursery)
        alice.hand(prism)
        alice.casts(prism)
        playOut()
        expect {
            alice.battlefield has "Elf Token"
            alice.life shouldBe 21
        }
    }

    // CR 107.3i, 603.7c, 608.2h: the X of a delayed trigger is one number too, found as that trigger resolves
    @Test
    fun xOfADelayedTriggerIsCountedOnce() = scenario(players = 3) {
        stock()
        alice.battlefield(barracks, bear, elk)
        alice.hand(omen)
        alice.casts(omen)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.life shouldBe 18 }
    }

    // CR 107.3i, 605.3b: a mana ability's X, for its mana and for the rest of what it does
    @Test
    fun xOfAManaAbilityIsItsManaAndItsLife() = scenario(players = 3) {
        alice.battlefield(piper, bear, elk)
        alice.activates(piper, color = Color.Green)
        expect {
            alice.pool.size shouldBe 3
            alice.life shouldBe 23
        }
    }

    // CR 601.2g: that mana is offered for a cost
    @Test
    fun theManaOfAnAbilityWithXPaysForASpell() = scenario(players = 3) {
        alice.battlefield(piper, bear, bear)
        alice.hand(elk)
        alice.casts(elk)
        playOut()
        expect {
            alice.battlefield has elk
            alice.life shouldBe 23
        }
    }
}
