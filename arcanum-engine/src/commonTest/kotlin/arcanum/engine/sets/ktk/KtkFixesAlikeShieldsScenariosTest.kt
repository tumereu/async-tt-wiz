package arcanum.engine.sets.ktk

import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** KTK fixes 5: effects alike in all that matters (two regeneration shields) are used up one by one, the oldest first, unasked; a choice between different ones
 * says what each does (CR 616.1e, 614.8, 701.19a). */
class KtkFixesAlikeShieldsScenariosTest {
    private val troll = Cards.invent("Twicewoven Troll", "{2}{G}", "Creature — Troll", "{0}: Regenerate this creature.", "3/3")
    private val eater = Cards.invent("Twicewoven Glutton", "{2}{B}", "Creature — Horror", "Sacrifice another creature: Regenerate this creature.", "3/3")
    private val morsel = Cards.invent("Twicewoven Morsel", "{G}", "Creature — Plant", "", "1/1")
    private val crumb = Cards.invent("Twicewoven Crumb", "{G}", "Creature — Insect", "", "1/1")
    private val salve = Cards.invent("Twicewoven Salve", "{G}", "Instant", "Regenerate target creature.")
    private val balm = Cards.invent("Twicewoven Balm", "{1}{G}", "Instant", "Regenerate target creature. You gain 2 life.")
    private val doom = Cards.invent("Twicewoven Doom", "{B}", "Instant", "Destroy target creature.")
    private val ruin = Cards.invent("Twicewoven Ruin", "{3}{B}", "Sorcery", "Destroy all creatures.")
    private val umbra = Cards.invent("Twicewoven Umbra", "{1}{G}", "Enchantment — Aura", "Enchant creature\nUmbra armor")
    private val sear = Cards.invent("Twicewoven Sear", "{R}", "Instant", "Twicewoven Sear deals 2 damage to target creature. If that creature would die this turn, exile it instead.")
    private val scorch = Cards.invent("Twicewoven Scorch", "{1}{R}", "Instant", "Twicewoven Scorch deals 1 damage to target creature. If that creature would die this turn, exile it instead.")
    private val glint = Cards.invent("Twicewoven Glint", "{W}", "Instant", "The next time target creature would deal damage this turn, prevent that damage.")
    private val parry = Cards.invent("Twicewoven Parry", "{1}{W}", "Instant", "The next time target creature would deal damage this turn, prevent that damage. You gain 2 life.")
    private val brawl = Cards.invent("Twicewoven Brawl", "{G}", "Sorcery", "Target creature you control deals damage equal to its power to target creature an opponent controls.")
    private val watcher = Cards.invent("Twicewoven Watcher", "{U}", "Enchantment", "Whenever you tap an untapped creature an opponent controls, you gain 1 life.")

    private val regenerate = "Regenerate it: tap it, remove all damage from it and remove it from combat"
    private val removeCounter = "Remove a shield counter instead"

