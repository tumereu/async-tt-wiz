package arcanum.engine.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.Each
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 64, played: which prevention is used up (CR 616.1e), unattaching as a cost (701.3d, 601.2h), attaching several
 * objects at once and attaching what already is attached (701.3a, b), tokens created together (701.7a, 614.5, 616.1, 101.4) and spells countered together
 * (701.6a, 608.2f). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes64ScenariosTest {
    private val bear = Cards.invent("Marsh Bear C64", "{1}{G}", "Creature — Bear", "", "2/2")
    private val goblin = Cards.invent("Gully Goblin C64", "{R}", "Creature — Goblin", "", "1/1")
    private val ogre = Cards.invent("Hill Ogre C64", "{4}{R}", "Creature — Ogre", "", "5/5")
    private val wall = Cards.invent("Mud Wall C64", "{1}{W}", "Creature — Wall", "Defender", "0/8")

    private fun Scenario.libraries(count: Int = 10) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.idOf(name: String): ObjectId = (target(name) as TargetRef.Object).id
    private fun Scenario.hostOf(name: String): TargetRef? = state.objOrThrow(idOf(name)).attachedTo
    private fun Scenario.tokens(of: PlayerId? = null): List<String> = state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken && (of == null || (it.controller ?: it.owner) == of) }
        .map { it.definition.faces.first().name }.sorted()

    // ---- 1. A prevention used up beside another

    private val ward = Cards.invent("Mending Ward C64", "{W}", "Instant", "Prevent the next 3 damage that would be dealt to you this turn.")
    private val stay = Cards.invent("Stay the Blow C64", "{W}", "Instant", "The next time target creature would deal damage this turn, prevent that damage.")
    private val brute = Cards.invent("Ember Brute C64", "{4}{R}", "Creature — Elemental", "{R}: This creature deals 1 damage to any target.", "6/6")

    // CR 616.1e: both would be used, so Alice says which; the other is still there for the later damage
    @Test
    fun whichPreventionIsUsedUpIsAsked() = listOf("Prevent the next 3" to 20, "The next time" to 17).forEach { (first, life) -> scenario(players = 3) {
        libraries()
        bob.battlefield(brute, "Mountain")
        alice.hand(ward, stay)
        turn(active = bob, priority = alice)
        alice.castsWithoutCosts(ward)
        alice.castsWithoutCosts(stay, target = brute)
        playOut()
        bob.activatesWithoutCosts(brute, target = "alice")
        resolve()
        val d = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, d.player)
        answer(Answer.Replacement(d.options.first { it.text.orEmpty().startsWith(first) }.index))
        assertEquals(20, alice.life)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(brute, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        allPass()
        // with both left she is asked again, and has Stay the Blow prevent all 6
        (pending as? Decision.ChooseReplacement)?.let { again -> answer(Answer.Replacement(again.options.first { it.text.orEmpty().startsWith("The next time") }.index)) }
        assertEquals(TurnStep.CombatDamage, state.turn.step)
        assertEquals(life, alice.life)
    } }

    // ---- 2, 3. Unattaching an Equipment as a cost

    private val maul = Cards.invent("Storm Maul C64", "{1}{R}", "Artifact — Equipment", """
        Equipped creature gets +3/+0.
        Equipped creature has "{1}{R}, {T}, Unattach Storm Maul C64: It deals 3 damage to any target. Return Storm Maul C64 to its owner's hand."
        Equip {2}
    """)
    private val hush = Cards.invent("Hush the Spark C64", "{U}", "Instant", "Counter target activated ability.")
    private val furnace = Cards.invent("Scrap Furnace C64", "{2}", "Artifact", "Sacrifice an artifact: Add {C}{C}.")
    /** Itself no artifact, so it can't be the one sacrificed. */
    private val kiln = Cards.invent("Bone Kiln C64", "{2}", "Creature — Construct", "Sacrifice an artifact: Add {C}{C}.", "1/1")
    private val loosened = Cards.invent("Loose Straps C64", "{W}", "Enchantment", "Whenever an Equipment you control becomes unattached from a creature, you gain 1 life.")

    // CR 701.3d, 602.2b, 601.2h: it is unattached as the cost is paid, and stays so when the ability is countered
    @Test
    fun theEquipmentIsUnattachedAsTheCostIsPaid() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear, maul, loosened, "Mountain", "Mountain")
        attach(maul, bear)
        bob.battlefield("Island")
        bob.hand(hush)
        expect { bear.power shouldBe 5 }
        alice.activates(bear, target = "bob")
        assertNull(hostOf(maul))
        expect { bear.power shouldBe 2 }
        while (state.stack.size > 1) allPass()
        assertEquals(21, alice.life)
        alice.passes()
        val ability = state.stack.last()
        bob.casts(hush)
        answer(Answer.Targets(listOf(TargetRef.Object(ability))))
        playOut()
        assertEquals(20, bob.life)
        assertNull(hostOf(maul))
        expect { alice.battlefield has maul }
    }

    // CR 601.2g, h, 118.3: the Maul sacrificed for mana can't be unattached, so the ability can't be paid for with it
    @Test
    fun anEquipmentSacrificedForManaCantBeUnattached() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear, maul, furnace, "Mountain")
        attach(maul, bear)
        // the Furnace can still sacrifice itself
        alice.activates(bear, target = "bob")
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        assertNull(hostOf(maul))
        expect { alice.battlefield has maul }
        playOut()
        assertEquals(17, bob.life)
        expect { alice.graveyard has furnace }
    }

    // CR 118.3: with nothing but the Maul to sacrifice there is no way to pay
    @Test
    fun withOnlyTheEquipmentToSacrificeNothingPays() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear, maul, kiln, "Mountain")
        attach(maul, bear)
        alice.activates(bear, target = "bob")
        val d = decision<Decision.ManaPayment>()
        assertEquals(emptyList(), d.suggestion)
        assertTrue(d.options.filterIsInstance<ManaUse.Ability>().none { it.source == idOf(kiln) }, "${d.options}")
        assertEquals(TargetRef.Object(idOf(bear)), hostOf(maul))
    }

    // ---- 4. Several attached by one instruction

    private val harness = Cards.invent("Warding Harness C64", "{2}", "Artifact — Equipment", "Equipped creature has protection from red.\nEquip {2}")
    private val blade = Cards.invent("Ember Blade C64", "{R}", "Artifact — Equipment", "Equipped creature gets +2/+0.\nWhenever this Equipment becomes attached to a creature, you gain 1 life.\nEquip {1}")
    private val spear = Cards.invent("Plain Spear C64", "{1}", "Artifact — Equipment", "Equipped creature gets +2/+0.\nEquip {1}")
    private val pike = Cards.invent("Plain Pike C64", "{1}", "Artifact — Equipment", "Equipped creature gets +2/+0.\nEquip {1}")
    private val quartermaster = Cards.invent("Quartermaster C64", "{2}{W}", "Creature — Human",
        "At the beginning of combat on your turn, you may attach any number of Equipment you control to target creature you control.", "1/1")
    private val cheer = Cards.invent("Loud Cheer C64", "{W}", "Enchantment", "Whenever an Equipment you control becomes attached to a creature with power 6 or greater, you gain 1 life.")

    // CR 701.3a, b, 608.2c, 704.5n: both become attached, whatever the first gives; the Blade then falls off and equips nothing
    @Test
    fun allAreJudgedBeforeAnyIsAttached() = scenario(players = 3) {
        libraries()
        alice.battlefield(quartermaster, bear, goblin, harness, blade)
        attach(blade, goblin)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut(bear, harness, blade)
        assertEquals(21, alice.life)
        assertNull(hostOf(blade))
        assertEquals(TargetRef.Object(idOf(bear)), hostOf(harness))
        expect { goblin.power shouldBe 1 }
    }

    // CR 603.2, 701.3a: as each becomes attached, the other is attached too: both see a creature with power 6
    @Test
    fun theyBecomeAttachedAtTheSameTime() = scenario(players = 3) {
        libraries()
        alice.battlefield(quartermaster, bear, spear, pike, cheer)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut(bear, spear, pike)
        expect { bear.power shouldBe 6 }
        assertEquals(22, alice.life)
    }

    // ---- 5, 6. Attaching what is attached already

    private val captain = Cards.invent("Forge Captain C64", "{3}{R}", "Creature — Dwarf",
        "When this creature enters, attach any number of target Equipment you control to target creature you control. When one or more Equipment become attached to that creature this way, that creature deals damage equal to its power to up to one target creature.", "2/2")

    // CR 701.3b, 603.12: nothing became attached, so nothing triggers; with one that moves it does, the other attached all along
    @Test
    fun onlyWhatBecomesAttachedTriggers() = listOf(false, true).forEach { another -> scenario(players = 3) {
        libraries()
        alice.battlefield(ogre, spear, *(if (another) arrayOf(pike) else emptyArray()))
        attach(spear, ogre)
        bob.battlefield(wall)
        alice.hand(captain)
        alice.castsWithoutCosts(captain)
        playOut(wall, ogre, spear, *(if (another) arrayOf(pike) else emptyArray()))
        if (another) expect { bob.graveyard has wall } else assertEquals(0, state.objOrThrow(idOf(wall)).damage)
    } }

    private val fury = Cards.invent("Borrowed Fury C64", "{2}{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. You may attach an Equipment you control to that creature. If you do, unattach it at the beginning of the next end step.")

    // CR 701.3b, 608.2c: it was attached there already, so she didn't attach it and it stays at the end step
    @Test
    fun anEquipmentAlreadyThereIsNotUnattached() = listOf(true, false).forEach { already -> scenario(players = 3) {
        libraries()
        bob.battlefield(bear)
        alice.battlefield(spear)
        if (already) attach(spear, bear)
        alice.hand(fury)
        alice.castsWithoutCosts(fury, target = bear)
        playOut(spear)
        assertEquals(TargetRef.Object(idOf(bear)), hostOf(spear))
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(if (already) TargetRef.Object(idOf(bear)) else null, hostOf(spear))
    } }

    // ---- 7, 8, 10. Tokens created together

    private val registrar = Cards.invent("Quarter Registrar C64", "{1}{W}", "Enchantment", "Whenever one or more tokens you control enter, you gain 1 life.")
    private val steward = Cards.invent("Larder Steward C64", "{2}{G}", "Creature — Halfling", "If one or more tokens would be created under your control, those tokens plus an additional Food token are created instead.", "1/1")
    private val company = Cards.invent("Mixed Company C64", "{3}{G}{W}", "Sorcery",
        "Create a 2/2 white Knight creature token with vigilance, a 3/3 green Centaur creature token, and a 4/4 green Rhino creature token with trample.")
    private val picnic = Cards.invent("Forest Picnic C64", "{1}{G}", "Sorcery", "Create a 1/1 green Squirrel creature token and a Treasure token.")
    private val courses = Cards.invent("Two Courses C64", "{1}{G}", "Sorcery", "Create a Clue token, then create a Treasure token.")
    private val sowing = Cards.invent("Second Sowing C64", "{2}{G}{G}", "Sorcery", "For each token you control, create a token that's a copy of that permanent.")
    private val cabinet = Cards.invent("Kennel Cabinet C64", "{2}{G}", "Enchantment",
        "If you would create one or more tokens, you may instead create that many 2/2 green Cat creature tokens with haste or that many 3/1 green Dog creature tokens with vigilance.")
    private val bargain = Cards.invent("Dreadful Bargain C64", "{3}{B}{B}", "Instant",
        "Destroy all creatures. For each creature destroyed this way, its controller creates a 2/2 black Phyrexian creature token.")

    // CR 701.7a, 603.2c, 614.5: one event, one Food and one trigger
    @Test
    fun tokensOfSeveralKindsAreCreatedAtOnce() = listOf(company to listOf("Centaur", "Food", "Knight", "Rhino"), picnic to listOf("Food", "Squirrel", "Treasure")).forEach { (card, made) ->
        scenario(players = 3) {
            libraries()
            alice.battlefield(registrar, steward)
            alice.hand(card)
            alice.castsWithoutCosts(card)
            playOut()
            assertEquals(made, tokens().map { it.removeSuffix(" Token") })
            assertEquals(21, alice.life)
        }
    }

    /** "For each opponent, create a 1/1 green Squirrel creature token and a Treasure token." */
    private val rounds = Cards.definition(picnic).let { d ->
        Cards.define("Merry Rounds C64", d.copy(faces = d.faces.map { f -> f.copy(name = "Merry Rounds C64", abilities = f.abilities.map { a ->
            if (a !is Ability.Spell) a else a.copy(instructions = a.instructions.copy(steps = listOf(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", a.instructions.steps))))
        }) }))
    }

    // CR 608.2f: both kinds for every opponent are one event
    @Test
    fun severalKindsForEachAreOneEvent() = scenario(players = 3) {
        libraries()
        alice.battlefield(registrar, steward)
        alice.hand(rounds)
        alice.castsWithoutCosts(rounds)
        playOut()
        assertEquals(listOf("Food", "Squirrel", "Squirrel", "Treasure", "Treasure"), tokens().map { it.removeSuffix(" Token") })
        assertEquals(21, alice.life)
    }

    // CR 608.2c: two instructions are two events
    @Test
    fun thenCreateIsAnotherEvent() = scenario(players = 3) {
        libraries()
        alice.battlefield(registrar, steward)
        alice.hand(courses)
        alice.castsWithoutCosts(courses)
        playOut()
        assertEquals(4, tokens().size)
        assertEquals(22, alice.life)
    }

    // CR 608.2f, 614.5: the tokens made for each are one event, which the replacement applies to once
    @Test
    fun aReplacementAppliesOnceToTheTokensForEach() = scenario(players = 3) {
        libraries()
        alice.hand(company, sowing, steward, registrar)
        listOf(company, steward, registrar).forEach { alice.castsWithoutCosts(it); playOut() }
        alice.castsWithoutCosts(sowing)
        playOut()
        assertEquals(listOf("Centaur", "Centaur", "Food", "Knight", "Knight", "Rhino", "Rhino"), tokens().map { it.removeSuffix(" Token") })
        assertEquals(21, alice.life)
    }

    // CR 614.5: asked once what they are instead, for all of them
    @Test
    fun whatTheyAreInsteadIsAskedOnce() = scenario(players = 3) {
        libraries()
        alice.hand(company, sowing, cabinet)
        listOf(company, cabinet).forEach { alice.castsWithoutCosts(it); playOut() }
        alice.castsWithoutCosts(sowing)
        resolve()
        val d = decision<Decision.ChooseOption>()
        answer(Answer.Option(d.options.first { "Cat" in it }))
        assertNull(pending)
        assertEquals(3, tokens().count { it.startsWith("Cat") })
        assertEquals(6, tokens().size)
    }

    // CR 616.1, 101.4: on Bob's turn he chooses first, though Carol's creature has been there longer
    @Test
    fun thePlayersChooseAboutTheirTokensInTurnOrder() = scenario(players = 3) {
        val carol: ScenarioPlayer = players[2]
        libraries()
        carol.battlefield(bear, cabinet)
        bob.battlefield(goblin, cabinet, ogre)
        alice.hand(bargain)
        turn(active = bob)
        bob.passes()
        carol.passes()
        alice.castsWithoutCosts(bargain)
        resolve()
        val asked = mutableListOf<PlayerId>()
        while (pending is Decision.ChooseOption) {
            val d = decision<Decision.ChooseOption>()
            asked += d.player
            answer(Answer.Option(d.options.first { (if (d.player == bob.id) "Dog" else "Cat") in it }))
        }
        assertEquals(listOf(bob.id, carol.id), asked)
        assertEquals(listOf(2, 1), listOf(tokens(bob.id).count { it.startsWith("Dog") }, tokens(carol.id).count { it.startsWith("Cat") }))
        assertEquals(3, tokens().size)
    }

    // ---- 9. Spells countered together

    private val choir = Cards.invent("Grave Choir C64", "{2}{B}", "Enchantment", "Whenever one or more creature cards are put into graveyards from anywhere, draw a card.")
    private val refusal = Cards.invent("Whirling Refusal C64", "{2}{U}", "Instant", "For each spell and ability your opponents control, counter it unless its controller pays {4}.")
    private val lurker = Cards.invent("Reed Lurker C64", "{1}{G}", "Creature — Frog", "Flash", "2/1")

    // CR 608.2e, f, 603.2c: the spells nobody paid for are countered at the same time, an ability with them
    @Test
    fun theUnpaidSpellsAreCounteredTogether() = scenario(players = 3) {
        val carol = players[2]
        libraries()
        alice.battlefield(choir)
        alice.hand(refusal)
        bob.hand(bear, lurker)
        bob.battlefield(brute)
        carol.hand(lurker)
        turn(active = bob)
        bob.castsWithoutCosts(bear)
        bob.castsWithoutCosts(lurker)
        bob.activatesWithoutCosts(brute, target = "alice")
        bob.passes()
        carol.castsWithoutCosts(lurker)
        carol.passes()
        alice.castsWithoutCosts(refusal)
        playOut(may = false)
        assertEquals(1, alice.hand.size)
        assertEquals(20, alice.life)
        assertEquals(listOf(2, 1), listOf(bob, carol).map { p -> state.player(p.id).graveyard.size })
        assertTrue(state.stack.isEmpty() && Engine.view(state)[idOf(brute)] != null)
    }
}
