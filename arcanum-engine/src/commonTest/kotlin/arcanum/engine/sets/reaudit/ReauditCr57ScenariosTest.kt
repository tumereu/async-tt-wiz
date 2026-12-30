package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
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
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.input.CastWay
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 57 (from an independent review of the week's fixes), played: a permission an announced X brings a spell into (CR 601.2b,
 * 601.2e, 202.3e), read-ahead numbers in APNAP order (CR 101.4, 715.3b), "until ~ leaves" with ~ phased out as its owner leaves the game (CR 610.3,
 * 702.26k), echo with the untap step skipped (CR 702.30a), a component's own "put into a graveyard from anywhere" (CR 731.3, 603.6c), "card"
 * replacements of a merged token among the choices (CR 616.1, 731.3e), attachments that will be creatures (CR 303.4d, f, g, 301.5e), "sacrifice
 * a creature, an artifact, and a land" (CR 609.3) and ending the turn exiling the Stack at once (CR 725.1b, 603.2c). The cards are invented, with real
 * cards' oracle wording; a few whose wording the parser doesn't read are written in the model, their text beside them.
 */
class ReauditCr57ScenariosTest {
    private val bear = Cards.invent("Harbor Bear C57", "{1}{G}", "Creature — Bear", "", "2/2")
    private val slay = Cards.invent("Plain Slaying C57", "{1}{B}", "Instant", "Destroy target creature.")
    private val vanish = Cards.invent("Vanishing Stride C57", "{U}", "Instant", "Target creature phases out.")

