package arcanum.engine.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 06 (push 2026-12-22): triggered abilities and linked abilities (CR 603, 605, 607), played;
 * each scenario fails before its fix unless its comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes06ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val bear = Cards.invent("Grove Cub C06", "{1}{G}", "Creature — Bear", "", "2/2")
    private val spark = Cards.invent("Stray Spark C06", "{R}", "Instant", "Stray Spark C06 deals 1 damage to any target.")
    private val sweep = Cards.invent("Clean Slate C06", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")

    private fun Scenario.named(id: ObjectId): String? = state.obj(id)?.let { nameOf(it) }

    // ---- 1. State-based actions until none is performed, then triggers

    private val marshal = Cards.invent("Hearth Marshal C06", "{1}{W}", "Creature — Human Soldier", """
        Other creatures you control get +0/+1.
        When this creature dies, return another target creature card from your graveyard to your hand.
    """, "2/1")
    private val squire = Cards.invent("Paper Squire C06", "{W}", "Creature — Human", "", "1/0")

    // CR 704.3, 603.3b: the Squire dies in the second check, before the Marshal's ability goes on the Stack: it can be its target
    @Test
    fun triggersWaitForEveryStateBasedAction() = scenario(players = 3) {
        alice.battlefield(marshal, squire)
        bob.hand(spark)
        bob.castsWithoutCosts(spark, target = marshal)
        playOut(squire)
        expect {
            alice.hand has squire
            alice.graveyard has marshal
        }
    }

    private val pillar = Cards.invent("Shared Pillar C06", "{1}{W}", "Creature — Human Soldier", """
        Other creatures get +0/+1.
        When this creature dies, you gain 1 life.
    """, "2/1")
    private val paper = Cards.invent("Paper Herald C06", "{W}", "Creature — Human", "When this creature dies, you gain 1 life.", "1/0")

    // CR 603.3b: triggers of both checks go on the Stack together, in APNAP order: the active player's first, so Carol's and Bob's resolve first
    @Test
    fun triggersOfSeveralChecksGoOnTheStackInTurnOrder() = scenario(players = 3) {
        bob.battlefield(pillar)
        alice.battlefield(paper)
        carol.battlefield(paper)
        alice.hand(spark)
        alice.castsWithoutCosts(spark, target = pillar)
        resolve()
        assertEquals(listOf(alice.id, bob.id, carol.id), state.stack.map { state.stackItems[it]!!.controller })
    }

    // ---- 2. Ordering triggers of one ability about different objects

    private val keeper = Cards.invent("Sepulchral Keeper C06", "{3}{B}{B}", "Enchantment",
        "Whenever another nontoken creature you control dies, return that card to the battlefield under its owner's control.")
    private val ash = Cards.invent("Ash Warden C06", "{1}{B}", "Creature — Human Cleric",
        "When this creature enters, exile target creature card from a graveyard.", "2/2")

    // CR 603.3b: one ability triggered on two deaths: its controller chooses the order, and each option says which death it is about
    @Test
    fun triggersOfOneAbilityAboutDifferentCardsAreOrdered() = scenario(players = 3) {
        alice.battlefield(keeper, ash, bear)
        alice.hand(sweep)
        alice.castsWithoutCosts(sweep)
        resolve()
        val order = decision<Decision.OrderTriggers>()
        val aboutBear = order.triggers.single { t -> t.event!!.objects.any { r -> r.ids.any { named(it) == bear } } }
        // the Bear's return on top
        answer(Answer.Order(order.triggers.map { it.index }.filter { it != aboutBear.index } + aboutBear.index))
        playOut()
        expect {
            alice.battlefield has bear
            alice.battlefield has ash
            alice.exile.isEmpty()
        }
    }

    private val nurturer = Cards.invent("Brood Nurturer C06", "{1}{G}", "Creature — Elf Druid",
        "Whenever another creature you control enters, put a +1/+1 counter on that creature.", "2/2")
    private val twins = Cards.invent("Twin Dens C06", "{1}{G}", "Sorcery", "Create two 1/1 green Squirrel creature tokens.")
    private val pair = Cards.invent("Odd Couple C06", "{1}{G}", "Sorcery", "Return two target creature cards from your graveyard to the battlefield.")

    // CR 603.3b: two tokens nothing tells apart: the order can't matter and isn't asked; with two different cards it is
    @Test
    fun theOrderIsAskedOnlyWhenTheObjectsDiffer() = scenario {
        alice.battlefield(nurturer)
        alice.graveyard(bear, squire)
        alice.hand(twins, pair)
        alice.castsWithoutCosts(twins)
        resolve()
        assertEquals(null, pending)
        assertEquals(2, state.stack.size)
        playOut()
        alice.castsWithoutCosts(pair, targets = listOf(bear, squire))
        resolve()
        // the 1/0 Squire dies before the triggers go on the Stack; the order still differs in what each is about
        assertEquals(2, decision<Decision.OrderTriggers>().triggers.size)
    }

    // ---- 3. A permanent already there sees another enter as a third leaves

    private val solderer = Cards.invent("Junk Solderer C06", "{R}", "Creature — Goblin Artificer",
        "{T}: Choose target artifact a player controls and target artifact card in that player's graveyard. If both targets are still legal as this ability resolves, that player simultaneously sacrifices the artifact and returns the artifact card to the battlefield.", "1/1")
    private val mentor = Cards.invent("Scrapyard Mentor C06", "{1}{W}", "Creature — Human Artificer",
        "Whenever an artifact you control enters, you gain 1 life.", "2/2")
    private val cog = Cards.invent("Loose Cog C06", "{1}", "Artifact", "")
    private val gear = Cards.invent("Bent Gear C06", "{2}", "Artifact", "")

    // CR 603.10, 603.6a: the swap is one event; the Mentor's ability sees the artifact that entered as the game is just after it
    @Test
    fun aPermanentSeesAnotherEnterInTheEventAThirdLeavesIn() = scenario(players = 3) {
        alice.battlefield(solderer, mentor, cog)
        bob.battlefield(mentor)
        alice.graveyard(gear)
        alice.activatesWithoutCosts(solderer, targets = listOf(cog, gear))
        playOut()
        expect {
            alice.battlefield has gear
            alice.graveyard has cog
            alice.life shouldBe 21
            bob.life shouldBe 20
        }
    }

    private val automaton = Cards.invent("Greeter Automaton C06", "{2}", "Artifact Creature — Construct",
        "Whenever an artifact you control enters, you gain 1 life.", "1/1")

    // CR 603.10: an ability whose object left with the event doesn't see the other artifact enter (right before the fix too)
    @Test
    fun thePermanentThatLeftDoesntSeeTheOtherEnter() = scenario {
        alice.battlefield(solderer, automaton)
        alice.graveyard(gear)
        alice.activatesWithoutCosts(solderer, targets = listOf(automaton, gear))
        playOut()
        expect {
            alice.battlefield has gear
            alice.life shouldBe 20
        }
    }

    // ---- 4. Leaving a graveyard looks back

    private val revenant = Cards.invent("Smoldering Revenant C06", "{2}{B}{R}", "Creature — Human Knight",
        "Whenever another creature dies, or a creature card is put into a graveyard from anywhere other than the battlefield, or a creature card leaves your graveyard, this creature deals 1 damage to each opponent.", "3/3")
    private val exhume = Cards.invent("Exhume Rite C06", "{2}{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")

    // CR 603.10a: its ability wasn't working just before it returned: it doesn't see its own card leave the graveyard, nor one leaving with it
    @Test
    fun aReturnedCreatureDoesntSeeCardsLeaveTheGraveyardWithIt() = scenario(players = 3) {
        alice.graveyard(revenant)
        alice.hand(exhume)
        alice.castsWithoutCosts(exhume, target = revenant)
        playOut()
        expect {
            alice.battlefield has revenant
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    @Test
    fun norDoesItSeeAnotherLeaveWithIt() = scenario(players = 3) {
        alice.graveyard(revenant, bear)
        alice.hand(pair)
        alice.castsWithoutCosts(pair, targets = listOf(revenant, bear))
        playOut()
        expect {
            alice.battlefield has bear
            bob.life shouldBe 20
        }
    }

    // One already on the battlefield sees each card leave (right before the fix too)
    @Test
    fun oneAlreadyThereSeesEachCardLeave() = scenario(players = 3) {
        alice.battlefield(revenant)
        alice.graveyard(ash, bear)
        alice.hand(pair)
        alice.castsWithoutCosts(pair, targets = listOf(ash, bear))
        playOut()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    private val cinder = Cards.invent("Cinder Automaton C06", "{2}{R}", "Artifact Creature — Construct",
        "Whenever a creature card leaves your graveyard, this creature deals 1 damage to each opponent.", "1/1")

    // CR 603.10a: sacrificed as the card leaves the graveyard, it still sees it: its ability existed just before
    @Test
    fun aPermanentLeavingWithTheEventSeesTheCardLeave() = scenario(players = 3) {
        alice.battlefield(solderer, cinder)
        alice.graveyard(automaton)
        alice.activatesWithoutCosts(solderer, targets = listOf(cinder, automaton))
        playOut()
        expect {
            alice.battlefield has automaton
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // ---- 5. An opponent gaining control looks back

    private val broker = Cards.invent("Bargain Broker C06", "{2}{B}", "Creature — Human Rogue",
        "Whenever an opponent gains control of a permanent from you, you create a Treasure token.", "2/3")
    private val seize = Cards.invent("Seize Will C06", "{3}{U}{U}", "Sorcery", "Gain control of target creature.")
    private val dealer = Cards.invent("Crossroads Dealer C06", "{1}{B}", "Creature — Human Rogue",
        "Whenever an opponent gains control of a permanent from you, you create a Treasure token.", "1/1")

    // CR 603.10d, 603.3a: the Broker's own ability, as it was just before the change, is Alice's: she gets its
    // Treasure and that of her Dealer; Bob's and Carol's Dealers see nothing taken from them
    @Test
    fun aStolenPermanentsAbilitySeesItselfStolen() = scenario(players = 3) {
        alice.battlefield(broker, dealer)
        bob.battlefield(dealer)
        carol.battlefield(dealer)
        bob.hand(seize)
        bob.castsWithoutCosts(seize, target = broker)
        playOut()
        expect {
            bob.battlefield has broker
        }
        assertEquals(listOf(alice.id, alice.id), state.battlefield.mapNotNull { state.obj(it) }.filter { it.token }.map { it.controller })
    }

    // ---- 6, 12. Linked abilities acquired by becoming a copy

    private val ooze = Cards.invent("Mirror Ooze C06", "{X}{B}{G}{U}", "Creature — Ooze", """
        As this creature enters, exile up to X creature cards from your graveyard. It enters with three +1/+1 counters on it for each creature card exiled this way.
        {2}: This creature becomes a copy of target creature card exiled with it, except it's 0/0 and has this ability.
    """, "0/0")
    private val crawler = Cards.invent("Graft Crawler C06", "{1}{U}", "Creature — Zombie Horror", """
        {2}{U}: Exile target creature card from your graveyard and put a +1/+1 counter on this creature.
        This creature has all activated abilities of all creature cards exiled with it.
    """, "1/2")
    private val brute = Cards.invent("Siege Brute C06", "{2}{R}", "Creature — Ogre", "{R}: This creature gets +1/+0 until end of turn.", "3/3")
    private val drake = Cards.invent("Gale Drake C06", "{2}{U}", "Creature — Drake", "{U}: This creature gains flying until end of turn.", "2/2")

    // CR 607.5: the "exiled with it" of the pair it acquired is only what that pair exiled; the ability it kept still finds only its own
    @Test
    fun anAcquiredPairOfLinkedAbilitiesIsLinkedOnlyToItself() = scenario {
        alice.graveyard(crawler, brute, drake)
        alice.hand(ooze)
        alice.castsWithoutCosts(ooze, x = 2)
        playOut(crawler, brute)
        expect { ooze.counters(p1p1) shouldBe 6 }
        val id = card(ooze)
        alice.activatesWithoutCosts(ooze, target = crawler)
        playOut()
        fun abilities() = view()[id]!!.characteristics!!.abilities.mapNotNull { (it.ability as? Ability.Activated)?.text?.substringBefore(":") }
        assertEquals(crawler, view()[id]!!.characteristics!!.name)
        assertEquals(listOf("{2}{U}", "{2}"), abilities())
        // its own {2}{U} exiles the Drake: now it has the Drake's ability, and still not the Brute's
        alice.activatesWithoutCosts(ooze, ability = 0, target = drake)
        playOut()
        assertEquals(setOf("{2}{U}", "{2}", "{U}"), abilities().toSet())
        // the ability it kept finds the Brute it exiled itself, not the Drake (CR 607.2a)
        val kept = view()[id]!!.characteristics!!.abilities.single { (it.ability as? Ability.Activated)?.text?.startsWith("{2}:") == true }
        val e = arcanum.engine.query.Evaluator(arcanum.engine.query.ViewBoard(state, view()),
            arcanum.engine.query.Context(alice.id, id, arcanum.engine.query.GrantedMemory.names(state, id, kept.origin)))
        assertEquals(setOf(brute), e.objects(Objects.Remembered("exiled")).map { named(it) }.toSet() - crawler)
    }

    private val chroma = Cards.invent("Chroma Warden C06", "{1}{W}", "Creature — Human Cleric", """
        As this creature enters, choose a color.
        This creature has protection from the chosen color.
    """, "2/2")
    private val hue = Cards.invent("Hue Elves C06", "{1}{G}", "Creature — Elf Druid", """
        As this creature enters, choose a color.
        {T}: Add one mana of the chosen color.
    """, "1/1")
    private val reflection = Cards.invent("Shared Reflection C06", "{2}{U}{U}", "Instant",
        "Each other creature becomes a copy of target nonlegendary creature until end of turn.")

    // CR 607.5a: no colour was chosen for the ability the Warden acquired: it is undefined, and it adds no mana; its own choice is kept
    @Test
    fun aChoiceNotMadeForACopiedAbilityIsUndefined() = scenario {
        alice.hand(chroma, hue, reflection)
        alice.castsWithoutCosts(chroma)
        resolve()
        answer(Answer.ColorChoice(Color.Blue))
        alice.castsWithoutCosts(hue)
        resolve()
        answer(Answer.ColorChoice(Color.Green))
        val warden = card(chroma)
        val elves = card(hue)
        fun adds(id: ObjectId): List<Color?> {
            val tap = view()[id]!!.characteristics!!.abilities.first { it.ability is Ability.Activated }
            val snap = arcanum.engine.casting.Snapshot(state)
            return arcanum.engine.mana.Mana.yields(snap, alice.id, id, tap.ability as Ability.Activated,
                arcanum.engine.query.GrantedMemory.names(state, id, tap.origin)).flatMap { it.colors }
        }
        assertEquals(listOf<Color?>(Color.Green), adds(elves))
        alice.castsWithoutCosts(reflection, target = hue)
        resolve()
        assertEquals(hue, view()[warden]!!.characteristics!!.name)
        assertEquals(emptyList(), adds(warden))
        assertEquals(listOf<Color?>(Color.Green), adds(elves))
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(chroma, view()[warden]!!.characteristics!!.name)
        // the Warden's own choice is still its own: blue
        assertEquals(arcanum.engine.state.NamedValue.Colors(listOf(Color.Blue)), state.obj(warden)!!.linked.values.values.first { it is arcanum.engine.state.NamedValue.Colors })
    }

    // ---- 7. An ability removed for want of a target did trigger

    private val captain = Cards.invent("Ember Captain C06", "{2}{R}", "Creature — Human Soldier",
        "Whenever a creature you control attacking causes a triggered ability of that creature to trigger, put a +1/+1 counter on this creature.", "3/3")
    private val hound = Cards.invent("Raid Hound C06", "{1}{R}", "Creature — Dog",
        "Whenever this creature attacks, it deals 1 damage to target creature defending player controls.", "2/2")

    // CR 603.2, 603.3b, 603.3d
    @Test
    fun anAbilityWithoutATargetStillTriggered() = scenario(players = 3) {
        alice.battlefield(captain, hound)
        carol.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound, defender = "bob")
        playOut()
        expect { captain.counters(p1p1) shouldBe 1 }
    }

    // ---- 8. ... and counts for "only once each turn"

    private val herald = Cards.invent("Spiteful Herald C06", "{2}{R}", "Creature — Goblin Shaman",
        "Whenever another creature you control enters, this creature deals 1 damage to target creature an opponent controls. This ability triggers only once each turn.", "2/2")

    // CR 603.2, 603.3d
    @Test
    fun aTriggerRemovedForWantOfATargetCountsForTheTurn() = scenario(players = 3) {
        alice.battlefield(herald)
        alice.hand(squire, bear, ash)
        bob.hand(bear)
        alice.castsWithoutCosts(bear)
        playOut()
        bob.castsWithoutCosts(bear)
        playOut()
        alice.castsWithoutCosts(ash)
        playOut(bear)
        expect { bob.battlefield has bear }
        assertEquals(0, state.objects.values.single { it.owner == bob.id && it.zone == arcanum.api.Zone.Battlefield }.damage)
    }

    // ---- 9. A delayed trigger's intervening "if"

    private val omen = Cards.invent("Sweepdusk Omen C06", "{U}", "Instant", "At the beginning of the next end step, if you control an artifact, draw a card.")

    // CR 603.4: without an artifact as the end step begins it doesn't trigger, so an artifact arriving then changes nothing
    @Test
    fun aDelayedTriggersIfIsCheckedAsItTriggers() = scenario {
        alice.library("Island", "Island")
        alice.hand(omen)
        alice.castsWithoutCosts(omen)
        resolve()
        beginStep(TurnStep.End)
        assertTrue(state.stack.isEmpty())
    }

    @Test
    fun withAnArtifactItTriggers() = scenario {
        alice.battlefield(cog)
        alice.library("Island", "Island")
        alice.hand(omen)
        alice.castsWithoutCosts(omen)
        resolve()
        beginStep(TurnStep.End)
        assertEquals(1, state.stack.size)
        playOut()
        expect { alice.hand has "Island" }
    }

    // ---- 10. A state true for a moment

    private val shrine = Cards.invent("Lonely Shrine C06", "{2}{B}", "Enchantment", "When you control no creatures, create a 2/2 black Zombie creature token.")
    private val reincarnation = Cards.invent("Mass Reincarnation C06", "{3}{W}", "Sorcery",
        "Destroy all creatures. Create a 1/1 white Spirit creature token for each creature destroyed this way.")

    // CR 603.8: between the destruction and the Spirits Alice controls no creature: the Shrine triggers, once
    @Test
    fun aStateTriggerSeesAStateThatLastsAMoment() = scenario(players = 3) {
        alice.battlefield(shrine, bear, ash)
        alice.hand(reincarnation)
        alice.castsWithoutCosts(reincarnation)
        resolve()
        assertEquals(1, state.stack.size)
        playOut()
        val tokens = state.battlefield.mapNotNull { state.obj(it) }.filter { it.token }.map { nameOf(it) }.sortedBy { it }
        assertEquals(3, tokens.size)
        assertEquals(1, tokens.count { it!!.startsWith("Zombie") })
    }

    // ---- 11. A triggered mana ability that does more than add mana

    private val overflow = Cards.define("Scalding Overflow C06", CardDefinition(Layout.Normal, listOf(FaceDefinition("Scalding Overflow C06",
        types = listOf(CardType.Enchantment), abilities = listOf(Ability.Triggered(
            Trigger.On(EventPattern.Tap(ObjectFilter.Type(CardType.Land), forMana = true)),
            Instructions(steps = listOf(
                Step.Do(Effect.AddMana(ManaProduction(ManaKind.SameAsProduced(Value.Fixed(1))), Players.EventPlayer)),
                Step.Do(Effect.DealDamage(Recipients(players = Players.EventPlayer), Value.Fixed(1), Objects.Self)),
            ))))))))
    private val hoarder = Cards.invent("Twinleaf Elk C06", "{G}{G}", "Creature — Elk", "", "2/2")

    // CR 605.1b, 605.4a: it resolves at once, whatever else it does: one Forest pays {G}{G}, and its damage never uses the Stack
    @Test
    fun aTriggeredManaAbilityResolvesAtOnceWhateverElseItDoes() = scenario(players = 3) {
        bob.battlefield(overflow)
        alice.battlefield("Forest")
        alice.hand(hoarder)
        alice.casts(hoarder)
        assertEquals(1, state.stack.size)
        expect { alice.life shouldBe 19 }
        playOut()
        expect {
            alice.battlefield has hoarder
            bob.life shouldBe 20
        }
    }
}
