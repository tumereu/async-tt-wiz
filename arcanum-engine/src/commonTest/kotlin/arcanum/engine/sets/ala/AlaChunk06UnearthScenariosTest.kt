package arcanum.engine.sets.ala

import arcanum.api.Ability
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ths.fightOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * ALA chunk 06 in play: the invented names carry the oracle text of Corpse Connoisseur, Dregscape Zombie, Fire-Field Ogre, Hell's Thunder, Kederekt
 * Leviathan, Scourge Devil, Sedraxis Specter, Undead Leotau and Vithian Stinger, creatures with unearth (CR 702.84).
 */
class AlaChunk06UnearthScenariosTest {
    private val curator = Cards.invent("Bonelore Curator", "{4}{B}", "Creature — Zombie Wizard", """
        When this creature enters, you may search your library for a creature card, put that card into your graveyard, then shuffle.
        Unearth {3}{B}
    """, "3/3")
    private val shambler = Cards.invent("Ashmire Shambler", "{1}{B}", "Creature — Zombie", "Unearth {B}", "2/1")
    private val cinderOgre = Cards.invent("Cinderfield Ogre", "{1}{U}{B}{R}", "Creature — Ogre Mutant", """
        First strike
        Unearth {U}{B}{R}
    """, "4/2")
    private val squall = Cards.invent("Perdition's Squall", "{1}{R}{R}", "Creature — Elemental", """
        Flying, haste
        At the beginning of the end step, sacrifice this creature.
        Unearth {4}{R}
    """, "4/4")
    private val leviathan = Cards.invent("Drownreef Leviathan", "{6}{U}{U}", "Creature — Leviathan", """
        When this creature enters, return all other nonland permanents to their owners' hands.
        Unearth {6}{U}
    """, "5/5")
    private val devil = Cards.invent("Goadwhip Devil", "{4}{R}", "Creature — Devil", """
        When this creature enters, creatures you control get +1/+0 until end of turn.
        Unearth {2}{R}
    """, "3/3")
    private val specter = Cards.invent("Ruinwail Specter", "{U}{B}{R}", "Creature — Specter", """
        Flying
        Whenever this creature deals combat damage to a player, that player discards a card.
        Unearth {1}{B}
    """, "3/2")
    private val panther = Cards.invent("Gravepelt Panther", "{5}{B}", "Creature — Zombie Cat", """
        {R}: This creature gets +1/-1 until end of turn.
        Unearth {2}{B}
    """, "3/4")
    private val stinger = Cards.invent("Embertongue Stinger", "{2}{R}", "Creature — Human Shaman", """
        {T}: This creature deals 1 damage to any target.
        Unearth {1}{R}
    """, "0/1")

