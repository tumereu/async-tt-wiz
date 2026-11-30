package arcanum.engine.sets.khm

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * KHM chunk 05: Changeling. What the engine hadn't played: a changeling counted among creatures that share a creature type, a copy that is
 * also legendary and snow and has changeling and extra counters only as a creature, a trigger on casting a spell that targets other permanents
 * of yours (a token copy of one of them), a discard trigger caused only by an opponent's spell, and a chosen type that a changeling is.
 */
class KhmChunk05ChangelingScenariosTest {
    private val bear = Cards.invent("Khm05 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val bear2 = Cards.invent("Khm05 Second Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm05 Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val shifter = Cards.invent("Khm05 Plain Shifter", "{1}{G}", "Creature — Shapeshifter", "Changeling (This card is every creature type.)", "1/1")
    private val trinket = Cards.invent("Khm05 Plain Trinket", "{1}", "Artifact", "")
    private val kinfolk = Cards.invent("Khm05 Tidewatch Kinfolk", "{3}{U}", "Creature — Shapeshifter", """
        Changeling (This card is every creature type.)
        When this creature enters, if you control three or more creatures that share a creature type, put a +1/+1 counter on this creature, then scry 1.
    """, "2/4")
    private val ilmyr = Cards.invent("Ilmyr of the Thaw", "{2}{G}{U}{U}", "Legendary Snow Creature — Shapeshifter", """
        Changeling (This card is every creature type.)
        You may have Ilmyr enter as a copy of a permanent you control, except it's legendary and snow in addition to its other types and, if it's a creature, it enters with two additional +1/+1 counters on it and has changeling.
    """, "0/0")
    private val orlin = Cards.invent("Orlin the Shapeless", "{3}{U}", "Legendary Creature — Shapeshifter", """
        Changeling
        Whenever you cast an instant or sorcery spell, if it targets one or more other permanents you control, create a token that's a copy of one of those permanents.
        When a spell or ability an opponent controls causes you to discard this card, create a token that's a copy of target permanent.
    """, "3/3")
    private val boost = Cards.invent("Khm05 Small Boost", "{0}", "Instant", "Target creature gets +1/+1 until end of turn.")
    private val mindRot = Cards.invent("Khm05 Mind Rot", "{0}", "Sorcery", "Target player discards a card.")
    private val loot = Cards.invent("Khm05 Fresh Look", "{0}", "Sorcery", "Draw a card, then discard a card.")
    private val pretender = Cards.invent("Khm05 Kindred Pretender", "{3}", "Artifact Creature — Shapeshifter", """
        Changeling (This card is every creature type.)
        As this creature enters, choose a creature type.
        Whenever another creature you control of the chosen type enters, put a +1/+1 counter on this creature.
    """, "2/2")

    private val warden = Cards.invent("Khm05 Glade Warden", "{3}{G}", "Creature — Shapeshifter", """
        Changeling (This card is every creature type.)
        {2}{G}, {T}, Exile a creature card from your graveyard: Put two +1/+1 counters on target creature. Activate only as a sorcery.
    """, "3/3")
    private val brigand = Cards.invent("Khm05 Masked Brigand", "{1}{G}", "Creature — Shapeshifter", """
        Changeling (This card is every creature type.)
        When this creature enters, you may exile a creature card from your graveyard. If you do, exile target artifact or enchantment an opponent controls.
    """, "1/3")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 702.73a, 205.3m, 603.4: the changeling is a Bear with two Bears, so three share a type (the intervening if is true as it enters)
    @Test
    fun changelingCountsAmongThreeCreaturesSharingAType() = scenario {
        alice.battlefield(bear, bear2)
        alice.library("Island", "Island")
        alice.hand(kinfolk)
        alice.castsWithoutCosts(kinfolk)
        playOut()
        expect { card(kinfolk).counters(p1p1) shouldBe 1 }
    }

    // CR 603.4: with a Bear and an Ogre the changeling shares a type with only one of them at a time, so only two share
    @Test
    fun noThreeShareAType() = scenario {
        alice.battlefield(bear, ogre)
        alice.library("Island", "Island")
        alice.hand(kinfolk)
        alice.castsWithoutCosts(kinfolk)
        playOut()
        expect { card(kinfolk).counters(p1p1) shouldBe 0 }
    }

    // CR 707.9b, 614.1c: a copy of a creature: legendary and snow too, two more counters, and changeling
    @Test
    fun entersAsACopyOfACreature() = scenario {
        alice.battlefield(bear)
        alice.hand(ilmyr)
        alice.castsWithoutCosts(ilmyr)
        resolve()
        alice.chooses(bear)
        settle()
        expect {
            card(ilmyr).power shouldBe 4
            card(ilmyr).toughness shouldBe 4
            assertTrue(Supertype.Legendary in card(ilmyr).view.characteristics!!.supertypes)
            assertTrue(Supertype.Snow in card(ilmyr).view.characteristics!!.supertypes)
            ilmyr hasKeyword Keyword.Changeling.kind
            assertTrue(Subtype("Bear") in card(ilmyr).view.characteristics!!.subtypes)
        }
    }

    // CR 707.9b, 614.1c: a copy of a noncreature permanent is legendary and snow, with no counters and no changeling
    @Test
    fun entersAsACopyOfANoncreaturePermanent() = scenario {
        alice.battlefield(trinket)
        alice.hand(ilmyr)
        alice.castsWithoutCosts(ilmyr)
        resolve()
        alice.chooses(trinket)
        settle()
        expect {
            card(ilmyr).counters(p1p1) shouldBe 0
            assertTrue(Supertype.Legendary in card(ilmyr).view.characteristics!!.supertypes)
            ilmyr lacksKeyword Keyword.Changeling.kind
        }
    }

    // CR 115.1, 603.4, 707.2: a spell that targets another permanent of mine: a token copy of it
    @Test
    fun castingASpellAtAnotherPermanentOfMineCopiesIt() = scenario {
        alice.battlefield(orlin, bear)
        alice.hand(boost)
        alice.castsWithoutCosts(boost, target = bear)
        playOut(bear)
        expect { alice.battlefield.names.count { it == bear } shouldBe 2 }
    }

    // CR 603.4: a spell at the opponent's creature, or at the changeling itself, isn't at another permanent I control
    @Test
    fun spellsAtOthersDontTrigger() = scenario {
        alice.battlefield(orlin)
        bob.battlefield(bear)
        alice.hand(boost, boost)
        alice.castsWithoutCosts(boost, target = bear)
        resolve()
        alice.castsWithoutCosts(boost, target = orlin)
        resolve()
        expect {
            bob.battlefield.names.count { it == bear } shouldBe 1
            alice.battlefield.names.count { it == orlin } shouldBe 1
        }
    }

    // CR 701.9, 113.6: discarded by an opponent's spell it triggers from the hand: a token copy of a target permanent
    @Test
    fun discardedByAnOpponentsSpell() = scenario(players = 3) {
        alice.hand(orlin)
        bob.battlefield(bear)
        bob.hand(mindRot)
        bob.castsWithoutCosts(mindRot, target = "alice")
        playOut(bear)
        expect {
            alice.battlefield.names.count { it == bear } shouldBe 1
            alice.graveyard has orlin
        }
    }

    // CR 701.9: discarding it to my own spell is not caused by an opponent
    @Test
    fun discardedByMyOwnSpellDoesNotTrigger() = scenario {
        alice.hand(loot, orlin)
        alice.library("Island")
        bob.battlefield(bear)
        alice.castsWithoutCosts(loot)
        playOut(orlin)
        expect {
            alice.graveyard has orlin
            alice.battlefield.names.count { it == bear } shouldBe 0
        }
    }

    // CR 702.73a, 205.3m: the chosen type; a changeling entering later is of it, so the counter goes on
    @Test
    fun aChangelingIsOfTheChosenType() = scenario {
        alice.hand(pretender, shifter)
        alice.castsWithoutCosts(pretender)
        resolve()
        answer(Answer.SubtypeChoice(Subtype("Bear")))
        alice.castsWithoutCosts(shifter)
        resolve()
        resolve()
        expect { card(pretender).counters(p1p1) shouldBe 1 }
    }

    // CR 118.3, 602.2b: the cost's creature card comes from the activator's own graveyard (an audit read it as any graveyard: it is not)
    @Test
    fun costExilesFromOwnGraveyardOnly() = scenario {
        alice.battlefield(warden, bear, "Forest", "Forest", "Forest")
        bob.graveyard(ogre)
        assertFailsWith<Throwable> { alice.activates(warden, target = bear) }
    }

    // CR 602.2b: with a creature card in her own graveyard she pays it, and the opponent's graveyard stays as it was
    @Test
    fun costExilesFromOwnGraveyard() = scenario {
        alice.battlefield(warden, bear, "Forest", "Forest", "Forest")
        alice.graveyard(bear2)
        bob.graveyard(ogre)
        alice.activates(warden, target = bear)
        resolve()
        expect {
            card(bear).counters(p1p1) shouldBe 2
            alice.graveyard.names shouldBe emptyList()
            bob.graveyard has ogre
        }
    }

    // CR 608.2c: "If you do" exiles the opponent's artifact only after my own graveyard's creature card was exiled; the opponent's graveyard doesn't count
    @Test
    fun maySelfGraveyardExileThenOpponentsArtifact() = scenario {
        alice.hand(brigand)
        alice.graveyard(bear)
        bob.battlefield(trinket)
        alice.castsWithoutCosts(brigand)
        playOut(bear, trinket)
        expect {
            alice.graveyard.names shouldBe emptyList()
            bob.battlefield.names.count { it == trinket } shouldBe 0
        }
    }
}
