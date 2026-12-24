package arcanum.engine.sets.hou

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Hour of Devastation chunk 07 in play: a search of the library and the graveyard for three named cards (a name with a comma among them), the
 * graveyard's one to be found, the library's optional; a cast trigger comparing the spell's mana value with this object's doom counters, its damage
 * the number it had as it triggered (a second spell cast in response, an X spell); a search for a creature card with eternalize or embalm into the
 * graveyard, and a draw for each eternalize or embalm ability activated, not for another ability. */
class HouChunk07SearchUntapAndTriggersScenariosTest {
    private val encouragement = Cards.invent("Hou07 Sylwen's Encouragement", "{4}{G}", "Sorcery",
        "Search your library and graveyard for a card named Forest, a card named Hou07 Thornveil Colossus, and a card named Hou07 Sylwen, Genesis Weaver. " +
            "Reveal those cards, put them into your hand, then shuffle.")
    private val colossus = Cards.invent("Hou07 Thornveil Colossus", "{6}{G}", "Creature — Beast", "", "8/8")
    private val sylwen = Cards.invent("Hou07 Sylwen, Genesis Weaver", "{5}{G}{G}", "Legendary Creature — Elf Druid", "", "4/4")

    private val doomsday = Cards.invent("Hou07 Encroaching Doomsday", "{2}{R}", "Enchantment", """
        This enchantment enters with a doom counter on it.
        Whenever you cast a spell with mana value equal to the number of doom counters on this enchantment, this enchantment deals that much damage to any target. Then put a doom counter on this enchantment.
    """.trimIndent())
    private val glimmer = Cards.invent("Hou07 Glimmer of Hope", "{W}", "Instant", "You gain 1 life.")
    private val surge = Cards.invent("Hou07 Vital Surge", "{X}{W}", "Sorcery", "You gain X life.")
    private val doom = CounterKind.Named("doom")

    private val vizier = Cards.invent("Hou07 Archivist of the Anointed", "{3}{U}", "Creature — Human Cleric", """
        When this creature enters, you may search your library for a creature card with eternalize or embalm, put that card into your graveyard, then shuffle.
        Whenever you activate an eternalize or embalm ability, draw a card.
    """.trimIndent(), "2/4")
    private val acolyte = Cards.invent("Hou07 Gilded Acolyte", "{1}{W}", "Creature — Human Cleric",
        "Embalm {W} ({W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Human Cleric with no mana cost. Embalm only as a sorcery.)",
        "2/2")
    private val khenra = Cards.invent("Hou07 Dune Khenra", "{1}{R}", "Creature — Jackal Warrior",
        "Eternalize {2}{R}{R} ({2}{R}{R}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Jackal Warrior with no mana cost. Eternalize only as a sorcery.)",
        "2/1")
    private val strider = Cards.invent("Hou07 Dune Strider", "{2}{G}", "Creature — Beast", "", "3/3")
    private val golem = Cards.invent("Hou07 Sand Golem", "{3}", "Artifact Creature — Golem", "{1}: This creature gets +1/+0 until end of turn.", "2/2")

    // ---- A search of both zones for named cards

    // CR 701.23a (the library and the graveyard both searched), 701.23b (the Colossus in the public graveyard must be found; the library's Sylwen
    // may stay), 201.2 (one card of each name, "Sylwen, Genesis Weaver" one name), 701.24a
    @Test
    fun encouragementFindsTheGraveyardCardAndMayLeaveTheLibrarys() = scenario {
        alice.graveyard(colossus)
        alice.library("Forest", "Island", sylwen, "Forest")
        alice.hand(encouragement)
        alice.castsWithoutCosts(encouragement)
        resolveAll()
        val search = decision<Decision.ChooseObjects>()
        assertEquals(1 to 3, search.min to search.max)
        assertEquals(setOf(card(colossus), card(sylwen), card("Forest", 0), card("Forest", 1)), search.options.toSet())
        alice.chooses(colossus, "Forest")
        resolveAll()
        expect {
            alice.hand has colossus
            alice.hand has "Forest"
            alice.hand.size shouldBe 2
            alice.library has sylwen
            alice.library.size shouldBe 3
            alice.graveyard lacks colossus
        }
    }

