package arcanum.engine.sets.bfz

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.alternativeOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/*
 * BFZ chunk 03: awaken (CR 702.113): the alternative cost, its target only when that cost is paid, the land that becomes a creature for good, and
 * the spell's own effect happening first.
 */
class BfzChunk03AwakenScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun awakens(count: Int, number: String, cost: String) = "Awaken $count—$cost (If you cast this spell for $cost, also put $number +1/+1 counters " +
        "on target land you control and it becomes a 0/0 Elemental creature with haste. It's still a land.)"

    private val chasm = Cards.invent("Encircling Chasm", "{2}{W}", "Instant",
        "Prevent all combat damage that would be dealt this turn by creatures target opponent controls.\n" + awakens(2, "two", "{4}{W}"))
    private val revelation = Cards.invent("Shoreline Revelation", "{3}{U}", "Sorcery", "Draw two cards.\n" + awakens(4, "four", "{5}{U}"))
    private val sinews = Cards.invent("Mossbound Sinews", "{1}{G}", "Sorcery", "Put two +1/+1 counters on target permanent.\n" + awakens(4, "four", "{6}{G}"))
    private val spite = Cards.invent("Fenlord's Spite", "{3}{B}", "Sorcery", "Target opponent discards two cards.\n" + awakens(3, "three", "{5}{B}"))
    private val rise = Cards.invent("Rise of Ashenmoor", "{1}{W}", "Sorcery",
        "Whenever a creature attacks this turn, it gains lifelink until end of turn.\n" + awakens(4, "four", "{4}{W}"))
    private val sunder = Cards.invent("Sunder the Tideglass", "{4}{U}{U}", "Sorcery",
        "Take an extra turn after this one. Exile Sunder the Tideglass.\n" + awakens(6, "six", "{6}{U}{U}{U}"))
    private val reckoning = Cards.invent("Skyfall Reckoning", "{3}{W}{W}", "Sorcery", "Destroy all nonland creatures.\n" + awakens(4, "four", "{5}{W}{W}{W}"))
    private val fenreek = Cards.invent("Creeping Fenreek", "{3}{B}", "Sorcery", "All creatures get -2/-2 until end of turn.\n" + awakens(3, "three", "{5}{B}{B}"))
    private val gales = Cards.invent("Cast to the Gales", "{1}{U}{U}", "Instant", "Counter target spell.\n" + awakens(3, "three", "{4}{U}{U}"))

    private val ox = Cards.invent("Bfz03 Plough Ox", "{2}{W}", "Creature — Ox", "", "2/2")
    private val brute = Cards.invent("Bfz03 Ridge Brute", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val racer = Cards.invent("Bfz03 Ember Racer", "{1}{R}", "Creature — Goblin", "Haste", "3/1")
    private val arbor = Cards.invent("Bfz03 Walking Grove", null, "Land Creature — Forest Dryad", "", "1/1")
    private val quake = Cards.invent("Bfz03 Quake", "{R}", "Instant", "Destroy target land.")
    private val lure = Cards.invent("Bfz03 Lure", "{U}", "Sorcery", "Gain control of target creature.")
    private val veil = Cards.invent("Bfz03 Veil", "{W}", "Enchantment", "Flash\nYou have hexproof.")
    private val insight = Cards.invent("Bfz03 Insight", "{U}", "Sorcery", "Draw a card.")

    private fun Scenario.awaken(name: String) = alternativeOf(name, Keyword.Awaken.Kind)
    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun paying(name: String, count: Int) = List(count) { if (it == 0) name else "$name#$it" }

    // CR 702.113a: the counters, 0/0, Elemental, haste, still a land that taps for mana; lasts past the turn (no duration, CR 611.2a)
    @Test
    fun theAwakenedLandIsAHastyElementalForGood() = scenario {
        alice.battlefield(*lands("Island", 6))
        alice.battlefield("Forest")
        alice.library(ox, brute, ox)
        bob.library(ox)
        alice.hand(revelation)
        alice.casts(revelation, target = "Forest", way = awaken(revelation), paying = paying("Island", 6))
        assertEquals(6, (0..5).count { state.obj(card("Island", it))!!.tapped })
        playOut()
        expect {
            alice.hand has ox
            alice.hand has brute
            "Forest".counters(p1p1) shouldBe 4
            "Forest".power shouldBe 4
            "Forest".toughness shouldBe 4
            "Forest".types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            "Forest".subtypes.toSet() shouldBe setOf(Subtype("Forest"), Subtype("Elemental"))
            "Forest".colors shouldBe emptyList()
            "Forest" hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            "Forest".power shouldBe 4
            "Forest" hasKeyword Keyword.Haste.kind
        }
    }

    // CR 702.113b: cast for its mana cost, the spell has no land target and nothing awakens
    @Test
    fun castForItsManaCostNothingAwakens() = scenario {
        alice.battlefield(*lands("Island", 4))
        alice.library(ox, brute)
        alice.hand(revelation)
        alice.casts(revelation)
        assertTrue(state.pending == null, "No target is asked for")
        playOut()
        expect {
            alice.hand has ox
            alice.hand has brute
            "Island".types shouldBe listOf(CardType.Land)
            "Island".counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2b: the land is the only target, so with it gone the spell doesn't resolve and no card is drawn
    @Test
    fun theOnlyTargetGoneTheWholeSpellDoesNothing() = scenario {
        alice.battlefield(*lands("Island", 6))
        alice.battlefield("Forest")
        alice.library(ox, brute)
        alice.hand(revelation)
        bob.battlefield("Mountain")
        bob.hand(quake)
        alice.casts(revelation, target = "Forest", way = awaken(revelation), paying = paying("Island", 6))
        alice.passes()
        bob.casts(quake, target = "Forest")
        playOut()
        expect {
            alice.graveyard has revelation
            alice.graveyard has "Forest"
            alice.hand.isEmpty()
        }
    }

    // CR 608.2b: with another legal target left, the rest of the spell happens
    @Test
    fun theLandGoneTheOpponentStillDiscards() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 6))
        alice.battlefield("Forest")
        alice.hand(spite)
        bob.battlefield("Mountain")
        bob.hand(quake, ox)
        carol.hand(brute, racer, ox)
        alice.casts(spite, targets = listOf("carol", "Forest"), way = awaken(spite), paying = paying("Swamp", 6))
        alice.passes()
        bob.casts(quake, target = "Forest")
        playOut(brute, racer)
        expect {
            carol.graveyard has brute
            carol.graveyard has racer
            carol.hand.size shouldBe 1
            bob.hand has ox
        }
    }

    // CR 115.3: "target" twice, so one land may be both; 122.1: counters on a permanent that isn't a creature yet
    @Test
    fun bothTargetsMayBeTheSameLand() = scenario {
        alice.battlefield(*lands("Forest", 7))
        alice.battlefield("Plains")
        alice.hand(sinews)
        alice.casts(sinews, targets = listOf("Plains", "Plains"), way = awaken(sinews), paying = paying("Forest", 7))
        playOut()
        expect {
            "Plains".counters(p1p1) shouldBe 6
            "Plains".power shouldBe 6
        }
    }

    // CR 205.1b: "It's still a land": a land that is already a creature keeps its other types and becomes 0/0 (layer 7b, CR 613.4b)
    @Test
    fun aLandCreatureIsAwakenedToo() = scenario {
        alice.battlefield(*lands("Plains", 8))
        alice.battlefield(arbor, ox)
        bob.battlefield(brute)
        alice.hand(reckoning)
        alice.casts(reckoning, target = arbor, way = awaken(reckoning), paying = paying("Plains", 8))
        playOut()
        expect {
            alice.graveyard has ox
            bob.graveyard has brute
            arbor.zone shouldBe Zone.Battlefield
            arbor.power shouldBe 4
            arbor.toughness shouldBe 4
            arbor.subtypes.toSet() shouldBe setOf(Subtype("Forest"), Subtype("Dryad"), Subtype("Elemental"))
        }
    }

    // CR 608.2c, 611.2c: -2/-2 goes to the creatures there first; the land becomes one after it
    @Test
    fun theLandIsNotYetACreatureWhenAllCreaturesShrink() = scenario {
        alice.battlefield(*lands("Swamp", 7))
        alice.battlefield("Forest", ox)
        bob.battlefield(brute)
        alice.hand(fenreek)
        alice.casts(fenreek, target = "Forest", way = awaken(fenreek), paying = paying("Swamp", 7))
        playOut()
        expect {
            alice.graveyard has ox
            brute.toughness shouldBe 2
            "Forest".power shouldBe 3
            "Forest".toughness shouldBe 3
        }
    }

    // CR 702.10b, 702.15b, 603.7c: the awakened land attacks at once and its damage gains life; so does every other attacker's
    @Test
    fun attackersGainLifelinkTheAwakenedLandToo() = scenario {
        alice.battlefield(*lands("Plains", 5))
        alice.battlefield("Forest", sick = true)
        alice.battlefield(ox)
        alice.hand(rise)
        alice.casts(rise, target = "Forest", way = awaken(rise), paying = paying("Plains", 5))
        playOut()
        expect { ox lacksKeyword Keyword.Lifelink.kind }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Forest", ox)
        playOut()
        expect {
            ox hasKeyword Keyword.Lifelink.kind
            "Forest" hasKeyword Keyword.Lifelink.kind
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 14
            alice.life shouldBe 26
        }
    }

    // CR 500.7: the extra turn comes right after this one, before the next player's; the spell is exiled
    @Test
    fun anExtraTurnBeforeTheOthersAndTheLandStays() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 9))
        alice.battlefield("Forest")
        alice.library(ox, ox)
        bob.library(ox)
        alice.hand(sunder)
        alice.casts(sunder, target = "Forest", way = awaken(sunder), paying = paying("Island", 9))
        playOut()
        expect {
            alice.exile has sunder
            "Forest".power shouldBe 6
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(alice.id, state.turn.active)
        expect { "Forest".power shouldBe 6 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(bob.id, state.turn.active)
    }

    // CR 601.2c: an instant with a spell and a land for targets, on another player's turn
    @Test
    fun counteringASpellAwakensALandOnTheOpponentsTurn() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Island", 6))
        alice.battlefield("Forest")
        alice.hand(gales)
        bob.battlefield("Island")
        bob.library(ox)
        bob.hand(insight)
        bob.casts(insight)
        bob.passes()
        alice.casts(gales, targets = listOf(insight, "Forest"), way = awaken(gales), paying = paying("Island", 6))
        playOut()
        expect {
            bob.graveyard has insight
            bob.hand.isEmpty()
            "Forest".power shouldBe 3
        }
    }

    // CR 615.1a, 609.7b: only damage by creatures the target opponent controls as it would be dealt, one gained later this turn included; the awakened
    // land blocks and deals its own damage
    @Test
    fun theTargetOpponentsCreaturesDealNoCombatDamage() = scenario(players = 3) {
        turn(number = 3, active = carol, priority = alice)
        alice.battlefield(*lands("Plains", 5))
        alice.battlefield("Forest")
        alice.hand(chasm)
        bob.battlefield(racer)
        carol.battlefield(ox, "Island")
        carol.hand(lure)
        alice.casts(chasm, targets = listOf("carol", "Forest"), way = awaken(chasm), paying = paying("Plains", 5))
        playOut()
        carol.casts(lure, target = racer)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        carol.attacks(racer, ox, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks("Forest" to ox)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.life shouldBe 20
            carol.graveyard has ox
            "Forest".zone shouldBe Zone.Battlefield
            "Forest".view.obj?.damage shouldBe 0
        }
    }

    // CR 609.7b: a creature the target opponent no longer controls deals its damage
    @Test
    fun aCreatureTakenFromTheTargetOpponentDealsItsDamage() = scenario(players = 3) {
        turn(number = 3, active = carol, priority = alice)
        alice.battlefield(*lands("Plains", 3))
        alice.hand(chasm)
        bob.battlefield(racer)
        carol.battlefield(ox, "Island")
        carol.hand(lure)
        alice.casts(chasm, target = "bob")
        playOut()
        carol.casts(lure, target = racer)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        carol.attacks(racer, ox, defender = "alice")
        advanceTo(TurnStep.PostcombatMain)
        expect { alice.life shouldBe 15 }
    }

    // CR 608.2b: with the opponent an illegal target the land still awakens, but no damage is prevented
    @Test
    fun anIllegalOpponentsCreaturesDealTheirDamage() = scenario(players = 3) {
        turn(number = 3, active = carol, priority = alice)
        alice.battlefield(*lands("Plains", 5))
        alice.battlefield("Forest")
        alice.hand(chasm)
        carol.battlefield(ox, "Plains")
        carol.hand(veil)
        alice.casts(chasm, targets = listOf("carol", "Forest"), way = awaken(chasm), paying = paying("Plains", 5))
        alice.passes()
        bob.passes()
        carol.casts(veil)
        playOut()
        expect { "Forest".power shouldBe 2 }
        advanceTo(TurnStep.DeclareAttackers)
        carol.attacks(ox, defender = "alice")
        advanceTo(TurnStep.PostcombatMain)
        expect { alice.life shouldBe 18 }
    }
}
