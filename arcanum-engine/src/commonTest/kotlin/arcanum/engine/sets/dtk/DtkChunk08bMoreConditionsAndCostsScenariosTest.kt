package arcanum.engine.sets.dtk

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DTK chunk 08b: rebound for the next spell from your hand, a Dragon revealed or controlled asked by a trigger, mana for face-down cards, permanents that
 * can't be targeted this turn, tokens for each target destroyed, damage by a returned card's mana value, and a creature the size of the card it exiled. */
class DtkChunk08bMoreConditionsAndCostsScenariosTest {
    private val sayra = Cards.invent("Sayra Transcended", "{2}{W}{U}", "Legendary Planeswalker — Narset", """
        [+1]: Look at the top card of your library. If it's a noncreature, nonland card, you may reveal it and put it into your hand.
        [−2]: When you next cast an instant or sorcery spell from your hand this turn, it gains rebound. (Exile the spell as it resolves. At the beginning of your next upkeep, you may cast that card from exile without paying its mana cost.)
        [−9]: You get an emblem with "Your opponents can't cast noncreature spells."
    """, loyalty = "6")
    private val speaker = Cards.invent("Speaker of Stormscale", "{1}{W}", "Creature — Bird Monk", """
        As an additional cost to cast this spell, you may reveal a Dragon card from your hand.
        Defender, flying
        When this creature enters, if you revealed a Dragon card or controlled a Dragon as you cast this spell, draw a card.
    """, "0/4")
    private val schemer = Cards.invent("Mistveil Schemer", "{1}{U}", "Creature — Snake Wizard",
        "{T}: Add {C}. Spend this mana only to cast a face-down creature spell, pay a mana cost to turn a manifested creature face up, or pay a morph cost. (A megamorph cost is a morph cost.)", "0/4")
    private val mastery = Cards.invent("Show of Mastery", "{1}{G}", "Instant", """
        Choose one —
        • Destroy target blue or black noncreature permanent.
        • Permanents you control can't be the targets of blue or black spells your opponents control this turn.
    """)
    private val exemplars = Cards.invent("Cloister Exemplars", "{2}{W}{W}", "Creature — Human Monk", """
        Whenever you cast a noncreature spell, choose one —
        • Tap target creature.
        • This creature gains first strike and lifelink until end of turn.
        • Exile this creature, then return it to the battlefield tapped under its owner's control.
    """, "4/4")
    private val wyrmfall = Cards.invent("Wyrmfall Metamorphosis", "{4}{R}{R}", "Sorcery",
        "Destroy any number of target creatures. For each creature destroyed this way, its controller creates a 4/4 red Dragon creature token with flying.")
    private val epiphany = Cards.invent("Magma Epiphany", "{5}{R}{R}", "Sorcery",
        "Return target instant or sorcery card from your graveyard to your hand. Magma Epiphany deals damage equal to that card's mana value to each creature your opponents control. Exile Magma Epiphany.")
    private val grimoire = Cards.invent("Walking Grimoire", "{3}{U}", "Creature — Avatar", """
        As this creature enters, exile an instant or sorcery card from your graveyard.
        Walking Grimoire's power and toughness are each equal to the exiled card's mana value.
        Whenever this creature deals combat damage, you may sacrifice it. If you do, you may cast the exiled card without paying its mana cost.
    """, "*/*")

    private val bear = Cards.invent("Dtk08b Steppe Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dtk08b Steppe Ox", "{4}{W}", "Creature — Ox", "", "2/6")
    private val statue = Cards.invent("Dtk08b Lasting Statue", "{4}", "Artifact Creature — Golem", "Indestructible", "3/3")
    private val dragon = Cards.invent("Dtk08b Ember Dragon", "{4}{R}", "Creature — Dragon", "Flying", "4/4")
    private val balm = Cards.invent("Dtk08b Quiet Balm", "{0}", "Sorcery", "You gain 2 life.\nFlashback {0}")
    private val calm = Cards.invent("Dtk08b Sudden Calm", "{0}", "Instant", "You gain 3 life.")
    private val ambusher = Cards.invent("Dtk08b Ambusher", "{0}", "Creature — Cat", "Flash", "1/1")
    private val lesson = Cards.invent("Dtk08b Long Lesson", "{2}{G}{G}", "Sorcery", "You gain 7 life.")
    private val slay = Cards.invent("Dtk08b Black Slaying", "{B}", "Instant", "Destroy target creature.")
    private val scorch = Cards.invent("Dtk08b Red Scorching", "{R}", "Instant", "Dtk08b Red Scorching deals 1 damage to target creature.")
    private val binder = Cards.invent("Dtk08b Tide Binder", "{U}", "Creature — Merfolk", "Flash\nWhen you cast this spell, tap target creature.", "1/1")
    private val skulker = Cards.invent("Dtk08b Skulker", "{4}{U}", "Creature — Snake", "Megamorph {1}{U}", "3/3")
    private val cutpurse = Cards.invent("Dtk08b Cutpurse", "{4}{U}", "Creature — Human Rogue", "Disguise {1}{U}", "3/3")
    private val manifesting = Cards.invent("Dtk08b Manifesting", "{U}", "Sorcery", "Manifest the top card of your library.")
    private val cloaking = Cards.invent("Dtk08b Cloaking", "{U}", "Sorcery", "Cloak the top card of your library.")
    private val fervor = Cards.invent("Dtk08b Fervor", "{R}", "Enchantment", "Creatures you control have haste.")

