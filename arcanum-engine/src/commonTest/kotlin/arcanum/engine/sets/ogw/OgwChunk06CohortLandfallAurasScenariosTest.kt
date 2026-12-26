package arcanum.engine.sets.ogw

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.sets.tdm.alternativeOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith

/*
 * OGW chunk 06, played: whose Allies can be tapped for a cohort cost (CR 118.3, 701.26a, 302.6), an Aura cast for its surge cost (CR
 * 702.117a) that keeps a creature tapped, an Aura with a pump, vigilance and an additional block in one sentence, and the Embodiments, whose
 * landfall makes a land a creature that their static ability then gives a keyword (CR 604.1, 613.1). The chunk's other cards do what
 * tested ones do.
 */
class OgwChunk06CohortLandfallAurasScenariosTest {
    private val cleric = Cards.invent("Seagate Field Cleric", "{1}{W}", "Creature — Human Cleric Ally",
        "Cohort — {T}, Tap an untapped Ally you control: You gain 2 life.", "2/2")
    private val porter = Cards.invent("Seagate Porter", "{W}", "Creature — Human Ally", "", "1/1")
    private val lookout = Cards.invent("Seagate Lookout", "{W}", "Creature — Kor Ally", "", "1/1")
    private val rower = Cards.invent("Seagate Rower", "{U}", "Creature — Merfolk Ally", "", "1/1")
    private val straggler = Cards.invent("Harbor Straggler", "{B}", "Creature — Vampire Ally", "", "1/1")
    private val membrane = Cards.invent("Sealing Membrane", "{2}{U}", "Enchantment — Aura", """
        Surge {U} (You may cast this spell for its surge cost if you or a teammate has cast another spell this turn.)
        Enchant creature
        Enchanted creature doesn't untap during its controller's untap step.
    """)
    private val favor = Cards.invent("Archangel's Favor", "{3}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2, has vigilance, and can block an additional creature each combat.
    """)
    private val embers = Cards.invent("Embodiment of Embers", "{3}{R}", "Creature — Elemental", """
        Trample
        Land creatures you control have trample.
        Landfall — Whenever a land you control enters, you may have target land you control become a 3/3 Elemental creature with haste until end of turn. It's still a land.
    """, "4/3")
    private val roots = Cards.invent("Embodiment of Roots", "{4}{G}", "Creature — Elemental", """
        Vigilance
        Land creatures you control have vigilance.
        Landfall — Whenever a land you control enters, you may have target land you control become a 3/3 Elemental creature with haste until end of turn. It's still a land.
    """, "4/4")
    private val thicket = Cards.invent("Strolling Thicket", null, "Land Creature — Forest Dryad", "", "1/1")

    // ---- Cohort: "Tap an untapped Ally you control"

    // CR 602.2b, 118.3, 701.26a: only the payer's own untapped Allies are offered: not the source (its {T} is in the same cost), a tapped Ally,
    // a creature that isn't an Ally or an opponent's Ally. CR 302.6: an Ally that came this turn may be tapped, the cost has no {T} of its own
    @Test
    fun cohortTapsOnlyYourOwnUntappedAllies() = scenario(players = 3) {
        alice.battlefield(cleric, porter, Plain.bear)
        alice.battlefield(lookout, sick = true)
        alice.battlefield(rower, tapped = true)
        bob.battlefield(straggler)
        alice.activates(cleric)
        assertEquals(setOf(card(porter), card(lookout)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(lookout)
        resolveAll()
        expect {
            alice.life shouldBe 22
            cleric.tapped shouldBe true
            lookout.tapped shouldBe true
            porter.tapped shouldBe false
            straggler.tapped shouldBe false
        }
    }

    // CR 118.3, 602.2b: with only a tapped Ally of your own and an opponent's untapped one, the cost can't be paid
    @Test
    fun cohortNeedsAnUntappedAllyOfYourOwn() = scenario(players = 3) {
        alice.battlefield(cleric, Plain.bear)
        alice.battlefield(rower, tapped = true)
        bob.battlefield(straggler)
        assertFailsWith<IllegalArgumentException> { alice.activates(cleric) }
        expect {
            cleric.tapped shouldBe false
            straggler.tapped shouldBe false
        }
    }

    // CR 302.6, 602.5a: the cohort creature's own {T} does need it to have been there since the turn began
    @Test
    fun cohortCreatureItselfCantBeSummoningSick() = scenario {
        alice.battlefield(cleric, sick = true)
        alice.battlefield(porter)
        assertFailsWith<IllegalArgumentException> { alice.activates(cleric) }
    }

    // ---- Auras

    // CR 702.117a: another player's spell doesn't allow the surge cost, your own does. CR 502.3: the enchanted creature stays tapped in its
    // controller's untap step, the others untap
    @Test
    fun membraneCastForSurgeKeepsACreatureTapped() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(Plain.study, membrane)
        alice.library(Plain.idol)
        bob.battlefield("Plains")
        bob.battlefield(Plain.bear, Plain.ogre, tapped = true)
        bob.hand(Plain.heal)
        passPriority()
        bob.casts(Plain.heal)
        resolveAll()
        expect { bob.life shouldBe 22 }
        assertFails { alice.casts(membrane, target = Plain.bear, way = alternativeOf(membrane, Keyword.Surge.Kind)) }
        alice.casts(Plain.study)
        resolveAll()
        alice.casts(membrane, target = Plain.bear, way = alternativeOf(membrane, Keyword.Surge.Kind))
        resolveAll()
        expect {
            membrane.zone shouldBe Zone.Battlefield
            card("Island", 0).tapped shouldBe true
            card("Island", 1).tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            Plain.bear.tapped shouldBe true
            Plain.ogre.tapped shouldBe false
        }
    }

    // CR 613.4c (+2/+2), 702.20b (attacking doesn't tap it), 509.1a (two attackers blocked, not three)
    @Test
    fun favorGivesVigilanceAndASecondBlock() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", Plain.ogre)
        alice.hand(favor)
        bob.battlefield(Plain.elf, Plain.bear, Plain.looter)
        bob.library(Plain.idol, Plain.idol)
        alice.casts(favor, target = Plain.ogre)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre)
        expect {
            Plain.ogre.power shouldBe 5
            Plain.ogre.toughness shouldBe 5
            Plain.ogre.tapped shouldBe false
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        expect { bob.life shouldBe 15 }
        bob.attacks(Plain.elf, Plain.bear, Plain.looter)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { alice.blocks(Plain.ogre to Plain.elf, Plain.ogre to Plain.bear, Plain.ogre to Plain.looter) }
        alice.blocks(Plain.ogre to Plain.elf, Plain.ogre to Plain.bear)
        advanceTo(TurnStep.CombatDamage)
        divideAsSuggested()
        resolveAll()
        expect {
            alice.life shouldBe 19
            bob.graveyard has Plain.elf
            bob.graveyard has Plain.bear
            Plain.ogre.zone shouldBe Zone.Battlefield
        }
    }

    // ---- Landfall that animates a land

    // CR 603.3d: the target is any land you control, the one that entered too. CR 205.1b: it stays a Mountain and a land. CR 702.10b: haste
    // lets it attack the turn it came. CR 604.1: a land creature now, it has trample (CR 702.19b); a noncreature land and a nonland creature
    // don't. CR 514.2: all of it ends with the turn
    @Test
    fun embersLandAttacksAtOnceWithTrample() = scenario {
        alice.battlefield(embers, Plain.bear, "Forest")
        alice.hand("Mountain")
        bob.battlefield("Island", Plain.elf)
        alice.plays("Mountain")
        resolveAll()
        assertEquals(setOf(target("Forest"), target("Mountain")), decision<Decision.Targets>().options.toSet())
        targets("Mountain")
        resolveAll()
        may(true)
        resolveAll()
        expect {
            "Mountain".power shouldBe 3
            "Mountain".toughness shouldBe 3
            "Mountain".types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            "Mountain".subtypes.toSet() shouldBe setOf(Subtype("Mountain"), Subtype("Elemental"))
            "Mountain" hasKeyword Keyword.Haste
            "Mountain" hasKeyword Keyword.Trample
            "Forest" lacksKeyword Keyword.Trample
            Plain.bear lacksKeyword Keyword.Trample
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Mountain")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.elf to "Mountain")
        advanceTo(TurnStep.CombatDamage)
        divideAsSuggested()
        resolveAll()
        expect {
            bob.life shouldBe 18
            bob.graveyard has Plain.elf
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            "Mountain".types shouldBe listOf(CardType.Land)
            "Mountain".power shouldBe null
            "Mountain" lacksKeyword Keyword.Trample
        }
    }

    // CR 608.2d: "you may" is chosen as the trigger resolves; declined, the target stays a land only
    @Test
    fun embersLandStaysALandWhenDeclined() = scenario {
        alice.battlefield(embers, "Forest")
        alice.hand("Mountain")
        alice.plays("Mountain")
        resolveAll()
        targets("Forest")
        resolveAll()
        may(false)
        resolveAll()
        expect {
            "Forest".types shouldBe listOf(CardType.Land)
            "Forest".power shouldBe null
        }
    }

    // CR 604.1: your land creatures, printed or made ones, have vigilance; an opponent's and your nonland creatures don't. CR 702.20b
    @Test
    fun rootsLandCreaturesAttackWithoutTapping() = scenario(players = 3) {
        alice.battlefield(roots, Plain.bear, "Forest", thicket)
        alice.hand("Mountain")
        bob.battlefield(thicket)
        expect {
            card(thicket, 0) hasKeyword Keyword.Vigilance
            card(thicket, 1) lacksKeyword Keyword.Vigilance
            "Forest" lacksKeyword Keyword.Vigilance
        }
        alice.plays("Mountain")
        resolveAll()
        targets("Forest")
        resolveAll()
        may(true)
        resolveAll()
        expect { "Forest" hasKeyword Keyword.Vigilance }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Forest", Plain.bear)
        expect {
            "Forest".tapped shouldBe false
            Plain.bear.tapped shouldBe true
        }
    }
}
