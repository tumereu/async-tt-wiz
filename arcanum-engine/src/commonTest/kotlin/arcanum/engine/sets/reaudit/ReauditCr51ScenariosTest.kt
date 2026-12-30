package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.GameObject
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 51 (from an independent review of the week's fixes), played: a token's own control replacement before copy effects
 * (CR 616.1b, c), the order of choices about one event (CR 616.1, 101.4), cards put into a library as another is shuffled into it (CR 701.24g), a
 * cloaked card entering with ward (CR 701.58a), priority after a land with flash (CR 117.4), lethal damage assigned together (CR 510.1e, 702.19b, c)
 * and declining to assist (CR 702.132a). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr51ScenariosTest {
    private val ox = Cards.invent("Pasture Ox C51", "{1}{W}", "Creature — Ox", "", "2/6")
    private val wolf = Cards.invent("Ridge Wolf C51", "{1}{G}", "Creature — Wolf", "", "2/5")
    private val recall = Cards.invent("Quick Tide C51", "{U}", "Instant", "Return target creature to its owner's hand.")

    private fun Scenario.libraries(count: Int = 25) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.token(): GameObject = state.battlefield.map { state.objOrThrow(it) }.single { it.isToken }
    private fun Scenario.nameOfToken() = view()[token().id]?.characteristics?.name
    private fun Scenario.controllerOfToken(): PlayerId? = view()[token().id]?.controller

    /** Answers each choice of which replacement applies first with the first one offered; the players asked, in order. */
    private fun Scenario.replacementChoosers(): List<PlayerId> {
        val asked = mutableListOf<PlayerId>()
        while (true) {
            val d = pending as? Decision.ChooseReplacement ?: return asked
            asked += d.player
            answer(Answer.Replacement(d.options.first().index))
        }
    }

    // ---- 2. A token's own "enters under the control of an opponent" and copy effects (CR 616.1b, c, f)

    private val mold = Cards.invent("Primal Mold C51", "{4}{G}", "Creature — Shapeshifter", "Creatures you control enter as a copy of this creature.", "4/4")
    private val turncoat = Cards.invent("Turncoat Ogre C51", "{1}{R}", "Creature — Ogre", "This creature enters under the control of an opponent of your choice.", "3/3")
    private val likeness = Cards.invent("Borrowed Likeness C51", "{1}{U}", "Sorcery", "Create a token that's a copy of target creature.")

    /** Alice makes a token copy of Carol's Ogre and has it enter under [opponent]. */
    private fun Scenario.copiesTheOgre(opponent: ScenarioPlayer) {
        alice.castsWithoutCosts(likeness, target = turncoat)
        resolve()
        val d = decision<Decision.ChoosePlayer>()
        assertEquals(alice.id, d.player)
        assertEquals(setOf(bob.id, carol.id), d.options.toSet())
        answer(Answer.Player(opponent.id))
        assertNull(pending)
    }

    // CR 616.1b: under Bob's control, Alice's Mold doesn't apply to it
    @Test
    fun aTokensControllerIsDecidedBeforeWhatItCopies() = scenario(players = 3) {
        alice.battlefield(mold)
        carol.battlefield(turncoat)
        alice.hand(likeness)
        copiesTheOgre(bob)
        assertEquals(turncoat to bob.id, nameOfToken() to controllerOfToken())
    }

    // CR 616.1c, f: Bob's Mold applies to the token that would enter under him now
    @Test
    fun aCopyEffectOfTheNewControllerApplies() = scenario(players = 3) {
        bob.battlefield(mold)
        carol.battlefield(turncoat)
        alice.hand(likeness)
        copiesTheOgre(bob)
        assertEquals(mold to bob.id, nameOfToken() to controllerOfToken())
    }

    // CR 616.1b: right before the fix too: with no copy effect about
    @Test
    fun aTokenEntersUnderTheOpponentChosen() = scenario(players = 3) {
        bob.battlefield(mold)
        carol.battlefield(turncoat)
        alice.hand(likeness)
        copiesTheOgre(carol)
        assertEquals(turncoat to carol.id, nameOfToken() to controllerOfToken())
    }

    // ---- 3. Choices about one damage event in turn order (CR 616.1, 101.4)

    private val forge = Cards.invent("Twofold Forge C51", "{3}{R}", "Enchantment",
        "If a source would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.")
    private val standard = Cards.invent("Cinder Standard C51", "{2}{R}", "Enchantment",
        "If a source you control would deal damage to a permanent or player, it deals that much damage plus 2 to that permanent or player instead.")
    private val rain = Cards.invent("Ash Rain C51", "{1}{R}", "Instant", "Ash Rain C51 deals 1 damage to each creature.")

    @Test
    fun replacementsOfDamageAreChosenInTurnOrder() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(forge, standard)
        carol.battlefield(ox)
        bob.battlefield(wolf)
        alice.hand(rain)
        alice.castsWithoutCosts(rain)
        resolve()
        assertEquals(listOf(bob.id, carol.id), replacementChoosers())
    }

    // The combat damage step's too: the attacker declared first attacks Carol, after Bob in turn order
    @Test
    fun replacementsOfCombatDamageAreChosenInTurnOrder() = scenario(players = 3) {
        libraries()
        alice.battlefield(forge, standard, ox, wolf)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(ox), TargetRef.Player(carol.id)), Attack(card(wolf), TargetRef.Player(bob.id)))))
        var guard = 20
        while (pending == null && guard-- > 0) allPass()
        assertEquals(listOf(bob.id, carol.id), replacementChoosers())
    }

    // ---- 4. Cards of several owners entering under one player (CR 616.1, 101.4)

    private val dire = Cards.invent("Dire Mold C51", "{5}{G}", "Creature — Shapeshifter", "Creatures you control enter as a copy of this creature.", "6/6")
    private val rise = Cards.invent("Rise of the Forgotten C51", "{7}{B}{B}", "Sorcery", "Put all creature cards from all graveyards onto the battlefield under your control.")

    // Alice, the second in seat order, is the active player: Carol, then Dave, then Bob
    @Test
    fun ownersChooseWhichReplacementAppliesInTurnOrder() = scenario(players = 4) {
        val dave = players[3]
        turn(number = 2, active = bob)
        bob.battlefield(mold, dire)
        bob.hand(rise)
        alice.graveyard(ox)
        carol.graveyard(wolf)
        dave.graveyard(ox)
        bob.castsWithoutCosts(rise)
        resolve()
        assertEquals(listOf(carol.id, dave.id, alice.id), replacementChoosers())
        assertNull(pending)
        assertEquals(5, state.battlefield.count { view()[it]?.controller == bob.id })
    }

    // CR 614.12a: what is chosen as they enter is the new controller's, whoever owns them: asked in the order given
    @Test
    fun choicesAsTheyEnterAreTheirNewControllers() = scenario(players = 3) {
        val herald = Cards.invent("Prism Herald C51", "{2}{W}", "Creature — Human", "As this creature enters, choose a color.", "2/2")
        val envoy = Cards.invent("Prism Envoy C51", "{2}{W}", "Creature — Human", "As this creature enters, choose a color.", "3/3")
        turn(number = 2, active = bob)
        bob.hand(rise)
        alice.graveyard(herald)
        carol.graveyard(envoy)
        bob.castsWithoutCosts(rise)
        resolve()
        repeat(2) {
            assertEquals(bob.id, pending?.player)
            answer(Answer.ColorChoice(Color.Red))
        }
        expect { bob.battlefield has herald; bob.battlefield has envoy }
    }

    // ---- 5, 6. A shuffle at the same time leaves the cards put on top or on the bottom there (CR 701.24g)

    private val vault = Cards.invent("Deepvault Giant C51", "{7}", "Creature — Giant",
        "If Deepvault Giant C51 would be put into a graveyard from anywhere, reveal Deepvault Giant C51 and shuffle it into its owner's library instead.", "8/8")
    private val others = arrayOf("Mountain", "Forest", "Swamp", "Plains", "Mountain", "Forest", "Swamp", "Plains", "Mountain")

    /** Alice casts [spell] with the Giant, a Wolf and an Ox on top of her library, then chooses [picks] one after another. */
    private fun Scenario.sorts(spell: String, vararg picks: String) {
        alice.library(vault, wolf, ox, *others)
        alice.hand(spell)
        alice.castsWithoutCosts(spell)
        resolve()
        picks.forEach { alice.chooses(it) }
        assertNull(pending)
    }

    @Test
    fun aCardPutOnTheBottomStaysThereThroughAShuffle() {
        val insight = Cards.invent("Moment of Insight C51", "{1}{U}", "Instant",
            "Look at the top three cards of your library. Put one of those cards into your hand, one into your graveyard, and one on the bottom of your library.")
        val clarity = Cards.invent("Moment of Clarity C51", "{1}{U}", "Instant",
            "Look at the top three cards of your library. Put one of those cards into your hand, one on the bottom of your library, and one into your graveyard.")
        for (seed in 1L..4L) listOf(insight to vault, clarity to ox).forEach { (spell, second) ->
            scenario(seed = seed) {
                sorts(spell, wolf, second)
                expect {
                    alice.hand has wolf
                    alice.library.names.last() shouldBe ox
                    alice.library has vault
                    alice.library.size shouldBe 11
                    alice.graveyard lacks vault
                }
            }
        }
    }

    @Test
    fun aCardPutOnTopStaysThereThroughAShuffle() {
        val sift = Cards.invent("Sift the Shelves C51", "{U}", "Sorcery",
            "Look at the top three cards of your library. Put one of them on top of your library and the rest into your graveyard.")
        for (seed in 1L..4L) scenario(seed = seed) {
            sorts(sift, wolf)
            expect {
                alice.library.names.first() shouldBe wolf
                alice.library has vault
                alice.library.size shouldBe 11
                alice.graveyard has ox
            }
        }
    }

    // ---- 7. A cloaked card has ward as it enters (CR 701.58a, 614.12, 603.6a)

    private val withWardEnters = EventPattern.ZoneChange(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature), ObjectFilter.HasKeyword(Keyword.Ward.Kind))),
        to = Zone.Battlefield)

    /** An enchantment with [ability], written as the model: no card has had these wordings yet. */
    private fun enchantment(name: String, ability: Ability) = Cards.define(name, CardDefinition(Layout.Normal,
        listOf(FaceDefinition(name, ManaCost.parse("{1}{U}"), types = listOf(CardType.Enchantment), abilities = listOf(ability)))))

    /** "Creatures with ward enter tapped." */
    private val gate = enchantment("Wardbreaker Gate C51", Ability.Static(listOf(Mechanic.Replacement(withWardEnters, modify = listOf(Modification.EntersTapped))),
        affects = Affected.Objects(Objects.Self)))
    /** "Whenever a creature with ward enters, you gain 2 life." */
    private val warder = enchantment("Warding Scribe C51", Ability.Triggered(Trigger.On(listOf(withWardEnters)),
        Instructions(steps = listOf(Step.Do(Effect.GainLife(Players.You, Value.Fixed(2)))))))
    private val shroud = Cards.invent("Shrouding Rite C51", "{2}{U}", "Sorcery", "Cloak the top card of your library.")
    private val stir = Cards.invent("Stirring Rite C51", "{2}{G}", "Sorcery", "Manifest the top card of your library.")

    @Test
    fun aCloakedCardEntersWithWard() = scenario {
        alice.library(ox, "Island", "Island")
        alice.battlefield(warder)
        bob.battlefield(gate)
        alice.hand(shroud)
        alice.castsWithoutCosts(shroud)
        playOut()
        assertTrue(state.objOrThrow(card(ox, zone = Zone.Battlefield)).tapped)
        expect { alice.life shouldBe 22 }
    }

    // CR 701.40a: a manifested one has none (nor did it before)
    @Test
    fun aManifestedCardEntersWithoutWard() = scenario {
        alice.library(ox, "Island", "Island")
        alice.battlefield(warder)
        bob.battlefield(gate)
        alice.hand(stir)
        alice.castsWithoutCosts(stir)
        playOut()
        val there = state.objOrThrow(card(ox, zone = Zone.Battlefield))
        assertEquals(true to false, there.faceDown to there.tapped)
        expect { alice.life shouldBe 20 }
    }

    // ---- 8. A land with flash whose entering asks something (CR 117.3c, 117.4)

    private val prism = Cards.invent("Sudden Prism C51", null, "Land", "Flash\nAs this land enters, choose a color.\n{T}: Add one mana of the chosen color.")

    @Test
    fun theOthersGetPriorityAfterALandWithFlash() = scenario(players = 3) {
        libraries()
        alice.battlefield("Island")
        bob.battlefield("Island", ox)
        carol.battlefield(wolf)
        alice.hand(recall, prism)
        bob.hand(recall)
        turn(step = TurnStep.Upkeep)
        alice.casts(recall, target = ox)
        alice.passes()
        bob.casts(recall, target = wolf)
        bob.passes()
        carol.passes()
        assertEquals(alice.id, state.priority.holder)
        alice.plays(prism)
        alice.answers(Answer.ColorChoice(Color.Blue))
        assertEquals(alice.id, state.priority.holder)
        alice.passes()
        assertEquals(2 to bob.id, state.stack.size to state.priority.holder)
        bob.passes()
        assertEquals(2 to carol.id, state.stack.size to state.priority.holder)
        carol.passes()
        assertEquals(1, state.stack.size)
        expect { carol.hand has wolf }
    }

    // ---- 9. Lethal damage several creatures with trample assign together (CR 510.1e, 702.19b, c)

    private val warden = Cards.invent("Gate Warden C51", "{3}{W}", "Creature — Giant Soldier", "This creature can block any number of creatures.", "1/6")
    private val raider = Cards.invent("Tusked Raider C51", "{4}{G}", "Creature — Boar",
        "Trample\nWhenever this creature deals combat damage to a player, you gain 3 life.", "5/5")
    private val rhino = Cards.invent("Rampaging Rhino C51", "{3}{G}{G}", "Creature — Rhino", "Trample", "5/5")
    private val elder = Cards.invent("Hornbeast Elder C51", "{5}{G}", "Creature — Beast", "Trample", "7/7")
    private val viper = Cards.invent("Charging Viper C51", "{2}{G}", "Creature — Snake", "Deathtouch, trample", "3/3")

    /** Alice attacks with [attackers]; Bob makes [blocks]; to the first damage decision. */
    private fun Scenario.fight(attackers: List<String>, vararg blocks: Pair<String, String>, defender: String? = null) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers.toTypedArray(), defender = defender)
        advanceTo(TurnStep.DeclareBlockers)
        if (blocks.isNotEmpty() || state.priority.holder == null) bob.blocks(*blocks)
        allPass()
    }

    private fun Scenario.divides(source: String, vararg shares: Pair<String, Int>) {
        assertEquals(card(source), decision<Decision.Divide>().source)
        answer(Answer.Division(shares.map { (to, n) -> Share(if (to == "bob") TargetRef.Player(bob.id) else target(to), n) }))
    }

    // CR 510.1e: 1 from the Raider and the Rhino's 5 are the Warden's 6: the Rhino's damage has no choice left
    @Test
    fun theFirstTramplerReliesOnTheNext() = scenario {
        libraries()
        alice.battlefield(raider, rhino)
        bob.battlefield(warden)
        fight(listOf(raider, rhino), warden to raider, warden to rhino)
        assertEquals(listOf(Share(target(warden), 1)), decision<Decision.Divide>().lethal)
        assertFailsWith<IllegalArgumentException> { divides(raider, "bob" to 5) }
        divides(raider, warden to 1, "bob" to 4)
        // the Warden's own division is all that is left
        assertEquals(card(warden), decision<Decision.Divide>().source)
        playOut()
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 23
            bob.graveyard has warden
        }
    }

    // The suggestion is what it was: the first one's all on the Warden, and the second tramples over
    @Test
    fun theSuggestedDivisionGivesLethalDamageFirst() = scenario {
        libraries()
        alice.battlefield(raider, rhino)
        bob.battlefield(warden)
        fight(listOf(raider, rhino), warden to raider, warden to rhino)
        divideAsSuggested()
        assertEquals(listOf(Share(target(warden), 1), Share(TargetRef.Player(bob.id), 4)), decision<Decision.Divide>().suggested)
        divideAsSuggested()
        playOut()
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 20
        }
    }

    // CR 702.2c, 510.1e: the Viper is asked first, but needn't give the Warden anything when the Elder gives it 6
    @Test
    fun oneWithDeathtouchReliesOnAnother() = scenario {
        libraries()
        alice.battlefield(viper, elder)
        bob.battlefield(warden)
        fight(listOf(elder, viper), warden to elder, warden to viper)
        divides(viper, "bob" to 3)
        // all it still owes: 6, and 1 may go on
        val d = decision<Decision.Divide>()
        assertEquals(card(elder) to listOf(Share(target(warden), 6)), d.source to d.lethal)
        assertFailsWith<IllegalArgumentException> { divides(elder, warden to 5, "bob" to 2) }
        divides(elder, warden to 6, "bob" to 1)
        playOut()
        expect { bob.life shouldBe 16; bob.graveyard has warden }
    }

    // Blocked by another creature too, the Elder still owes the Warden what the Raider relied on
    @Test
    fun whatAnEarlierOneReliedOnIsOwed() = scenario {
        libraries()
        alice.battlefield(raider, elder)
        bob.battlefield(warden, ox)
        fight(listOf(raider, elder), warden to raider, warden to elder, ox to elder)
        divides(raider, warden to 1, "bob" to 4)
        val d = decision<Decision.Divide>()
        assertEquals(card(elder), d.source)
        assertEquals(listOf(Share(target(warden), 5), Share(target(ox), 2), Share(TargetRef.Player(bob.id), 0)).filter { it.amount > 0 },
            d.suggested.filter { it.amount > 0 })
        assertFailsWith<IllegalArgumentException> { divides(elder, warden to 1, ox to 6) }
        divides(elder, warden to 5, ox to 2)
        playOut()
        expect { bob.life shouldBe 16; bob.graveyard has warden; bob.battlefield has ox }
    }

    // Three of them, each relying on the last (5 of its 6 toughness at most from one)
    @Test
    fun severalRelyOnTheLast() = scenario {
        val third = Cards.invent("Bellowing Rhino C51", "{3}{G}{G}", "Creature — Rhino", "Trample", "6/6")
        libraries()
        alice.battlefield(raider, rhino, third)
        bob.battlefield(warden)
        fight(listOf(raider, rhino, third), warden to raider, warden to rhino, warden to third)
        divides(raider, "bob" to 5)
        divides(rhino, "bob" to 5)
        assertEquals(card(warden), decision<Decision.Divide>().source)
        playOut()
        expect { bob.life shouldBe 10; bob.graveyard has warden }
    }

    private val pia = Cards.invent("Pia, Harbor Warden C51", "{2}{U}", "Legendary Planeswalker — Pia", "[+1]: Draw a card.", loyalty = "3")
    private val pounce = Cards.invent("Pouncing Raider C51", "{3}{G}", "Creature — Beast",
        "Trample over planeswalkers (This creature can deal excess combat damage to the controller of the planeswalker it's attacking.)\n" +
            "Whenever this creature deals combat damage to a player, you gain 3 life.", "3/3")
    private val gorer = Cards.invent("Goring Elder C51", "{5}{G}", "Creature — Beast",
        "Trample over planeswalkers (This creature can deal excess combat damage to the controller of the planeswalker it's attacking.)", "5/5")

    // CR 702.19c: the Raider's 3 to Bob, and the Elder's 5 as 3 on Pia and 2 on Bob
    @Test
    fun aPlaneswalkersLoyaltyIsSharedToo() = scenario {
        libraries()
        alice.battlefield(pounce, gorer)
        bob.battlefield(pia, counters = listOf(CounterKind.Loyalty to 3))
        fight(listOf(pounce, gorer), defender = pia)
        divides(pounce, "bob" to 3)
        assertFailsWith<IllegalArgumentException> { divides(gorer, "bob" to 5) }
        divides(gorer, pia to 3, "bob" to 2)
        playOut()
        expect {
            bob.life shouldBe 15
            alice.life shouldBe 23
            bob.graveyard has pia
        }
    }

    // CR 702.19c: blocked, the Elder reaches Pia only past its blocker (6 of the Ox's toughness): the Raider can't rely on it
    @Test
    fun aBlockedCreatureThatCantReachThePlaneswalkerIsNoHelp() = scenario {
        libraries()
        alice.battlefield(pounce, gorer)
        bob.battlefield(ox)
        bob.battlefield(pia, counters = listOf(CounterKind.Loyalty to 3))
        fight(listOf(pounce, gorer), ox to gorer, defender = pia)
        assertNull(pending as? Decision.Divide)
        expect { bob.life shouldBe 20; bob.graveyard has pia }
    }

    // ---- 10. Declining to assist a spell cast during a resolution (CR 702.132a, 601.2h)

    private val troll = Cards.invent("Causeway Troll C51", "{4}{G}", "Creature — Troll",
        "Assist (Another player can help pay the generic mana of this spell's cost.)", "4/4")
    private val vision = Cards.invent("Stray Vision C51", "{1}{R}", "Sorcery",
        "Exile the top card of your library. You may cast that card. If you don't, Stray Vision C51 deals 2 damage to each opponent.")

    @Test
    fun aPlayerChosenToAssistMayPayTooLittle() {
        for (amount in 0..2) scenario(players = 3) {
            alice.library(troll, "Island")
            alice.battlefield("Forest", "Forest")
            alice.hand(vision)
            bob.battlefield("Mountain", "Mountain", "Mountain")
            alice.castsWithoutCosts(vision)
            resolve()
            answer(Answer.YesNo(true))
            answer(Answer.Option("bob"))
            bob.answers(Answer.Number(amount))
            assertNull(pending)
            expect {
                alice.exile has troll
                bob.life shouldBe 18
                carol.life shouldBe 18
            }
            assertEquals(0, state.battlefield.count { state.objOrThrow(it).tapped })
        }
    }
}
