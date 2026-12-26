package arcanum.engine.sets.ogw

import arcanum.api.CardDefinition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.state.EffectId
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/*
 * OGW fix 11: the damage of a mana ability is counted in a payment as the effects that prevent or replace it leave it (CR 614.1a, 615.1), shields only as long as they last (CR 615.7), in the
 * order the abilities are used. OGW fix 12: life a cost reads from the payer's life total ("pay half your life") is worked out with the life there is as it is paid, after the mana abilities
 * (CR 119.4, 601.2g, h).
 */
class OgwPaymentDamageAndLifeCostsScenariosTest {
    private fun ode(name: String, cost: String, text: String = "You gain 1 life.") = Cards.invent("Ode to $name", cost, "Instant", text)
    private val vow = Cards.invent("Vow Beyond the End", "{2}", "Enchantment", "You don't lose the game for having 0 or less life.")
    private val sting = Cards.invent("Stinging Hollow", null, "Land", "{T}: Add {C}. This land deals 1 damage to you.")
    private val thorn = Cards.invent("Thorned Hollow", null, "Land", "{T}: Add {C}. This land deals 2 damage to you.")
    private val spike = Cards.invent("Spiked Hollow", null, "Land", "{T}: Add {C}. This land deals 8 damage to you.")
    private val balm = Cards.invent("Soothing Husk", "{3}", "Artifact", "{T}: Add {C}. You gain 1 life.")
    private val vein = Cards.invent("Dry Vein", null, "Land", "{T}, Pay 3 life: Add {B}.")
    private val tollText = "As an additional cost to cast this spell, pay 3 life.\nYou gain 1 life."
    private val toll = ode("Tolls in Thorns", "{C}", tollText)
    private val toll2 = ode("Tolls in Two Thorns", "{C}{C}", tollText)
    private val twice = Cards.invent("Husk Furnace", "{3}", "Enchantment", "If a source you control would deal damage to a permanent or player, it deals double that damage instead.")
    /** "If a source you control would deal damage to a permanent or player, it deals that much damage plus 1 instead." */
    private val more = Cards.define("Husk Kindling", Json.decodeFromString(CardDefinition.serializer(), Json.encodeToString(CardDefinition.serializer(), Cards.definition(twice))
        .replace(Json.encodeToString(Modification.serializer(), Modification.MultiplyAmount(2)), Json.encodeToString(Modification.serializer(), Modification.AddAmount(Value.Fixed(1)))).replace(twice, "Husk Kindling")))
    /** "If a source would deal damage to an opponent, it deals double that damage instead." */
    private val foes = Mechanic.Replacement(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.Opponent)), modify = listOf(Modification.MultiplyAmount(2)))
    private val mail = Cards.invent("Husk Mail", "{3}", "Artifact", "If a source would deal damage to you, prevent 1 of that damage.")
    private val halfText = "As an additional cost to cast this spell, pay 7 life.\nYou gain 1 life."

    /** [written], a card with "7 life", with "half your life, rounded up" in its place, which the parser doesn't read as a cost. */
    private fun halved(name: String, written: String): String = Cards.define(name, Json.decodeFromString(CardDefinition.serializer(),
        Json.encodeToString(CardDefinition.serializer(), Cards.definition(written))
            .replace(Json.encodeToString(Value.serializer(), Value.Fixed(7)), Json.encodeToString(Value.serializer(), Value.Half(Value.LifeOf(Players.You), roundUp = true)))
            .replace(written, name)))

    /** [spell] is castable with [life] life and not with 1 less; cast with the suggested payment it leaves [left] life before it resolves. */
    private fun needs(spell: String, life: Int, left: Int, players: Int = 2, setUp: Scenario.() -> Unit) {
        for (have in listOf(life - 1, life)) scenario(players = players) {
            alice.battlefield(vow)
            setUp()
            alice.hand(spell)
            alice.life = have
            assertEquals(if (have == life) listOf<String?>(spell) else emptyList(), castable(), "with $have life")
            if (have == life) {
                alice.casts(spell)
                assertEquals(left, alice.life)
                resolveAll()
            }
        }
    }

    private val toYou = EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.You))

    /** An effect of a resolved spell of [who] that applies to whatever it says. */
    private fun Scenario.lasting(who: ScenarioPlayer, mechanic: Mechanic): EffectId = effect(who, mechanic).also { id ->
        state._effects[id] = state.effects.getValue(id).copy(affects = null, locked = null)
    }

    /** "Prevent the next [amount] damage that would be dealt to you this turn", or "The next time a source would deal damage to you this turn, prevent that damage": of [from] only, when given. */
    private fun Scenario.shield(amount: Int? = null, from: ObjectId? = null) {
        val event = if (from == null) toYou else toYou.copy(source = ObjectFilter.Is(Objects.Bound("source")))
        val id = lasting(alice, Mechanic.Prevention(event))
        state._effects[id] = state.effects.getValue(id).let { e ->
            e.copy(amountLeft = amount, usesLeft = if (amount == null) 1 else null, names = if (from == null) e.names else e.names.with("source", NamedValue.Objects(listOf(from))))
        }
    }

    // ---- Fix 11

    // CR 614.1a, 119.4: doubled damage leaves too little to pay the life
    @Test
    fun raisedDamageIsCountedAsDealt() {
        needs(toll, life = 5, left = 0) { alice.battlefield(sting, twice) }
        needs(toll, life = 5, left = 0, players = 3) { alice.battlefield(sting); lasting(carol, foes) }
    }

    // CR 615.1a: what is left of it after 1 is prevented; all of it prevented takes nothing
    @Test
    fun damagePreventedInPartIsCountedForTheRest() {
        needs(toll, life = 4, left = 0) { alice.battlefield(thorn, mail) }
        needs(toll, life = 3, left = 0) { alice.battlefield(sting, mail) }
        needs(toll2, life = 5, left = 0) { alice.battlefield(thorn, thorn, mail) }
    }

    // CR 615.1: a prevention that isn't about this damage changes nothing of it
    @Test
    fun aPreventionOfOtherDamageLeavesItAsItIs() = needs(toll, life = 4, left = 0) {
        alice.battlefield(sting, Cards.invent("Husk Scales", "{3}", "Artifact", "If a source an opponent controls would deal damage to you or a permanent you control, prevent 1 of that damage."))
    }

    // CR 615.7: a shield prevents its amount once, whichever abilities it meets
    @Test
    fun aShieldLastsForItsAmount() {
        needs(toll, life = 3, left = 0) { shield(2); alice.battlefield(thorn) }
        needs(toll2, life = 5, left = 0) { shield(2); alice.battlefield(thorn, thorn) }
        needs(toll2, life = 4, left = 0) { shield(2); alice.battlefield(sting, thorn) }
    }

    // CR 615.8, 601.2g: a shield for one time of damage: the payment uses the ability that deals the most first
    @Test
    fun theOrderMakesTheMostOfAShield() {
        needs(toll2, life = 4, left = 0) { shield(); alice.battlefield(sting, thorn) }
        needs(toll2, life = 4, left = 0) { shield(); alice.battlefield(thorn, sting) }
    }

    // CR 616.1: of two replacements the player who is dealt the damage chooses the order: twice, then plus 1
    @Test
    fun theOrderOfTheReplacementsIsThePlayers() {
        for (have in listOf(5, 6)) scenario {
            alice.battlefield(vow, sting, twice, more)
            alice.hand(toll)
            alice.life = have
            assertEquals(if (have == 6) listOf<String?>(toll) else emptyList(), castable())
            if (have == 5) return@scenario
            alice.casts(toll)
            val ask = decision<Decision.ChooseReplacement>()
            assertEquals(alice.id, ask.player)
            alice.answers(Answer.Replacement(ask.options.first { state.obj(it.source!!)?.let(::nameOf) == twice }.index))
            assertEquals(0, alice.life)
        }
    }

    // CR 119.4, 601.2g: damage of what pays a mana ability's own mana comes before the life that ability costs
    @Test
    fun raisedDamageComesBeforeAManaAbilitysLife() {
        val lantern = Cards.invent("Husk Beacon", "{2}", "Artifact", "{1}, {T}, Pay 2 life: Add {G}{G}.")
        needs(ode("Beacons", "{G}{G}"), life = 4, left = 0) { alice.battlefield(lantern, sting, twice) }
    }

    // CR 120.3a, 614.1a: damage is a loss of life, which another effect may double
    @Test
    fun damageIsLifeLostAsEffectsChangeIt() {
        val dread = Cards.invent("Husk Dread", "{2}", "Enchantment", "If an opponent would lose life during your turn, they lose twice that much life instead.")
        needs(toll, life = 5, left = -3, players = 3) {
            alice.battlefield(sting)
            bob.battlefield(dread)
            turn(active = bob, priority = alice)
        }
    }

    // CR 120.3b, f: damage of a source with infect takes no life, of one with lifelink gives it back
    @Test
    fun damageThatTakesNoLifeIsFree() {
        val blight = Cards.invent("Husk Blightling", "{1}", "Creature — Phyrexian", "Infect\n{T}: Add {C}. This creature deals 1 damage to you.", "1/1")
        val leech = Cards.invent("Husk Leech", "{1}", "Creature — Leech", "Lifelink\n{T}: Add {C}. This creature deals 1 damage to you.", "1/1")
        needs(toll, life = 3, left = 0) { alice.battlefield(blight) }
        needs(toll, life = 3, left = 0) { alice.battlefield(leech) }
    }

    // CR 614.1a: damage that is a gain of life instead may pay for life after it
    @Test
    fun damageThatIsAGainPays() = needs(toll, life = 2, left = 0) {
        alice.battlefield(sting)
        // "If damage would be dealt to you, you gain that much life instead."
        lasting(alice, Mechanic.Replacement(toYou, instead = Instructions(steps = listOf(Step.Do(Effect.GainLife(Players.You, Value.EventAmount))))))
    }

    // CR 602.2b: an activated ability's life
    @Test
    fun raisedDamageCountsForAnActivatedAbility() {
        val font = Cards.invent("Husk Reliquary", "{2}", "Artifact", "{1}, Pay 3 life: You gain 1 life.")
        for (have in listOf(4, 5)) scenario {
            alice.battlefield(vow, sting, twice, font)
            alice.life = have
            assertEquals(if (have == 5) 1 else 0, activatable().count { it == font })
            if (have == 5) {
                alice.activates(font)
                resolveAll()
                assertEquals(1, alice.life)
            }
        }
    }

    // CR 118.3, 608.2g: a cost paid while something resolves
    @Test
    fun raisedDamageCountsWhileSomethingResolves() {
        val bargain = Cards.invent("Husk Bargain", "{0}", "Sorcery", "You may pay {1} and 3 life. If you do, draw a card.")
        for (have in listOf(4, 5)) scenario(players = 3) {
            alice.battlefield(vow, sting)
            lasting(bob, foes)
            alice.hand(bargain)
            alice.library("Island", "Island")
            alice.life = have
            alice.casts(bargain)
            allPass()
            assertEquals(have == 5, pending is Decision.May)
            if (have == 5) {
                alice.answers(Answer.YesNo(true))
                (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
                expect { alice.hand has "Island" }
                assertEquals(0, alice.life)
            }
        }
    }

    // CR 104.3b, 704.5a: Autotap takes damage that kills only when nothing else pays
    @Test
    fun autotapAvoidsRaisedDamageThatKills() = scenario {
        val herb = Cards.invent("Husk Herb", "{1}", "Artifact", "Sacrifice this artifact: Add {C}.")
        val spell = ode("a Narrow Path", "{C}")
        alice.battlefield(sting, twice, herb)
        alice.hand(spell)
        alice.life = 2
        alice.casts(spell)
        assertEquals(2, alice.life)
        expect { herb.zone shouldBe arcanum.api.Zone.Graveyard }
    }

    // CR 615.7, 704.5a: and where the order decides whether they live, it is the order that keeps them alive
    @Test
    fun theOrderKeepsThePayerAlive() = scenario {
        val spell = ode("Two Narrow Paths", "{C}{C}")
        shield()
        alice.battlefield(sting, thorn)
        alice.hand(spell)
        alice.life = 2
        alice.casts(spell)
        assertEquals(1, alice.life)
    }

    // CR 615.7: two lands alike but for the shield against one of them: that one pays
    @Test
    fun theSourceAShieldNamesPays() = scenario {
        alice.battlefield(vow, sting, sting)
        alice.hand(toll)
        shield(from = state.battlefield.last())
        alice.life = 3
        assertEquals(listOf<String?>(toll), castable())
        alice.casts(toll)
        assertEquals(0, alice.life)
    }

    // CR 601.2g: with many of each it is still told for certain
    @Test
    fun withManyOfEachItIsStillTold() {
        val great = ode("Many Thorns", "{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}", tollText)
        needs(great, life = 8, left = 0) { alice.battlefield(*Array(5) { sting }, *Array(5) { thorn }, mail) }
        needs(great, life = 16, left = 0) { shield(2); alice.battlefield(*Array(5) { sting }, *Array(5) { thorn }) }
    }

    // ---- Fix 12

    // CR 119.4, 601.2h: half of what is left after the damage
    @Test
    fun halfYourLifeIsHalfOfWhatIsLeft() = scenario {
        val spell = halved("Ode to Halves", ode("Seven Halves", "{C}", halfText))
        alice.battlefield(vow, spike)
        alice.hand(spell)
        alice.life = 10
        assertEquals(listOf<String?>(spell), castable())
        alice.casts(spell)
        assertEquals(1, alice.life)
    }

    // CR 107.4f, 119.4: after the life for a Phyrexian symbol and a mana ability's own
    @Test
    fun halfYourLifeComesAfterTheOtherLife() {
        scenario {
            val spell = halved("Ode to Veins and Halves", ode("Seven Veins and Halves", "{B}", halfText))
            alice.battlefield(vow, vein)
            alice.hand(spell)
            alice.life = 3
            assertEquals(listOf<String?>(spell), castable())
            alice.casts(spell)
            assertEquals(0, alice.life)
        }
        scenario {
            val spell = halved("Ode to Bile and Halves", ode("Seven Bile and Halves", "{B/P}", halfText))
            alice.battlefield(vow)
            alice.hand(spell)
            alice.life = 3
            assertEquals(listOf<String?>(spell), castable())
            alice.casts(spell)
            assertEquals(0, alice.life)
        }
    }

    // CR 118.3, 602.2b: beside life that is always as much: 6 pays 3 and 3, 5 doesn't
    @Test
    fun halfYourLifeAndMoreOfIt() {
        val font = halved("Husk Scale", Cards.invent("Husk Scale of Seven", "{2}", "Artifact", "{1}, Pay 7 life, Pay 3 life: You gain 1 life."))
        for ((land, enough) in listOf(sting to 7, balm to 5, spike to 14)) for (have in listOf(enough - 1, enough)) scenario {
            alice.battlefield(vow, land, font)
            alice.life = have
            assertEquals(if (have == enough) 1 else 0, activatable().count { it == font }, "$land with $have life")
            if (have == enough) {
                alice.activates(font)
                resolveAll()
                assertEquals(1, alice.life)
            }
        }
    }

    // CR 605.3a, 119.4: a mana ability's own cost too, each time with the life there is by then
    @Test
    fun aManaAbilityThatCostsHalfYourLife() {
        val husk = halved("Hollow Husk", Cards.invent("Sevenfold Husk", null, "Land", "{T}, Pay 7 life: Add {B}{B}."))
        scenario {
            val spell = ode("Four Halves", "{B}{B}{B}{B}")
            alice.battlefield(vow, husk, husk)
            alice.hand(spell)
            alice.life = 5
            assertEquals(listOf<String?>(spell), castable())
            alice.casts(spell)
            assertEquals(1, alice.life)
        }
        // CR 601.2g: before the 3 life it leaves less, after it there is still half: 3 life pays both, and 2 pays neither way
        needs(ode("Halves and Veins", "{B}{B}{B}"), life = 3, left = 0) { alice.battlefield(husk, vein) }
        needs(ode("Halves and Tolls", "{B}{B}", tollText), life = 6, left = 0) { alice.battlefield(husk) }
    }

    // CR 118.3, 608.2g: a cost paid while something resolves
    @Test
    fun halfYourLifeWhileSomethingResolves() = scenario(players = 3) {
        val bargain = halved("Husk Half-Bargain", Cards.invent("Husk Seven-Bargain", "{0}", "Sorcery", "You may pay {1} and 7 life. If you do, draw a card."))
        alice.battlefield(vow, spike)
        alice.hand(bargain)
        alice.library("Island", "Island")
        alice.life = 10
        alice.casts(bargain)
        allPass()
        assertTrue(pending is Decision.May)
        alice.answers(Answer.YesNo(true))
        (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
        expect { alice.hand has "Island" }
        assertEquals(1, alice.life)
    }

    // CR 508.1h-j: the costs to attack: each half of what the one before left
    @Test
    fun halfYourLifeToAttackWithEach() {
        val brawler = halved("Halfgore Brawler", Cards.invent("Sevengore Brawler", "{1}{R}", "Creature — Human Berserker", "This creature can't attack unless you pay 7 life.", "3/3"))
        val other = halved("Halfgore Bruiser", Cards.invent("Sevengore Bruiser", "{1}{R}", "Creature — Human Berserker", "This creature can't attack unless you pay 7 life.", "3/3"))
        val moat = Cards.invent("Husk Moat", "{2}{W}", "Enchantment", "Creatures can't attack you unless their controller pays {1} for each creature they control that's attacking you.")
        for (taxed in listOf(false, true)) scenario {
            alice.battlefield(vow, brawler, other, sting, sting)
            alice.life = 5
            if (taxed) bob.battlefield(moat)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(brawler, other)
            (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
            assertEquals(2, state.combat?.attackers.orEmpty().size, "taxed: $taxed")
            assertEquals(if (taxed) 0 else 1, alice.life)
        }
    }

    // CR 119.4: with nothing that changes the life, as before
    @Test
    fun halfYourLifeWithPlainMana() = scenario {
        val spell = halved("Ode to Plain Halves", ode("Seven Plain Halves", "{1}", halfText))
        alice.battlefield("Forest", vein)
        alice.hand(spell)
        alice.casts(spell)
        assertEquals(10, alice.life)
    }

    // CR 118.3, 119.4: without any mana to pay, the life of the parts is one after the other too
    @Test
    fun halfYourLifeAndMoreWithoutMana() {
        val font = halved("Husk Balance", Cards.invent("Husk Balance of Seven", "{2}", "Artifact", "Pay 7 life, Pay 3 life: You gain 1 life."))
        for (have in listOf(5, 6)) scenario {
            alice.battlefield(vow, font)
            alice.life = have
            assertEquals(if (have == 6) 1 else 0, activatable().count { it == font }, "with $have life")
        }
    }

    // CR 119.4: with many of what costs half your life or deals damage under a shield it is still told for certain
    @Test
    fun withManyHalvesItIsStillTold() {
        val husk = halved("Hollow Husk", Cards.invent("Sevenfold Husk", null, "Land", "{T}, Pay 7 life: Add {B}{B}."))
        val spell = ode("Many Halves", "{B}{B}{B}{B}{B}{B}{C}{C}{C}{C}", tollText)
        // the damage first, 2 of it prevented, then half three times: 3 is left of 24
        needs(spell, life = 26, left = 0) { shield(2); alice.battlefield(*Array(3) { husk }, *Array(4) { sting }) }
    }
}