    private fun slot(name: String, filter: ObjectFilter) = TargetSlot(name, TargetKind.Objects(filter), Value.Fixed(1), Value.Fixed(1))
    private fun yours(filter: ObjectFilter) = ObjectFilter.And(listOf(filter, ObjectFilter.ControlledBy(PlayerFilter.You)))
    private fun written(name: String, cost: String, type: CardType, ability: Ability) =
        Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name, ManaCost.parse(cost), types = listOf(type), abilities = listOf(ability)))))

    /** "[what] are 2/2 creatures in addition to their other types." */
    private fun animates(name: String, what: ObjectFilter) = written(name, "{3}{U}", CardType.Enchantment, Ability.Static(
        listOf(Mechanic.SetTypes(add = listOf(CardType.Creature)), Mechanic.SetPowerToughness(Value.Fixed(2), Value.Fixed(2))), Affected.Objects(Objects.Each(what))))

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.castable(name: String) = arcanum.engine.Engine.options(state, alice.id, prefs).any { it is Input.Cast && it.card == card(name) }

    // ---- 1. A permission for spells with mana value N or greater, and X (CR 601.2b, 601.2e, 202.3e)

    private val oracle = Cards.invent("Tidewatch Oracle C57", "{1}{B}{G}{U}", "Legendary Creature — Frog", "You may play lands and cast spells with mana value 4 or greater from the top of your library.", "4/4")
    private val torrent = Cards.invent("Flare Torrent C57", "{X}{R}", "Sorcery", "Flare Torrent C57 deals X damage to any target.")
    private val halves = Cards.inventFaces("ModalDoubleFaced",
        face("Ember Surge C57", "{X}{R}", "Sorcery", "Ember Surge C57 deals X damage to any target.", null, null, null),
        face("Ember Grounds C57", null, "Land", "{T}: Add {R}.", null, null, null))

    @Test
    fun anXThatBringsTheSpellIntoThePermissionIsAllowed() {
        for (spell in listOf(torrent, halves)) scenario(players = 3) {
            alice.battlefield(oracle)
            lands(alice, "Mountain", 6)
            alice.library(spell, "Island")
            assertTrue(castable(spell), spell)
            alice.casts(spell, x = 5, target = "bob")
            playOut()
            expect { bob.life shouldBe 15 }
        }
    }

    // CR 601.2e: X = 2 makes its mana value 3, which the permission doesn't cover
    @Test
    fun anXThatLeavesTheSpellOutsideThePermissionIsRefused() = scenario(players = 3) {
        alice.battlefield(oracle)
        lands(alice, "Mountain", 6)
        alice.library(torrent, "Island")
        assertFailsWith<IllegalArgumentException> { alice.casts(torrent, x = 2, target = "bob") }
        perform(Input.Cancel(alice.id))
        expect { alice.library has torrent }
    }

    // CR 601.3: no X makes a spell without {X} one of them
    @Test
    fun aSmallSpellStaysOutsideThePermission() = scenario {
        alice.battlefield(oracle)
        lands(alice, "Forest", 6)
        alice.library(bear, "Island")
        assertFalse(castable(bear))
    }

    // ---- 2. Sagas entering together (CR 715.3b, 101.4, 616.1)

    private fun saga(name: String) = Cards.invent(name, "{1}{W}", "Enchantment — Saga", """
        Read ahead (Choose a chapter and start with that many lore counters. Add one after your draw step. Skipped chapters don't trigger.)
        I — You gain 1 life.
        II — You gain 2 life.
        III — You gain 3 life.
    """)
    private val first = saga("First Annals C57")
    private val second = saga("Second Annals C57")
    private val third = saga("Third Annals C57")
    private val interlude = Cards.invent("Grand Interlude C57", "{5}{W}{W}", "Sorcery", "Exile all enchantments. Return those cards to the battlefield under their owners' control at the beginning of the next end step.")

    // Carol's turn: she says her number first, then Alice, then Bob
    @Test
    fun readAheadNumbersAreChosenInTurnOrder() = scenario(players = 3) {
        libraries()
        carol.hand(interlude)
        alice.battlefield(first)
        bob.battlefield(second)
        carol.battlefield(third)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.castsWithoutCosts(interlude)
        allPass()
        advanceTo(TurnStep.End)
        allPass()
        val asked = mutableListOf<PlayerId>()
        while (pending is Decision.ChooseNumber) {
            asked += pending!!.player
            answer(Answer.Number(asked.size))
        }
        assertEquals(listOf(carol.id, alice.id, bob.id), asked)
        expect {
            third.counters(CounterKind.Lore) shouldBe 1
            first.counters(CounterKind.Lore) shouldBe 2
            second.counters(CounterKind.Lore) shouldBe 3
        }
    }

    // ---- 3. "Until this creature leaves the battlefield" (CR 610.3, 702.26k, 800.4a)

    private val warden = Cards.invent("Border Warden C57", "{2}{W}", "Creature — Human Soldier", "When this creature enters, exile target creature an opponent controls until this creature leaves the battlefield.", "2/3")
    private val mourner = Cards.invent("Quiet Mourner C57", "{1}{W}", "Creature — Human Cleric", "Whenever another creature leaves the battlefield, you gain 1 life.", "1/1")

    @Test
    fun whatAPhasedOutPermanentExiledReturnsWhenItsOwnerLeaves() {
        for (phased in listOf(true, false)) scenario(players = 3) {
            libraries()
            carol.battlefield(bear)
            bob.battlefield(mourner)
            alice.hand(warden)
            bob.hand(vanish)
            alice.castsWithoutCosts(warden)
            allPass()
            playOut(bear)
            expect { carol.exile has bear }
            val life = bob.life
            if (phased) {
                bob.castsWithoutCosts(vanish, target = warden)
                playOut()
                expect { carol.exile has bear }
            }
            perform(Input.Concede(alice.id))
            playOut()
            expect { carol.battlefield has bear }
            // CR 702.26k, 603.6c: but no ability triggers on the phased-out one leaving
            assertEquals(if (phased) life else life + 1, bob.life)
        }
    }

    // ---- 4. Echo and a skipped untap step (CR 702.30a, 500.11, 611.2b)

    private val hours = Cards.invent("Frozen Hours C57", "{1}{U}", "Enchantment", "Skip your untap step.")
    private val reveler = Cards.invent("Ashen Reveler C57", "{2}{R}", "Creature — Goblin",
        "Echo {2}{R} (At the beginning of your upkeep, if this came under your control since the beginning of your last upkeep, sacrifice it unless you pay its echo cost.)", "3/3")
    /** "Until your next turn, target opponent gains control of target creature you control." */
    private val loan = written("Lent Reveler C57", "{1}{R}", CardType.Sorcery, Ability.Spell(Instructions(
        targets = listOf(TargetSlot("opponent", TargetKind.Players(PlayerFilter.Opponent), Value.Fixed(1), Value.Fixed(1)), slot("creature", yours(ObjectFilter.Type(CardType.Creature)))),
        steps = listOf(Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.Target("opponent"))), Affected.Objects(Objects.Target("creature")), Duration.UntilYourNextTurn))))))

    // Lent in turn 1, it is back as turn 4 begins: that upkeep asks for its echo, turn 7's doesn't
    @Test
    fun echoIsAskedOnceWhenControlReturnsAsTheTurnBegins() = scenario(players = 3) {
        libraries()
        alice.battlefield(hours, reveler)
        lands(alice, "Mountain", 6)
        lands(bob, "Mountain", 3)
        alice.hand(loan)
        alice.castsWithoutCosts(loan, targets = listOf("bob", reveler))
        playOut()
        assertEquals(bob.id, view()[card(reveler)]!!.controller)
        // Bob pays its echo in his own upkeep
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(1, state.stack.size)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(alice.id, view()[card(reveler)]!!.controller)
        assertEquals(1, state.stack.size)
        playOut()
        expect { alice.battlefield has reveler }
        advanceTo(TurnStep.Upkeep, turn = 7)
        assertEquals(0, state.stack.size)
    }

    // ---- 5, 6. A merged permanent leaves the battlefield (CR 731.3, 731.3e)

    private val mauler = Cards.invent("Mossback Mauler C57", "{3}{G}", "Creature — Beast", "Mutate {G}", "4/4")
    private val wurm = Cards.invent("Rootcoil Wurm C57", "{5}{G}{G}", "Creature — Wurm", "When Rootcoil Wurm C57 is put into a graveyard from anywhere, shuffle it into its owner's library.", "9/9")
    private val summon = Cards.invent("Wisp Calling C57", "{W}", "Sorcery", "Create a 1/1 white Spirit creature token.")

    /** [player]'s Mauler, cast for its mutate cost, merges with their [target], [where]. */
    private fun Scenario.merges(player: ScenarioPlayer, target: String, where: String) {
        val way = CastWay(alternative = view()[card(mauler)]!!.characteristics!!.abilities.first { inst ->
            (inst.ability as? Ability.Static)?.mechanics?.any { it is Mechanic.AlternativeCost } == true }.origin)
        player.casts(mauler, way = way, target = target)
        allPass()
        assertIs<Decision.ChooseOption>(pending)
        answer(Answer.Option(where))
    }

    // CR 731.3, 603.6c: the ability is the Wurm card's in the graveyard, about that card alone, wherever it was in the merged permanent
    @Test
    fun onlyTheComponentWithTheAbilityIsShuffledIn() {
        for (where in listOf(Mutate.ON_TOP, Mutate.UNDER)) scenario(players = 3) {
            libraries()
            alice.battlefield("Forest", wurm)
            alice.hand(mauler)
            bob.hand(slay)
            merges(alice, wurm, where)
            bob.castsWithoutCosts(slay, target = if (where == Mutate.ON_TOP) mauler else wurm)
            playOut()
            expect {
                alice.library has wurm
                alice.graveyard has mauler
            }
        }
    }

    private val paleWarden = Cards.invent("Pale Warden C57", "{2}{W}", "Creature — Spirit", "If a creature an opponent controls would die, exile it instead.", "2/2")
    private val archive = Cards.invent("Ember Archive C57", "{3}", "Artifact", "If a card would be put into an opponent's graveyard from anywhere, instead exile it with a void counter on it.")

    /** Alice's Spirit token with the Mauler under it is destroyed; Carol controls the Archive, Bob the Warden. */
    private fun Scenario.tokenOverMaulerDies() {
        alice.battlefield("Forest")
        carol.battlefield(archive)
        bob.battlefield(paleWarden)
        alice.hand(summon, mauler)
        bob.hand(slay)
        alice.castsWithoutCosts(summon)
        playOut()
        merges(alice, "Spirit Token", Mutate.UNDER)
        bob.castsWithoutCosts(slay, target = "Spirit Token")
        allPass()
    }

    // CR 616.1, 731.3e: the Archive applies to the card, the Warden to the whole creature: Alice chooses which goes first
    @Test
    fun aCardReplacementOfAMergedTokenIsOneOfTheChoices() {
        for (chosen in listOf(archive, paleWarden)) scenario(players = 3) {
            tokenOverMaulerDies()
            val choice = decision<Decision.ChooseReplacement>()
            assertEquals(alice.id, choice.player)
            assertEquals(setOf(card(archive), card(paleWarden)), choice.options.map { it.source }.toSet())
            answer(Answer.Replacement(choice.options.single { it.source == card(chosen) }.index))
            playOut()
            val exiled = state.objOrThrow(card(mauler, zone = Zone.Exile))
            assertEquals(if (chosen == archive) listOf<Pair<CounterKind, Int>>(CounterKind.Named("void") to 1) else emptyList(), exiled.counters.map { it.kind to it.count })
            assertTrue(state.battlefield.none { state.objOrThrow(it).isToken })
        }
    }

    /** "If a card would be put into an opponent's graveyard from anywhere, exile it instead and you gain 1 life.": the Archive's replacement, with more to do. */
    private val ledger: String = run {
        val static = Cards.definition(archive).faces.single().abilities.single() as Ability.Static
        val replacement = (static.mechanics.single() as Mechanic.Replacement).copy(modify = emptyList(), instead = Instructions(steps = listOf(
            Step.Do(Effect.Move(Objects.EventObject(EventRole.Before), Destination(Zone.Exile), postBind = "exiled")), Step.Do(Effect.GainLife(Players.You, Value.Fixed(1))))))
        written("Ember Ledger C57", "{3}", CardType.Artifact, static.copy(mechanics = listOf(replacement)))
    }

    // CR 614.6, 731.3e: what else such a replacement does is done for the Mauler card, once
    @Test
    fun theRestOfACardReplacementIsDoneForAMergedTokensCard() = scenario(players = 3) {
        alice.battlefield("Forest")
        carol.battlefield(ledger)
        alice.hand(summon, mauler)
        bob.hand(slay)
        alice.castsWithoutCosts(summon)
        playOut()
        merges(alice, "Spirit Token", Mutate.UNDER)
        // the Wisp Calling, exiled as it resolved
        expect { carol.life shouldBe 21 }
        bob.castsWithoutCosts(slay, target = "Spirit Token")
        playOut()
        // the Mauler and the Plain Slaying
        expect {
            alice.exile has mauler
            carol.life shouldBe 23
        }
    }

    // ---- 7. An attachment that will be a creature (CR 303.4d, f, g, 301.5e)

    private val animate = animates("Animate the Forge C57", ObjectFilter.Type(CardType.Artifact))
    private val chain = Cards.invent("Snare Chain C57", "{2}", "Artifact — Equipment", "Whenever this Equipment becomes attached to a creature, you gain 1 life.\nEquip {1}")
    private val squire = Cards.invent("Armory Squire C57", "{1}{W}", "Creature — Human", "When this creature enters, return target Equipment card from your graveyard to the battlefield attached to this creature.", "1/1")
    /** "Create a token that's a copy of target Equipment you control attached to target creature." */
    private val copyist = written("Anvil Copying C57", "{1}{W}", CardType.Sorcery, Ability.Spell(Instructions(
        targets = listOf(slot("equipment", yours(ObjectFilter.Sub(Subtype("Equipment")))), slot("creature", ObjectFilter.Type(CardType.Creature))),
        steps = listOf(Step.Do(Effect.CreateToken(TokenSpec.CopyOf(Objects.Target("equipment")), Value.Fixed(1), Players.You, attachedTo = Recipients(objects = Objects.Target("creature"))))))))

    @Test
    fun anEquipmentThatWillBeACreatureEntersUnattached() {
        for (animated in listOf(true, false)) scenario(players = 3) {
            if (animated) alice.battlefield(animate)
            alice.graveyard(chain)
            alice.hand(squire)
            alice.castsWithoutCosts(squire)
            playOut(chain)
            expect {
                alice.battlefield has chain
                alice.life shouldBe if (animated) 20 else 21
            }
            assertEquals(if (animated) null else TargetRef.Object(card(squire)), state.objOrThrow(card(chain)).attachedTo)
        }
    }

    // CR 301.5e: a token too
    @Test
    fun anEquipmentTokenThatWillBeACreatureEntersUnattached() {
        for (animated in listOf(true, false)) scenario(players = 3) {
            if (animated) alice.battlefield(animate)
            alice.battlefield(chain, bear)
            alice.hand(copyist)
            alice.castsWithoutCosts(copyist, targets = listOf(chain, bear))
            playOut()
            expect { alice.life shouldBe if (animated) 20 else 21 }
            assertEquals(1, state.battlefield.map { state.objOrThrow(it) }.count { it.isToken && (it.attachedTo == null) == animated })
        }
    }

    // ---- 8. An Equipment token for an undefined object (CR 301.5e): already so

    @Test
    fun anEquipmentTokenForAPhasedOutCreatureIsCreatedUnattached() = scenario(players = 3) {
        alice.battlefield(chain, bear)
        alice.hand(copyist)
        bob.hand(vanish)
        alice.castsWithoutCosts(copyist, targets = listOf(chain, bear))
        bob.castsWithoutCosts(vanish, target = bear)
        playOut()
        assertNull(state.battlefield.map { state.objOrThrow(it) }.single { it.isToken }.attachedTo)
    }

    private val spirits = animates("Waking Tapestries C57", ObjectFilter.Type(CardType.Enchantment))
    private val veil = Cards.invent("Quiet Veil C57", "{1}{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val mend = Cards.invent("Mended Veil C57", "{1}{W}", "Sorcery", "Return target Aura card from your graveyard to the battlefield.")

    // CR 303.4d, g: it can enchant nothing, so it stays in the graveyard
    @Test
    fun anAuraThatWillBeACreatureStaysWhereItIs() {
        for (animated in listOf(true, false)) scenario(players = 3) {
            if (animated) alice.battlefield(spirits)
            alice.battlefield(bear)
            alice.graveyard(veil)
            alice.hand(mend)
            alice.castsWithoutCosts(mend, target = veil)
            val was = card(veil)
            playOut(bear)
            assertEquals(!animated, state.obj(was) == null)
            if (!animated) assertEquals<TargetRef?>(TargetRef.Object(card(bear)), state.objOrThrow(card(veil)).attachedTo)
        }
    }

    // ---- 9. "Sacrifice a creature, an artifact, and a land." (CR 609.3, 101.3)

    private val hound = Cards.invent("Brass Hound C57", "{3}", "Artifact Creature — Dog", "", "2/2")
    private val tithe = Cards.invent("Grim Tithe C57", "{1}{B}", "Sorcery", "Sacrifice a creature, an artifact, and a land.")

    // The Hound is the only artifact, so the Bear is the creature: all three are sacrificed
    @Test
    fun asManyAsCanBeAreSacrificed() = scenario {
        alice.battlefield(hound, bear, "Swamp")
        alice.hand(tithe)
        alice.castsWithoutCosts(tithe)
        playOut(hound, "Swamp", bear)
        expect {
            alice.graveyard has hound
            alice.graveyard has bear
            alice.graveyard has "Swamp"
        }
    }

    // CR 609.3: with two creatures, one of them an artifact, and no land, two are; two creatures that aren't artifacts can't both be
    @Test
    fun onlyOneIsSacrificedAsEach() = scenario {
        alice.battlefield(hound, bear, "Swamp")
        alice.battlefield(mourner)
        alice.hand(tithe)
        alice.castsWithoutCosts(tithe)
        allPass()
        assertFailsWith<IllegalArgumentException> { alice.chooses(bear, mourner, "Swamp") }
        alice.chooses(hound, mourner, "Swamp")
        expect { alice.battlefield has bear }
    }

    // ---- 10. Ending the turn (CR 725.1b, 603.2c)

    private val keeper = Cards.invent("Archive Keeper C57", "{2}{W}", "Creature — Human", "Whenever one or more cards are put into exile during your turn, you gain 1 life.", "2/2")
    private val dusk = Cards.invent("Sudden Dusk C57", "{4}{U}{U}", "Instant", "End the turn.")
    private val ash = Cards.invent("Bolt of Ash C57", "{R}", "Instant", "Bolt of Ash C57 deals 3 damage to any target.")

    // The three spells, the one that ends the turn among them, are exiled at once
    @Test
    fun endingTheTurnExilesTheStackAtOnce() = scenario(players = 3) {
        libraries()
        alice.battlefield(keeper)
        alice.hand(dusk)
        bob.hand(ash)
        carol.hand(vanish)
        bob.castsWithoutCosts(ash, target = "alice")
        carol.castsWithoutCosts(vanish, target = keeper)
        alice.castsWithoutCosts(dusk)
        allPass()
        playOut()
        expect {
            alice.exile has dusk
            bob.exile has ash
            carol.exile has vanish
            alice.life shouldBe 21
        }
    }
}
