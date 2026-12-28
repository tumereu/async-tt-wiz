package arcanum.engine.sets.bfz

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/*
 * BFZ chunk 05: converge: the colours of mana spent to cast the spell (CR 601.2h), generic mana paid with coloured mana included, none for a spell
 * cast without paying its mana cost, kept by the permanent (CR 400.7d).
 */
class BfzChunk05ConvergeScenariosTest {
    private val summons = Cards.invent("Prismatic Summons", "{3}{G}{U}", "Sorcery",
        "Converge — Search your library for a creature, instant, or sorcery card with mana value less than or equal to the number of colors of mana spent to cast this spell, exile that card, then shuffle. You may cast that card without paying its mana cost.")
    private val coercion = Cards.invent("Chromatic Coercion", "{4}{U}", "Sorcery",
        "Converge — Gain control of target creature if its power is less than or equal to the number of colors of mana spent to cast this spell.")
    private val study = Cards.invent("Fivefold Study", "{3}{U}", "Sorcery",
        "Converge — Draw X cards, where X is the number of colors of mana spent to cast this spell. Then discard two cards.")
    private val infusion = Cards.invent("Hedron Infusion", "{3}{G}", "Instant",
        "Converge — Put X +1/+1 counters on target creature, where X is the number of colors of mana spent to cast this spell. That creature gains trample until end of turn.")
    private val lattice = Cards.invent("Crystal Lattice", "{4}{U}", "Enchantment", """
        Converge — This enchantment enters with a crystal counter on it for each color of mana spent to cast it.
        Remove a crystal counter from this enchantment: Tap target creature.
        {W}{U}{B}{R}{G}: Scry 3.
    """)
    private val conflagration = Cards.invent("Prism Conflagration", "{2}{R}", "Sorcery",
        "Converge — Prism Conflagration deals X damage to each creature, where X is the number of colors of mana spent to cast this spell.")
    private val trick = Cards.invent("Undertow Trick", "{3}{U}", "Instant", """
        Converge — Creatures your opponents control get -X/-0 until end of turn, where X is the number of colors of mana spent to cast this spell.
        Draw a card.
    """)
    private val glider = Cards.invent("Skyline Glider Elf", "{X}{G}{U}", "Creature — Elf Warrior Ally", """
        Flying
        Converge — This creature enters with a +1/+1 counter on it for each color of mana spent to cast it.
    """, "0/0")
    private val vanguard = Cards.invent("United Vanguard", "{3}{W}", "Sorcery",
        "Converge — Create a 1/1 white Kor Ally creature token for each color of mana spent to cast this spell.")
    private val ogre = Cards.invent("Converged Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("Converged Giant", "{3}{R}", "Creature — Giant", "", "4/4")
    private val balm = Cards.invent("Converged Balm", "{W}", "Instant", "You gain 3 life.")

    private val crystal = CounterKind.Named("crystal")

    /** Alice casts [summons] with three colours of mana and is searching. */
    private fun Scenario.summonsResolves() {
        alice.battlefield("Forest", "Forest", "Island", "Island", "Swamp")
        alice.library("Plains", ogre, giant, balm, "Mountain")
        alice.hand(summons)
        alice.casts(summons)
        resolveAll()
    }

    // CR 701.23a: mana value 3 or less for three colours; a land is none of the types. CR 608.2g: cast for free as it resolves, a creature too
    @Test
    fun theCardFoundIsCastForFree() = scenario {
        summonsResolves()
        assertFails { alice.chooses(giant) }
        assertFails { alice.chooses("Plains") }
        alice.chooses(ogre)
        assertEquals(alice.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        resolveAll()
        expect { alice.battlefield has ogre; alice.graveyard has summons; alice.library.size shouldBe 4 }
    }

    // CR 608.2g: a card not cast then stays in exile
    @Test
    fun theCardNotCastStaysExiled() = scenario {
        summonsResolves()
        alice.chooses(balm)
        answer(Answer.YesNo(false))
        resolveAll()
        expect { alice.exile has balm; alice.life shouldBe 20; alice.library.size shouldBe 4 }
    }

    // CR 107.3b, 601.2h: a converge card cast for free had X = 0 and no mana spent on it, so it enters with no counters and dies (CR 704.5f)
    @Test
    fun aConvergeCardCastForFreeHasNoColors() = scenario {
        alice.battlefield("Forest", "Forest", "Island", "Island", "Swamp")
        alice.library("Plains", glider, "Mountain")
        alice.hand(summons)
        alice.casts(summons)
        resolveAll()
        alice.chooses(glider)
        answer(Answer.YesNo(true))
        resolveAll()
        expect { alice.graveyard has glider }
    }

    // CR 608.2c: the power is compared as the spell resolves, equal counts, and the control has no duration (CR 611.2a)
    @Test
    fun controlOfACreatureWithSmallEnoughPower() = scenario {
        alice.battlefield("Island", "Forest", "Swamp", "Swamp", "Swamp")
        bob.battlefield(ogre, giant)
        alice.hand(coercion)
        alice.casts(coercion, target = ogre)
        resolveAll()
        expect { alice.battlefield has ogre; bob.battlefield has giant }
    }

    // CR 601.2c, 608.2c: a stronger creature is a legal target, but nothing happens to it; nor to one that grew in response
    @Test
    fun aStrongerCreatureStays() {
        scenario {
            alice.battlefield("Island", "Forest", "Swamp", "Swamp", "Swamp")
            bob.battlefield(ogre, giant)
            alice.hand(coercion)
            alice.casts(coercion, target = giant)
            resolveAll()
            expect { bob.battlefield has giant; alice.graveyard has coercion }
        }
        scenario {
            alice.battlefield("Island", "Forest", "Swamp", "Swamp", "Swamp")
            bob.battlefield(ogre, "Forest", "Forest", "Mountain", "Mountain")
            bob.hand(infusion)
            alice.hand(coercion)
            alice.casts(coercion, target = ogre)
            alice.passes()
            bob.casts(infusion, target = ogre)
            resolve()
            expect { ogre.power shouldBe 5; ogre.toughness shouldBe 5; ogre hasKeyword Keyword.Trample.kind }
            resolveAll()
            expect { bob.battlefield has ogre }
        }
    }

    // CR 107.3m, 601.2h: X isn't counted itself, only the colours paid for it
    @Test
    fun theColorsPaidForXCount() = scenario {
        alice.battlefield("Forest", "Island", "Plains", "Swamp", "Swamp")
        alice.hand(glider)
        alice.casts(glider, x = 3)
        resolveAll()
        expect { glider.power shouldBe 4; glider.toughness shouldBe 4 }
    }

    // CR 602.2b, 118.3: one crystal counter for each colour, each tapping a creature once
    @Test
    fun theLatticeTapsOneCreatureForEachColor() = scenario {
        alice.battlefield("Island", "Island", "Forest", "Forest", "Forest")
        bob.battlefield(ogre, giant)
        alice.hand(lattice)
        alice.casts(lattice)
        resolveAll()
        expect { lattice.counters(crystal) shouldBe 2 }
        alice.activates(lattice, ability = 0, target = ogre)
        resolveAll()
        alice.activates(lattice, ability = 0, target = giant)
        resolveAll()
        expect { ogre.tapped shouldBe true; giant.tapped shouldBe true; lattice.counters(crystal) shouldBe 0 }
        assertFails { alice.activates(lattice, ability = 0, target = ogre) }
    }

    // CR 608.2h, 611.2c: every opponent's creatures, not yours; then a card
    @Test
    fun theTrickShrinksEachOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield("Island", "Forest", "Swamp", "Swamp", ogre)
        bob.battlefield(giant)
        carol.battlefield(infantry)
        alice.library("Plains", "Plains")
        alice.hand(trick)
        alice.casts(trick)
        resolveAll()
        expect {
            ogre.power shouldBe 3
            giant.power shouldBe 1; giant.toughness shouldBe 4
            infantry.power shouldBe -1; infantry.toughness shouldBe 2
            alice.hand.size shouldBe 1
        }
    }

    private val infantry = Cards.invent("Converged Infantry", "{1}{W}", "Creature — Human Soldier", "", "2/2")

    // CR 120.3: X damage to each creature, yours too; cast without paying, no colour was spent and it deals none (CR 120.8)
    @Test
    fun theConflagrationDealsDamageForEachColor() {
        scenario(players = 3) {
            alice.battlefield("Mountain", "Forest", "Swamp", ogre)
            bob.battlefield(giant)
            carol.battlefield(infantry)
            alice.hand(conflagration)
            alice.casts(conflagration)
            resolveAll()
            expect { alice.graveyard has ogre; bob.battlefield has giant; carol.graveyard has infantry }
        }
        scenario {
            bob.battlefield(infantry)
            alice.hand(conflagration)
            alice.castsWithoutCosts(conflagration)
            resolveAll()
            expect { bob.battlefield has infantry; alice.graveyard has conflagration }
        }
    }

    // CR 608.2c: X cards first, then the two discarded from the whole hand; one token for each colour
    @Test
    fun theStudyDrawsBeforeDiscarding() = scenario {
        alice.battlefield("Island", "Forest", "Swamp", "Mountain")
        alice.library("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(study, balm)
        alice.casts(study)
        resolveAll()
        assertEquals(5, decision<Decision.ChooseObjects>().options.size)
        playOut(balm, "Plains")
        expect { alice.hand.size shouldBe 3; alice.graveyard has balm; alice.library.size shouldBe 1 }
    }

    @Test
    fun theVanguardIsOneTokenForEachColor() = scenario {
        alice.battlefield("Plains", "Forest", "Forest", "Swamp")
        alice.hand(vanguard)
        alice.casts(vanguard)
        resolveAll()
        assertEquals(3, state.battlefield.count { nameOf(state.obj(it)!!) == "Kor Ally Token" })
    }
}
