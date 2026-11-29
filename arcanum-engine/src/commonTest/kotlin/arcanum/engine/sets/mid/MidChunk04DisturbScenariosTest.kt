package arcanum.engine.sets.mid

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** MID chunk 04: Disturb (CR 702.146). The new pieces: cards in graveyards can't be targeted by anyone, a once-a-turn trigger on creature cards
 * reaching any graveyard, "if it would be put into a graveyard, exile it instead", and "destroy target creature you don't control that was
 * dealt damage this turn". Invented names carry the oracle text of the real cards. */
class MidChunk04DisturbScenariosTest {
    private val disturbLine = "(You may cast this card from your graveyard transformed for its disturb cost.)"
    private val dennick = Cards.inventFaces("Transform",
        face("Dorian, Humble Squire", "{W}{U}", "Legendary Creature — Human Soldier", """
            Lifelink
            Cards in graveyards can't be the targets of spells or abilities.
            Disturb {2}{W}{U} $disturbLine
        """.trimIndent(), "2/3", null, null),
        face("Dorian, Restless Squire", null, "Legendary Creature — Spirit Soldier", """
            Flying
            Whenever one or more creature cards are put into graveyards from anywhere, investigate. This ability triggers only once each turn. (Create a Clue token. It's an artifact with "{2}, Sacrifice this token: Draw a card.")
            If Dorian, Restless Squire would be put into a graveyard from anywhere, exile it instead.
        """.trimIndent(), "3/2", null, "WU"))
    private val cutpurse = Cards.inventFaces("Transform",
        face("Secret Pickpocket", "{2}{B}", "Creature — Human Rogue", """
            When this creature enters, destroy target creature you don't control that was dealt damage this turn.
            Disturb {4}{B} $disturbLine
        """.trimIndent(), "2/1", null, null),
        face("Secret Phantom", null, "Creature — Spirit Rogue", """
            Flying, deathtouch
            If Secret Phantom would be put into a graveyard from anywhere, exile it instead.
        """.trimIndent(), "2/2", null, "B"))
    private val sweep = Cards.invent("Mid4 Grave Sweep", "{B}", "Instant", "Exile target card from a graveyard.")
    private val edict = Cards.invent("Mid4 Doom Edict", "{B}", "Instant", "Destroy target creature.")
    private val spark = Cards.invent("Mid4 Spark", "{R}", "Instant", "Mid4 Spark deals 1 damage to target creature.")
    private val bear = Cards.invent("Mid4 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Mid4 Ogre", "{2}{B}", "Creature — Ogre", "", "3/3")
    private val clues = { s: Scenario -> s.state.battlefield.count { s.state.obj(it)?.let { o -> s.nameOf(o) } == "Clue Token" } }

    /** Bob can't target the card in Alice's graveyard, nor his own, as long as Dennick is on the battlefield; with nothing legal the spell isn't cast. */
    // CR 115.1, 400.7
    @Test
    fun noGraveyardCardCanBeTargeted() = scenario(players = 3) {
        alice.battlefield(dennick)
        alice.graveyard(bear)
        bob.battlefield("Swamp")
        bob.graveyard(ogre)
        bob.hand(sweep)
        turn(number = 2, active = bob)
        assertFailsWith<IllegalArgumentException> { bob.casts(sweep) }
        expect { alice.graveyard has bear }
    }

    /** Disturb: cast from the graveyard for {2}{W}{U} it arrives as the Spirit face (CR 702.146a). */
    // CR 702.146a, 712
    @Test
    fun disturbCastFromGraveyardArrivesTransformed() = scenario {
        alice.battlefield("Plains", "Plains", "Island", "Island")
        alice.graveyard(dennick)
        alice.casts(dennick)
        resolveAll()
        expect {
            dennick.zone shouldBe Zone.Battlefield
            "Dorian, Restless Squire" hasKeyword arcanum.api.Keyword.Flying.kind
        }
    }

    /** Two creatures die in one turn: only one Clue (CR 603.2, "only once each turn"); Dennick himself is exiled when destroyed (CR 702.146b, 614.1). */
    // CR 603.2, 701.16a, 702.146b
    @Test
    fun investigateOnceEachTurnAndExileInstead() = scenario(players = 3) {
        alice.battlefield(dennick, "Swamp", "Swamp", "Swamp")
        backFaceUp(dennick)
        bob.battlefield(bear, ogre)
        alice.hand(edict, edict)
        alice.casts(edict, target = bear)
        resolveAll()
        assertEquals(1, clues(this))
        alice.casts(edict, target = ogre)
        resolveAll()
        assertEquals(1, clues(this))
        expect { bob.graveyard has bear }
    }

    /** The Spirit face is exiled, never put in the graveyard, when destroyed. */
    // CR 702.146b, 614.1
    @Test
    fun spiritFaceIsExiledWhenItDies() = scenario {
        alice.battlefield(dennick)
        backFaceUp(dennick)
        bob.battlefield("Swamp")
        bob.hand(edict)
        turn(number = 2, active = bob)
        bob.casts(edict, target = dennick)
        resolveAll()
        expect { dennick.zone shouldBe Zone.Exile }
    }

    /** The enters trigger can target only a creature dealt damage this turn, and not Alice's own; with three players Carol's undamaged ogre lives. */
    // CR 120.1, 701.8a, 115.1
    @Test
    fun cutpurseDestroysOnlyADamagedCreatureYouDontControl() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Mountain")
        alice.hand(cutpurse, spark)
        bob.battlefield(bear)
        carol.battlefield(ogre)
        alice.casts(spark, target = bear)
        resolveAll()
        alice.casts(cutpurse)
        playOut(bear)
        expect {
            bob.graveyard has bear
            carol.battlefield has ogre
        }
    }
}
