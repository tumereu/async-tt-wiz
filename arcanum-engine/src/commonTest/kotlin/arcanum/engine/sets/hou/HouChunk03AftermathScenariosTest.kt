package arcanum.engine.sets.hou

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertTrue

/** Hour of Devastation chunk 03 in play: aftermath (CR 702.127a), each first half cast from the hand and each second half from the
 * graveyard, exiled as it leaves the Stack; creatures with -1/-1 counters exiled, one whose counter a +1/+1 counter cancelled spared;
 * permanents Alice owns returned while an opponent controls one; damage equal to a spell's mana value, X included, to its controller;
 * every graveyard shuffled into its owner's library; granted combat damage triggers drawing for Alice and making the player dealt the
 * damage discard. The split cards carry the oracle text of Grind // Dust, Leave // Chance, Refuse // Cooperate, Struggle // Survive and
 * Driven // Despair. */
class HouChunk03AftermathScenariosTest {
    private val aftermath = "Aftermath (Cast this spell only from your graveyard. Then exile it.)"
    private val grate = Cards.inventFaces("Split",
        face("Grate", "{1}{B}", "Sorcery", "Put a -1/-1 counter on each of up to two target creatures.", null, null, null),
        face("Settle Dust", "{3}{W}", "Sorcery", "$aftermath\nExile any number of target creatures that have -1/-1 counters on them.", null, null, null))
    private val leave = Cards.inventFaces("Split",
        face("Take Leave", "{1}{W}", "Instant", "Return any number of target permanents you own to your hand.", null, null, null),
        face("Fair Chance", "{3}{R}", "Sorcery", "$aftermath\nDiscard any number of cards, then draw that many cards.", null, null, null))
    private val retort = Cards.inventFaces("Split",
        face("Retort", "{3}{R}", "Instant", "Retort deals damage to target spell's controller equal to that spell's mana value.", null, null, null),
        face("Collude", "{2}{U}", "Instant", "$aftermath\nCopy target instant or sorcery spell. You may choose new targets for the copy.", null, null, null))
    private val strain = Cards.inventFaces("Split",
        face("Strain", "{2}{R}", "Instant", "Strain deals damage to target creature equal to the number of lands you control.", null, null, null),
        face("Scrape By", "{1}{G}", "Sorcery", "$aftermath\nEach player shuffles their graveyard into their library.", null, null, null))
    private val spurred = Cards.inventFaces("Split",
        face("Spurred", "{1}{G}", "Sorcery",
            "Until end of turn, creatures you control gain trample and \"Whenever this creature deals combat damage to a player, draw a card.\"",
            null, null, null),
        face("Dismay", "{1}{B}", "Sorcery", "$aftermath\nUntil end of turn, creatures you control gain menace and \"Whenever this creature deals " +
            "combat damage to a player, that player discards a card.\"", null, null, null))

    private val brute = Cards.invent("Hou03 Bog Brute", "{2}{B}", "Creature — Ogre", "", "3/3")
    private val elk = Cards.invent("Hou03 Glade Elk", "{2}{G}", "Creature — Elk", "", "3/3")
    private val ox = Cards.invent("Hou03 Plain Ox", "{1}{W}", "Creature — Ox", "", "2/2")
    private val bear = Cards.invent("Hou03 Moss Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hou03 Hill Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val hound = Cards.invent("Hou03 Swift Hound", "{R}", "Creature — Dog", "Haste", "1/1")
    private val idol = Cards.invent("Hou03 Brass Idol", "{2}", "Artifact", "")
    private val bolster = Cards.invent("Hou03 Bolster", "{G}", "Instant", "Put a +1/+1 counter on target creature.")
    private val seize = Cards.invent("Hou03 Seize", "{2}{U}", "Sorcery", "Gain control of target creature.")
    private val blaze = Cards.invent("Hou03 Blaze", "{X}{R}", "Sorcery", "Hou03 Blaze deals X damage to any target.")

    private val minus = CounterKind.PowerToughness(-1, -1)
    private val plus = CounterKind.PowerToughness(1, 1)

    // CR 702.127a: Grate from the hand, then Settle Dust only from the graveyard and exiled; CR 115.1: only creatures with -1/-1 counters
    // are its targets; CR 704.5q, 122.3: a +1/+1 counter put on one in response removes its -1/-1 counter, so as Settle Dust resolves that
    // creature is no longer a legal target and stays, while the other is exiled (CR 608.2b)
    @Test
    fun settleDustExilesOnlyCreaturesThatStillHaveMinusCounters() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Plains", "Plains", "Plains", "Plains")
        alice.hand(grate)
        bob.battlefield(brute, "Forest")
        bob.hand(bolster)
        carol.battlefield(elk, ox)
        alice.casts(grate, targets = listOf(brute, elk))
        allPass()
        expect {
            brute.counters(minus) shouldBe 1
            elk.power shouldBe 2
            alice.graveyard has grate
        }
        alice.casts(grate, way = CastWay(face = 1))
        expect { decision<Decision.Targets>().options.toSet() shouldBe setOf(target(brute), target(elk)) }
        alice.answers(Answer.Targets(listOf(target(brute), target(elk))))
        paySuggested()
        alice.passes()
        bob.casts(bolster, target = brute)
        allPass()
        expect {
            brute.counters(minus) shouldBe 0
            brute.counters(plus) shouldBe 0
        }
        allPass()
        expect {
            bob.battlefield has brute
            carol.exile has elk
            carol.battlefield has ox
            alice.exile has grate
        }
    }

