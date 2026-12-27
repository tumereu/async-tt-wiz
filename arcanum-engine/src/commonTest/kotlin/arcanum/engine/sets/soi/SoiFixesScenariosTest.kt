package arcanum.engine.sets.soi

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.CounterKind
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.hauler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Shadows over Innistrad's fixes: a permanent's own ability transforming it once, "all cards with the same name", what "a Pirate exiled this way" was,
 * and what several instructions or sources of damage dealt damage to. */
class SoiFixesScenariosTest {
    // ---- A permanent's own ability transforms it once (CR 701.27g)

    private val idol = Cards.inventFaces("Transform",
        face("Soifix Frozen Idol", "{1}{U}", "Creature — Horror", """
            Defender
            Whenever you cast an instant or sorcery spell, remove an ice counter from this creature. Then if it has no ice counters on it, transform it.
        """, "0/4", null, null),
        face("Soifix Thawed Idol", null, "Creature — Kraken Horror", "", "7/8", null, "U"))
    private val chant = Cards.invent("Soifix Chant", "{0}", "Instant", "You gain 1 life.")

    // CR 701.27g: two of its triggers wait when the last ice counter goes: the first transforms it, the second, with no counter left to remove, doesn't turn
    // it back
    @Test
    fun twoSpellsAtOnceThawTheIdolOnce() = scenario {
        alice.battlefield(idol, counters = listOf(CounterKind.Named("ice") to 1))
        alice.hand(chant, chant)
        alice.casts(chant)
        alice.casts(chant)
        resolveAll()
        assertEquals(1, state.obj(card(idol))!!.face)
        expect { alice.life shouldBe 22 }
    }

    // ---- "All cards with the same name" (CR 701.23a, b)

    private val uproot = Cards.invent("Soifix Uproot", "{0}", "Sorcery", "Exile target nonwhite creature. Search its controller's graveyard, hand, and library " +
        "for all cards with the same name as that creature and exile them. Then that player shuffles.")

