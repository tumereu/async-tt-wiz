package arcanum.engine.resolution

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.rtr.resolveAll
import arcanum.engine.sets.rtr.may
import arcanum.engine.sets.rtr.ownAlternative
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Problem report 6QKG9L follow-up (owner, 2026-12-15): the other questions a "for each" step asks once per object say which object
 * they are about ([arcanum.engine.Pending.about]) and ask in their own words: a number of counters for each other creature, an
 * Equipment for each token, a cast of each copy in the order chosen, and a permanent of each permanent type, each question naming
 * its type.
 */
class PerObjectQuestionsScenariosTest {
    private fun Scenario.named(ids: List<arcanum.engine.state.ObjectId>) = ids.map { state.obj(it)?.definition?.faces?.firstOrNull()?.name }

    // CR 122.5, 608.2c: "move any number of +1/+1 counters from this creature onto other creatures" asks how many for one creature at a time,
    // the question about that creature, each step listing both creatures (Pending.group) and the first's answer kept while the second is asked
    @Test fun movingCountersAsksTheNumberForOneCreatureAtATime() = scenario {
        val elder = Cards.invent("Recalled Test Elder", "{3}{G}", "Creature — Elemental", """
            At the beginning of your upkeep, you may move any number of +1/+1 counters from this creature onto other creatures.
        """, "0/3")
        val grazer = Cards.invent("Thornback Test Grazer", "{1}{G}", "Creature — Beast", "", "2/2")
        val picket = Cards.invent("Watchful Test Picket", "{1}{W}", "Creature — Soldier", "Vigilance", "2/2")
        alice.battlefield(elder, counters = listOf(CounterKind.PowerToughness(1, 1) to 3))
        alice.battlefield(grazer, picket)
        aliceUpkeep()
        resolveAll()
        answer(Answer.YesNo(true))
        val first = state.pending!!
        assertTrue(first.decision is Decision.ChooseNumber, "a number: ${first.decision}")
        assertEquals(listOf(listOf(grazer), listOf(picket)), first.group.map { named(it) })
        assertEquals(listOf(grazer), named(first.about))
        answer(Answer.Number(2))
        val second = state.pending!!
        assertEquals(listOf(picket), named(second.about))
        assertEquals(listOf(first.about to Answer.Number(2)), second.answered.map { it.about to it.answer })
        answer(Answer.Number(1))
        expect {
            grazer.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            picket.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    // CR 122.6, 122.5, 608.2c: the same move on an enters trigger of a creature entering with three counters: one number per other creature
    @Test fun movingCountersOnEnteringAsksPerCreature() = scenario {
        val hoarder = Cards.invent("Test Ember Hoarder", "{0}", "Creature — Elemental", """
            This creature enters with three +1/+1 counters on it.
            When this creature enters, you may move any number of +1/+1 counters from this creature onto other creatures.
        """, "0/1")
        val goat = Cards.invent("Test Lone Goat", "{0}", "Creature — Goat", "", "1/1")
        alice.battlefield(goat)
        alice.hand(hoarder)
        alice.casts(hoarder)
        resolveAll()
        answer(Answer.YesNo(true))
        assertEquals(listOf(goat), named(state.pending!!.about))
        assertEquals(3, decision<Decision.ChooseNumber>().max)
        answer(Answer.Number(3))
        expect { goat.counters(CounterKind.PowerToughness(1, 1)) shouldBe 3 }
    }

    // CR 608.2c: "For each of those tokens, you may attach an Equipment you control to it": one question per token, about that token, asked
    // with the card's "you may" sentence (no sentence says "choose")
    @Test fun anEquipmentForEachTokenIsAskedInTheCardsWords() = scenario {
        val text = "For each of those tokens, you may attach an Equipment you control to it."
        val crew = Cards.invent("Headlong Test Crew", "{3}{R}", "Sorcery",
            "Create X 2/1 red Dwarf Berserker creature tokens, where X is the number of Vehicles you control plus the number of Equipment you control. $text")
        val blade = Cards.invent("Test Ember Blade", "{1}", "Artifact — Equipment", "Equip {1}")
        val axe = Cards.invent("Test Ember Axe", "{1}", "Artifact — Equipment", "Equip {1}")
        alice.battlefield(blade, axe, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(crew)
        alice.casts(crew)
        allPass()
        val first = state.pending!!
        val choose = decision<Decision.ChooseObjects>()
        assertEquals(text, choose.text)
        assertEquals(listOf("Dwarf Berserker Token"), named(first.about))
        assertEquals(2, first.group.size)
        answer(Answer.Objects(choose.options.filter { it == card(blade) }))
        assertEquals(text, decision<Decision.ChooseObjects>().text)
        assertTrue(state.pending!!.about != first.about, "the other token")
        answer(Answer.Objects(emptyList()))
        resolveAll()
        assertEquals(first.about.single(), (state.obj(card(blade))?.attachedTo as? arcanum.engine.state.TargetRef.Object)?.id)
    }

    // CR 608.2f, 608.2g: the overloaded Mastery casts each copy in the order chosen: each "you may cast" names its card and is about it alone
    // (what comes next isn't known: the order is chosen as it goes)
    @Test fun eachCopyIsAskedAboutAloneByName() = scenario {
        val mastery = Cards.invent("Quarrix's Test Mastery", "{3}{R}", "Sorcery", """
            Exile target card that's an instant or sorcery from your graveyard. For each card exiled this way, copy it, and you may cast the copy without paying its mana cost. Exile Quarrix's Test Mastery.
            Overload {5}{R}{R}{R} (You may cast this spell for its overload cost. If you do, change "target" in its text to "each.")
        """)
        val insight = Cards.invent("Tidewhisper Test Insight", "{1}{U}", "Instant", "Draw a card.")
        val mend = Cards.invent("Dawnmend Test Prayer", "{1}{W}", "Instant", "You gain 2 life.")
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.library("Island", "Island")
        alice.hand(mastery)
        alice.graveyard(insight, mend)
        alice.casts(mastery, way = ownAlternative(mastery))
        resolve()
        alice.chooses(mend)
        assertEquals("Cast $mend without paying its mana cost?", decision<Decision.May>().text)
        assertEquals(listOf(mend), named(state.pending!!.about))
        assertEquals(listOf(listOf(mend)), state.pending!!.group.map { named(it) })
        may(true)
        assertEquals("Cast $insight without paying its mana cost?", decision<Decision.May>().text)
        assertEquals(listOf(listOf(insight)), state.pending!!.group.map { named(it) })
        may(true)
    }

    // CR 110.4, 701.21a, 101.4: "Each opponent chooses a permanent they control of each permanent type": with three players Bob, then Carol,
    // choose for each type in turn order; every question names its type, never the whole sentence six times over
    @Test fun eachPermanentTypeQuestionNamesItsType() = scenario(players = 3) {
        val carol = players[2]
        val morwen = Cards.invent("Morwen, Test Sovereign", "{4}{B}{B}", "Legendary Planeswalker — Liliana", """
            [+1]: Create a 2/2 black Zombie creature token.
            [−9]: Each opponent chooses a permanent they control of each permanent type and sacrifices the rest.
        """, loyalty = "6")
        val golem = Cards.invent("Eightfold Test Golem", "{3}", "Artifact Creature — Golem", "", "3/3")
        val ox = Cards.invent("Eightfold Test Ox", "{2}{G}", "Creature — Ox", "", "3/4")
        val elk = Cards.invent("Eightfold Test Elk", "{2}{G}", "Creature — Elk", "", "3/3")
        alice.battlefield(morwen, counters = listOf(CounterKind.Loyalty to 10))
        bob.battlefield(golem, ox, "Forest", "Forest")
        carol.battlefield(elk, ox, "Forest")
        alice.activates(morwen, ability = 1)
        resolve()
        val asked = mutableListOf<String>()
        var guard = 10
        while (pending is Decision.ChooseObjects && guard-- > 0) {
            val d = decision<Decision.ChooseObjects>()
            asked += "${d.player.value}: ${d.text}"
            answer(Answer.Objects(listOf(d.options.first())))
        }
        assertEquals(listOf("${bob.id.value}: Choose a creature you control.", "${carol.id.value}: Choose a creature you control.",
            "${bob.id.value}: Choose a land you control."), asked)
        resolveAll()
        expect {
            bob.battlefield has golem
            bob.battlefield.names.count { it == "Forest" } shouldBe 1
        }
    }
}
