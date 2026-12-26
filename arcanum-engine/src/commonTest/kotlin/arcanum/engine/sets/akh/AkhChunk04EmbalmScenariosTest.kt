package arcanum.engine.sets.akh

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Subtype
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** AKH chunk 04, played: embalm tokens (CR 702.128a): a clone that keeps embalm's exceptions only as an embalmed token (CR 702.128b), a token
 * that exiles until it leaves, one whose own ability sees it enter, and a creature that counters the first spell or ability to target it each
 * turn. */
class AkhChunk04EmbalmScenariosTest {
    private val vizier = Cards.invent("Vizier of Borrowed Faces", "{2}{U}{U}", "Creature — Shapeshifter Cleric", """
        You may have this creature enter as a copy of any creature on the battlefield, except if this creature was embalmed, the token has no mana cost, it's white, and it's a Zombie in addition to its other types.
        Embalm {3}{U}{U}
    """, "0/0")
    private val lion = Cards.invent("Duneprowl Lion", "{1}{R}{G}", "Creature — Cat", "Trample", "4/3")
    private val jackal = Cards.invent("Reedrunner Jackal", "{1}{B}", "Creature — Jackal", "", "2/2")

    // CR 702.128a, b, 614.12, 616.1c: the embalmed token's own ability has it enter as a copy of Carol's Lion; CR 707.9b: the token's exceptions
    // apply, as it is embalmed: no mana cost, white, a Zombie besides the Lion's types (3 players)
    @Test
    fun embalmedVizierCopiesWithEmbalmsExceptions() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.graveyard(vizier)
        bob.battlefield(jackal)
        carol.battlefield(lion)
        alice.activates(vizier)
        resolveAll()
        alice.chooses(lion)
        resolveAll()
        val token = CardRef(tokens(lion).single(), "token")
        expect {
            alice.exile has vizier
            token.controller shouldBe alice.id
            token.colors shouldBe listOf(Color.White)
            token.view.characteristics!!.manaCost shouldBe null
            token.subtypes.toSet() shouldBe setOf(Subtype("Cat"), Subtype("Zombie"))
            token.power shouldBe 4
            token.toughness shouldBe 3
            token hasKeyword Keyword.Trample.kind
        }
    }

    private val sands = Cards.invent("Silencing Sands", "{2}{U}", "Enchantment", "Creatures lose all abilities.")

    // CR 614.12, 613.1f: under Bob's "Creatures lose all abilities" the embalmed token won't have its copy ability on the battlefield, so it
    // doesn't apply (nothing is asked): a 0/0 white Zombie, it dies (CR 704.5f) (3 players)
    @Test
    fun embalmedVizierWithoutItsAbilitiesCopiesNothing() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.graveyard(vizier)
        bob.battlefield(sands)
        carol.battlefield(lion)
        alice.activates(vizier)
        resolveAll()
        assertEquals(null, pending)
        assertTrue(tokens(vizier).isEmpty())
        assertTrue(tokens(lion).isEmpty())
        expect { alice.exile has vizier }
    }

    // CR 614.1c, 707.2: cast from the hand it isn't embalmed, so it is a plain copy: the Lion's mana cost and colours, no Zombie (CR 702.128b)
    @Test
    fun castVizierIsAPlainCopy() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(vizier)
        bob.battlefield(lion)
        alice.casts(vizier)
        resolveAll()
        alice.chooses(lion)
        resolveAll()
        expect {
            card(vizier).zone shouldBe arcanum.api.Zone.Battlefield
            card(vizier).colors shouldBe listOf(Color.Red, Color.Green)
            card(vizier).view.characteristics!!.manaCost shouldBe ManaCost.parse("{1}{R}{G}")
            card(vizier).subtypes shouldBe listOf(Subtype("Cat"))
            card(vizier).power shouldBe 4
        }
    }

    private val sphinx = Cards.invent("Runeward Sphinx", "{3}{U}{U}", "Creature — Sphinx", """
        Flying
        Whenever this creature becomes the target of a spell or ability for the first time each turn, counter that spell or ability.
        Embalm {5}{U}{U} ({5}{U}{U}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Sphinx with no mana cost. Embalm only as a sorcery.)
    """, "5/3")
    private val prodder = Cards.invent("Cinder Prodder", "{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to any target.", "1/1")
    private val bolt = Cards.invent("Sandblast Bolt", "{1}{R}", "Instant", "Sandblast Bolt deals 3 damage to target creature.")

    // CR 603.2, 701.6a: Carol's ability is the first to target the Sphinx this turn: countered, no damage; Bob's spell later that turn is the
    // second, so the Sphinx doesn't counter it, though the first was countered (3 players)
    @Test
    fun sphinxCountersOnlyTheFirstToTargetItEachTurn() = scenario(players = 3) {
        alice.battlefield(sphinx)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(bolt)
        carol.battlefield(prodder)
        alice.passes()
        bob.passes()
        carol.activates(prodder, target = sphinx)
        resolveAll()
        expect {
            prodder.tapped shouldBe true
            sphinx.view.obj?.damage shouldBe 0
        }
        assertTrue(state.stack.isEmpty())
        alice.passes()
        bob.casts(bolt, target = sphinx)
        resolveAll()
        expect {
            alice.graveyard has sphinx
            bob.graveyard has bolt
        }
    }

    private val angel = Cards.invent("Angel of Edicts", "{3}{W}{W}", "Creature — Angel", """
        Flying
        When this creature enters, you may exile target nonland permanent an opponent controls until this creature leaves the battlefield.
        Embalm {5}{W} ({5}{W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Angel with no mana cost. Embalm only as a sorcery.)
    """, "3/4")
    private val verdict = Cards.invent("Tomb Verdict", "{1}{B}", "Instant", "Destroy target creature.")

    // CR 702.128a, 610.3: the embalmed Angel exiles Carol's Lion until the token leaves; destroyed, the token leaves (and ceases to exist, CR
    // 111.7) and the Lion returns under its owner's control (3 players)
    @Test
    fun embalmedAngelExilesUntilTheTokenLeaves() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.graveyard(angel)
        bob.battlefield(jackal, "Swamp", "Swamp")
        bob.hand(verdict)
        carol.battlefield(lion)
        alice.activates(angel)
        resolveAll()
        targets(lion)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            carol.exile has lion
            bob.battlefield has jackal
        }
        alice.passes()
        bob.casts(verdict, target = angel)
        resolveAll()
        expect {
            carol.battlefield has lion
            lion.controller shouldBe carol.id
            alice.exile has angel
        }
        assertTrue(tokens(angel).isEmpty())
    }

    private val priest = Cards.invent("Unguent Priest", "{1}{W}", "Creature — Human Cleric", """
        Whenever a creature token you control enters, you gain 1 life.
        Embalm {3}{W} ({3}{W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Human Cleric with no mana cost. Embalm only as a sorcery.)
    """, "1/3")

    // CR 603.6a: the embalmed Priest is a creature token entering under Alice's control, and its own ability, on the battlefield with it, sees it
    @Test
    fun embalmedPriestGainsLifeForItself() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.graveyard(priest)
        alice.activates(priest)
        resolveAll()
        expect { alice.life shouldBe 21 }
        assertEquals(1, tokens(priest).size)
    }
}
