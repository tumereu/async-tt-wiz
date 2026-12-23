package arcanum.engine.sets.war

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** War of the Spark chunk 11 in play: creatures assigning combat damage by toughness, also when it is less than their power, while an
 * opponent's blocker still uses its power; one artifact creature destroyed through two modes of one spell; up to three creatures
 * destroyed and, at X 10, every creature card of its caster's graveyard returned, the one it just destroyed too; a card exiled from a
 * third player's graveyard; every player sacrificing two creatures, each death of its controller's drawing a card; a counter removed
 * from a planeswalker as a cost; counters on creatures and other planeswalkers at once; a planeswalker with lifelink; a creature card
 * returned as a Vampire in addition to its types. */
class WarChunk11DestroyDrawAbilitiesScenariosTest {
    private val quetli = Cards.invent("Quetli, the Noon Heart", "{2}{G/W}", "Legendary Planeswalker — Huatli", """
        Each creature you control assigns combat damage equal to its toughness rather than its power.
        [−3]: You gain life equal to the greatest toughness among creatures you control.
    """.trimIndent(), loyalty = "7")
    private val toll = Cards.invent("Toll of the Spark War", "{2}{B}{B}{G}{G}", "Sorcery", """
        Choose one or more —
        • Destroy target artifact.
        • Destroy target creature.
        • Destroy target enchantment.
        • Destroy target land.
        • Destroy target planeswalker.
    """.trimIndent())
    private val coda = Cards.invent("Coda of Endless Night", "{X}{B}{B}", "Sorcery",
        "Destroy up to three target creatures with toughness X or less. If X is 10 or more, return all creature cards from your graveyard to the battlefield.")
    private val reclaiming = Cards.invent("Wildgrowth Reclaiming", "{1}{G}", "Instant", """
        Choose one —
        • Destroy target artifact.
        • Destroy target enchantment.
        • Exile target card from a graveyard.
    """.trimIndent())
    private val morvessa = Cards.invent("Morvessa, Gravehost General", "{4}{B}{B}", "Legendary Planeswalker — Liliana", """
        Whenever a creature you control dies, draw a card.
        [+1]: Create a 2/2 black Zombie creature token.
        [−4]: Each player sacrifices two creatures of their choice.
        [−9]: Each opponent chooses a permanent they control of each permanent type and sacrifices the rest.
    """.trimIndent(), loyalty = "6")
    private val augur = Cards.invent("Spirit Augur", "{U}{B}", "Creature — Zombie Wizard",
        "{T}, Remove a counter from an artifact, creature, land, or planeswalker you control: Draw a card.", "2/3")
    private val ajora = Cards.invent("Ajora, the Bighearted", "{2}{G}{W}", "Legendary Planeswalker — Ajani", """
        Creatures you control have vigilance.
        [+1]: You gain 3 life.
        [−2]: Put a +1/+1 counter on each creature you control and a loyalty counter on each other planeswalker you control.
    """.trimIndent(), loyalty = "5")
    private val sarovan = Cards.invent("Sarovan, Vengeful Bloodlord", "{2}{W}{B}", "Legendary Planeswalker — Sorin", """
        During your turn, creatures and planeswalkers you control have lifelink.
        [+2]: Sarovan deals 1 damage to target player or planeswalker.
        [−X]: Return target creature card with mana value X from your graveyard to the battlefield. That creature is a Vampire in addition to its other types.
    """.trimIndent(), loyalty = "4")

