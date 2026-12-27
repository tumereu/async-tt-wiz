package arcanum.engine.sets.hou

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.KeywordExpansions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/** Hour of Devastation's fixes: "exiled (returned, put into a graveyard) this way" isn't about an object a replacement effect sent elsewhere, and the
 * player a keyword action has put counters is the one who puts them ("whenever you put"), with 3 players. */
class HouFixesScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // ---- "This way" (CR 608.2c, 614.6)

    /** An enchantment with "If a [filter] you own would be exiled, put it [to] instead." */
    private fun refuge(name: String, filter: ObjectFilter, to: Zone) = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{2}"), types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.Replacement(
            EventPattern.ZoneChange(ObjectFilter.And(listOf(filter, ObjectFilter.OwnedBy(PlayerFilter.You))), to = Zone.Exile),
            modify = listOf(Modification.ChangeDestination(Destination(to))))), Affected.Objects(Objects.Self)))))))

    private val handRefuge = refuge("Houfix Refuge", ObjectFilter.Type(CardType.Creature), Zone.Hand)
    private val graveRefuge = refuge("Houfix Resting Place", ObjectFilter.Type(CardType.Creature), Zone.Graveyard)
    private val finalRest = Cards.invent("Houfix Quiet Earth", "{1}{W}", "Enchantment",
        "If a card would be put into a graveyard from anywhere, exile it instead.")

    private val ox = Cards.invent("Houfix Ox", "{1}{W}", "Creature — Ox", "", "2/4")
    private val elk = Cards.invent("Houfix Elk", "{1}{G}", "Creature — Elk", "", "3/3")
    private val remade = Cards.invent("Houfix Remaking", "{0}", "Sorcery",
        "Exile any number of target creatures. For each creature exiled this way, its controller creates a 4/4 blue Sphinx creature token with flying.")
    private val curtain = Cards.invent("Houfix Curtain", "{0}", "Instant", "Exile target creature or planeswalker. Search its controller's graveyard, " +
        "hand, and library for any number of cards with the same name as that permanent and exile them. That player shuffles, then draws a card for " +
        "each card exiled from their hand this way.")
    private val tasting = Cards.invent("Houfix Tasting", "{0}", "Sorcery", "Look at the top four cards of your library. Put one of them into your hand " +
        "and the rest into your graveyard. You gain life equal to the greatest power among creature cards put into your graveyard this way.")
    private val pixie = Cards.invent("Houfix Pixie", "{0}", "Creature — Faerie", "When this creature enters, return up to one target non-Faerie, " +
        "nonland permanent you control to its owner's hand. If a permanent was returned this way, put a +1/+1 counter on this creature.", "1/1")
    private val tide = Cards.invent("Houfix Tide", "{0}", "Instant", "Return all creatures to their owners' hands. For each opponent who controlled a " +
        "creature returned this way, you create two 1/1 blue Faerie creature tokens with flying.")
    private val risen = Cards.invent("Houfix Risen", "{2}{R}", "Creature — Zombie", "Unearth {0}", "3/2")

    // CR 614.6, 608.2c: Bob's creature is returned to his hand instead of being exiled, so only Carol gets a Sphinx
    @Test
    fun onlyTheCreatureReallyExiledGivesItsControllerASphinx() = scenario(players = 3) {
        alice.hand(remade)
        bob.battlefield(handRefuge, ox)
        carol.battlefield(elk)
        alice.casts(remade, targets = listOf(ox, elk))
        resolveAll()
        expect {
            bob.hand has ox
            carol.exile has elk
        }
        assertEquals(listOf(carol.id), tokens("Sphinx Token").map { state.objOrThrow(it).controller })
    }

    // CR 614.6, 608.2c: the card found in Bob's hand goes to his graveyard instead, so he draws nothing for it; without the refuge he draws one
    @Test
    fun cardsNotReallyExiledFromTheHandDrawNothing() {
        for ((refuge, drawn) in listOf(graveRefuge to 0, finalRest to 1)) scenario {
            alice.hand(curtain)
            bob.battlefield(refuge, elk)
            bob.hand(elk)
            bob.library("Forest", "Forest", "Forest")
            alice.casts(curtain, target = elk)
            playOut(elk, elk)
            assertEquals(drawn, state.player(bob.id).hand.size, "drawn with $refuge")
        }
    }

    // CR 614.6, 608.2c: cards exiled instead weren't put into the graveyard this way
    @Test
    fun cardsExiledInsteadWerentPutIntoTheGraveyardThisWay() {
        for ((enchantment, life) in listOf(finalRest to 20, "Forest" to 23)) scenario {
            alice.battlefield(enchantment)
            alice.hand(tasting)
            alice.library("Forest", elk, elk, elk)
            alice.casts(tasting)
            playOut("Forest")
            expect { alice.life shouldBe life }
        }
    }

    // CR 702.84a, 614.6: an unearthed creature that would be returned to its owner's hand is exiled instead: nothing was returned this way
    @Test
    fun anUnearthedCreatureIsntReturnedThisWay() {
        scenario {
            alice.graveyard(risen)
            alice.hand(pixie)
            alice.activates(risen)
            resolveAll()
            alice.casts(pixie)
            playOut(risen)
            expect {
                alice.exile has risen
                pixie.counters(p1p1) shouldBe 0
            }
        }
        scenario {
            alice.battlefield(risen)
            alice.hand(pixie)
            alice.casts(pixie)
            playOut(risen)
            expect {
                alice.hand has risen
                pixie.counters(p1p1) shouldBe 1
            }
        }
    }

    // CR 702.84a, 614.6: Bob's only creature is exiled instead, so only Carol is an opponent who controlled a creature returned this way
    @Test
    fun onlyOpponentsWhoseCreatureWasReturnedCount() = scenario(players = 3) {
        bob.graveyard(risen)
        carol.battlefield(elk)
        alice.hand(tide)
        turn(number = 2, active = bob)
        bob.activates(risen)
        resolveAll()
        bob.passes()
        carol.passes()
        alice.casts(tide)
        resolveAll()
        expect {
            bob.exile has risen
            carol.hand has elk
        }
        assertEquals(listOf(alice.id, alice.id), tokens("Faerie Token").map { state.objOrThrow(it).controller })
    }

    // ---- Who puts the counters (CR 122.6)

    /** Alice's payoff: each opponent loses 1 life for each creature she puts +1/+1 counters on. */
    private val tally = Cards.invent("Houfix Tally", "{1}{G}", "Enchantment",
        "Whenever you put one or more +1/+1 counters on a creature, each opponent loses 1 life and you gain 1 life.")
    private val trek = Cards.invent("Houfix Trek", "{0}", "Artifact", "{0}: Target creature explores.")
    private val scheme = Cards.invent("Houfix Scheme", "{0}", "Artifact", "{0}: Target creature connives.")
    private val trial = Cards.invent("Houfix Trial", "{0}", "Artifact", "{0}: Target creature endures 1.")
    private val warlord = Cards.invent("Houfix Warlord", "{0}", "Creature — Goblin", "When this creature enters, destroy up to one other target " +
        "creature. Its controller amasses Goblins X, where X is that creature's power.", "2/2")

    /** [artifact]'s ability has a creature do something that puts a +1/+1 counter on it: its controller puts it, whoever controls the ability. */
    private fun itsControllerPutsTheCounter(artifact: String) {
        // Bob's ability, Alice's creature: Alice puts the counter
        scenario(players = 3) {
            alice.battlefield(tally, ox)
            alice.library(elk, elk)
            bob.battlefield(artifact)
            turn(number = 2, active = bob)
            bob.activates(artifact, target = ox)
            playOut(ox, elk, options = listOf(KeywordExpansions.ENDURE_COUNTERS))
            expect {
                ox.counters(p1p1) shouldBe 1
                alice.life shouldBe 21
                bob.life shouldBe 19
                carol.life shouldBe 19
            }
        }
        // Alice's ability, Carol's creature: Carol puts it
        scenario(players = 3) {
            alice.battlefield(tally, artifact)
            carol.battlefield(ox)
            carol.library(elk, elk)
            alice.activates(artifact, target = ox)
            playOut(ox, elk, options = listOf(KeywordExpansions.ENDURE_COUNTERS))
            expect {
                ox.counters(p1p1) shouldBe 1
                alice.life shouldBe 20
                carol.life shouldBe 20
            }
        }
    }

    // CR 701.44a: "that permanent's controller reveals … that player puts a +1/+1 counter on the exploring permanent"
    @Test
    fun theExploringCreaturesControllerPutsTheCounter() = itsControllerPutsTheCounter(trek)

    // CR 701.50a: "that player puts a +1/+1 counter on the conniving permanent"
    @Test
    fun theConnivingCreaturesControllerPutsTheCounter() = itsControllerPutsTheCounter(scheme)

    // CR 701.63a: "that permanent's controller creates … unless they put N +1/+1 counters on that permanent"
    @Test
    fun theEnduringCreaturesControllerPutsTheCounter() = itsControllerPutsTheCounter(trial)

    // CR 701.47a, 122.6: "its controller amasses": that player puts the counters on their Army
    @Test
    fun theAmassingPlayerPutsTheCounters() {
        scenario(players = 3) {
            alice.battlefield(tally, ox)
            bob.hand(warlord)
            turn(number = 2, active = bob)
            bob.casts(warlord)
            playOut(ox)
            assertEquals(listOf(alice.id), tokens("Goblin Army Token").map { state.objOrThrow(it).controller })
            expect {
                alice.life shouldBe 21
                bob.life shouldBe 19
                carol.life shouldBe 19
            }
        }
        scenario(players = 3) {
            alice.battlefield(tally)
            alice.hand(warlord)
            carol.battlefield(ox)
            alice.casts(warlord)
            playOut(ox)
            assertEquals(listOf(carol.id), tokens("Goblin Army Token").map { state.objOrThrow(it).controller })
            expect { alice.life shouldBe 20 }
        }
    }
}
