package arcanum.engine.sets.m19

import arcanum.api.CardType
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFalse

/**
 * M19 chunk 03, played: an until-end-of-turn replacement made by an activated ability, an artifact animated for as long as its animator
 * stays, a defender that taps to make a creature unblockable, a power-limited blocking restriction on a target, a pump of every
 * opponent's creatures with three players and an instant-or-sorcery cast trigger. The cards are invented, with the real cards' oracle text.
 */
class M19Chunk03ApplyScenariosTest {
    private val merrow = Cards.invent("Fogwarden Merrow", "{U}", "Creature — Merfolk Wizard",
        "Sacrifice this creature: Until end of turn, if a nontoken creature would enter and it wasn't cast, exile it instead.", "1/1")
    private val recall = Cards.invent("Gravebound Recall", "{2}{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val muster = Cards.invent("Quiet Muster", "{W}", "Sorcery", "Create a 1/1 white Soldier creature token.")
    private val mule = Cards.invent("Placid Mule", "{1}{G}", "Creature — Ox", "", "2/2")
    private val yak = Cards.invent("Sturdy Yak", "{1}{W}", "Creature — Ox", "", "2/3")
    private val grazer = Cards.invent("Burly Grazer", "{2}{G}", "Creature — Ox", "", "3/3")
    private val shrewling = Cards.invent("Squat Shrewling", "{2}{R}", "Creature — Shrew", "", "3/3")
    private val animist = Cards.invent("Tinker Animist", "{2}{U}", "Creature — Human Artificer",
        "When this creature enters, target artifact you control becomes an artifact creature with base power and toughness 5/5 for as long as this creature remains on the battlefield.", "1/3")
    private val waystation = Cards.invent("Copper Waystation", null, "Artifact Land", "{T}: Add {C}.")
    private val prod = Cards.invent("Searing Prod", "{R}", "Instant", "Searing Prod deals 3 damage to target creature.")
    private val shelfwall = Cards.invent("Curious Shelfwall", "{2}", "Artifact Creature — Wall", """
        Defender
        {3}, {T}: Target creature can't be blocked this turn.
    """, "0/4")
    private val guide = Cards.invent("Thornpath Guide", "{2}{G}", "Creature — Elf Scout",
        "{2}{G}: Target creature you control can't be blocked by creatures with power 2 or less this turn.", "3/2")
    private val draft = Cards.invent("Shivering Draft", "{2}{U}", "Instant", """
        Creatures your opponents control get -2/-0 until end of turn.
        Draw a card.
    """)
    private val adept = Cards.invent("Stormwing Adept", "{2}{U}", "Creature — Bird Wizard", """
        Flying
        Whenever you cast an instant or sorcery spell, this creature gets +1/+1 until end of turn.
    """, "2/2")
    private val insight = Cards.invent("Fleeting Insight", "{U}", "Instant", "Draw a card.")

    /** After the sacrifice, a creature returned from a graveyard is exiled; a cast creature and a token enter; next turn it's over. */
    // CR 614.1a, 611.2a, 601.2, 111.1, 514.2 (until end of turn ends in the cleanup step)
    @Test
    fun merrowExilesCreaturesThatWerentCastUntilEndOfTurn() = scenario {
        alice.battlefield(merrow, "Swamp", "Swamp", "Swamp", "Plains", "Plains", "Plains")
        alice.graveyard(mule)
        alice.hand(recall, yak, muster)
        alice.library("Plains")
        bob.battlefield("Swamp", "Swamp", "Swamp")
        bob.graveyard(grazer)
        bob.hand(recall)
        bob.library("Swamp")
        alice.activates(merrow)
        resolveAll()
        alice.casts(recall, target = mule, paying = listOf("Swamp", "Swamp", "Swamp"))
        resolveAll()
        alice.casts(yak, paying = listOf("Plains", "Plains#1"))
        resolveAll()
        alice.casts(muster, paying = listOf("Plains#2"))
        resolveAll()
        expect {
            merrow.zone shouldBe Zone.Graveyard
            alice.exile has mule
            alice.battlefield has yak
            alice.battlefield has "Soldier Token"
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(recall, target = grazer)
        resolveAll()
        expect { bob.battlefield has grazer }
    }

    /** "Artifact creature" keeps the land's types; the effect ends when the animator leaves (the audit's doubt: a false alarm). */
    // CR 205.1b, 613.1d, 613.4b, 611.2b
    @Test
    fun animistAnimatesAnArtifactLandWhileItStays() = scenario {
        alice.battlefield(waystation, "Island", "Island", "Island")
        alice.hand(animist)
        bob.battlefield("Mountain")
        bob.hand(prod)
        alice.casts(animist, paying = listOf("Island", "Island#1", "Island#2"))
        resolveAll()
        targetsIfAsked(waystation)
        resolveAll()
        expect {
            waystation.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Land, CardType.Creature)
            waystation.power shouldBe 5
            waystation.toughness shouldBe 5
        }
        alice.passes()
        bob.casts(prod, target = animist)
        resolveAll()
        expect {
            animist.zone shouldBe Zone.Graveyard
            waystation.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Land)
            waystation.power shouldBe null
        }
    }