    // CR 701.23b: the ones in the graveyard, a public zone, must be found; those in the hidden hand and library needn't be. Only that player's zones
    @Test
    fun allCardsWithTheNameMustBeFoundInTheGraveyardOnly() = scenario(players = 3) {
        alice.hand(uproot)
        bob.battlefield(drudge)
        bob.graveyard(drudge, drudge)
        bob.hand(drudge, hauler)
        bob.library(drudge, "Forest")
        carol.graveyard(drudge)
        alice.casts(uproot, target = drudge)
        allPass()
        val found = decision<Decision.ChooseObjects>()
        assertEquals(4, found.options.size)
        val inGraveyard = found.options.filter { state.obj(it)?.zone == Zone.Graveyard }
        assertEquals(2, inGraveyard.size)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Objects(found.options - inGraveyard.first())) }
        answer(Answer.Objects(inGraveyard))
        resolveAll()
        expect {
            bob.exile.names shouldBe listOf(drudge, drudge, drudge)
            bob.graveyard.names shouldBe emptyList()
            bob.hand.names shouldBe listOf(drudge, hauler)
            carol.graveyard.names shouldBe listOf(drudge)
        }
    }

    // ---- "If a Pirate was exiled this way" (CR 109.2, 608.2i)

    private val corsair = Cards.invent("Soifix Corsair", "{1}{U}", "Creature — Human Pirate", "", "2/2")
    private val sidestep = Cards.invent("Soifix Sidestep", "{0}", "Instant", "Exile target creature you control, then return that card to the battlefield " +
        "under its owner's control. If a Pirate was exiled this way, draw a card.")

    // CR 109.2, 608.2i, 708.2a: "a Pirate", not "a Pirate card", is the permanent as it was on the battlefield: a face-down Pirate card had no creature types
    @Test
    fun aFaceDownPirateCardWasNoPirate() = scenario {
        alice.battlefield(corsair, faceDown = true)
        alice.hand(sidestep)
        alice.library("Forest", "Forest")
        alice.casts(sidestep, target = corsair)
        resolveAll()
        expect {
            alice.battlefield.names shouldBe listOf(corsair)
            alice.hand.size shouldBe 0
        }
    }

    // CR 109.2, 608.2i, 613.1d: a creature an effect made a Pirate was one as it was exiled, though its card isn't
    @Test
    fun aCreatureMadeAPirateWasOne() = scenario {
        alice.battlefield(hauler)
        effect(alice, Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Pirate")))), on = listOf(hauler))
        alice.hand(sidestep)
        alice.library("Forest", "Forest")
        alice.casts(sidestep, target = hauler)
        resolveAll()
        expect {
            alice.battlefield.names shouldBe listOf(hauler)
            alice.hand.names shouldBe listOf("Forest")
        }
    }

    // ---- What damage was dealt to "this way" (CR 608.2c, 608.2f)

    private fun sorcery(name: String, vararg steps: Step) = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{0}"), types = listOf(CardType.Sorcery), abilities = listOf(Ability.Spell(Instructions(steps = steps.toList())))))))
    private val drawForDamaged = Step.Do(Effect.Draw(Players.Bound("damaged"), Value.Fixed(1)))

    /** "Choose an opponent. Soifix Volleys deals 1 damage to that player. Do this twice. Then each player dealt damage this way draws a card." */
    private val volleys = sorcery("Soifix Volleys",
        Step.Repeat(Value.Fixed(2), listOf(
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "chosen", chooser = Players.You),
            Step.Do(Effect.DealDamage(Recipients(players = Players.Bound("chosen")), Value.Fixed(1), Objects.Self, postBind = "damaged")))),
        drawForDamaged)

    private fun Scenario.volleysAt(vararg players: arcanum.engine.scenario.ScenarioPlayer) {
        listOf(alice, bob, carol).forEach { it.library("Forest", "Forest", "Forest") }
        alice.hand(volleys)
        alice.casts(volleys)
        allPass()
        players.forEach { answer(Answer.Player(it.id)) }
        resolveAll()
    }

    // CR 608.2c: a player damaged in either repetition was dealt damage this way
    @Test
    fun everyRepetitionsPlayersWereDealtDamage() = scenario(players = 3) {
        volleysAt(bob, carol)
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 19, 19)
            listOf(alice.hand.size, bob.hand.size, carol.hand.size) shouldBe listOf(0, 1, 1)
        }
    }

    // CR 608.2c: one player damaged twice is one player
    @Test
    fun aPlayerDamagedTwiceDrawsOnce() = scenario(players = 3) {
        volleysAt(carol, carol)
        expect {
            carol.life shouldBe 18
            listOf(alice.hand.size, bob.hand.size, carol.hand.size) shouldBe listOf(0, 0, 1)
        }
    }

    /** "Each creature you control deals 1 damage to each opponent and each creature your opponents control. Each player dealt damage this way draws a card,
     * and you gain 1 life for each creature dealt damage this way." */
    private val barrage = sorcery("Soifix Barrage",
        Step.ForEach(Each.Objects(Objects.Each(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature), ObjectFilter.ControlledBy(PlayerFilter.You))))), "each", listOf(
            Step.Do(Effect.DealDamage(Recipients(players = Players.Each(PlayerFilter.Opponent),
                objects = Objects.Each(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature), ObjectFilter.ControlledBy(PlayerFilter.Opponent))))),
                Value.Fixed(1), Objects.Bound("each"), bind = "dealt", postBind = "damaged")))),
        drawForDamaged,
        Step.Do(Effect.GainLife(Players.You, Value.Count(Objects.Bound("damaged")))))

    // CR 608.2f: several sources at once: each player and creature any of them damaged, once
    @Test
    fun sourcesDealingDamageTogetherNameWhatTheyDamaged() = scenario(players = 3) {
        listOf(alice, bob, carol).forEach { it.library("Forest", "Forest", "Forest") }
        alice.battlefield(drudge, drudge)
        bob.battlefield(hauler)
        alice.hand(barrage)
        alice.casts(barrage)
        resolveAll()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(21, 18, 18)
            listOf(alice.hand.size, bob.hand.size, carol.hand.size) shouldBe listOf(0, 1, 1)
        }
    }

    // CR 608.2c: with no source, nothing was dealt damage
    @Test
    fun noSourceDamagesNothing() = scenario(players = 3) {
        listOf(alice, bob, carol).forEach { it.library("Forest") }
        bob.battlefield(hauler)
        alice.hand(barrage)
        alice.casts(barrage)
        resolveAll()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 20)
            listOf(alice.hand.size, bob.hand.size, carol.hand.size) shouldBe listOf(0, 0, 0)
        }
    }
}