    private val bulwark = Cards.invent("Mossback Bulwark", "{1}{G}", "Creature — Plant", "", "1/4")
    private val brute = Cards.invent("Rockhide Brute", "{1}{R}", "Creature — Ogre", "", "3/1")
    private val lurker = Cards.invent("Fenward Lurker", "{1}{B}", "Creature — Horror", "", "2/2")
    private val gnawer = Cards.invent("Quarry Gnawer", "{1}{G}", "Creature — Rat", "", "1/3")
    private val sentry = Cards.invent("Bronze Sentry", "{2}", "Artifact Creature — Golem", "", "2/2")
    private val elk = Cards.invent("Thornglade Elk", "{1}{G}", "Creature — Elk", "", "2/2")
    private val strider = Cards.invent("Ridge Strider", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val thrall = Cards.invent("Ashen Thrall", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val walker = Cards.invent("Old Bones Walker", "{2}{B}", "Creature — Skeleton", "", "3/3")
    private val totem = Cards.invent("Scrapyard Totem", "{1}", "Artifact", "")

    /** The 1/4 deals 4 to Bob and the 3/1 only 1 to its blocker; Bob's 1/3 assigns its power and kills the 3/1; then the −3
     * gains Alice 4, her greatest toughness. */
    // CR 510.1a: each creature Alice controls assigns combat damage equal to its toughness, also below its power; an opponent's by
    // its power; CR 208.1, 606.4 (the −3)
    @Test
    fun quetliAssignsByToughnessAndGainsTheGreatest() = scenario {
        alice.battlefield(quetli, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield(bulwark, brute)
        bob.battlefield(gnawer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bulwark, brute)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(gnawer to brute)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.life shouldBe 16
            bob.battlefield has gnawer
            gnawer.view.obj?.damage shouldBe 1
            alice.graveyard has brute
        }
        advanceTo(TurnStep.PostcombatMain)
        alice.activates(quetli)
        resolveAll()
        expect {
            alice.life shouldBe 24
            quetli.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    /** The artifact and creature modes both target Bob's artifact creature, the land mode his Mountain: all three resolve. */
    // CR 700.2: one or more modes; CR 115.3: the same object can be chosen once for each "target"; CR 608.2b: destroyed once
    @Test
    fun tollTargetsOneArtifactCreatureForTwoModes() = scenario {
        alice.battlefield("Swamp", "Swamp", "Forest", "Forest", "Plains", "Plains")
        alice.hand(toll)
        bob.battlefield(sentry, "Mountain", totem)
        alice.casts(toll, modes = listOf(0, 1, 3), targets = listOf(sentry, sentry, "Mountain"))
        resolveAll()
        expect {
            bob.graveyard has sentry
            bob.graveyard has "Mountain"
            bob.battlefield has totem
        }
    }

    /** X = 10 destroys Bob's Elk and Alice's own Thrall; the Thrall and the Walker already in her graveyard return, Bob's
     * Elk stays in his. */
    // CR 107.3a, 601.2b; CR 608.2c: the return follows the destruction, so the Thrall it destroyed comes back; only Alice's graveyard
    @Test
    fun codaAtTenReturnsWhatItDestroyed() = scenario {
        alice.battlefield(*Array(12) { "Swamp" })
        alice.battlefield(thrall)
        alice.graveyard(walker)
        alice.hand(coda)
        bob.battlefield(elk)
        alice.casts(coda, x = 10, targets = listOf(elk, thrall))
        resolveAll()
        expect {
            bob.graveyard has elk
            alice.battlefield has thrall
            alice.battlefield has walker
            alice.graveyard lacks thrall
        }
    }

    /** X = 2: Bob's 1/3 isn't offered, his 2/2 is. */
    // CR 115.1, 601.2c: targets with toughness X or less
    @Test
    fun codaOffersOnlyCreaturesWithToughnessXOrLess() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(coda)
        bob.battlefield(elk, gnawer)
        alice.casts(coda, x = 2)
        val offered = decision<Decision.Targets>().options
        assertTrue(target(elk) in offered)
        assertFalse(target(gnawer) in offered)
        assertEquals(3, decision<Decision.Targets>().max)
    }

    /** The third mode exiles a card from Carol's graveyard. */
    // CR 700.2; CR 406.1: a card from any graveyard
    @Test
    fun reclaimingExilesACardFromAnotherPlayersGraveyard() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest")
        alice.hand(reclaiming)
        carol.graveyard(walker)
        alice.casts(reclaiming, modes = listOf(2), target = walker)
        resolveAll()
        expect {
            carol.exile has walker
            carol.graveyard lacks walker
        }
    }

    /** The −4: Alice sacrifices two of her three creatures, Bob both of his, Carol her only one; Alice draws for each of her two. */
    // CR 701.21a: each player chooses their own; CR 101.4: all at once; CR 700.4, 603.2: a draw for each creature Alice controlled
    // that died, none for the opponents'
    @Test
    fun morvessaMinusFourMakesEachPlayerSacrificeTwo() = scenario(players = 3) {
        alice.battlefield(morvessa, counters = listOf(CounterKind.Loyalty to 6))
        alice.battlefield(bulwark, brute, lurker)
        alice.library("Island", "Island", "Island")
        bob.battlefield(sentry, elk)
        carol.battlefield(strider)
        alice.activates(morvessa, ability = 1)
        playOut(bulwark, brute, sentry, elk, strider)
        expect {
            alice.battlefield has lurker
            alice.graveyard has bulwark
            alice.graveyard has brute
            bob.graveyard has sentry
            bob.graveyard has elk
            carol.graveyard has strider
            alice.hand.size shouldBe 2
            bob.hand.size shouldBe 0
            morvessa.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    /** Alice may remove a counter from her planeswalker or her creature, not from Bob's creature; she takes the loyalty counter. */
    // CR 602.2b, 601.2h: a counter of the activator's choice from a permanent of those types she controls (CR 118.3)
    @Test
    fun augurRemovesALoyaltyCounterToDraw() = scenario {
        alice.battlefield(augur)
        alice.battlefield(morvessa, counters = listOf(CounterKind.Loyalty to 6))
        alice.library("Island")
        alice.battlefield(lurker, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        bob.battlefield(elk, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.activates(augur)
        val offered = decision<Decision.ChooseObjects>().options
        assertEquals(setOf(card(morvessa), card(lurker)), offered.toSet())
        answer(Answer.Objects(listOf(card(morvessa))))
        resolveAll()
        expect {
            morvessa.counters(CounterKind.Loyalty) shouldBe 5
            lurker.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            alice.hand.size shouldBe 1
            augur.tapped shouldBe true
        }
    }

    /** The −2 gives her creature a +1/+1 counter and her other planeswalker a loyalty counter, not itself or Bob's creature; her
     * creature then attacks without tapping. */
    // CR 122.1, 606.4; CR 702.20b: vigilance
    @Test
    fun ajoraMinusTwoAndVigilance() = scenario {
        alice.battlefield(ajora, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield(quetli, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield(lurker)
        bob.battlefield(elk)
        alice.activates(ajora, ability = 1)
        resolveAll()
        expect {
            lurker.power shouldBe 3
            elk.power shouldBe 2
            quetli.counters(CounterKind.Loyalty) shouldBe 8
            ajora.counters(CounterKind.Loyalty) shouldBe 3
            lurker hasKeyword Keyword.Vigilance.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lurker)
        expect { lurker.tapped shouldBe false }
    }

    /** On Alice's turn the +2's damage to Bob gains her 1 life: the planeswalker has lifelink. */
    // CR 702.15b: damage dealt by a source with lifelink, a planeswalker too, makes its controller gain that much life
    @Test
    fun sarovanPlusTwoHasLifelink() = scenario {
        alice.battlefield(sarovan, counters = listOf(CounterKind.Loyalty to 4))
        alice.activates(sarovan, ability = 0, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 19
            alice.life shouldBe 21
            sarovan.counters(CounterKind.Loyalty) shouldBe 6
        }
    }

    /** The −2 returns the mana value 2 Human Soldier as a Human Soldier Vampire. */
    // CR 606.4, 107.3a (−X); CR 205.1b: a Vampire in addition to its other types (audit: addSubtypes is right)
    @Test
    fun sarovanMinusXReturnsAVampire() = scenario {
        alice.battlefield(sarovan, counters = listOf(CounterKind.Loyalty to 4))
        alice.graveyard(strider, walker)
        alice.activates(sarovan, ability = 1, x = 2, target = strider)
        resolveAll()
        expect {
            alice.battlefield has strider
            alice.graveyard has walker
            sarovan.counters(CounterKind.Loyalty) shouldBe 2
            strider.subtypes.toSet() shouldBe setOf(Subtype("Human"), Subtype("Soldier"), Subtype("Vampire"))
        }
    }
}
