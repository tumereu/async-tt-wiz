package arcanum.engine.sets.znr

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * The ZNR effect cards of chunk 07 (second half), played: the invented names carry the oracle text of Legion Angel, Nahiri's Lithoforming,
 * Yasharn, Implacable Earth, Akiri, Fearless Voyager, Paired Tactician and Forsaken Monument.
 */
class ZnrChunk07bEffectsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val seraph = Cards.invent("Cohort Seraph", "{2}{W}{W}", "Creature — Angel Warrior", """
        Flying
        When this creature enters, you may reveal a card you own named Cohort Seraph from outside the game and put it into your hand.
    """, "4/3")
    private val remaking = Cards.invent("Stoneshaper's Remaking", "{X}{R}{R}", "Sorcery",
        "Sacrifice X lands. For each land sacrificed this way, draw a card. You may play X additional lands this turn. Lands you control enter tapped this turn.")
    private val ghorvash = Cards.invent("Ghorvash, Rooted Earth", "{2}{G}{W}", "Legendary Creature — Elemental Boar", """
        When Ghorvash enters, search your library for a basic Forest card and a basic Plains card, reveal those cards, put them into your hand, then shuffle.
        Players can't pay life or sacrifice nonland permanents to cast spells or activate abilities.
    """, "4/4")
    private val altarKeeper = Cards.invent("Bonepicker Altar Keeper", "{1}{B}", "Creature — Human Cleric", "Sacrifice another creature: Draw a card.", "1/1")
    private val coinCache = Cards.invent("Coin Cache", "{1}", "Artifact", "{T}, Sacrifice this artifact: Add one mana of any color.")
    private val outpost = Cards.invent("Crumbling Outpost", null, "Land", "{T}, Sacrifice this land: Add one mana of any color.")
    private val pebble = Cards.invent("Remaking Pebble", "{1}", "Instant", "Draw a card.")
    private val talira = Cards.invent("Talira, Unbroken Rover", "{1}{R}{W}", "Legendary Creature — Kor Warrior", """
        Whenever you attack a player with one or more equipped creatures, draw a card.
        {W}: You may unattach an Equipment from a creature you control. If you do, tap that creature and it gains indestructible until end of turn.
    """, "3/3")
    private val blade = Cards.invent("Trail Blade", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+0.
        Equip {1}
    """)
    private val hound = Cards.invent("Pathfinder Hound", "{1}{G}", "Creature — Dog", "", "2/2")
    private val strategist = Cards.invent("Twinned Strategist", "{2}{W}", "Creature — Human Warrior",
        "Whenever this creature and at least one other Warrior attack, put a +1/+1 counter on this creature.", "3/2")
    private val squire = Cards.invent("Ridge Squire", "{1}{W}", "Creature — Human Warrior", "", "2/2")
    private val obelisk = Cards.invent("Abandoned Obelisk", "{5}", "Legendary Artifact", """
        Colorless creatures you control get +2/+2.
        Whenever you tap a permanent for {C}, add an additional {C}.
        Whenever you cast a colorless spell, you gain 2 life.
    """)
    private val lodestone = Cards.invent("Grey Lodestone", "{2}", "Artifact", "{T}: Add {C}.")

    // CR 400.11a, 201.2: only a card named Cohort Seraph that alice owns outside the game is offered; it's revealed and put into her hand
    @Test
    fun seraphFetchesACardOfItsNameFromOutsideTheGame() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(seraph)
        alice.outside(seraph, hound)
        alice.casts(seraph)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(1, choice.options.size, "only the card named Cohort Seraph: ${choice.options}")
        answer(Answer.Objects(choice.options))
        resolveAll()
        expect {
            alice.hand has seraph
            alice.battlefield has seraph
        }
    }

    // CR 701.21a (two lands sacrificed, two cards drawn), 305.2 (two additional land plays: three in all, X fixed as it resolved, CR 608.2h),
    // 614.1c (each land she plays this turn enters tapped)
    @Test
    fun remakingSacrificesDrawsAndGivesTappedLandPlays() = scenario {
        alice.battlefield("Mountain", "Mountain", "Plains", "Swamp")
        alice.hand(remaking, "Island", "Plains")
        alice.library("Forest", "Forest", "Island")
        alice.casts(remaking, x = 2)
        resolveAll()
        alice.chooses("Plains", "Swamp")
        resolveAll()
        expect {
            alice.graveyard has "Swamp"
            alice.hand.size shouldBe 4
        }
        alice.plays("Island")
        alice.plays("Plains")
        alice.plays("Forest")
        assertFails { alice.plays("Forest") }
        expect {
            "Plains".tapped shouldBe true
            alice.battlefield.size shouldBe 5
            alice.hand.size shouldBe 1
        }
        assertTrue(state.battlefield.all { state.obj(it)?.tapped == true }, "every land she played entered tapped")
    }

    // CR 601.2h, 602.2b: while Ghorvash (bob's) is on the battlefield, alice can't sacrifice a creature to activate an ability
    @Test
    fun ghorvashBarsSacrificingACreatureForACost() = scenario(players = 3) {
        bob.battlefield(ghorvash)
        alice.battlefield(altarKeeper, hound)
        alice.library("Island")
        assertFails { alice.activates(altarKeeper) }
        expect { alice.battlefield has hound }
    }

    // CR 601.2b, 601.2h: while Ghorvash (bob's) is out, alice's kicker that sacrifices a creature can't be paid: its question takes only "no"
    // (Decision.May.payable), a yes is refused, and without Ghorvash the same question can be paid
    @Test
    fun ghorvashLeavesASacrificeKickerUnpayable() = scenario {
        val culler = Cards.invent("Ghorvash Test Culler", "{B}", "Instant", """
            Kicker—Sacrifice a creature. (You may sacrifice a creature in addition to any other costs as you cast this spell.)
            Draw a card. If this spell was kicked, draw two cards instead.
        """)
        bob.battlefield(ghorvash)
        alice.battlefield(hound, "Swamp")
        alice.hand(culler)
        alice.library("Island", "Island")
        alice.casts(culler)
        val kicker = decision<Decision.May>()
        assertEquals(false, kicker.payable, "the kicker can't be paid: ${kicker.text}")
        assertFails { answer(Answer.YesNo(true)) }
        answer(Answer.YesNo(false))
        expect { alice.battlefield has hound }
    }

    // CR 601.2b: the same kicker without Ghorvash can be paid
    @Test
    fun aSacrificeKickerIsPayableWithACreature() = scenario {
        val culler = Cards.invent("Ghorvash Test Culler", "{B}", "Instant", """
            Kicker—Sacrifice a creature. (You may sacrifice a creature in addition to any other costs as you cast this spell.)
            Draw a card. If this spell was kicked, draw two cards instead.
        """)
        alice.battlefield(hound, "Swamp")
        alice.hand(culler)
        alice.casts(culler)
        assertEquals(true, decision<Decision.May>().payable)
    }

    // CR 605.1a: a mana ability's sacrifice is barred too (the artifact), a land's isn't (nonland permanents only)
    @Test
    fun ghorvashBarsAnArtifactsManaSacrificeButNotALands() = scenario {
        bob.battlefield(ghorvash)
        alice.battlefield(coinCache, outpost)
        assertFails { alice.activates(coinCache, color = Color.Green) }
        alice.activates(outpost, color = Color.Green)
        expect {
            alice.battlefield has coinCache
            alice.graveyard has outpost
        }
        assertEquals(1, alice.pool.size)
    }

    // CR 601.2g-h: paying for a spell, the artifact that sacrifices itself for mana isn't a source while Ghorvash is out
    @Test
    fun ghorvashLeavesNoWayToPayWithASacrificedArtifact() = scenario {
        bob.battlefield(ghorvash)
        alice.battlefield(coinCache)
        alice.hand(pebble)
        alice.casts(pebble)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "no source may pay")
    }

    // CR 701.3d (the Equipment unattached), 701.26a (the creature it was attached to tapped), 702.12b (indestructible until end of turn)
    @Test
    fun taliraUnattachesTapsAndProtects() = scenario {
        alice.battlefield(talira, hound, blade, "Plains")
        attach(blade, hound)
        alice.activates(talira)
        resolveAll()
        alice.chooses(blade)
        resolveAll()
        expect {
            hound.tapped shouldBe true
            hound hasKeyword Keyword.Indestructible.kind
            talira lacksKeyword Keyword.Indestructible.kind
            hound.power shouldBe 2
        }
        assertEquals(null, state.obj(card(blade))?.attachedTo)
    }

    // CR 508.1: with another Warrior attacking it gets a counter; with only a non-Warrior beside it, none
    @Test
    fun strategistDoesntGrowBesideANonWarrior() = scenario {
        alice.battlefield(strategist, squire, hound)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(strategist, hound)
        resolveAll()
        expect { strategist.counters(p1p1) shouldBe 0 }
    }

    @Test
    fun strategistGrowsBesideAnotherWarrior() = scenario {
        alice.battlefield(strategist, squire, hound)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(strategist, squire)
        resolveAll()
        expect { strategist.counters(p1p1) shouldBe 1 }
    }

    // CR 106.12, 605.1b: tapping a nonland permanent (an artifact) for {C} adds an additional {C}
    @Test
    fun obeliskDoublesColorlessFromAnArtifact() = scenario {
        alice.battlefield(obelisk, lodestone)
        alice.activates(lodestone)
        assertEquals(2, alice.pool.size)
    }
}