    // CR 108.3, 400.3: permanents Alice owns go to her hand, one an opponent gained control of too; CR 115.1: a permanent she doesn't own
    // isn't a legal target
    @Test
    fun takeLeaveReturnsPermanentsAliceOwnsWhoeverControlsThem() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(ox, idol, "Plains", "Plains")
        alice.hand(leave)
        bob.battlefield(brute, "Island", "Island", "Island")
        bob.hand(seize)
        bob.casts(seize, target = ox)
        allPass()
        expect { ox.controller shouldBe bob.id }
        bob.passes()
        carol.passes()
        alice.casts(leave)
        val options = decision<Decision.Targets>().options
        assertTrue(target(ox) in options && target(idol) in options && target(brute) !in options, "$options")
        alice.answers(Answer.Targets(listOf(target(ox), target(idol))))
        paySuggested()
        allPass()
        expect {
            alice.hand has ox
            alice.hand has idol
            bob.battlefield has brute
            alice.graveyard has leave
        }
    }

    // CR 202.3e: on the Stack a spell's mana value includes its X; CR 608.2h: its controller, Carol, is dealt that much as Retort resolves,
    // and the spell isn't countered: it still deals its damage to Bob
    @Test
    fun retortDealsTheSpellsManaValueToItsController() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield("Mountain", "Island", "Island", "Island")
        alice.hand(retort)
        carol.battlefield("Mountain", "Swamp", "Swamp", "Swamp")
        carol.hand(blaze)
        carol.casts(blaze, target = "bob", x = 3)
        carol.passes()
        alice.casts(retort, target = blaze)
        allPass()
        expect {
            carol.life shouldBe 16
            bob.life shouldBe 20
            stack has blaze
        }
        allPass()
        expect {
            bob.life shouldBe 17
            carol.graveyard has blaze
            alice.graveyard has retort
        }
    }

    // CR 400.3, 701.24a: every card in every graveyard goes into its owner's library and each library is shuffled; CR 702.127a: Scrape By
    // itself is on the Stack meanwhile and is exiled afterwards
    @Test
    fun scrapeByShufflesEveryGraveyardIntoItsOwnersLibrary() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest")
        alice.graveyard(strain, "Island")
        alice.library("Plains")
        bob.graveyard("Swamp", ox)
        bob.library("Plains", "Plains")
        carol.graveyard(brute)
        alice.casts(strain, way = CastWay(face = 1))
        allPass()
        expect {
            alice.graveyard.isEmpty()
            bob.graveyard.isEmpty()
            carol.graveyard.isEmpty()
            alice.library.size shouldBe 2
            bob.library.size shouldBe 4
            bob.library has ox
            carol.library has brute
            alice.exile has strain
        }
    }

    // CR 611.2c: each half gives its keyword and trigger to the creatures Alice controls as it resolves, not to one cast afterwards; CR 510.2,
    // 603.2: each attacker's combat damage to a player draws Alice a card and makes that player discard one (CR 701.9b), the other opponent
    // not
    @Test
    fun spurredAndDismayGiveEachAttackerBothTriggers() = scenario(players = 3) {
        alice.battlefield(bear, ogre, "Forest", "Forest", "Swamp", "Swamp", "Mountain")
        alice.hand(spurred, hound)
        alice.library("Island", "Island", "Island")
        bob.hand("Plains")
        carol.hand("Plains")
        alice.casts(spurred, paying = listOf("Forest", "Forest"))
        allPass()
        alice.casts(spurred, way = CastWay(face = 1), paying = listOf("Swamp", "Swamp"))
        allPass()
        alice.casts(hound, paying = listOf("Mountain"))
        allPass()
        expect {
            bear hasKeyword Keyword.Trample.kind
            ogre hasKeyword Keyword.Menace.kind
            hound lacksKeyword Keyword.Trample.kind
            hound lacksKeyword Keyword.Menace.kind
            alice.exile has spurred
        }
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(bear), TargetRef.Player(bob.id)), Attack(card(ogre), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 17
            alice.hand.size shouldBe 2
            bob.hand.isEmpty()
            carol.hand.isEmpty()
            bob.graveyard has "Plains"
            carol.graveyard has "Plains"
        }
    }
}
