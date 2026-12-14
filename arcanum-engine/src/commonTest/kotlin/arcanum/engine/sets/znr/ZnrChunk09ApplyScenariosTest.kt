package arcanum.engine.sets.znr

import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.engine.cards.Cards
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertFails

/**
 * The ZNR cards of chunk 09 that give the engine something new: a choose-one-or-both spell, a tap cost that only another untapped Rogue
 * you control can pay, and a cost reduction whose number is counted as the ability resolves.
 */
class ZnrChunk09ApplyScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val blow = Cards.invent("Delicate Blow", "{1}{B}", "Instant", """
        Choose one or both —
        • Target creature gets -1/-1 until end of turn.
        • Put a +1/+1 counter on target creature.
    """)
    private val infiltrator = Cards.invent("Sure-Handed Infiltrator", "{3}{U}", "Creature — Merfolk Rogue", """
        Tap another untapped Rogue you control: This creature can't be blocked this turn.
        Whenever this creature deals combat damage to a player, draw a card.
    """, "2/3")
    private val zaka = Cards.invent("Zaka, Boil Chaser", "{U}{R}", "Legendary Creature — Human Wizard", """
        Flying, haste
        {T}: The next instant or sorcery spell you cast this turn costs {X} less to cast, where X is the number of Wizards you control as this ability resolves.
    """, "1/2")
    private val prick = Cards.invent("Ashfall Needle", "{2}{R}", "Instant", "Ashfall Needle deals 2 damage to any target.")
    private val apprentice = Cards.invent("Ondu Apprentice", "{1}{U}", "Creature — Human Wizard", "", "1/1")
    private val bear = Cards.invent("Ondu Scrapbear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wolf = Cards.invent("Ondu Scrapwolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val rogueA = Cards.invent("Dusk Pickpocket", "{1}{U}", "Creature — Human Rogue", "", "1/1")
    private val rogueB = Cards.invent("Dusk Cutpurse", "{1}{U}", "Creature — Human Rogue", "", "1/1")
    private val rogueC = Cards.invent("Dusk Footpad", "{1}{U}", "Creature — Human Rogue", "", "1/1")

    // CR 700.2d: "one or both" lets both modes be chosen, each with its own target
    @Test
    fun blowChoosingBothShrinksOneAndGrowsTheOther() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(blow)
        bob.battlefield(bear)
        alice.battlefield(wolf)
        alice.casts(blow, modes = listOf(0, 1), targets = listOf(bear, wolf))
        resolveAll()
        expect {
            bear.power shouldBe 1
            bear.toughness shouldBe 1
            wolf.power shouldBe 3
            wolf.toughness shouldBe 3
        }
    }

    // CR 700.2d: choosing only the counter mode does nothing else
    @Test
    fun blowChoosingOneModeOnlyGrows() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(blow)
        bob.battlefield(bear)
        alice.casts(blow, modes = listOf(1), target = bear)
        resolveAll()
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 3
        }
    }

    // CR 602.2b, 701.26a (a tap cost taps an untapped permanent you control): neither a tapped Rogue nor an opponent's can pay
    @Test
    fun infiltratorCantBeActivatedWithoutAnotherUntappedRogueYouControl() = scenario {
        alice.battlefield(infiltrator)
        alice.battlefield(rogueA, tapped = true)
        bob.battlefield(rogueB)
        assertFails { alice.activates(infiltrator) }
    }

    // CR 509.1b: tapping the untapped Rogue (not the tapped one or the opponent's) makes it unblockable
    @Test
    fun infiltratorTapsTheUntappedRogueAndCantBeBlocked() = scenario {
        alice.battlefield(infiltrator, rogueA)
        alice.battlefield(rogueB, tapped = true)
        bob.battlefield(rogueC)
        alice.activates(infiltrator, choosing = listOf(rogueA))
        resolveAll()
        expect {
            rogueA.tapped shouldBe true
            rogueC.tapped shouldBe false
            infiltrator hasMechanic { it is Mechanic.CantBeBlocked }
        }
    }

    // CR 601.2f, 608.2: the number of Wizards (Zaka and the Apprentice) is counted as the ability resolves; {2}{R} then costs {R}
    @Test
    fun zakaTwoWizardsMakeTheNextInstantCostTwoLess() = scenario {
        alice.battlefield(zaka, apprentice, "Mountain")
        alice.hand(prick)
        alice.activates(zaka)
        resolveAll()
        alice.casts(prick, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 18 }
    }
}
