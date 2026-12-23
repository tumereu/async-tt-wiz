package arcanum.engine.sets.xln

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.engine.Engine
import arcanum.engine.input.Input
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * XLN chunk 06 in play: the invented names carry the oracle text of Arcane Adaptation, Bloodcrazed Paladin and Sorcerous Spyglass. The
 * chunk's other cards play as wordings other sets already play and are parser tests only.
 */
class XlnChunk06ReplacementScenariosTest {
    private val lineage = Cards.invent("Mutable Lineage", "{2}{U}", "Enchantment", """
        As this enchantment enters, choose a creature type.
        Creatures you control are the chosen type in addition to their other types. The same is true for creature spells you control and creature cards you own that aren't on the battlefield.
    """)
    private val templar = Cards.invent("Gorebound Templar", "{1}{B}", "Creature — Vampire Knight", """
        Flash
        This creature enters with a +1/+1 counter on it for each creature that died this turn.
    """, "1/1")
    private val glass = Cards.invent("Seer's Looking Glass", "{2}", "Artifact", """
        As this artifact enters, look at an opponent's hand, then choose any card name.
        Activated abilities of sources with the chosen name can't be activated unless they're mana abilities.
    """)

    private val reaping = Cards.invent("Twin Reaping", "{1}{B}{B}", "Sorcery", "Destroy two target creatures.")
    private val drake = Cards.invent("Squall Drake", "{3}{U}", "Creature — Drake", """
        Flying
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """, "2/2")
    private val wisp = Cards.invent("Gustborne Wisp", "{1}{U}", "Creature — Spirit", "Cycling {1} ({1}, Discard this card: Draw a card.)", "1/1")
    private val brawler = Cards.invent("Mangrove Brawler", "{2}{G}", "Creature — Dinosaur", "", "3/3")
    private val scavenger = Cards.invent("Tidepool Scavenger", "{1}{U}", "Creature — Crab", "", "1/3")
    private val lookout = Cards.invent("Reefside Lookout", "{U}", "Creature — Merfolk Scout", "", "1/1")

    // ---- Mutable Lineage (Arcane Adaptation)

    /** The audit's second question: the chosen type is added and the other types kept, on the battlefield and off it. */
    // CR 205.1b ("in addition to their other types"), 613.1d (layer 4), 607.2d (the type chosen as it entered); an opponent's creature isn't
    // affected
    @Test
    fun lineageAddsTheChosenTypeAndKeepsTheirOwn() = scenario {
        alice.battlefield("Island", "Island", "Island", brawler)
        alice.hand(lineage, scavenger)
        alice.graveyard(lookout)
        bob.battlefield(drake)
        alice.casts(lineage)
        resolveAll()
        answer(Answer.SubtypeChoice(Subtype("Pirate")))
        expect {
            assertEquals(setOf(Subtype("Dinosaur"), Subtype("Pirate")), brawler.subtypes.toSet())
            assertEquals(setOf(Subtype("Crab"), Subtype("Pirate")), scavenger.subtypes.toSet())
            assertEquals(setOf(Subtype("Merfolk"), Subtype("Scout"), Subtype("Pirate")), lookout.subtypes.toSet())
            assertEquals(listOf(Subtype("Drake")), drake.subtypes)
        }
    }

    // ---- Gorebound Templar (Bloodcrazed Paladin)

    /** inr chunk 07 read "for each creature that died this turn" as the number of death events: two creatures destroyed by one spell gave one
     * counter. */
    // CR 700.4 (each creature put into a graveyard from the battlefield dies), 614.1c (counted as it enters); 3 players: anyone's creatures
    @Test
    fun templarCountsEveryCreatureThatDiedAtOnce() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(reaping, templar)
        bob.battlefield(brawler)
        carol.battlefield(scavenger)
        alice.casts(reaping, targets = listOf(brawler, scavenger))
        resolveAll()
        alice.casts(templar)
        resolveAll()
        expect {
            bob.graveyard has brawler
            carol.graveyard has scavenger
            templar.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            templar.power shouldBe 3
        }
    }

    // ---- Seer's Looking Glass (Sorcerous Spyglass)

    /** Sources with the chosen name in every zone: a card in a hand can't be cycled (the audit's flag false spares mana abilities only,
     * LciChunk16 plays that). The opponent whose hand is looked at is chosen among the opponents. */
    // CR 602.5, 702.29a (cycling is an activated ability of a card in hand), 201.3, 614.12a; 3 players: Alice chooses Carol
    @Test
    fun glassStopsCyclingTheNamedCardInAHand() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(glass)
        carol.battlefield("Island", "Island")
        carol.hand(drake, wisp)
        alice.casts(glass)
        resolve()
        assertEquals(setOf(bob.id, carol.id), decision<Decision.ChoosePlayer>().options.toSet())
        answer(Answer.Player(carol.id))
        answer(Answer.CardName(drake))
        while (state.priority.holder != carol.id) passPriority()
        val options = Engine.options(state, carol.id)
        assertTrue(options.none { it is Input.Activate && it.source == card(drake) }, "the named card can't be cycled: $options")
        assertTrue(options.any { it is Input.Activate && it.source == card(wisp) }, "another card still can: $options")
    }
}