    private val bear = Cards.invent("Ala06 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Ala06 Ox", "{1}{W}", "Creature — Ox", "", "1/4")
    private val ogre = Cards.invent("Ala06 Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val trinket = Cards.invent("Ala06 Trinket", "{1}", "Artifact", "")
    private val notes = Cards.invent("Ala06 Notes", "{U}", "Sorcery", "Draw a card.")

    private fun Scenario.libraries() = players.forEach { it.library("Plains", "Plains", "Plains") }

    private fun lands(name: String, count: Int) = Array(count) { name }

    /** Alice unearths [name] (always the last of its activated abilities), and the unearth ability resolves. */
    private fun Scenario.unearths(name: String, paying: List<String>? = null) {
        val last = view()[card(name)]!!.characteristics!!.abilities.count { it.ability is Ability.Activated } - 1
        alice.activates(name, ability = last, paying = paying)
        allPass()
    }

    private fun Scenario.canUnearth(name: String, player: ScenarioPlayer = alice) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Ashmire Shambler (Dregscape Zombie)

    // CR 702.84a, 602.5d: only its owner, in a main phase of their own turn with an empty Stack
    @Test
    fun unearthIsActivatedOnlyWhenASorceryCouldBeCast() = scenario {
        alice.battlefield("Swamp", "Island")
        alice.graveyard(shambler)
        alice.hand(notes)
        bob.battlefield("Swamp")
        libraries()
        assertEquals(true, canUnearth(shambler))
        alice.casts(notes, paying = listOf("Island"))
        assertEquals(false, canUnearth(shambler))
        allPass()
        assertEquals(true, canUnearth(shambler))
        advanceTo(TurnStep.BeginningOfCombat)
        assertEquals(alice.id, state.priority.holder)
        assertEquals(false, canUnearth(shambler))
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(false, canUnearth(shambler, bob))
        bob.passes()
        assertEquals(false, canUnearth(shambler))
    }

    // ---- Bonelore Curator (Corpse Connoisseur)

    // CR 701.23a, 702.84a: only a creature card is found, and the one put into the graveyard can be unearthed at once
    @Test
    fun theCuratorBuriesACreatureToUnearth() = scenario {
        alice.battlefield(*lands("Swamp", 6))
        alice.hand(curator)
        alice.library("Island", shambler, "Plains")
        bob.library("Plains")
        alice.casts(curator)
        resolveAll()
        may(true)
        assertFails { alice.chooses("Island") }
        alice.chooses(shambler)
        resolveAll()
        expect {
            alice.graveyard.names shouldBe listOf(shambler)
            alice.library.size shouldBe 2
        }
        unearths(shambler)
        expect {
            alice.battlefield has shambler
            shambler hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(curator) }
        alice.attacks(shambler)
        advanceTo(TurnStep.End)
        playOut()
        expect {
            bob.life shouldBe 18
            alice.exile has shambler
            alice.battlefield has curator
        }
    }

    // CR 603.5
    @Test
    fun theCuratorNeedNotSearch() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.hand(curator)
        alice.library("Island", shambler)
        alice.casts(curator)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            alice.graveyard.isEmpty()
            alice.library.names shouldBe listOf("Island", shambler)
        }
    }

    // ---- Cinderfield Ogre (Fire-Field Ogre)

    // CR 702.7b, 702.84a: the card keeps first strike as an unearthed creature
    @Test
    fun theUnearthedOgreStrikesFirst() = scenario {
        alice.battlefield("Island", "Swamp", "Mountain")
        alice.graveyard(cinderOgre)
        bob.battlefield(ogre)
        unearths(cinderOgre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cinderOgre)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to cinderOgre)
        fightOut()
        expect {
            bob.graveyard has ogre
            alice.battlefield has cinderOgre
        }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.exile has cinderOgre }
    }

    // ---- Perdition's Squall (Hell's Thunder)

    // CR 513.1, 701.21a: cast, it is sacrificed at the end step of whichever turn it is
    @Test
    fun theSquallIsSacrificedAtAnyEndStep() {
        scenario {
            alice.battlefield(*lands("Mountain", 3))
            alice.hand(squall)
            alice.casts(squall)
            resolveAll()
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(squall)
            advanceTo(TurnStep.End)
            playOut()
            expect {
                bob.life shouldBe 16
                alice.graveyard has squall
            }
        }
        scenario {
            alice.battlefield(squall)
            turn(number = 2, active = bob)
            advanceTo(TurnStep.End, turn = 2)
            playOut()
            expect { alice.graveyard has squall }
        }
    }

    // CR 603.3b, 702.84a: unearthed, its sacrifice and the exile wait for the same end step: in either order it ends in exile
    @Test
    fun theUnearthedSquallIsExiledInEitherOrder() {
        for (reversed in listOf(false, true)) scenario {
            alice.battlefield(*lands("Mountain", 5))
            alice.graveyard(squall)
            unearths(squall)
            advanceTo(TurnStep.End)
            val order = decision<Decision.OrderTriggers>().triggers.map { it.index }
            assertEquals(2, order.size)
            answer(Answer.Order(if (reversed) order.reversed() else order))
            playOut()
            expect {
                alice.exile has squall
                alice.graveyard.isEmpty()
            }
        }
    }

    // ---- Drownreef Leviathan (Kederekt Leviathan)

    // CR 400.3, 702.84a: everyone's other nonland permanents go to their owners' hands, another unearthed creature to exile instead
    @Test
    fun theLeviathanReturnsEverythingElse() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 7), "Swamp", trinket)
        alice.graveyard(leviathan, shambler)
        bob.battlefield(bear, "Forest")
        carol.battlefield(ox)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(ox), duration = Duration.Indefinitely)
        unearths(shambler, paying = listOf("Swamp"))
        unearths(leviathan)
        resolveAll()
        expect {
            alice.battlefield.names.filter { it != "Island" && it != "Swamp" } shouldBe listOf(leviathan)
            alice.hand.names shouldBe listOf(trinket)
            alice.exile.names shouldBe listOf(shambler)
            bob.hand.names shouldBe listOf(bear)
            bob.battlefield.names shouldBe listOf("Forest")
            carol.hand.names shouldBe listOf(ox)
        }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.exile has leviathan }
    }

    // ---- Goadwhip Devil (Scourge Devil)

    // CR 611.2c: the creatures you control as the ability resolves, itself among them, not one that enters later
    @Test
    fun theUnearthedDevilPumpsItselfAndTheCreaturesAlreadyThere() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Forest", "Forest", ox)
        alice.graveyard(devil)
        alice.hand(bear)
        bob.battlefield(ogre)
        libraries()
        unearths(devil, paying = listOf("Mountain", "Mountain", "Mountain"))
        resolveAll()
        alice.casts(bear)
        resolveAll()
        expect { listOf(devil.power, ox.power, bear.power, ogre.power) shouldBe listOf(4, 2, 2, 4) }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            ox.power shouldBe 1
            alice.exile has devil
        }
    }

    // ---- Ruinwail Specter (Sedraxis Specter)

    // CR 510.2, 701.9b: the player it damaged discards, a card of their choice
    @Test
    fun theUnearthedSpecterMakesTheDamagedPlayerDiscard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(specter)
        bob.hand(ogre)
        carol.hand(bear, ox)
        unearths(specter)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(specter, defender = "carol")
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(ox)
        expect {
            carol.life shouldBe 17
            carol.graveyard.names shouldBe listOf(ox)
            carol.hand.names shouldBe listOf(bear)
            bob.hand.size shouldBe 1
        }
    }

    // ---- Gravepelt Panther (Undead Leotau)

    // CR 704.5f, 702.84a: toughness 0 would put it into the graveyard: exiled instead; not unearthed it goes there
    @Test
    fun thePantherShrinksToNothing() {
        for (unearthed in listOf(true, false)) scenario {
            alice.battlefield("Swamp", "Swamp", "Swamp", *lands("Mountain", 4))
            if (unearthed) alice.graveyard(panther) else alice.battlefield(panther)
            if (unearthed) unearths(panther, paying = lands("Swamp", 3).toList())
            repeat(3) {
                alice.activates(panther)
                playOut()
            }
            expect { listOf(panther.power, panther.toughness) shouldBe listOf(6, 1) }
            alice.activates(panther)
            playOut()
            expect { (if (unearthed) alice.exile else alice.graveyard) has panther }
        }
    }

    // ---- Embertongue Stinger (Vithian Stinger)

    // CR 302.6, 702.10c: haste lets it use its {T} ability the turn it comes back
    @Test
    fun theUnearthedStingerStingsAtOnce() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain")
        alice.graveyard(stinger)
        unearths(stinger)
        alice.activates(stinger, target = "carol")
        playOut()
        expect {
            listOf(bob.life, carol.life) shouldBe listOf(20, 19)
            stinger.tapped shouldBe true
        }
    }
}
