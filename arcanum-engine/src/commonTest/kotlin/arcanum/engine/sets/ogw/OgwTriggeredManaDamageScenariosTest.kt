package arcanum.engine.sets.ogw

import arcanum.api.CardDefinition
import arcanum.api.Color
import arcanum.api.EventPattern
import arcanum.api.ManaCost
import arcanum.api.ManaSymbol
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.RecipientFilter
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.decision.ManaUse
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

/*
 * OGW fix 13: what a triggered mana ability does to the payer's life as it resolves, right after the mana ability that triggered it (CR 605.1b, 605.4a), is counted in a payment as what the
 * mana ability itself does is: its damage too, from its own source, as effects change it (CR 119.4, 120.3, 614.1a, 615.1), and only when it triggers (CR 106.12a).
 */
class OgwTriggeredManaDamageScenariosTest {
    private fun ode(name: String, cost: String, text: String = "You gain 1 life.") = Cards.invent("Ode to $name", cost, "Instant", text)
    private val vow = Cards.invent("Vow Past the End", "{2}", "Enchantment", "You don't lose the game for having 0 or less life.")
    private val waste = Cards.invent("Barren Hollow", null, "Land", "{T}: Add {C}.")
    private val vein = Cards.invent("Parched Vein", null, "Land", "{T}, Pay 3 life: Add {B}.")
    private val plentyText = "Whenever a player taps a land for mana, that player adds one mana of any type that land produced and this %s deals 1 damage to that player."
    private val plenty = Cards.invent("Painful Bounty", "{1}{R}{G}", "Enchantment", plentyText.replace("%s", "enchantment"))
    private val tollText = "As an additional cost to cast this spell, pay 3 life.\nYou gain 1 life."
    private val toll = ode("Tolls in Plenty", "{C}{C}", tollText)
    private val toll2 = ode("Tolls in Much Plenty", "{C}{C}{C}{C}", tollText)
    private val twice = Cards.invent("Bounty Furnace", "{3}", "Enchantment", "If a source you control would deal damage to a permanent or player, it deals double that damage instead.")
    private val mail = Cards.invent("Bounty Mail", "{3}", "Artifact", "If a source would deal damage to you, prevent 1 of that damage.")