    private fun Scenario.libraries() = listOf(alice, bob).forEach { it.library("Island", "Island", "Island", "Island") }

    private fun Scenario.castable(player: ScenarioPlayer): Set<String?> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().map { nameOf(state.objOrThrow(it.card)) }.toSet()

    private fun Scenario.canTurnUp(name: String): Boolean =
        Engine.options(state, alice.id).filterIsInstance<Input.Activate>().any { it.source == card(name) }

    /** Alice turns [name] face up, the only thing she can do with it, paying as suggested. */
    private fun Scenario.turnsUp(name: String) {
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().first { it.source == card(name) })
        playOut()
    }

    // ---- Rebound for the next spell from your hand

    // CR 603.7b, 702.88a: a spell cast from the graveyard isn't the one it waits for; the next from the hand rebounds, the one after doesn't
    @Test
    fun onlyTheNextSpellFromYourHandGainsRebound() = scenario {
        alice.battlefield(sayra, counters = listOf(CounterKind.Loyalty to 6))
        alice.graveyard(balm)
        alice.hand(lesson, calm)
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        libraries()
        alice.activates(sayra, ability = 1)
        playOut()
        alice.casts(balm, way = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().first { it.card == card(balm) }.way)
        playOut()
        alice.casts(lesson)
        playOut()
        alice.casts(calm)
        playOut()
        expect {
            alice.life shouldBe 32
            lesson.zone shouldBe Zone.Exile
            calm.zone shouldBe Zone.Graveyard
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect {
            alice.life shouldBe 39
            lesson.zone shouldBe Zone.Graveyard
        }
    }

    // CR 114.4, 101.2: each opponent, but not the emblem's owner; creature spells are fine
    @Test
    fun theEmblemStopsOpponentsNoncreatureSpells() = scenario(players = 3) {
        alice.battlefield(sayra, counters = listOf(CounterKind.Loyalty to 9))
        alice.hand(calm)
        bob.hand(calm, ambusher)
        carol.hand(calm, ambusher)
        alice.activatesWithoutCosts(sayra, ability = 2)
        playOut()
        assertTrue(calm in castable(alice))
        alice.passes()
        assertEquals(setOf<String?>(ambusher), castable(bob))
        bob.passes()
        assertEquals(setOf<String?>(ambusher), castable(carol))
    }

    // ---- "When this creature enters, if you revealed a Dragon card or controlled a Dragon as you cast this spell"

    // CR 603.4, 603.10, 608.2h: true again as it resolves, though the creature that was that spell is gone
    @Test
    fun aRevealedDragonDrawsEvenAfterTheCreatureDied() = scenario {
        alice.battlefield("Plains", "Plains", "Swamp")
        alice.hand(speaker, dragon, slay)
        libraries()
        alice.casts(speaker, kicked = 1, choosing = listOf(dragon), paying = listOf("Plains", "Plains#1"))
        resolve()
        alice.casts(slay, target = speaker)
        playOut()
        expect {
            speaker.zone shouldBe Zone.Graveyard
            alice.hand has dragon
            alice.hand.size shouldBe 2
        }
    }

    // CR 601.2i: a Dragon controlled as the spell was cast is enough
    @Test
    fun aControlledDragonDraws() = scenario {
        alice.battlefield("Plains", "Plains", dragon)
        alice.hand(speaker)
        libraries()
        alice.casts(speaker)
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // CR 603.4: a Dragon card kept hidden and an opponent's Dragon don't count
    @Test
    fun noDragonNoCard() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(speaker, dragon)
        bob.battlefield(dragon)
        libraries()
        alice.casts(speaker, kicked = 0)
        playOut()
        expect {
            speaker.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 1
        }
    }

    // ---- Mana for face-down cards

    // CR 106.6, 702.37b, e: a megamorph cost is a morph cost
    @Test
    fun faceDownManaPaysAMegamorphCost() = scenario {
        alice.battlefield(schemer, "Island")
        alice.battlefield(skulker, faceDown = true)
        turnsUp(skulker)
        assertFalse(state.objOrThrow(card(skulker)).faceDown)
        expect {
            skulker.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    // CR 702.168d: a disguise cost isn't a morph cost
    @Test
    fun faceDownManaDoesntPayADisguiseCost() = scenario {
        alice.battlefield(schemer, "Island")
        alice.battlefield(cutpurse, faceDown = true)
        assertFalse(canTurnUp(cutpurse))
    }

    // CR 701.40b: a manifested creature card turns up for its mana cost
    @Test
    fun faceDownManaTurnsUpAManifestedCreature() = scenario {
        alice.battlefield(schemer, "Forest")
        alice.hand(manifesting)
        alice.library(bear)
        alice.castsWithoutCosts(manifesting)
        playOut()
        turnsUp(bear)
        assertFalse(state.objOrThrow(card(bear)).faceDown)
    }

    // CR 701.58b: a cloaked creature isn't a manifested one
    @Test
    fun faceDownManaDoesntTurnUpACloakedCreature() = scenario {
        alice.battlefield(schemer, "Forest")
        alice.hand(cloaking)
        alice.library(bear)
        alice.castsWithoutCosts(cloaking)
        playOut()
        assertTrue(state.objOrThrow(card(bear)).faceDown)
        assertFalse(canTurnUp(bear))
    }

    // CR 701.40b, 701.40c: a manifested card with disguise may be turned up for either cost, but this mana pays only its mana cost, {4}{U}
    @Test
    fun faceDownManaDoesntPayAManifestedCardsDisguiseCost() = scenario {
        alice.battlefield(schemer, "Island")
        alice.hand(manifesting)
        alice.library(cutpurse)
        alice.castsWithoutCosts(manifesting)
        playOut()
        assertTrue(state.objOrThrow(card(cutpurse)).faceDown)
        assertFalse(canTurnUp(cutpurse))
    }

    // CR 106.6, 702.37a: the {3} of a face-down creature spell, not a face-up one's {4}
    @Test
    fun faceDownManaCastsAFaceDownCreature() = scenario {
        alice.battlefield(schemer, "Island", "Island", "Island")
        alice.hand(skulker, statue)
        assertEquals(setOf<String?>(skulker), castable(alice))
        alice.casts(skulker, way = alternativeOf(skulker, Keyword.Morph))
        playOut()
        assertTrue(state.objOrThrow(card(skulker)).faceDown)
    }

    // ---- "can't be the targets of blue or black spells your opponents control this turn"

    // CR 115.1, 611.2c: also a creature that came later; not red spells, abilities (a blue spell's own trigger included, CR 113.7), your own spells or
    // another player's creatures
    @Test
    fun yourPermanentsCantBeTargetedByBlueOrBlackSpells() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Swamp", bear)
        alice.hand(mastery, ambusher, slay)
        bob.battlefield("Swamp", "Mountain", "Island")
        bob.hand(slay, scorch, binder)
        carol.battlefield(ox)
        alice.casts(mastery, modes = listOf(1), paying = listOf("Forest", "Forest#1"))
        playOut()
        alice.casts(ambusher)
        playOut()
        alice.passes()
        assertFails { bob.casts(slay, target = bear) }
    }

    @Test
    fun otherSpellsAndAbilitiesStillTargetThem() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Swamp", ox)
        alice.hand(mastery, ambusher, slay)
        bob.battlefield("Swamp", "Mountain", "Island")
        bob.hand(slay, scorch, binder)
        carol.battlefield(bear)
        alice.casts(mastery, modes = listOf(1), paying = listOf("Forest", "Forest#1"))
        playOut()
        alice.casts(ambusher)
        playOut()
        alice.passes()
        bob.casts(scorch, target = ox)
        bob.casts(binder)
        playOut(ox)
        expect {
            ox.view.obj?.damage shouldBe 1
            ox.view.obj?.tapped shouldBe true
        }
        // the only creature bob's black spell could take is carol's: alice's newcomer is protected too
        alice.passes()
        assertFails { bob.casts(slay, target = ambusher) }
    }

    @Test
    fun yourOwnBlackSpellAndOthersCreaturesAreUnaffected() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Swamp", ox)
        alice.hand(mastery, slay)
        bob.battlefield("Swamp")
        bob.hand(slay)
        carol.battlefield(bear)
        alice.casts(mastery, modes = listOf(1), paying = listOf("Forest", "Forest#1"))
        playOut()
        alice.casts(slay, target = ox)
        playOut()
        alice.passes()
        bob.casts(slay, target = bear)
        playOut()
        expect {
            ox.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Graveyard
        }
    }

    // ---- Modes of a cast trigger

    // CR 400.7, 110.5b: it returns as a new object, tapped
    @Test
    fun exemplarsReturnTapped() = scenario {
        alice.battlefield(exemplars)
        alice.hand(calm)
        val before = card(exemplars)
        alice.casts(calm)
        modes(2)
        playOut()
        expect {
            exemplars.zone shouldBe Zone.Battlefield
            exemplars.view.obj?.tapped shouldBe true
        }
        assertTrue(card(exemplars) != before)
    }

    // ---- "For each creature destroyed this way" of any number of targets

    // CR 608.2h, 701.8a, 702.12b: each destroyed creature's controller gets a Dragon; the indestructible one wasn't destroyed
    @Test
    fun eachDestroyedCreaturesControllerGetsADragon() = scenario(players = 3) {
        alice.battlefield(bear)
        bob.battlefield(ox, ambusher)
        carol.battlefield(statue)
        alice.hand(wyrmfall)
        alice.castsWithoutCosts(wyrmfall, targets = listOf(bear, ox, ambusher, statue))
        playOut()
        val dragons = state.objects.values.filter { it.token && it.zone == Zone.Battlefield }.map { it.controller }
        assertEquals(mapOf(alice.id to 1, bob.id to 2), dragons.filterNotNull().groupingBy { it }.eachCount())
        expect {
            statue.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Graveyard
        }
    }

    // ---- Damage by the returned card's mana value

    // CR 608.2h, 202.3: 4 damage to each creature of each opponent, none of yours; the spell exiles itself
    @Test
    fun theReturnedCardsManaValueIsDealtToOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(statue)
        bob.battlefield(bear)
        carol.battlefield(ox)
        alice.graveyard(lesson)
        alice.hand(epiphany)
        alice.castsWithoutCosts(epiphany, target = lesson)
        playOut()
        expect {
            alice.hand has lesson
            bear.zone shouldBe Zone.Graveyard
            ox.view.obj?.damage shouldBe 4
            statue.view.obj?.damage shouldBe 0
            epiphany.zone shouldBe Zone.Exile
        }
    }

    // ---- A creature the size of the card it exiled

    // CR 607.2a, 604.3, 118.12: a 4/4 for the card of mana value 4; sacrificed after its combat damage, the card is cast for nothing
    @Test
    fun theGrimoireIsAsBigAsItsCardAndCastsIt() = scenario {
        alice.battlefield(fervor)
        alice.graveyard(lesson, calm)
        alice.hand(grimoire)
        alice.castsWithoutCosts(grimoire)
        playOut(lesson)
        expect {
            lesson.zone shouldBe Zone.Exile
            calm.zone shouldBe Zone.Graveyard
            grimoire.power shouldBe 4
            grimoire.toughness shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(grimoire)
        playOut()
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            bob.life shouldBe 16
            grimoire.zone shouldBe Zone.Graveyard
            alice.life shouldBe 27
            lesson.zone shouldBe Zone.Graveyard
        }
    }

    // CR 118.12: not sacrificed, nothing is cast
    @Test
    fun theGrimoireKeptCastsNothing() = scenario {
        alice.battlefield(fervor)
        alice.graveyard(lesson)
        alice.hand(grimoire)
        alice.castsWithoutCosts(grimoire)
        playOut(lesson)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(grimoire)
        advanceTo(TurnStep.CombatDamage)
        playOut(may = false)
        expect {
            bob.life shouldBe 16
            grimoire.zone shouldBe Zone.Battlefield
            alice.life shouldBe 20
            lesson.zone shouldBe Zone.Exile
        }
    }

    // CR 704.5f: with no such card in your graveyard (an opponent's doesn't count) it is 0/0
    @Test
    fun theGrimoireWithoutACardDies() = scenario {
        alice.graveyard(bear)
        bob.graveyard(lesson)
        alice.hand(grimoire)
        alice.castsWithoutCosts(grimoire)
        playOut(lesson)
        expect {
            grimoire.zone shouldBe Zone.Graveyard
            lesson.zone shouldBe Zone.Graveyard
        }
    }

    // CR 400.7: a card that left exile is no longer the exiled card
    @Test
    fun theGrimoireDiesWhenItsCardLeavesExile() = scenario {
        alice.graveyard(lesson)
        alice.hand(grimoire)
        alice.castsWithoutCosts(grimoire)
        playOut(lesson)
        move(lesson, Zone.Graveyard)
        settle()
        expect { grimoire.zone shouldBe Zone.Graveyard }
    }
}
