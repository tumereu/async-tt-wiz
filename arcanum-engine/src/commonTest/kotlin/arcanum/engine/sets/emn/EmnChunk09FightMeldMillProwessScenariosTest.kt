package arcanum.engine.sets.emn

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.bigSpell
import arcanum.engine.sets.blb.Blb.boar
import arcanum.engine.sets.blb.Blb.flyer
import arcanum.engine.sets.blb.Blb.frog
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.heal
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.mouse
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.ponder
import arcanum.engine.sets.blb.Blb.rat
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * EMN chunk 09 in play: a Werewolf that fights as it transforms, meld pairs (with a token for a partner, melding just before attacking, sacrificed for
 * their mana value), casting a Zombie from the graveyard once a turn, mill, prowess and spells that cost less, and a few attack and block
 * restrictions. The invented names carry the oracle text of the real cards.
 */
class EmnChunk09FightMeldMillProwessScenariosTest {
    private val prowess = "Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)"
    private val aldric = Cards.inventFaces("Transform",
        face("Aldric of the Hollowmoor", "{3}{R}{G}", "Legendary Creature — Human Werewolf", """
            Whenever this creature enters or transforms into Aldric of the Hollowmoor, target creature gets +4/+4 until end of turn.
            At the beginning of each upkeep, if no spells were cast last turn, transform Aldric of the Hollowmoor.
        """.trimIndent(), "4/4", null, null),
        face("Aldric, Unrivaled Alpha", null, "Legendary Creature — Werewolf", """
            Whenever this creature transforms into Aldric, Unrivaled Alpha, you may have it fight target non-Werewolf creature you don't control.
            At the beginning of each upkeep, if a player cast two or more spells last turn, transform Aldric.
        """.trimIndent(), "6/6", null, "RG"))
    private val throngFace = face("Chattering Throng", null, "Creature — Eldrazi Horror", """
        Haste
        Menace (This creature can't be blocked except by two or more creatures.)
        When this creature enters, other creatures you control get +1/+0 and gain menace until end of turn.
    """.trimIndent(), "5/6", null, null)
    private val rats = Cards.inventFaces("Meld:Twilight Scavengers",
        face("Cairn Rats", "{1}{B}", "Creature — Rat",
            "At the beginning of combat on your turn, if you both own and control this creature and a creature named Twilight Scavengers, exile them, then meld them into Chattering Throng.",
            "2/1", null, null),
        throngFace)
    private val scavengers = Cards.inventFaces("Meld:Cairn Rats",
        face("Twilight Scavengers", "{4}{B}", "Creature — Human Rogue", """
            When this creature enters, you may return target creature card with mana value 3 or less from your graveyard to your hand.
            (Melds with Cairn Rats.)
        """.trimIndent(), "3/3", null, null),
        throngFace)
    private val townshipFace = face("Hollowmere, the Twisting Township", null, "Legendary Creature — Eldrazi Ooze", """
        Trample, haste
        Whenever Hollowmere attacks, create two 3/2 colorless Eldrazi Horror creature tokens that are tapped and attacking.
    """.trimIndent(), "7/4", null, null)
    private val battlements = Cards.inventFaces("Meld:Hollowmere Garrison",
        face("Hollowmere Battlements", null, "Land", """
            {T}: Add {C}.
            {R}, {T}: Target creature gains haste until end of turn.
            {3}{R}{R}, {T}: If you both own and control this land and a creature named Hollowmere Garrison, exile them, then meld them into Hollowmere, the Twisting Township.
        """.trimIndent(), null, null, null),
        townshipFace)
    private val garrison = Cards.inventFaces("Meld:Hollowmere Battlements",
        face("Hollowmere Garrison", "{2}{R}", "Creature — Human Soldier", """
            Whenever this creature attacks, create two 1/1 red Human creature tokens that are tapped and attacking.
            (Melds with Hollowmere Battlements.)
        """.trimIndent(), "2/3", null, null),
        townshipFace)
    private val gretchen = Cards.invent("Gretchen and Gerolt", "{2}{U}{B}", "Legendary Creature — Human Wizard", """
        When Gretchen and Gerolt enters, mill four cards.
        Once during each of your turns, you may cast a Zombie creature spell from your graveyard.
    """.trimIndent(), "4/4")
    private val angler = Cards.inventFaces("Transform",
        face("Weathered Angler", "{2}{U}", "Creature — Human",
            "{T}: Mill two cards. Then if there is a colorless creature card in your graveyard, transform this creature. (To mill two cards, put the top two cards of your library into your graveyard.)",
            "2/3", null, null),
        face("Ghastly Anglerfish", null, "Creature — Eldrazi Fish", "{6}: Creatures your opponents control attack this turn if able.", "4/5", null, null))
    private val morwenna = Cards.invent("Morwenna, the Final Hope", "{1}{B}{B}", "Legendary Planeswalker — Liliana", """
        [+1]: Up to one target creature gets -2/-1 until your next turn.
        [−2]: Mill two cards, then you may return a creature card from your graveyard to your hand.
        [−7]: You get an emblem with "At the beginning of your end step, create X 2/2 black Zombie creature tokens, where X is two plus the number of Zombies you control."
    """.trimIndent(), loyalty = "3")
    private val reveler = Cards.invent("Pandemonium Reveler", "{6}{R}{R}", "Creature — Devil Horror", """
        This spell costs {1} less to cast for each instant and sorcery card in your graveyard.
        $prowess
        When this creature enters, discard your hand, then draw three cards.
    """.trimIndent(), "3/4")
    private val homunculus = Cards.inventFaces("Transform",
        face("Inquisitive Homunculus", "{1}{U}", "Creature — Homunculus", """
            {T}: Add {C}. Spend this mana only to cast an instant or sorcery spell.
            At the beginning of your upkeep, if there are three or more instant and/or sorcery cards in your graveyard, transform this creature.
        """.trimIndent(), "1/1", null, null),
        face("Ravenous Reader", null, "Creature — Eldrazi Homunculus", "$prowess\nInstant and sorcery spells you cast cost {1} less to cast.", "3/4", null, null))
    private val skaab = Cards.invent("Inventive Skaab", "{2}{U}", "Creature — Zombie Horror", "$prowess\n{U}: This creature gets +1/-1 until end of turn.", "2/3")
    private val wisp = Cards.invent("Wisp of Hoarfrost", "{2}{U}{U}", "Creature — Spirit", """
        Flying
        $prowess
        Whenever you cast an instant or sorcery spell, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.
    """.trimIndent(), "3/3")
    private val asylum = Cards.invent("Vulture Reach Asylum", null, "Legendary Land", "{T}: Add {C}.\n{2}, {T}: Each player draws a card, then discards a card.")
    private val evolution = Cards.invent("Uncanny Evolution", "{1}{G}{G}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice a creature.
        Search your library for a creature card with mana value X or less, where X is 2 plus the sacrificed creature's mana value. Put that card onto the battlefield, then shuffle. Exile Uncanny Evolution.
    """.trimIndent())
    private val haunter = Cards.invent("Ragged Haunter", "{1}{U}", "Creature — Spirit", "Flying\nThis creature can block only creatures with flying.", "2/1")
    private val prototype = Cards.invent("Wolfish Prototype", "{2}", "Artifact Creature — Wolf Construct",
        "This creature can't attack or block unless a player has no cards in hand.", "5/5")

    private val wolfkin = Cards.invent("Moorfen Wolfkin", "{1}{G}", "Creature — Werewolf", "", "2/2")
    private val snare = Cards.invent("Moorfen Snare", "{W}", "Instant", "Exile target creature.")
    private val echo = Cards.invent("Moorfen Echo", "{U}", "Sorcery", "Create a token that's a copy of target creature.")
    private val shambler = Cards.invent("Moorfen Shambler", "{B}", "Creature — Zombie", "", "2/2")
    private val ghoul = Cards.invent("Moorfen Ghoul", "{B}", "Creature — Zombie", "", "2/1")
    private val shade = Cards.invent("Moorfen Shade", "{B}", "Creature — Zombie", "Flash", "1/1")
    private val husk = Cards.invent("Moorfen Husk", "{4}", "Creature — Eldrazi", "", "4/4")
    private val raider = Cards.invent("Moorfen Raider", "{R}", "Creature — Goblin", "Haste", "2/1")
    private val deluge = Cards.invent("Moorfen Deluge", "{3}{U}", "Instant", "Draw a card.")
    private val leviathan = Cards.invent("Moorfen Leviathan", "{9}", "Creature — Leviathan", "", "9/9")
    private val colossus = Cards.invent("Moorfen Colossus", "{10}", "Creature — Golem", "", "10/10")
    private val sevenDrop = Cards.invent("Moorfen Behemoth", "{7}", "Creature — Golem", "", "7/7")
    private val cull = Cards.invent("Moorfen Cull", "{W}", "Instant", "Destroy target creature.")
    private val tally = Cards.invent("Moorfen Tally", "{2}{W}", "Enchantment", """
        Whenever a nontoken creature you control dies, mill two cards. Then return a creature card with lesser mana value than the creature that died from your graveyard to your hand.
    """)
    private val zombieToken = "Zombie Token"
    private val horror = "Eldrazi Horror Token"
    /** A token copy of [scavengers]: it has only the front face. */
    private val scavengersToken = "Twilight Scavengers"

    /** Which face of [name] is up: 0 the front, 1 the back. */
    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face

    /** Enough cards for every player to draw through several turns. */
    private fun Scenario.libraries() = state.players.forEach { player(it.id).library(*Array(8) { "Swamp" }) }

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    private fun Scenario.canCast(name: String, player: ScenarioPlayer = alice): Boolean =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().any { it.card == card(name, owner = player) }

    /** Exactly the ones [among] these the open target decision offers; fails when it offers any other. */
    private fun Scenario.offeredTargets(vararg among: String): Set<String> {
        val options = decision<Decision.Targets>().options
        val named = among.filter { target(it) in options }.toSet()
        assertEquals(named.size, options.size, "Other targets offered as well: $options")
        return named
    }

    private fun Scenario.frontName(id: ObjectId): String = state.objOrThrow(id).definition.faces.first().name

    /** The names of the cards the open choice offers. */
    private fun Scenario.offeredCards(): List<String> = decision<Decision.ChooseObjects>().options.map { frontName(it) }.sorted()

    /** Chooses the card named [name] in the open choice, one drawn or milled during the same resolution too. */
    private fun Scenario.pick(name: String) {
        answer(Answer.Objects(listOf(decision<Decision.ChooseObjects>().options.first { frontName(it) == name })))
    }

    /** The blocks [player] is offered: each declaration as its "blocker > attacker" pairs. */
    private fun Scenario.offeredBlocks(player: ScenarioPlayer): Set<Set<String>> =
        Engine.options(state, player.id).filterIsInstance<Input.DeclareBlockers>().map { d ->
            d.blocks.map { "${frontName(it.blocker)} > ${frontName(it.attacker)}" }.toSet()
        }.toSet()

    // ---- Aldric: enters or transforms into, fight

    // CR 603.6a: entering is one of the trigger's two events
    @Test
    fun aldricPumpsACreatureAsHeEnters() = scenario {
        alice.battlefield(*lands("Mountain", 4), "Forest", bear)
        alice.hand(aldric)
        alice.casts(aldric)
        resolveAll()
        assertEquals(setOf(aldric, bear), offeredTargets(aldric, bear))
        targets(aldric)
        resolveAll()
        expect { aldric.power shouldBe 8; aldric.toughness shouldBe 8 }
    }

    // CR 701.27f, 701.14a: transformed at an opponent's upkeep, he may fight any opponent's creature that isn't a Werewolf
    @Test
    fun theAlphaFightsAnOpponentsCreature() = scenario(players = 3) {
        libraries()
        alice.battlefield(aldric, bear)
        bob.battlefield(giant, wolfkin)
        carol.battlefield(ogre)
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        assertEquals(1, face(aldric))
        assertEquals(setOf(giant, ogre), offeredTargets(aldric, bear, giant, wolfkin, ogre))
        targets(giant)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            bob.graveyard has giant
            alice.battlefield has aldric
            aldric.view.obj?.damage shouldBe 5
        }
    }

    // CR 603.5: the fight may be declined; CR 603.4, 701.27f: after a turn with two spells by one player he turns back and pumps again
    @Test
    fun theAlphaDeclinesAndTurnsBack() = scenario {
        libraries()
        alice.battlefield(aldric, bear)
        bob.battlefield(giant, ogre, "Plains", "Plains")
        bob.hand(heal, heal)
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        targets(giant)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            giant.view.obj?.damage shouldBe 0
            aldric.view.obj?.damage shouldBe 0
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(heal)
        bob.casts(heal)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(0, face(aldric))
        targets(bear)
        resolveAll()
        expect { bear.power shouldBe 6; aldric.power shouldBe 4 }
    }

    // CR 701.14b: with the Alpha gone neither creature deals damage
    @Test
    fun theAlphaExiledInResponseDoesNotFight() = scenario {
        libraries()
        alice.battlefield(aldric)
        bob.battlefield(giant, ogre, "Plains")
        bob.hand(snare)
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        targets(giant)
        bob.casts(snare, target = aldric)
        playOut()
        expect {
            alice.exile has aldric
            giant.view.obj?.damage shouldBe 0
        }
    }

    // ---- Meld

    // CR 701.42a, 302.6, 702.10b: melded as combat begins, the Throng has haste and attacks in that combat, the others with menace
    @Test
    fun theThrongAttacksInTheCombatItMeldsIn() = scenario {
        alice.battlefield(rats, scavengers, bear)
        bob.battlefield(ogre)
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        expect {
            alice.battlefield.size shouldBe 2
            card(rats).view.characteristics?.name shouldBe "Chattering Throng"
            rats.power shouldBe 5
            bear.power shouldBe 3
            bear hasKeyword Keyword.Menace.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rats, bear)
        allPass()
        assertFails { bob.blocks(ogre to bear) }
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 12 }
    }

    // CR 701.42b, 701.42c: a token named like the partner satisfies the condition and is exiled, but can't be melded: the Rats stay in exile
    @Test
    fun aTokenCantBeMelded() = scenario {
        alice.battlefield(rats, "Island")
        alice.hand(echo)
        bob.battlefield(scavengers)
        alice.casts(echo, target = scavengers)
        resolveAll()
        expect { alice.battlefield has scavengersToken }
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        expect {
            alice.exile has rats
            alice.battlefield lacks rats
            alice.battlefield lacks scavengersToken
            bob.battlefield has scavengers
        }
    }

    // CR 508.4: the tokens' controller chooses for each which player it attacks; neither was declared as an attacker
    @Test
    fun theTownshipsTokensAttackDifferentPlayers() = scenario(players = 3) {
        alice.battlefield(battlements, garrison, *lands("Mountain", 5))
        alice.activates(battlements, ability = 2)
        resolveAll()
        expect {
            card(battlements).view.characteristics?.name shouldBe "Hollowmere, the Twisting Township"
            battlements.tapped shouldBe false
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(battlements, defender = "bob")
        resolveAll()
        targets("bob")
        targets("carol")
        resolveAll()
        expect {
            alice.battlefield.names.count { it == horror } shouldBe 2
            card(horror, 0).tapped shouldBe true
            card(horror, 1).tapped shouldBe true
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 10
            carol.life shouldBe 17
        }
    }

    // ---- Mill and the graveyard

    // CR 601.2a, 601.3: one Zombie creature spell each of your turns, no other creature, and none during another player's turn
    @Test
    fun gretchenCastsOneZombieEachOfYourTurns() = scenario {
        alice.battlefield("Island", *lands("Swamp", 5), *lands("Forest", 2))
        alice.hand(gretchen)
        alice.library(shambler, ghoul, shade, bear, "Swamp", "Swamp", "Swamp")
        bob.library(*lands("Swamp", 5))
        alice.casts(gretchen, paying = listOf("Island", "Swamp", "Swamp#1", "Swamp#2"))
        resolveAll()
        expect { alice.graveyard.size shouldBe 4 }
        assertEquals(listOf(true, true, true, false), listOf(shambler, ghoul, shade, bear).map { canCast(it) })
        alice.casts(shambler)
        resolveAll()
        expect { alice.battlefield has shambler }
        assertEquals(listOf(false, false), listOf(ghoul, shade).map { canCast(it) })
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.passes()
        assertFalse(canCast(shade), "not on Bob's turn, flash or not")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(listOf(true, true, false), listOf(ghoul, shade, bear).map { canCast(it) })
    }

    // CR 105.2c, 608.2c: a colorless artifact and a green creature aren't a colorless creature card
    @Test
    fun theAnglerNeedsAColorlessCreatureCard() = scenario {
        alice.battlefield(angler)
        alice.library(idol, bear, "Island")
        alice.activates(angler)
        resolveAll()
        expect { alice.graveyard.size shouldBe 2 }
        assertEquals(0, face(angler))
    }

    // CR 608.2c, 701.17a: a card milled just now counts
    @Test
    fun theAnglerTransformsForAMilledEldrazi() = scenario {
        alice.battlefield(angler)
        alice.library("Island", husk, "Island")
        alice.activates(angler)
        resolveAll()
        assertEquals(1, face(angler))
        expect { angler.power shouldBe 4 }
    }

    // CR 611.2c, 508.1d: it changes no characteristics, so a creature that arrives later must attack too, any player it likes; only this turn
    @Test
    fun theAnglerfishDrivesEveryOpponentsCreature() = scenario(players = 3) {
        libraries()
        alice.battlefield(angler, *lands("Island", 6))
        backFaceUp(angler)
        bob.battlefield(bear, "Mountain")
        bob.hand(raider)
        carol.battlefield(ogre)
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        carol.passes()
        alice.activates(angler)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(raider)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        assertFails { bob.attacks(bear, defender = "carol") }
        bob.attacks(bear, raider, defender = "carol")
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        perform(Input.DeclareAttackers(carol.id, emptyList()))
        expect { ogre.tapped shouldBe false }
    }

    // ---- Morwenna

    // CR 611.2b, 704.5f: through the turns of both opponents, until her controller's next turn begins
    @Test
    fun morwennaShrinksACreatureUntilYourNextTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(morwenna, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(ogre)
        alice.activates(morwenna, target = ogre)
        resolveAll()
        advanceTo(TurnStep.End, turn = 3)
        expect {
            morwenna.counters(CounterKind.Loyalty) shouldBe 4
            ogre.power shouldBe 1
            ogre.toughness shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { ogre.power shouldBe 3; ogre.toughness shouldBe 3 }
    }

    // CR 608.2c, 608.2d: any creature card in the graveyard after the mill, one just milled or one there before
    @Test
    fun morwennaReturnsAMilledCreature() = scenario {
        alice.battlefield(morwenna, counters = listOf(CounterKind.Loyalty to 3))
        alice.graveyard(ogre)
        alice.library(bear, shock, "Island")
        alice.activates(morwenna, ability = 1)
        resolveAll()
        assertEquals(listOf(bear, ogre).sorted(), offeredCards())
        pick(bear)
        resolveAll()
        expect {
            alice.hand has bear
            alice.graveyard has ogre
            alice.graveyard has shock
        }
    }

    // CR 114.4, 608.2h: X is counted as each trigger resolves, your Zombies only: two, then four more
    @Test
    fun morwennasEmblemMultipliesZombies() = scenario {
        libraries()
        alice.battlefield(morwenna, counters = listOf(CounterKind.Loyalty to 7))
        bob.battlefield(shambler, ghoul)
        alice.activates(morwenna, ability = 2)
        resolveAll()
        expect { alice.battlefield lacks morwenna }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.battlefield.names.count { it == zombieToken } shouldBe 2 }
        advanceTo(TurnStep.End, turn = 2)
        assertTrue(state.stack.isEmpty(), "only at your own end step")
        advanceTo(TurnStep.End, turn = 3)
        resolveAll()
        expect { alice.battlefield.names.count { it == zombieToken } shouldBe 6 }
    }

    // ---- Prowess and cheaper spells

    // CR 601.2f: {4} less for four instants and sorceries (the artifact doesn't count); CR 701.9: the whole hand goes, then three cards
    @Test
    fun theRevelerDiscardsTheWholeHand() = scenario {
        alice.battlefield(*lands("Mountain", 4))
        alice.graveyard(shock, shock, heal, ponder, idol)
        alice.hand(reveler, bear, ogre, giant, boar)
        alice.library(mouse, rat, frog, "Island")
        alice.casts(reveler)
        resolveAll()
        expect {
            alice.battlefield has reveler
            alice.hand.names.map { it!! }.sorted() shouldBe listOf(mouse, rat, frog).sorted()
            alice.graveyard has bear
            alice.graveyard has ogre
            alice.graveyard has giant
            alice.graveyard has boar
            alice.library.size shouldBe 1
        }
    }

    // CR 601.2f, 118.7c: nine cards take off the {6} and nothing of the {R}{R}; with no hand to discard you still draw three
    @Test
    fun theRevelerNeverCostsLessThanItsColoredMana() {
        scenario {
            alice.battlefield("Mountain")
            alice.graveyard(*Array(9) { shock })
            alice.hand(reveler)
            assertFalse(canCast(reveler))
        }
        scenario {
            alice.battlefield("Mountain", "Mountain")
            alice.graveyard(*Array(9) { shock })
            alice.hand(reveler)
            alice.library(mouse, rat, frog, "Island")
            assertTrue(canCast(reveler))
            alice.casts(reveler)
            resolveAll()
            expect {
                alice.battlefield has reveler
                alice.hand.size shouldBe 3
            }
        }
    }

    // CR 106.6: its mana helps cast the sorcery, not the creature
    @Test
    fun theHomunculusPaysForInstantsAndSorceriesOnly() = scenario {
        alice.battlefield(homunculus, *lands("Island", 3))
        alice.hand(bigSpell, husk)
        assertTrue(canCast(bigSpell))
        assertFalse(canCast(husk))
    }

    // CR 603.4: instants and sorceries are counted together, other cards aren't
    @Test
    fun theHomunculusTransformsWithThreeInstantsAndSorceries() {
        fun turned(vararg graveyard: String): Int? {
            var up: Int? = null
            scenario {
                libraries()
                alice.battlefield(homunculus)
                alice.graveyard(*graveyard)
                advanceTo(TurnStep.Upkeep, turn = 3)
                resolveAll()
                up = face(homunculus)
            }
            return up
        }
        assertEquals(1, turned(shock, shock, ponder))
        assertEquals(0, turned(shock, ponder, idol, bear))
    }

    // CR 601.2f, 702.108a: the Reader makes your instants and sorceries cheaper, not your creatures and not an opponent's instants
    @Test
    fun theReaderMakesYourSpellsCheaper() = scenario {
        alice.battlefield(homunculus, *lands("Island", 3))
        backFaceUp(homunculus)
        alice.hand(bigSpell, husk)
        alice.library(mouse, rat, frog)
        bob.battlefield(*lands("Island", 3))
        bob.hand(deluge)
        assertFalse(canCast(husk))
        assertTrue(canCast(bigSpell))
        alice.casts(bigSpell)
        alice.passes()
        assertFalse(canCast(deluge, bob))
        resolveAll()
        expect {
            alice.hand.size shouldBe 3
            homunculus.power shouldBe 4
            homunculus.toughness shouldBe 5
        }
    }

    // CR 702.108a, 613.4c: the prowess bonus makes room for one more activation
    @Test
    fun theSkaabsProwessAddsToItsActivations() = scenario {
        alice.battlefield(skaab, *lands("Island", 4))
        alice.hand(ponder)
        alice.library("Island", "Island")
        alice.casts(ponder)
        resolveAll()
        repeat(3) { alice.activates(skaab) }
        resolveAll()
        expect { skaab.power shouldBe 6; skaab.toughness shouldBe 1 }
    }

    // CR 502.3, 611.2: tapped through its own controller's next untap step, whoever's turns come between
    @Test
    fun theWispFreezesAnOpponentsCreature() = scenario(players = 3) {
        libraries()
        alice.battlefield(wisp, giant, "Mountain")
        alice.hand(shock)
        bob.battlefield(bear)
        carol.battlefield(ogre)
        alice.casts(shock, target = "bob")
        resolveAll()
        assertEquals(setOf(bear, ogre), offeredTargets(wisp, giant, bear, ogre))
        targets(ogre)
        resolveAll()
        expect {
            wisp.power shouldBe 4
            ogre.tapped shouldBe true
            bear.tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { ogre.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 6)
        expect { ogre.tapped shouldBe false }
    }

    // ---- The Asylum, the Evolution

    // CR 608.2c, 608.2e: everyone draws first; then the players choose in turn order and all discard at once
    @Test
    fun everyoneDrawsThenEveryoneDiscards() = scenario(players = 3) {
        alice.battlefield(asylum, "Island", "Island")
        alice.hand(ogre)
        alice.library(bear, "Swamp")
        bob.library(rat, "Swamp")
        carol.hand(giant)
        carol.library(mouse, "Swamp")
        alice.activates(asylum, ability = 1)
        resolveAll()
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        expect { bob.hand has rat; carol.hand.size shouldBe 2 }
        pick(bear)
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player, "Bob's one card is no choice")
        expect { alice.graveyard.size shouldBe 0; bob.graveyard.size shouldBe 0 }
        pick(giant)
        resolveAll()
        expect {
            alice.hand has ogre
            alice.graveyard has bear
            bob.graveyard has rat
            carol.hand has mouse
            carol.graveyard has giant
        }
    }

    // CR 608.2h: a creature of mana value 2 finds one of 4 at most; the spell exiles itself
    @Test
    fun theEvolutionFindsTwoMore() = scenario {
        alice.battlefield(bear, *lands("Forest", 3))
        alice.hand(evolution)
        alice.library(boar, giant, "Island")
        alice.casts(evolution)
        resolveAll()
        assertEquals(listOf(boar), offeredCards())
        pick(boar)
        resolveAll()
        expect {
            alice.battlefield has boar
            alice.graveyard has bear
            alice.exile has evolution
        }
    }

    // CR 202.3c, 713.8: the melded Throng's mana value is 2 + 5, so X is 9; both of its cards go to the graveyard
    @Test
    fun theEvolutionCountsBothCardsOfAMeldedCreature() = scenario {
        alice.battlefield(rats, scavengers, *lands("Forest", 3))
        alice.hand(evolution)
        alice.library(leviathan, colossus, "Island")
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(evolution)
        resolveAll()
        assertEquals(listOf(leviathan), offeredCards())
        pick(leviathan)
        resolveAll()
        expect {
            alice.battlefield has leviathan
            alice.graveyard has rats
            alice.graveyard has scavengers
        }
    }

    // CR 202.3b, 608.2h: a transformed creature's mana value is its front face's, 5, also once it has been sacrificed: X is 7
    @Test
    fun theEvolutionCountsTheFrontFaceOfATransformedCreature() = scenario {
        alice.battlefield(aldric, *lands("Forest", 3))
        backFaceUp(aldric)
        alice.hand(evolution)
        alice.library(sevenDrop, reveler, "Island")
        alice.casts(evolution)
        resolveAll()
        assertEquals(listOf(sevenDrop), offeredCards())
        pick(sevenDrop)
        resolveAll()
        expect { alice.battlefield has sevenDrop }
    }

    // CR 202.3b, 603.10a, 608.2h: the same for the mana value of a transformed creature that died, read by a trigger
    @Test
    fun aDeathTriggerReadsTheFrontFacesManaValue() = scenario {
        alice.battlefield(aldric, tally, "Plains")
        backFaceUp(aldric)
        alice.graveyard(bear)
        alice.library("Island", "Island", "Island")
        alice.hand(cull)
        alice.casts(cull, target = aldric)
        resolveAll()
        expect {
            alice.graveyard has aldric
            alice.hand has bear
        }
    }

    // ---- Attack and block restrictions

    // CR 509.1b
    @Test
    fun theHaunterBlocksOnlyFlyers() = scenario {
        alice.battlefield(bear, flyer)
        bob.battlefield(haunter)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, flyer)
        allPass()
        assertEquals(setOf(emptySet(), setOf("$haunter > $flyer")), offeredBlocks(bob))
        assertFails { bob.blocks(haunter to bear) }
        bob.blocks(haunter to flyer)
    }

    // CR 508.1c, 509.1b: any player's empty hand lets it attack and block, one not in the combat too
    @Test
    fun thePrototypeWaitsForAnEmptyHand() {
        fun Scenario.hands(carolHasACard: Boolean) {
            alice.hand("Island")
            bob.hand("Island")
            if (carolHasACard) carol.hand("Island")
        }
        listOf(true, false).forEach { full ->
            scenario(players = 3) {
                alice.battlefield(prototype)
                hands(full)
                advanceTo(TurnStep.DeclareAttackers)
                if (full) {
                    assertFails { alice.attacks(prototype, defender = "bob") }
                } else {
                    alice.attacks(prototype, defender = "bob")
                    expect { prototype.tapped shouldBe true }
                }
            }
            scenario(players = 3) {
                alice.battlefield(prototype)
                bob.battlefield(bear)
                hands(full)
                turn(number = 2, active = bob)
                advanceTo(TurnStep.DeclareAttackers)
                bob.attacks(bear, defender = "alice")
                allPass()
                // with no block to make she isn't asked for one
                assertEquals(!full, setOf("$prototype > $bear") in offeredBlocks(alice))
            }
        }
    }
}
