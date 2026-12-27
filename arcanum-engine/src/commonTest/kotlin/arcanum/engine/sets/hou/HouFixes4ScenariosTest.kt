package arcanum.engine.sets.hou

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Destination
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/** Hour of Devastation's fourth fixes: one permission to play a card found in one of two zones (CR 701.17c), and "for each" of the objects put somewhere this
 * way finds the new objects they became (CR 400.7j). */
class HouFixes4ScenariosTest {
    private val card = ObjectFilter.Any

    /** An enchantment with "If a [filter] you own would be put into [zone] (from [from]), put it into [to] instead." */
    private fun diversion(name: String, filter: ObjectFilter, zone: Zone, to: Zone, from: Zone? = null) = Cards.define(name, CardDefinition(Layout.Normal, listOf(
        FaceDefinition(name, ManaCost.parse("{2}"), types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.Replacement(
            EventPattern.ZoneChange(ObjectFilter.And(listOf(filter, ObjectFilter.OwnedBy(PlayerFilter.You))), from = from, to = zone),
            modify = listOf(Modification.ChangeDestination(Destination(to))))), Affected.Objects(Objects.Self)))))))

    private val milledToExile = diversion("Houfixd Rift", card, Zone.Graveyard, Zone.Exile, from = Zone.Library)
    private val milledToCommand = diversion("Houfixd Summons", card, Zone.Graveyard, Zone.Command, from = Zone.Library)
    private val milledToHand = diversion("Houfixd Grasp", card, Zone.Graveyard, Zone.Hand, from = Zone.Library)
    private val exiledToGrave = diversion("Houfixd Pit", card, Zone.Exile, Zone.Graveyard)
    private val boarShutOut = diversion("Houfixd Boar Gate", ObjectFilter.Named("Houfixd Boar"), Zone.Battlefield, Zone.Exile)
    private val pebble = Cards.invent("Houfixd Pebble", "{0}", "Artifact", "")
    private val elf = Cards.invent("Houfixd Elf", "{0}", "Creature — Elf", "", "1/1")
    private val boar = Cards.invent("Houfixd Boar", "{0}", "Creature — Boar", "", "2/2")

    private fun Scenario.casts(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().count { nameOf(state.objOrThrow(it.card)) == name }
    private fun Scenario.landPlays(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).filterIsInstance<Input.PlayLand>().count { nameOf(state.objOrThrow(it.card)) == name }

    // ---- One permission for a card found in one of two zones (CR 601.3, 701.17c)

    private val vessel = Cards.invent("Houfixd Vessel", "{0}", "Artifact", "{0}: Mill a card. You may play that card this turn.")
    private val slab = Cards.invent("Houfixd Slab", "{0}", "Artifact", "When this artifact enters, mill a card. You may play that card this turn.\n{T}: Add {R}.")

    // CR 701.17c: the milled card is offered once in whichever public zone it went to, and only to the player told they may play it
    @Test
    fun aMilledCardIsOfferedOnce() {
        for ((enchantment, zone) in listOf(pebble to Zone.Graveyard, milledToExile to Zone.Exile, milledToCommand to Zone.Command, milledToHand to Zone.Hand))
            for (source in listOf(vessel, slab)) for (milled in listOf(elf, "Island")) scenario(players = 3) {
                alice.battlefield(enchantment)
                alice.library(milled, "Forest")
                if (source == vessel) { alice.battlefield(vessel); alice.activates(vessel) } else { alice.hand(slab); alice.casts(slab) }
                playOut()
                expect { milled.zone shouldBe zone }
                val offered = listOf(alice, bob, carol).map { if (milled == elf) casts(it, elf) else landPlays(it, "Island") }
                assertEquals(listOf(1, 0, 0), offered, "$milled by $source with $enchantment")
                if (milled == elf) alice.casts(elf) else alice.plays("Island")
                playOut()
                expect { milled.zone shouldBe Zone.Battlefield }
            }
    }

    private val spark = Cards.invent("Houfixd Spark", "{0}", "Sorcery", "Exile the top card of your library. You may play that card this turn.")
    private val phoenix = Cards.invent("Houfixd Phoenix", "{0}", "Creature — Phoenix", "You may cast this card from your graveyard or from exile.", "2/1")
    private val deck = Cards.invent("Houfixd Deck", "{0}", "Artifact", "Once during each of your turns, you may play a permanent card you own from outside the game or from your graveyard.")

    // CR 601.3: so are an exiled card, wherever it went, and a card whose rule or another permanent's names two zones
    @Test
    fun aCardIsOfferedOnceByAnyPermissionForTwoZones() {
        for (enchantment in listOf(pebble, exiledToGrave)) scenario {
            alice.battlefield(enchantment)
            alice.hand(spark)
            alice.library(elf, "Forest")
            alice.casts(spark)
            playOut()
            assertEquals(1, casts(alice, elf), "with $enchantment")
        }
        for (exiled in listOf(false, true)) scenario {
            if (exiled) alice.exile(phoenix) else alice.graveyard(phoenix)
            assertEquals(1, casts(alice, phoenix))
        }
        for (outside in listOf(false, true)) scenario {
            alice.battlefield(deck)
            if (outside) alice.outside(elf, "Island") else alice.graveyard(elf, "Island")
            assertEquals(1, casts(alice, elf))
            assertEquals(1, landPlays(alice, "Island"))
        }
    }

    // ---- "For each" of the objects put there "this way" (CR 400.7j, 608.2c)

    private val top = "Look at the top five cards of your library. You may put any number of creature cards from among them onto the battlefield. Put the rest on the " +
        "bottom of your library in a random order."
    private val feast = Cards.invent("Houfixd Feast", "{0}", "Sorcery", "$top For each creature put onto the battlefield this way, put a +1/+1 counter on it.")
    private val revel = Cards.invent("Houfixd Revel", "{0}", "Sorcery", "$top For each creature put onto the battlefield this way, create a Monster Role token attached to it.")
    private val charge = Cards.invent("Houfixd Charge", "{0}", "Sorcery", "$top For each creature put onto the battlefield this way, it deals 1 damage to each opponent.")

    private fun forEachPutThere(spell: String) {
        for ((enchantment, entered) in listOf(pebble to 2, boarShutOut to 1)) scenario(players = 3) {
            alice.battlefield(enchantment)
            alice.hand(spell)
            alice.library(elf, "Island", boar, "Forest", "Forest", "Forest")
            alice.casts(spell)
            playOut(elf, boar)
            val (bigger, damage) = if (spell == charge) 0 to entered else 1 to 0
            expect {
                elf.zone shouldBe Zone.Battlefield
                elf.power shouldBe 1 + bigger
                elf.toughness shouldBe 1 + bigger
                boar.zone shouldBe (if (entered == 2) Zone.Battlefield else Zone.Exile)
                if (entered == 2) boar.power shouldBe 2 + bigger
                alice.life shouldBe 20
                bob.life shouldBe 20 - damage
                carol.life shouldBe 20 - damage
            }
            val roles = state.battlefield.count { nameOf(state.objOrThrow(it)) == "Monster" }
            assertEquals(if (spell == revel) entered else 0, roles, "$spell with $enchantment")
        }
    }

    // CR 400.7j: what is done for each creature is done to the permanent it became; CR 614.6: not for one exiled instead of entering
    @Test
    fun aCounterForEachCreaturePutOntoTheBattlefieldIsOnThePermanent() = forEachPutThere(feast)

    // CR 303.4f, 400.7j: a Role attached to each of them
    @Test
    fun aRoleForEachCreaturePutOntoTheBattlefieldIsAttachedToThePermanent() = forEachPutThere(revel)

    // CR 120.1, 400.7j: each of them deals the damage
    @Test
    fun eachCreaturePutOntoTheBattlefieldDealsDamage() = forEachPutThere(charge)
}
