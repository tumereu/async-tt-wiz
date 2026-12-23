package arcanum.engine.sets.war

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** War of the Spark chunk 14 in play: an Equipment made a copy of a creature until end of turn, an artifact creature of the creature's
 * types only, and itself again in the cleanup step; a planeswalker whose controller's spells and abilities target a hexproof opponent and
 * opponents' permanents with hexproof or hexproof from a quality, never one with shroud, while the other players' spells still respect
 * hexproof (3 players). */
class WarChunk14CopyAndHexproofScenariosTest {
    private val vessa = Cards.invent("Vessa, Sublime Tinkerer", "{1}{U/R}{U/R}", "Legendary Planeswalker — Saheeli", """
        Whenever you cast a noncreature spell, create a 1/1 colorless Servo artifact creature token.
        [−2]: Target artifact you control becomes a copy of another target artifact or creature you control until end of turn, except it's an artifact in addition to its other types.
    """.trimIndent(), loyalty = "5")
    private val morwen = Cards.invent("Morwen, Bane of the Hollow", "{3}{W/B}{W/B}{W/B}", "Legendary Planeswalker — Kaya", """
        Your opponents and permanents your opponents control with hexproof can be the targets of spells and abilities you control as though they didn't have hexproof.
        [−3]: Exile target creature.
    """.trimIndent(), loyalty = "7")
    private val lantern = Cards.invent("Brass Lantern W14", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+1.
        Equip {2}
    """.trimIndent())
    private val bear = Cards.invent("Thicket Bear W14", "{2}{G}", "Creature — Bear", "Trample", "3/3")
    private val veil = Cards.invent("Warding Veil W14", "{2}{W}", "Enchantment", "You have hexproof.")
    private val lurker = Cards.invent("Veiled Lurker W14", "{1}{G}", "Creature — Elf", "Hexproof", "2/2")
    private val shrouded = Cards.invent("Shrouded Lurker W14", "{1}{U}", "Creature — Elf", "Shroud", "2/2")
    private val warded = Cards.invent("Red-Warded Lurker W14", "{1}{W}", "Creature — Elf", "Hexproof from red", "2/2")
    private val jab = Cards.invent("Spark Jab W14", "{R}", "Instant", "This spell deals 1 damage to any target.")

    /** The Equipment becomes a copy of the Bear: an artifact creature Bear with its power, toughness and trample, no longer an Equipment;
     * in the cleanup step it is the Equipment again. */
    // CR 707.2, 707.9b, 205.1b: the copy's types are the Bear's plus artifact (audit doubt a false alarm: added, not replaced); CR 514.2,
    // 611.2a: the copy effect ends in the cleanup step
    @Test
    fun anEquipmentIsAnArtifactCreatureCopyOfABearUntilEndOfTurn() = scenario {
        alice.battlefield(vessa, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield(lantern, bear)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.activates(vessa, targets = listOf(lantern, bear))
        resolveAll()
        expect {
            card(lantern).view.name shouldBe bear
            card(lantern).types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            card(lantern).subtypes shouldBe listOf(Subtype("Bear"))
            card(lantern).power shouldBe 3
            card(lantern).toughness shouldBe 3
            card(lantern) hasKeyword Keyword.Trample
            vessa.counters(CounterKind.Loyalty) shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            card(lantern).view.name shouldBe lantern
            card(lantern).types shouldBe listOf(CardType.Artifact)
            card(lantern).subtypes shouldBe listOf(Subtype("Equipment"))
            card(lantern) lacksKeyword Keyword.Trample
        }
    }

    /** Alice's spell may target Bob, who has hexproof, his hexproof creature and Carol's creature with hexproof from red, but not Bob's
     * creature with shroud; the damage is dealt, and Morwen's own ability exiles Bob's hexproof creature. */
    // CR 702.11b-c (a permanent's and a player's hexproof), 702.11e (hexproof from a quality is lifted too), 702.18a (shroud isn't
    // hexproof); CR 608.2b: the target still legal as the spell resolves; CR 406.1
    @Test
    fun aliceTargetsAHexproofOpponentAndOpponentsHexproofPermanentsButNotShroud() = scenario(players = 3) {
        alice.battlefield(morwen, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield("Mountain")
        alice.hand(jab)
        bob.battlefield(veil, lurker, shrouded)
        carol.battlefield(warded)
        perform(Input.Cast(alice.id, card(jab)))
        val options = decision<Decision.Targets>().options
        assertTrue(TargetRef.Player(bob.id) in options, "$options")
        assertTrue(TargetRef.Object(card(lurker)) in options, "$options")
        assertTrue(TargetRef.Object(card(warded)) in options, "$options")
        assertFalse(TargetRef.Object(card(shrouded)) in options, "$options")
        playOut("bob")
        expect { bob.life shouldBe 19 }
        alice.activates(morwen, target = lurker)
        resolveAll()
        expect {
            lurker.zone shouldBe Zone.Exile
            morwen.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    /** On Carol's turn her spell can't target Bob, who has hexproof, or his hexproof creature: only Alice's spells and abilities ignore
     * their hexproof; Alice herself has none and is offered. */
    // CR 702.11b-c: the effect is for spells and abilities Morwen's controller controls (3 players: Carol is an opponent of both)
    @Test
    fun anotherOpponentsSpellStillRespectsHexproof() = scenario(players = 3) {
        alice.battlefield(morwen, counters = listOf(CounterKind.Loyalty to 7))
        bob.battlefield(veil, lurker)
        carol.battlefield("Mountain")
        carol.hand(jab)
        turn(number = 3, active = carol)
        perform(Input.Cast(carol.id, card(jab)))
        val options = decision<Decision.Targets>().options
        assertTrue(TargetRef.Player(alice.id) in options, "$options")
        assertFalse(TargetRef.Player(bob.id) in options, "$options")
        assertFalse(TargetRef.Object(card(lurker)) in options, "$options")
    }
}