    // CR 701.23b: finding only a Forest from the library leaves the graveyard's Colossus behind, which isn't allowed
    @Test
    fun encouragementCantLeaveTheGraveyardCardBehind() = scenario {
        alice.graveyard(colossus)
        alice.library("Forest", "Island")
        alice.hand(encouragement)
        alice.castsWithoutCosts(encouragement)
        resolveAll()
        assertFailsWith<IllegalArgumentException> { alice.chooses("Forest") }
    }

    // ---- Doom counters

    // CR 603.2 (each 1-mana spell is cast while the enchantment has one doom counter: the second, cast in response to the first trigger, triggers it
    // too; the 2-mana spell before them doesn't), 608.2h + ruling (each deals the number it had as it triggered, 1, though the first resolves after
    // a counter was added), 122.1 (three counters in the end), 202.3e (X counted on the Stack)
    @Test
    fun doomDealsTheNumberOfCountersItHadAsItTriggered() = scenario {
        alice.battlefield(doomsday, counters = listOf(doom to 1))
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(glimmer, glimmer, surge)
        alice.casts(surge, x = 1)
        expect { stack.size shouldBe 1 }
        resolveAll()
        alice.casts(glimmer)
        targets("bob")
        alice.casts(glimmer)
        targets("bob")
        expect { stack.size shouldBe 4 }
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.life shouldBe 23
            doomsday.counters(doom) shouldBe 3
        }
    }

    // CR 202.3e: a spell's X is part of its mana value on the Stack: X = 2 with {W} is 3, as the three counters; 3 damage, then a fourth counter
    @Test
    fun doomCountsTheXOfASpell() = scenario {
        alice.battlefield(doomsday, counters = listOf(doom to 3))
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(surge)
        alice.casts(surge, x = 2)
        targets("bob")
        resolveAll()
        expect {
            bob.life shouldBe 17
            alice.life shouldBe 22
            doomsday.counters(doom) shouldBe 4
        }
    }

    // ---- Eternalize and embalm

    // CR 701.23a: only a creature card with eternalize or embalm is offered (not the plain creature); the found one goes to the graveyard, 701.24a
    @Test
    fun vizierPutsACardWithEternalizeOrEmbalmIntoTheGraveyard() = scenario {
        alice.library(khenra, strider, acolyte, "Island")
        alice.hand(vizier)
        alice.castsWithoutCosts(vizier)
        resolveAll()
        answer(Answer.YesNo(true))
        assertEquals(setOf(card(khenra), card(acolyte)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(khenra)
        resolveAll()
        expect {
            alice.graveyard has khenra
            alice.library has acolyte
            alice.library has strider
            alice.library.size shouldBe 3
        }
    }

    // CR 602.2 + 603.2 (activating the ability triggers it, its draw resolving first), 702.128a, 702.129a (abilities of those keywords, activated
    // from the graveyard, the card exiled to pay for them); the Golem's ability isn't one of them
    @Test
    fun vizierDrawsForEachEternalizeOrEmbalmAbilityActivated() = scenario {
        alice.battlefield(vizier, golem)
        alice.battlefield("Plains", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.graveyard(khenra, acolyte)
        alice.library("Island", "Island", "Island")
        alice.activates(golem, paying = listOf("Mountain"))
        resolveAll()
        expect { alice.hand.size shouldBe 0 }
        alice.activates(acolyte, paying = listOf("Plains"))
        expect { stack.size shouldBe 2 }
        resolveAll()
        expect { alice.hand.size shouldBe 1 }
        assertEquals(1, tokens(acolyte).size)
        alice.activates(khenra)
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            alice.exile has khenra
            alice.exile has acolyte
        }
        assertEquals(1, tokens(khenra).size)
    }
}