    /** "{0}: The next time this creature would be destroyed this turn, instead remove all damage from it and you gain [life] life." */
    private fun shieldingItself(name: String, life: Value): String = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name, ManaCost.parse("{1}"),
        types = listOf(CardType.Creature), power = arcanum.api.PrintedNumber.Fixed(3), toughness = arcanum.api.PrintedNumber.Fixed(3),
        abilities = listOf(arcanum.api.Ability.Activated(arcanum.api.Cost(emptyList()), Instructions(steps = listOf(Step.Do(Effect.ApplyMechanics(
            listOf(Mechanic.Replacement(EventPattern.Destroyed(ObjectFilter.Is(Objects.Self)), instead = Instructions(steps = listOf(
                Step.Do(Effect.RemoveAllDamage(Objects.Self)), Step.Do(Effect.GainLife(Players.You, life)))))),
            null, Duration.EndOfTurn, uses = 1)))), arcanum.api.ActivationRules(arcanum.api.Timing.Instant, arcanum.api.PlayerFilter.You)))))))

    /** A regeneration-like shield on target creature that also does [extra]; written by hand, without printed text. */
    private fun shieldWith(name: String, extra: Effect): String = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name, ManaCost.parse("{1}"),
        types = listOf(CardType.Instant), abilities = listOf(arcanum.api.Ability.Spell(Instructions(
            targets = listOf(TargetSlot("creature", TargetKind.Objects(ObjectFilter.Type(CardType.Creature)), Value.Fixed(1), Value.Fixed(1))),
            steps = listOf(Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.Destroyed(ObjectFilter.Is(Objects.Target("creature"))),
                instead = Instructions(steps = listOf(Step.Do(Effect.RemoveAllDamage(Objects.EventObject(EventRole.Object))), Step.Do(extra))))),
                null, Duration.EndOfTurn, uses = 1))))))))))

    private val mercy = shieldWith("Twicewoven Mercy", Effect.GainLife(Players.You, Value.Fixed(3)))

    /** Every player has each spell at hand; cast again, it is cast from the graveyard. */
    private fun Scenario.ready() = players.forEach { it.hand(salve, balm, doom, ruin, sear, scorch, glint, parry, brawl, mercy) }

    private fun Scenario.play(player: ScenarioPlayer, spell: String, vararg targets: String) {
        player.castsWithoutCosts(spell, targets = targets.toList())
        resolveAll()
    }

    private fun Scenario.regenerates(player: ScenarioPlayer, creature: String) {
        player.activatesWithoutCosts(creature)
        resolveAll()
    }

    private fun Scenario.shields() = state.effects.values.filter { it.usesLeft != null }

    private fun Scenario.options() = decision<Decision.ChooseReplacement>().options

    private fun Scenario.choose(text: String) {
        answer(Answer.Replacement(options().single { it.text == text }.index))
        resolveAll()
    }

    // ---- Shields alike: nothing is asked, one is used up

    // CR 614.8, 701.19a, 616.1e: each of two shields of one ability saves it once, the older first
    @Test
    fun twoShieldsOfOneAbilitySaveItTwice() = scenario {
        ready()
        bob.battlefield(troll)
        regenerates(bob, troll)
        regenerates(bob, troll)
        val (older, newer) = shields().sortedBy { it.timestamp }.map { it.id }
        assertTrue(older != newer)
        play(alice, doom, troll)
        assertNull(pending)
        assertEquals(listOf(newer), shields().map { it.id })
        assertTrue(state.objOrThrow(card(troll)).tapped)
        play(alice, doom, troll)
        assertNull(pending)
        assertEquals(0, shields().size)
        expect { bob.battlefield has troll }
        play(alice, doom, troll)
        expect { bob.graveyard has troll }
    }

    // CR 614.8, 616.1e: what was sacrificed for each shield doesn't matter to what it does
    @Test
    fun whatWasPaidForThemDoesntMatter() = scenario {
        ready()
        alice.battlefield(eater, morsel, crumb)
        listOf(morsel, crumb).forEach { food ->
            alice.activates(eater, choosing = listOf(food))
            resolveAll()
        }
        assertEquals(2, shields().size)
        play(bob, doom, eater)
        assertNull(pending)
        assertEquals(1, shields().size)
        expect { alice.battlefield has eater }
    }

    // CR 614.8, 616.1e, 701.19a: shields of a creature's ability, of two different spells and of another player's, in a three-player game: which it was matters to nothing
    @Test
    fun shieldsOfDifferentSourcesAndPlayersAreUsedUpOldestFirst() = scenario(players = 3) {
        ready()
        bob.battlefield(troll)
        play(carol, salve, troll)
        play(bob, balm, troll)
        regenerates(bob, troll)
        val order = shields().sortedBy { it.timestamp }.map { it.id }
        assertEquals(3, order.size)
        (1..3).forEach { used ->
            play(alice, doom, troll)
            assertNull(pending)
            assertEquals(order.drop(used), shields().sortedBy { it.timestamp }.map { it.id })
            expect { bob.battlefield has troll }
        }
        play(alice, doom, troll)
        expect { bob.graveyard has troll }
    }

    // CR 704.5g, 701.19a: destroyed for lethal damage, one shield is used up and the damage is gone, so the other is left
    @Test
    fun lethalDamageUsesUpOneShield() = scenario {
        ready()
        bob.battlefield(troll)
        alice.battlefield(eater)
        repeat(2) { regenerates(bob, troll) }
        play(alice, brawl, eater, troll)
        assertNull(pending)
        assertEquals(1, shields().size)
        assertEquals(0, state.objOrThrow(card(troll)).damage)
        expect { bob.battlefield has troll }
    }

    // CR 616.1, 701.19a: two creatures destroyed at once, each with two shields of its own: each uses up one of its own
    @Test
    fun creaturesDestroyedAtOnceEachUseUpOneOfTheirShields() = scenario(players = 3) {
        ready()
        bob.battlefield(troll)
        carol.battlefield(eater)
        repeat(2) {
            regenerates(bob, troll)
            play(carol, salve, eater)
        }
        play(alice, ruin)
        assertNull(pending)
        assertEquals(2, shields().size)
        expect {
            bob.battlefield has troll
            carol.battlefield has eater
        }
        play(alice, ruin)
        assertEquals(0, shields().size)
        expect {
            bob.battlefield has troll
            carol.battlefield has eater
        }
    }

    // ---- A real choice, each option in its own words

    private fun Scenario.shieldedTroll(attached: String? = null) {
        bob.battlefield(troll, counters = if (attached == null) listOf(CounterKind.Shield to 1) else emptyList())
        if (attached != null) { bob.battlefield(attached); attach(attached, troll) }
        repeat(2) { regenerates(bob, troll) }
        play(alice, doom, troll)
        assertEquals(bob.id, decision<Decision.ChooseReplacement>().player)
    }

    // CR 616.1e, 122.1c, 701.19a: a shield counter beside two shields alike: two options, and what isn't chosen is left
    @Test
    fun aShieldCounterBesideTwoShields() = listOf(true, false).forEach { counterFirst ->
        scenario(players = 3) {
            ready()
            shieldedTroll()
            assertEquals(setOf(removeCounter, regenerate), options().map { it.text }.toSet())
            assertEquals(2, options().size)
            choose(if (counterFirst) removeCounter else regenerate)
            assertNull(pending)
            val o = state.objOrThrow(card(troll))
            assertEquals(if (counterFirst) 0 else 1, o.counters(CounterKind.Shield))
            assertEquals(if (counterFirst) 2 else 1, shields().size)
            assertEquals(!counterFirst, o.tapped)
        }
    }

    // CR 616.1e, 702.89a, 701.19a: umbra armor beside two shields alike
    @Test
    fun umbraArmorBesideTwoShields() = listOf(true, false).forEach { umbraFirst ->
        scenario {
            ready()
            shieldedTroll(umbra)
            val armor = "Umbra armor: remove all damage from it and destroy this Aura instead"
            assertEquals(setOf(armor, regenerate), options().map { it.text }.toSet())
            assertEquals(2, options().size)
            choose(if (umbraFirst) armor else regenerate)
            assertNull(pending)
            assertEquals(if (umbraFirst) 2 else 1, shields().size)
            expect {
                bob.battlefield has troll
                if (umbraFirst) bob.graveyard has umbra else bob.battlefield has umbra
            }
        }
    }

    // CR 616.1e: a shield that does something more is another effect, told by what it does when its card has no text
    @Test
    fun aShieldThatDoesMoreIsAsked() = listOf(true, false).forEach { plain ->
        scenario {
            ready()
            bob.battlefield(troll)
            regenerates(bob, troll)
            play(bob, mercy, troll)
            play(alice, doom, troll)
            val other = options().single { it.text != regenerate }
            assertEquals("Instead: remove all damage; gain life", other.text)
            choose(if (plain) regenerate else other.text!!)
            assertEquals(1, shields().size)
            expect { bob.life shouldBe if (plain) 20 else 23 }
        }
    }

    // CR 616.1e, 109.5: two that say "you" aren't alike when two players control them
    @Test
    fun whoseShieldItIsMattersWhenItSaysYou() = scenario(players = 3) {
        ready()
        bob.battlefield(troll)
        play(bob, mercy, troll)
        play(carol, mercy, troll)
        play(alice, doom, troll)
        assertEquals(bob.id, decision<Decision.ChooseReplacement>().player)
        assertEquals(2, options().size)
        answer(Answer.Replacement(options().last().index))
        resolveAll()
        assertNull(pending)
        assertEquals(bob.id, shields().single().controller)
        expect {
            bob.life shouldBe 20
            carol.life shouldBe 23
        }
    }

    // CR 616.1e, 602.2: two shields of one ability that do more are alike, unless they read how often it was activated this turn
    @Test
    fun oneAbilitysShieldsThatDoMoreAreAlikeUnlessTheyCountItsUses() = listOf(false, true).forEach { counting ->
        scenario {
            val monk = if (counting) shieldingItself("Twicewoven Tally", Value.AbilityUsesThisTurn()) else shieldingItself("Twicewoven Monk", Value.Fixed(3))
            ready()
            bob.battlefield(monk)
            repeat(2) { regenerates(bob, monk) }
            play(alice, doom, monk)
            assertEquals(counting, pending is Decision.ChooseReplacement)
            if (!counting) {
                assertEquals(1, shields().size)
                expect { bob.life shouldBe 23 }
            }
        }
    }

    // ---- Others alike

    // CR 616.1e, 614.1a: two spells that would each exile it instead: the same, whichever applies
    @Test
    fun twoSpellsThatExileItInsteadAreNotAsked() = scenario(players = 3) {
        ready()
        bob.battlefield(troll)
        play(alice, scorch, troll)
        play(carol, sear, troll)
        assertNull(pending)
        expect { bob.exile has troll }
    }

    // CR 615.8, 616.1e: two "the next time ... this turn" shields of different spells: each prevents one time
    @Test
    fun twoNextTimeShieldsPreventOnceEach() = scenario {
        ready()
        alice.battlefield(eater)
        bob.battlefield(troll)
        play(bob, glint, eater)
        play(bob, parry, eater)
        listOf(1, 0).forEach { left ->
            play(alice, brawl, eater, troll)
            assertNull(pending)
            assertEquals(left, shields().size)
            expect { bob.battlefield has troll }
        }
        play(alice, brawl, eater, troll)
        expect { bob.graveyard has troll }
    }

    // CR 616.1e, 615.8: beside a shield counter one of them is asked about, in the words of its spell
    @Test
    fun aNextTimeShieldIsToldInItsSpellsWords() = scenario {
        ready()
        alice.battlefield(eater)
        bob.battlefield(troll, counters = listOf(CounterKind.Shield to 1))
        repeat(2) { play(bob, glint, eater) }
        play(alice, brawl, eater, troll)
        assertEquals(setOf("Prevent that damage and remove a shield counter", "The next time target creature would deal damage this turn, prevent that damage."),
            options().map { it.text }.toSet())
        assertEquals(2, options().size)
    }

    // ---- Who taps it

    // CR 701.19a, 701.26a: "its controller taps it": Alice's shield on Bob's creature doesn't make Alice tap it
    @Test
    fun itsControllerTapsTheRegeneratedCreature() = scenario {
        ready()
        alice.battlefield(watcher)
        bob.battlefield(troll)
        play(alice, salve, troll)
        play(alice, doom, troll)
        assertTrue(state.objOrThrow(card(troll)).tapped)
        assertEquals(20, state.player(alice.id).life)
    }
}
