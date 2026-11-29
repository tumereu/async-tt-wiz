package arcanum.engine.view

import arcanum.api.Zone
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.state.Bindings
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectStatus
import kotlin.test.Test
import kotlin.test.assertEquals

/** The links the view gives each object ([ObjectView.links]), both ways, for a host's Inspect. */
class ObjectLinksTest {
    private fun Scenario.links(name: String, zone: Zone? = null) = view()[card(name, zone = zone)]!!.links

    private fun Scenario.settle(vararg targets: String) {
        var guard = 20
        while (guard-- > 0 && (pending != null || state.stack.isNotEmpty())) {
            when (val d = pending) {
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(d.min.coerceAtLeast(1))))
                is Decision.Targets -> answer(Answer.Targets(targets.map { target(it) }.filter { it in d.options }.take(d.max ?: 1)))
                is Decision.May -> answer(Answer.YesNo(true))
                null -> allPass()
                else -> return
            }
        }
    }

    // CR 610.3: the card exiled until the artifact leaves the battlefield is held by it, and holds it the other way
    @Test
    fun anExileUntilItLeavesLinksBothWays() = scenario {
        alice.battlefield("Plains")
        alice.hand("Pocket Rift")
        bob.battlefield("Elvish Seer")
        alice.casts("Pocket Rift")
        allPass()
        settle("Elvish Seer")
        expect { bob.exile has "Elvish Seer" }
        val rift = card("Pocket Rift")
        val seer = card("Elvish Seer")
        assertEquals(listOf(ObjectLink(LinkKind.Holds(), listOf(seer))), links("Pocket Rift"))
        assertEquals(listOf(ObjectLink(LinkKind.HeldBy(), listOf(rift))), links("Elvish Seer"))
    }

    // CR 610.3: a creature's enters trigger exiling an opponent's creature until it leaves (Banisher Priest's template)
    @Test
    fun aCreatureExilingUntilItLeavesHoldsTheCard() = scenario {
        val cub = arcanum.engine.cards.Cards.invent("OL Banisher Cub", "{1}{W}", "Creature — Cat Cleric",
            "When this creature enters, exile target creature an opponent controls until this creature leaves the battlefield.", "2/2")
        alice.battlefield("Plains", "Plains")
        alice.hand(cub)
        bob.battlefield("Elvish Seer")
        alice.casts(cub)
        allPass()
        settle("Elvish Seer")
        expect { bob.exile has "Elvish Seer" }
        assertEquals(listOf(ObjectLink(LinkKind.Holds(), listOf(card("Elvish Seer")))), links(cub))
        assertEquals(listOf(ObjectLink(LinkKind.HeldBy(), listOf(card(cub)))), links("Elvish Seer"))
    }

    // CR 702.75a, 607.2a: hideaway's face-down card is the creature's linked memory under the keyword's id, and the card knows
    // what keeps it
    @Test
    fun aHideawayCardIsRememberedByItsPermanent() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand("Seer of Morrows")
        alice.library("Doomfire", "Island", "Island", "Island", "Mountain")
        alice.casts("Seer of Morrows")
        allPass()
        var guard = 10
        while (guard-- > 0 && (pending != null || state.stack.isNotEmpty())) {
            when (pending) {
                is Decision.ChooseObjects -> answer(Answer.Objects(listOf(card("Doomfire"))))
                null -> allPass()
                else -> settle()
            }
        }
        expect { alice.exile has "Doomfire" }
        assertEquals(listOf(ObjectLink(LinkKind.Remembers(arcanum.api.Keyword.Hideaway.Kind.id), listOf(card("Doomfire")))),
            links("Seer of Morrows"))
        assertEquals(listOf(ObjectLink(LinkKind.RememberedBy(arcanum.api.Keyword.Hideaway.Kind.id), listOf(card("Seer of Morrows")))),
            links("Doomfire"))
    }

    // CR 702.55b: a card exiled haunting a creature haunts it (its memory under haunt's id); the creature is haunted by it. CR 702.95b:
    // each of a soulbond pair is paired with the other. CR 400.7: a remembered card that has left its zone since is no longer linked
    @Test
    fun hauntingPairsAndGoneCards() = scenario {
        alice.battlefield("Elvish Seer", "Thicketwood Elves")
        alice.exile("Doomfire")
        bob.battlefield("Plains")
        val seer = card("Elvish Seer")
        val elves = card("Thicketwood Elves")
        val doomfire = card("Doomfire")
        state._objects[doomfire] = state.objOrThrow(doomfire).copy(linked = Bindings.EMPTY.with(arcanum.api.Keyword.Haunt.id,
            NamedValue.Objects(listOf(seer))))
        state._objects[seer] = state.objOrThrow(seer).copy(statuses = listOf(ObjectStatus.PairedWith(elves, alice.id)),
            linked = Bindings.EMPTY.with("exiled", NamedValue.Objects(listOf(ObjectId.Card((doomfire as ObjectId.Card).card, 7)))))
        state._objects[elves] = state.objOrThrow(elves).copy(statuses = listOf(ObjectStatus.PairedWith(seer, alice.id)))
        assertEquals(listOf(ObjectLink(LinkKind.Haunts, listOf(seer))), links("Doomfire"))
        assertEquals(setOf(ObjectLink(LinkKind.HauntedBy, listOf(doomfire)), ObjectLink(LinkKind.PairedWith, listOf(elves))),
            links("Elvish Seer").toSet())
        assertEquals(listOf(ObjectLink(LinkKind.PairedWith, listOf(seer))), links("Thicketwood Elves"))
    }
}