    /** "If a source would deal damage to an opponent, it deals double that damage instead." */
    private val foes = Mechanic.Replacement(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.Opponent)), modify = listOf(Modification.MultiplyAmount(2)))
    /** "Whenever you tap a land for {R}, add an additional {R} and this enchantment deals 1 damage to you.", which the parser doesn't read: a card for any mana, its trigger made to ask for {R}. */
    private val ember = Cards.define("Bounty Ember", Json.decodeFromString(CardDefinition.serializer(), Json.encodeToString(CardDefinition.serializer(), Cards.definition(
        Cards.invent("Bounty Embers", "{1}{R}", "Enchantment", "Whenever you tap a land for mana, add an additional {R} and this enchantment deals 1 damage to you.")))
        .replace("\"forMana\":true", "\"forMana\":true,\"producing\":" + Json.encodeToString(ManaCost.serializer(), ManaCost(listOf(ManaSymbol.Colored(Color.Red))))).replace("Bounty Embers", "Bounty Ember")))
    private val toYou = EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.You))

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

    private fun Scenario.lasting(who: ScenarioPlayer, mechanic: Mechanic): EffectId = effect(who, mechanic).also { id ->
        state._effects[id] = state.effects.getValue(id).copy(affects = null, locked = null)
    }

    /** "Prevent the next [amount] damage that would be dealt to you this turn": of [from] only, when given. */
    private fun Scenario.shield(amount: Int, from: ObjectId? = null) {
        val id = lasting(alice, Mechanic.Prevention(if (from == null) toYou else toYou.copy(source = ObjectFilter.Is(Objects.Bound("source")))))
        state._effects[id] = state.effects.getValue(id).let { e -> e.copy(amountLeft = amount, names = if (from == null) e.names else e.names.with("source", NamedValue.Objects(listOf(from)))) }
    }

    // CR 605.4a, 119.4: its damage comes before the life of the cost, whoever controls it
    @Test
    fun itsDamageIsCounted() {
        needs(toll, life = 4, left = 0) { alice.battlefield(waste, plenty) }
        needs(toll2, life = 5, left = 0) { alice.battlefield(waste, waste, plenty) }
        needs(toll, life = 4, left = 0, players = 3) { alice.battlefield(waste); carol.battlefield(plenty) }
    }

    // CR 605.4a: two of them each deal theirs
    @Test
    fun eachOfThemDealsItsOwn() = needs(ode("Tolls Twice", "{C}{C}{C}", tollText), life = 5, left = 0, players = 3) {
        alice.battlefield(waste, plenty)
        bob.battlefield(plenty)
    }

    // CR 614.1a: raised as its own source and the player it is dealt to say, not the land's
    @Test
    fun raisedDamageIsCountedAsDealt() {
        needs(toll, life = 5, left = 0) { alice.battlefield(waste, plenty, twice) }
        needs(toll, life = 4, left = 0, players = 3) { alice.battlefield(waste, twice); bob.battlefield(plenty) }
        needs(toll, life = 5, left = 0, players = 3) { alice.battlefield(waste); bob.battlefield(plenty, twice) }
        needs(toll, life = 5, left = 0, players = 3) { alice.battlefield(waste, plenty); lasting(carol, foes) }
    }

    // CR 615.1, 615.7: prevented each time, or as long as a shield lasts, also one against its source only
    @Test
    fun preventedDamageTakesNothing() {
        needs(toll2, life = 3, left = 0) { alice.battlefield(waste, waste, plenty, mail) }
        needs(toll2, life = 4, left = 0) { shield(1); alice.battlefield(waste, waste, plenty) }
        needs(toll2, life = 3, left = 0) { alice.battlefield(waste, waste, plenty); shield(2, from = card(plenty)) }
        needs(toll, life = 4, left = 0) { alice.battlefield(waste, plenty); shield(2, from = card(waste)) }
    }

    // CR 615.12: "can't be prevented"
    @Test
    fun damageThatCantBePreventedIsDealt() {
        val fever = Cards.invent("Bounty Fever", "{1}{R}", "Enchantment", "Damage can't be prevented.")
        needs(toll, life = 4, left = 0) { alice.battlefield(waste, plenty, mail, fever) }
    }

    // CR 614.9: dealt to something else instead
    @Test
    fun redirectedDamageTakesNothing() = needs(toll2, life = 3, left = 0) {
        alice.battlefield(waste, waste, plenty, Cards.invent("Bounty Giant", "{4}{W}{W}", "Creature — Giant Soldier",
            "All damage that would be dealt to you and other permanents you control is dealt to this creature instead.", "2/7"))
    }

    // CR 120.3b, f: by the infect or lifelink of its own source
    @Test
    fun itsSourcesInfectAndLifelinkCount() {
        val blight = Cards.invent("Bounty Blightling", "{1}", "Creature — Phyrexian", "Infect\n" + plentyText.replace("%s", "creature"), "1/1")
        val leech = Cards.invent("Bounty Leech", "{1}", "Creature — Leech", "Lifelink\n" + plentyText.replace("%s", "creature"), "1/1")
        needs(toll2, life = 3, left = 0) { alice.battlefield(waste, waste); bob.battlefield(blight) }
        needs(toll2, life = 3, left = 0) { alice.battlefield(waste, waste, leech) }
        // the life is its controller's
        needs(toll2, life = 5, left = 0, players = 3) { alice.battlefield(waste, waste); carol.battlefield(leech) }
    }

    // CR 120.3f, 605.4a: damage it deals others gives life by its lifelink, which pays; without lifelink it is nothing to the payer
    @Test
    fun damageToOthersCountsForItsLifelink() {
        val text = "Whenever you tap a land for mana, add an additional {C} and this creature deals 1 damage to each opponent."
        needs(toll, life = 1, left = 0, players = 3) { alice.battlefield(waste, Cards.invent("Bounty Bat", "{1}", "Creature — Bat", "Lifelink\n$text", "1/1")) }
        needs(toll, life = 3, left = 0, players = 3) { alice.battlefield(waste, Cards.invent("Bounty Wasp", "{1}", "Creature — Insect", text, "1/1")) }
    }

    // CR 614.9: and what would be dealt to another is dealt to the payer instead
    @Test
    fun damageToOthersMayBeRedirectedToThePayer() {
        val text = "Whenever you tap a land for mana, add an additional {C} and this creature deals 1 damage to each opponent."
        val away = Mechanic.Replacement(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.Opponent)),
            modify = listOf(Modification.ChangeRecipient(arcanum.api.Recipients(players = arcanum.api.Players.You))))
        needs(toll, life = 5, left = 0, players = 3) {
            alice.battlefield(waste, Cards.invent("Bounty Wasp", "{1}", "Creature — Insect", text, "1/1"))
            lasting(alice, away)
        }
    }

    // CR 119.4, 601.2g: what costs life goes before the damage
    @Test
    fun aManaAbilitysLifeIsPaidBeforeIt() = needs(ode("Bitter Plenty", "{B}{B}{B}{B}"), life = 3, left = -2) { alice.battlefield("Swamp", vein, plenty) }

    // CR 118.3, 119.4: nor does what only deals damage come before one that costs life and deals some
    @Test
    fun whatCostsLifeGoesBeforeWhatOnlyHurts() = needs(ode("Bitter Hollows", "{B}{C}"), life = 3, left = -2) {
        alice.battlefield(Cards.invent("Biting Vein", null, "Land", "{T}, Pay 3 life: Add {B}. This land deals 1 damage to you."),
            Cards.invent("Biting Hollow", null, "Land", "{T}: Add {C}. This land deals 1 damage to you."))
    }

    // CR 106.12a: only a tap for the type of mana it asks makes it trigger
    @Test
    fun itsDamageComesOnlyWithTheManaItAsksFor() {
        val grove = Cards.invent("Bounty Grove", null, "Land", "{T}: Add {R} or {G}.")
        needs(ode("Tolls in Leaves", "{G}", tollText), life = 3, left = 0) { alice.battlefield(grove, ember) }
        needs(ode("Tolls in Either", "{1}", tollText), life = 3, left = 0) { alice.battlefield(grove, ember) }
        needs(ode("Tolls in Embers", "{R}{R}", tollText), life = 4, left = 0) { alice.battlefield(grove, ember) }
        needs(ode("Tolls in Leaves and Embers", "{R}{R}{G}", tollText), life = 4, left = 0) { alice.battlefield(grove, grove, ember) }
        val opal = Cards.invent("Bounty Opal", null, "Land", "{T}: Add one mana of any color.")
        needs(ode("Tolls in Embers and Sky", "{R}{R}{U}", tollText), life = 4, left = 0) { alice.battlefield(opal, opal, ember) }
    }

    // CR 106.12a: a combination of colours that has the one it asks for
    @Test
    fun itsDamageComesWithACombinationThatHasTheColor() {
        val mix = Cards.invent("Bounty Mixer", null, "Land", "{T}: Add two mana in any combination of {R} and/or {G}.")
        needs(ode("Tolls in Two Leaves", "{G}{G}", tollText), life = 3, left = 0) { alice.battlefield(mix, ember) }
        needs(ode("Tolls in a Mix", "{R}{G}", tollText), life = 4, left = 0) { alice.battlefield(mix, ember) }
    }

    // CR 605.1b: under a condition of its own
    @Test
    fun itsDamageUnderAConditionCounts() {
        val spite = Cards.invent("Bounty Spite", "{1}{R}", "Enchantment", "Whenever you tap a land for mana, add an additional {C}. If you control an artifact, this enchantment deals 1 damage to you.")
        needs(toll, life = 3, left = 0) { alice.battlefield(waste, spite) }
        needs(toll, life = 4, left = 0) { alice.battlefield(waste, spite, Cards.invent("Bounty Trinket", "{1}", "Artifact")) }
    }

    // CR 602.2b: an activated ability's life
    @Test
    fun itCountsForAnActivatedAbility() {
        val font = Cards.invent("Bounty Reliquary", "{2}", "Artifact", "{2}, Pay 3 life: You gain 1 life.")
        for (have in listOf(3, 4)) scenario(players = 3) {
            alice.battlefield(vow, waste, font)
            carol.battlefield(plenty)
            alice.life = have
            assertEquals(if (have == 4) 1 else 0, activatable().count { it == font })
            if (have == 4) {
                alice.activates(font)
                resolveAll()
                assertEquals(1, alice.life)
            }
        }
    }

    // CR 118.3, 608.2g: a cost paid while something resolves
    @Test
    fun itCountsWhileSomethingResolves() {
        val bargain = Cards.invent("Bounty Bargain", "{0}", "Sorcery", "You may pay {2} and 3 life. If you do, draw a card.")
        for (have in listOf(3, 4)) scenario(players = 3) {
            alice.battlefield(vow, waste)
            carol.battlefield(plenty)
            alice.hand(bargain)
            alice.library("Island", "Island")
            alice.life = have
            alice.casts(bargain)
            allPass()
            assertEquals(have == 4, pending is Decision.May)
            if (have == 4) {
                alice.answers(Answer.YesNo(true))
                (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
                expect { alice.hand has "Island" }
                assertEquals(0, alice.life)
            }
        }
    }

    // CR 601.2g, 605.3a: activated by hand before the cast it takes the same, and in the payment in whichever order they were picked
    @Test
    fun byHandTheSameIsPaid() {
        scenario {
            alice.battlefield(vow, waste, plenty)
            alice.hand(toll)
            alice.life = 4
            alice.activates(waste, ability = 0)
            assertEquals(3, alice.life)
            assertEquals(2, alice.pool.size)
            alice.casts(toll)
            assertEquals(0, alice.life)
        }
        val four = ode("Bitter Plenty by Hand", "{B}{B}{B}{B}")
        for (veinFirst in listOf(true, false)) scenario {
            alice.battlefield(vow, "Swamp", vein, plenty)
            alice.hand(four)
            alice.life = 3
            perform(Input.Cast(alice.id, card(four)))
            val pay = decision<Decision.ManaPayment>()
            fun use(name: String) = pay.options.filterIsInstance<ManaUse.Ability>().single { it.source == card(name) }
            val uses = listOf(use(vein), use("Swamp"))
            alice.answers(Answer.ManaPayment(if (veinFirst) uses else uses.reversed()))
            assertEquals(-2, alice.life)
        }
    }

    // CR 104.3b, 704.5a: Autotap takes what deals damage only when nothing else pays, and not a colour that triggers it for nothing
    @Test
    fun autotapAvoidsItsDamage() {
        val fang = Cards.invent("Bounty Fang", "{1}{R}", "Enchantment — Aura", "Enchant land\nWhenever enchanted land is tapped for mana, its controller adds an additional {C} and this Aura deals 1 damage to that player.")
        val spell = ode("a Safe Path", "{C}")
        scenario {
            alice.battlefield(waste, waste, fang)
            attach(fang, waste)
            alice.hand(spell)
            alice.life = 1
            alice.casts(spell)
            assertEquals(1, alice.life)
        }
        val either = ode("a Safe Color", "{1}")
        scenario {
            alice.battlefield(Cards.invent("Bounty Grove", null, "Land", "{T}: Add {R} or {G}."), ember)
            alice.hand(either)
            alice.life = 1
            alice.casts(either)
            assertEquals(1, alice.life)
        }
    }

    // CR 601.2g: with many of each it is still told for certain
    @Test
    fun withManyOfEachItIsStillTold() {
        val great = ode("Much Plenty", "{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}{C}", tollText)
        needs(great, life = 13, left = 0) { alice.battlefield(*Array(10) { waste }, plenty) }
        needs(great, life = 11, left = 0) { shield(2); alice.battlefield(*Array(10) { waste }, plenty) }
        needs(great, life = 23, left = 0, players = 3) { alice.battlefield(*Array(10) { waste }); bob.battlefield(plenty); lasting(carol, foes) }
    }

    // CR 603.7, 605.1b: one an effect has made for a time adds its mana and deals its damage too, but not in another turn
    @Test
    fun oneThatLastsForATimeCounts() {
        val swell = Cards.invent("Bounty Swell", "{U}", "Instant", "Until end of turn, whenever a player taps an Island for mana, that player adds an additional {U}.")
        val sting = Cards.invent("Bounty Sting", "{U}", "Instant", "Until end of turn, whenever a player taps an Island for mana, that player adds an additional {U} and loses 1 life.")
        fun after(cast: String, spell: String, have: Int, castable: Boolean) = scenario {
            alice.battlefield(vow, "Island", "Island")
            alice.hand(cast, spell)
            alice.life = have
            alice.casts(cast)
            allPass()
            assertEquals(if (castable) listOf<String?>(spell) else emptyList(), castable(), "$cast with $have life")
            if (castable) {
                alice.casts(spell)
                resolveAll()
            }
        }
        after(swell, ode("Two Waters", "{U}{U}"), have = 5, castable = true)
        after(swell, ode("Three Waters", "{U}{U}{U}"), have = 5, castable = false)
        val waters = ode("Tolls in Two Waters", "{U}{U}", tollText)
        after(sting, waters, have = 4, castable = true)
        after(sting, waters, have = 3, castable = false)
    }
}