    /** A defender can't attack but taps for its ability; the creature it targets isn't blocked. */
    // CR 702.3b, 302.6, 509.1b
    @Test
    fun shelfwallTapsToMakeACreatureUnblockable() = scenario {
        alice.battlefield(shelfwall, mule, "Plains", "Plains", "Plains")
        bob.battlefield(yak)
        alice.activates(shelfwall, target = mule)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(mule)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            shelfwall.tapped shouldBe true
            bob.life shouldBe 18
        }
    }

    // CR 702.3b: a creature with defender can't attack
    @Test
    fun shelfwallCantAttack() = scenario {
        alice.battlefield(shelfwall)
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(shelfwall) }
    }

    // CR 302.6: a {T} ability of a creature that came under your control this turn can't be activated, defender or not
    @Test
    fun aSickShelfwallCantTap() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.battlefield(shelfwall, sick = true)
        assertFalse(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().any { it.source == card(shelfwall) })
    }

    /** A creature with power 2 can't block the guided creature; one with power 3 can. */
    // CR 509.1b, 208.1
    @Test
    fun guideKeepsSmallBlockersAway() = scenario {
        alice.battlefield(guide, "Forest", "Forest", "Forest")
        bob.battlefield(mule, grazer)
        alice.activates(guide, target = guide)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(guide)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(mule to guide) }
        bob.blocks(grazer to guide)
        expect { guide.zone shouldBe Zone.Battlefield }
    }

    /** With three players, both opponents' creatures get -2/-0; the caster's own don't, and the caster draws. */
    // CR 102.3, 611.2c, 613.4c
    @Test
    fun draftShrinksEveryOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(yak, "Island", "Island", "Island")
        alice.hand(draft)
        alice.library("Plains")
        bob.battlefield(mule)
        carol.battlefield(shrewling)
        alice.casts(draft)
        resolveAll()
        expect {
            yak.power shouldBe 2
            mule.power shouldBe 0
            mule.toughness shouldBe 2
            shrewling.power shouldBe 1
            alice.hand has "Plains"
        }
    }

    /** An instant cast pumps the adept; a creature spell doesn't. */
    // CR 603.2, 601.2i
    @Test
    fun adeptGrowsOnInstantsOnly() = scenario {
        alice.battlefield(adept, "Island", "Forest", "Forest")
        alice.hand(insight, mule)
        alice.library("Plains")
        alice.casts(insight, paying = listOf("Island"))
        resolveAll()
        alice.casts(mule, paying = listOf("Forest", "Forest#1"))
        resolveAll()
        expect {
            adept.power shouldBe 3
            adept.toughness shouldBe 3
            alice.battlefield has mule
        }
    }
}
