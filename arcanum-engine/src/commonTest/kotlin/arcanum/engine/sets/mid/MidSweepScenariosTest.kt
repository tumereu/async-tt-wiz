package arcanum.engine.sets.mid

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.query.Evaluator
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.backFaceUp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * MID sweep: siblings of the bugs MID's chunks found, probed before a card finds them. Invented cards with real oracle templates.
 * Day and night transformed permanents through a path the Transform effect didn't share (mid chunk 02): here the other way round, a
 * Transform effect on a daybound or nightbound permanent, which only its own ability may transform. A disturb cost unknown while it was paid
 * (mid chunk 10): here a cost increase for spells cast from graveyards on a disturbed spell. Several sources' life loss made one reduction of
 * the life total (mid fixes): here the two combat damage steps, which stay two events.
 */
class MidSweepScenariosTest {
    private val day = "Daybound (If a player casts no spells during their own turn, it becomes night next turn.)"
    private val night = "Nightbound (If a player casts at least two spells during their own turn, it becomes day next turn.)"
    private val pilgrim = Cards.inventFaces("Transform",
        face("Hollowmoon Pilgrim", "{1}{G}", "Creature — Human Werewolf", """
            Whenever this creature transforms into Hollowmoon Pilgrim, you gain 2 life.
            $day
        """.trimIndent(), "2/2", null, null),
        face("Hollowmoon Wanderer", null, "Creature — Werewolf", night, "4/4", null, "G"))
    private val lookout = Cards.inventFaces("Transform",
        face("Fenwatch Lookout", "{1}{G}", "Creature — Human Werewolf", "", "1/1", null, null),
        face("Fenwatch Howler", null, "Creature — Werewolf", "", "3/3", null, "G"))
    private val rite = Cards.invent("Moonmist Rite", "{1}{G}", "Instant",
        "Transform all Humans. Prevent all combat damage that would be dealt this turn by creatures other than Werewolves and Wolves.")
    private val unweaving = Cards.invent("Lunar Unweaving", "{1}{U}", "Instant", "Transform target creature.")

    private val warden = Cards.invent("Last-Breath Warden", "{2}{W}", "Creature — Angel",
        "If your life total would be reduced to 0 or less, instead sacrifice this creature and your life total becomes 1.", "1/4")
    private val duelist = Cards.invent("Ashblade Duelist", "{2}{R}", "Creature — Human Warrior", "First strike", "3/3")
    private val mauler = Cards.invent("Fenrun Mauler", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val idol = Cards.invent("Gravetithe Idol", "{2}", "Artifact", "Spells your opponents cast from graveyards cost {2} more to cast.")
    private val bellringer = Cards.inventFaces("Transform",
        face("Drowned Bellringer", "{1}{U}", "Creature — Human Peasant",
            "Disturb {1}{U} (You may cast this card from your graveyard transformed for its disturb cost.)", "1/1", null, null),
        face("Drowned Bellspirit", null, "Creature — Spirit", """
            Flying
            If Drowned Bellspirit would be put into a graveyard from anywhere, exile it instead.
        """.trimIndent(), "1/1", null, "U"))

    private fun Scenario.face(name: String) = state.objOrThrow(card(name)).face
    private fun Scenario.dayNight() = arcanum.engine.turn.DayNight.of(state)

    // CR 702.145b: daybound includes "This permanent can't transform except due to its daybound ability": "Transform all Humans" leaves the
    // daybound Human as it is (so day doesn't transform it back either, which would trigger its "transforms into", CR 702.145f) and transforms
    // the other Human (CR 701.27a)
    @Test
    fun aTransformEffectDoesntTransformADayboundPermanent() = scenario {
        alice.battlefield(pilgrim, lookout, "Forest", "Forest")
        alice.hand(rite)
        settle()
        assertEquals(Evaluator.DAY, dayNight())
        alice.casts(rite)
        resolveAll()
        assertEquals(0, face(pilgrim))
        assertEquals(1, face(lookout))
        expect { alice.life shouldBe 20 }
    }

    // CR 702.145e: nightbound includes "This permanent can't transform except due to its nightbound ability": at night a Transform effect
    // leaves the nightbound face up (so night doesn't transform it back either, after its front face's "transforms into" triggered, CR 702.145c)
    @Test
    fun aTransformEffectDoesntTransformANightboundPermanent() = scenario {
        alice.battlefield(pilgrim)
        backFaceUp(pilgrim)
        bob.battlefield("Island", "Island")
        bob.hand(unweaving)
        turn(active = bob)
        change(arcanum.engine.change.Change.GameStatusChanged(null, arcanum.engine.state.GameStatus.DayNight(night = true)))
        settle()
        assertEquals(Evaluator.NIGHT, dayNight())
        bob.casts(unweaving, target = pilgrim)
        resolveAll()
        assertEquals(1, face(pilgrim))
        assertEquals(Evaluator.NIGHT, dayNight())
        expect { alice.life shouldBe 20 }
    }

    // CR 702.146a, 601.2f: a spell cast for its disturb cost is cast from the graveyard, so "spells cast from graveyards cost {2} more" applies to
    // it as its total cost is determined: three Islands don't pay {1}{U} plus {2}
    @Test
    fun aDisturbCostIsIncreasedForASpellCastFromAGraveyard() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.graveyard(bellringer)
        bob.battlefield(idol)
        settle()
        assertTrue(card(bellringer) !in Engine.options(state, alice.id).filterIsInstance<Input.Cast>().map { it.card }, "{1}{U} plus {2} with three lands")
    }

    // CR 702.146a, 601.2f: four Islands pay the increased disturb cost; it enters transformed (CR 702.146b)
    @Test
    fun anIncreasedDisturbCostIsPaid() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.graveyard(bellringer)
        bob.battlefield(idol)
        settle()
        assertTrue(card(bellringer) in Engine.options(state, alice.id).filterIsInstance<Input.Cast>().map { it.card }, "{1}{U} plus {2} with four lands")
        alice.casts(bellringer)
        resolveAll()
        expect { bellringer.zone shouldBe Zone.Battlefield }
        assertEquals(1, face(bellringer))
        assertEquals(4, state.battlefield.count { state.obj(it)!!.tapped })
    }

    // CR 510.4, 614.1a: with a first striker the combat damage steps are two damage events, each judged on its own: the first strike's 3 would
    // take 2 life to -1 (replaced: the Warden is sacrificed, life 1), then the 2 regular damage take 1 life to -1, nothing left to replace it,
    // and Alice loses (CR 704.5a); one event of 5 would have been replaced once and left her at 1. Three players, so the game goes on (CR 800.4a)
    @Test
    fun theTwoCombatDamageStepsAreTwoReductions() = scenario(players = 3) {
        alice.battlefield(warden)
        alice.life = 2
        bob.battlefield(duelist, mauler)
        alice.library("Plains", "Plains")
        bob.library("Forest", "Forest")
        carol.library("Island", "Island")
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(duelist, mauler).map { arcanum.engine.input.Attack(card(it), arcanum.engine.state.TargetRef.Player(alice.id)) }))
        advanceTo(TurnStep.EndOfCombat)
        // her cards left the game with her (CR 800.4a); her life total shows the replacement made it 1 before the 2
        expect {
            state.player(alice.id).lost shouldBe true
            alice.life shouldBe -1
        }
    }
}
