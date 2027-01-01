package arcanum.engine.sets.reaudit

import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.mutations
import arcanum.api.TurnStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Re-audit CR fixes, batch 45 (from an independent review of the week's fixes), played: what a cost exiles of a merged permanent (CR 731.3c), the cards of a
 * melded one (CR 713.8e), an effect's alternative cost judged on the face cast (CR 709.3a, 712.8c, 716.3a), mutating onto a melded permanent (CR 731.2a) and the
 * mana value of merged ones (CR 202.3b), which hybrid symbols a reduction leaves (CR 601.2b, 118.7e), which target changes (CR 115.7b) with which share
 * (CR 115.7f), and state triggers during one event of several changes (CR 603.8). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr45ScenariosTest {
    private val cub = Cards.invent("Grove Cub C45", "{1}{G}", "Creature — Bear", "", "2/2")
    private val elf = Cards.invent("Glade Runner C45", "{G}", "Creature — Elf Scout", "", "1/1")
    private val bear = Cards.invent("Hollow Bear C45", "{2}{G}", "Creature — Bear", "", "3/3")
    private val ogre = Cards.invent("Slag Ogre C45", "{2}{R}", "Creature — Ogre", "", "3/3")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.castsOf(name: String, player: ScenarioPlayer): List<CastWay> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }
    private fun Scenario.free(name: String, player: ScenarioPlayer, face: Int): Boolean = castsOf(name, player).any { it.face == face && it.alternative != null }
    private fun Scenario.manaValue(id: ObjectId): Int =
        arcanum.engine.casting.Snapshot(state).let { it.evaluator(alice.id).manaValue(id, it.view[id]!!.characteristics!!) }
    private fun Scenario.tokens(player: ScenarioPlayer) = state.battlefield.mapNotNull { state.obj(it) }.count { it.isToken && it.controller == player.id }

    // ---- Merged permanents

    private val reminder = "(If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. " +
        "They mutate into the creature on top plus all abilities from under it.)"
    private val stalker = Cards.invent("Reef Stalker C45", "{4}{U}", "Creature — Nightmare Squid", "Mutate {U} $reminder\nFlying", "3/3")
    private val magistrate = Cards.invent("Hollow Magistrate C45", "{2}{W}", "Creature — Spirit",
        "At the beginning of your end step, you may exile Hollow Magistrate C45. If you do, return it to the battlefield under its owner's control at the beginning of your next upkeep.", "2/2")
    private val forge = Cards.inventFaces("Meld:Iron Heart C45",
        face("Iron Hall C45", "{3}", "Artifact", """
            {T}: Add {C}.
            {3}{R}{R}, {T}: If you both own and control this artifact and a creature named Iron Heart C45, exile them, then meld them into Ironwork Colossus C45.
        """.trimIndent(), null, null, null),
        face("Ironwork Colossus C45", null, "Legendary Artifact Creature — Construct", "Trample", "7/4", null, "R"))
    private val heart = Cards.inventFaces("Meld:Iron Hall C45",
        face("Iron Heart C45", "{3}{R}", "Artifact Creature — Construct", "Haste\n(Melds with Iron Hall C45.)", "3/3", null, null),
        face("Ironwork Colossus C45", null, "Legendary Artifact Creature — Construct", "Trample", "7/4", null, "R"))

    private fun Scenario.melds(): ObjectId {
        alice.activatesWithoutCosts(forge, ability = 1)
        playOut()
        return card(forge).also { assertEquals("Ironwork Colossus C45", view()[it]?.characteristics?.name) }
    }

    private fun Scenario.mutates(onto: String, where: String): ObjectId {
        val id = card(onto)
        alice.casts(stalker, way = alternativeOf(stalker, Keyword.Mutate.Kind), target = onto)
        allPass()
        answer(Answer.Option(where))
        playOut()
        return id
    }

    // CR 731.3c, 118.12: "you may exile it. If you do, return it": both cards of the mutated permanent were exiled, and both come back
    @Test
    fun aMergedPermanentExiledToPayComesBackWhole() = scenario(players = 3) {
        libraries()
        lands(alice, "Island", 1)
        alice.battlefield(magistrate)
        alice.hand(stalker)
        mutates(magistrate, Mutate.UNDER)
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.exile.size shouldBe 2 }
        advanceTo(TurnStep.Draw, turn = 4)
        expect {
            magistrate.zone shouldBe Zone.Battlefield
            stalker.zone shouldBe Zone.Battlefield
        }
    }

    private val sweep = Cards.invent("Quiet Unmaking C45", "{3}{W}{W}", "Sorcery", "Exile all creatures. You gain 1 life for each card exiled this way.")
    private val hatch = Cards.invent("Sudden Pack C45", "{2}{G}", "Sorcery", "Create two 2/2 green Wolf creature tokens.")

    // CR 713.8e, 111.6: the melded creature's two cards count, the Bear is one, and the two tokens are no cards
    @Test
    fun eachCardExiledCountsBothMeldCardsAndNoToken() = scenario(players = 3) {
        libraries()
        alice.battlefield(forge, heart)
        bob.battlefield(bear)
        alice.hand(sweep, hatch)
        melds()
        alice.castsWithoutCosts(hatch)
        playOut()
        alice.castsWithoutCosts(sweep)
        playOut()
        expect { alice.life shouldBe 23 }
    }

    // CR 731.2a, 702.140e: the Colossus with the Stalker on top is a 3/3 with flying that keeps the Colossus's trample; it mutated once
    @Test
    fun mutatingOverAMeldedPermanentKeepsWhatItIs() = scenario {
        libraries()
        lands(alice, "Island", 1)
        alice.battlefield(forge, heart)
        alice.hand(stalker)
        melds()
        val id = mutates(forge, Mutate.ON_TOP)
        val c = view()[id]!!
        assertEquals(3 to 3, c.power to c.toughness)
        assertTrue(c.characteristics!!.hasKeyword(Keyword.Flying) && c.characteristics!!.hasKeyword(Keyword.Trample), "${c.characteristics?.abilities}")
        assertEquals(1, state.objOrThrow(id).mutations.size)
    }

    // CR 731.2a: under it, the Colossus stays the 7/4 it melded into, not the front of its own card, with flying from below
    @Test
    fun mutatingUnderAMeldedPermanentKeepsWhatItIs() = scenario {
        libraries()
        lands(alice, "Island", 1)
        alice.battlefield(forge, heart)
        alice.hand(stalker)
        melds()
        val id = mutates(forge, Mutate.UNDER)
        val c = view()[id]!!
        assertEquals("Ironwork Colossus C45", c.characteristics?.name)
        assertEquals(7 to 4, c.power to c.toughness)
        assertTrue(c.characteristics!!.hasKeyword(Keyword.Flying) && c.characteristics!!.hasKeyword(Keyword.Trample), "${c.characteristics?.abilities}")
        assertEquals(1, state.objOrThrow(id).mutations.size)
        // CR 202.3c: the front faces it melded from, {3} and {3}{R}, not the card merged under them
        assertEquals(7, manaValue(id))
    }

    private val shifter = Cards.inventFaces("Transform",
        face("Restless Pup C45", "{1}{G}", "Creature — Wolf", "{0}: Transform this creature.", "2/2", null, null),
        face("Howling Alpha C45", null, "Creature — Wolf Horror", "Trample", "5/5", null, "G"))

    // CR 202.3b, 731.2a: with the Stalker on top its mana value is the Stalker's 5; with it under, the front face's 2
    @Test
    fun aTransformedPermanentsManaValueIsItsTopCards() {
        listOf(Mutate.ON_TOP to 5, Mutate.UNDER to 2).forEach { (where, value) ->
            scenario {
                libraries()
                lands(alice, "Island", 1)
                alice.battlefield(shifter)
                alice.hand(stalker)
                alice.activates(shifter)
                playOut()
                assertEquals("Howling Alpha C45", view()[card(shifter)]?.characteristics?.name)
                assertEquals(value, manaValue(mutates(shifter, where)), where)
            }
        }
    }

    // ---- An effect's alternative cost and the face cast

    private val rider = Cards.inventFaces("Adventure",
        face("Ember Rider C45", "{3}{R}", "Creature — Human Knight", "Haste", "3/2", null, null),
        face("Ember Storm C45", "{5}{R}{R}", "Sorcery — Adventure", "Ember Storm C45 deals 5 damage to each opponent.", null, null, null))
    private val surge = Cards.invent("Wild Surge C45", "{2}{R}", "Sorcery",
        "The next red or green creature spell you cast this turn can be cast without paying its mana cost.")

    // CR 716.3a, 118.9: the free cast is a creature spell's: the Rider's, not its Adventure's
    @Test
    fun aCreatureSpellsFreeCastIsNotItsAdventures() = scenario(players = 3) {
        libraries()
        alice.hand(rider, surge)
        alice.castsWithoutCosts(surge)
        playOut()
        assertTrue(free(rider, alice, 0), "${castsOf(rider, alice)}")
        assertTrue(!free(rider, alice, 1), "${castsOf(rider, alice)}")
    }

    private val verdict = Cards.inventFaces("ModalDoubleFaced",
        face("Scorching Verdict C45", "{2}{R}", "Sorcery", "Scorching Verdict C45 deals 2 damage to each opponent.", null, null, null),
        face("Verdict Drake C45", "{4}{R}", "Creature — Drake", "Flying", "4/4", null, null))

    // CR 712.8c: a creature back face is a creature spell, whatever the front is
    @Test
    fun aCreatureBackFaceIsCastForFree() = scenario {
        libraries()
        alice.hand(verdict, surge)
        alice.castsWithoutCosts(surge)
        playOut()
        assertTrue(!free(verdict, alice, 0) && free(verdict, alice, 1), "${castsOf(verdict, alice)}")
    }

    private val domain = Cards.invent("Tended Domain C45", "{3}{G}{G}", "Enchantment",
        "You may cast spells with mana value less than or equal to the number of lands you control without paying their mana costs.")
    private val page = Cards.inventFaces("Adventure",
        face("Hedge Page C45", "{G}", "Creature — Human", "", "1/1", null, null),
        face("Uproot the Vale C45", "{5}{G}", "Sorcery — Adventure", "You gain 6 life.", null, null, null))
    private val giant = Cards.inventFaces("Adventure",
        face("Ridgeback Giant C45", "{5}{G}", "Creature — Giant", "", "6/6", null, null),
        face("Hoof the Hedge C45", "{1}{G}", "Sorcery — Adventure", "You gain 2 life.", null, null, null))

    // CR 716.3a, 202.3: with two lands the Page and Hoof the Hedge are free, Uproot the Vale and the Giant aren't
    @Test
    fun theManaValueIsTheCastFaces() = scenario {
        libraries()
        alice.battlefield(domain)
        lands(alice, "Forest", 2)
        alice.hand(page, giant)
        assertTrue(free(page, alice, 0) && !free(page, alice, 1), "${castsOf(page, alice)}")
        assertTrue(!free(giant, alice, 0) && free(giant, alice, 1), "${castsOf(giant, alice)}")
    }

    // ---- Which hybrid symbols a reduction leaves

    private val whiteGuide = Cards.invent("Banner Guide C45", "{1}{W}", "Creature — Human Cleric", "Creature spells you cast cost {W} less to cast.", "1/1")
    private val plainGuide = Cards.invent("Toll Guide C45", "{2}", "Creature — Human Advisor", "Creature spells you cast cost {1} less to cast.", "1/1")
    private val hybridGuide = Cards.invent("Mist Guide C45", "{1}{U}", "Creature — Human Wizard", "Creature spells you cast cost {W/U} less to cast.", "1/1")

    /** Whether Alice, with [guide] and [lands], can cast a creature that costs [cost]; when she can, it is cast and paid with the suggested mana, all of the lands. */
    private fun castable(guide: String, cost: String, vararg lands: String): Boolean {
        val name = Cards.invent("Hybrid Whelp ${cost.filter { it.isLetterOrDigit() }} C45", cost, "Creature — Drake", "", "2/2")
        var offered = false
        scenario {
            libraries()
            alice.battlefield(guide, *lands)
            alice.hand(name)
            offered = castsOf(name, alice).isNotEmpty()
            if (!offered) return@scenario
            alice.casts(name)
            assertNull(pending, "$cost is paid")
            playOut()
            expect { name.zone shouldBe Zone.Battlefield }
        }
        return offered
    }

    // CR 601.2b, 601.2f, 118.13a: the payer announces the halves before the reduction: {W/U}{W/B} as {U}{W} less {W} is {U}, or as {W}{B} is {B}
    @Test
    fun aColoredReductionTakesTheHybridSymbolThePayerWants() {
        listOf("Island", "Swamp", "Plains").forEach { assertTrue(castable(whiteGuide, "{W/U}{W/B}", it), it) }
        assertTrue(!castable(whiteGuide, "{W/U}{W/B}", "Mountain"), "no half is red")
        assertTrue(!castable(whiteGuide, "{W/U}{U/B}", "Plains"), "the {W} is taken off, {U/B} is left")
    }

    // CR 601.2b, 107.4e: {2/W}{W/U} as {2}{W} less {W} is {2}; as {W}{U} it is {U}
    @Test
    fun aReductionLeavesTheGenericHalf() {
        assertTrue(castable(whiteGuide, "{2/W}{W/U}", "Mountain", "Mountain"))
        assertTrue(castable(whiteGuide, "{2/W}{W/U}", "Island"))
        assertTrue(!castable(whiteGuide, "{2/W}{W/U}", "Mountain"))
    }

    // CR 118.7a, 118.13a: {1} off {2/W}{2/U} may come off either {2}: a Plains and a Mountain, or an Island and a Mountain
    @Test
    fun aGenericReductionComesOffEitherHybrid() {
        assertTrue(castable(plainGuide, "{2/W}{2/U}", "Plains", "Mountain"))
        assertTrue(castable(plainGuide, "{2/W}{2/U}", "Island", "Mountain"))
        assertTrue(!castable(plainGuide, "{2/W}{2/U}", "Mountain", "Mountain"))
    }

    // CR 118.7e: the payer chooses the reduction's half too: {W}{U/B} less {U} is {W}, less {W} is {U/B}; {W}{2/U} less {U} is {W}
    @Test
    fun aHybridReductionsHalfIsChosenWithTheCost() {
        listOf("Plains", "Island", "Swamp").forEach { assertTrue(castable(hybridGuide, "{W}{U/B}", it), it) }
        assertTrue(castable(hybridGuide, "{W}{2/U}", "Plains"))
        assertTrue(castable(hybridGuide, "{W}{2/U}", "Mountain", "Mountain"))
        assertTrue(!castable(hybridGuide, "{W}{2/U}", "Mountain"))
    }

    // CR 601.2h: mana that pays none of the costs is refused, and the payment says what else would pay
    @Test
    fun aPaymentThatPaysNoneOfThemIsRefused() = scenario {
        libraries()
        val name = Cards.invent("Hybrid Whelp WUWB C45", "{W/U}{W/B}", "Creature — Drake", "", "2/2")
        alice.battlefield(whiteGuide, "Island", "Mountain")
        alice.hand(name)
        perform(Input.Cast(alice.id, card(name), CastWay()))
        val d = pending as? Decision.ManaPayment ?: fail("$pending")
        assertTrue(d.orCosts.isNotEmpty(), "$d")
        val mountain = d.options.filterIsInstance<arcanum.engine.decision.ManaUse.Ability>().filter { it.source == card("Mountain") }
        assertTrue(mountain.isEmpty() || runCatching { answer(Answer.ManaPayment(mountain.take(1))) }.isFailure, "a Mountain pays none of ${d.cost}, ${d.orCosts}")
    }

    // CR 601.2b, 107.4f, 118.13a: which of the costs a payment paid, by its mana and the symbols life paid
    @Test
    fun aPaymentSaysWhichCostItPaid() {
        fun cost(text: String) = arcanum.api.ManaCost.parse(text)!!
        fun mana(vararg colors: arcanum.api.Color) = colors.map { arcanum.engine.state.ManaUnit(it) }
        fun paid(own: String, or: List<String>, spent: List<arcanum.engine.state.ManaUnit>, life: List<Int> = emptyList()) = arcanum.engine.CastScreen.paidCost(
            Decision.ManaPayment(arcanum.engine.decision.DecisionId("p"), arcanum.engine.state.PlayerId("a"), null, cost(own), emptyList(), emptyList(), orCosts = or.map(::cost)),
            Answer.ManaPayment(life.map { arcanum.engine.decision.ManaUse.Life(it) }),
            listOf(arcanum.engine.change.Change.ManaPool(arcanum.engine.state.PlayerId("a"), spent, emptyList(), listOf(arcanum.engine.change.Meaning.ManaSpent)))).toString()
        assertEquals("{U}", paid("{W/B}", listOf("{U}"), mana(arcanum.api.Color.Blue)))
        assertEquals("{W/B}", paid("{W/B}", listOf("{U}"), mana(arcanum.api.Color.Black)))
        assertEquals("{2}", paid("{U}", listOf("{2}"), mana(arcanum.api.Color.Blue, arcanum.api.Color.Red)), "all of the mana")
        assertEquals("{G/P}", paid("{U}{G/P}", listOf("{G/P}"), emptyList(), life = listOf(1)), "2 life, no mana")
    }

    // ---- Changing targets

    private val gift = Cards.invent("Cruel Gift C45", "{1}{B}", "Instant",
        "Target creature gains flying until end of turn. Target creature gets -3/-3 until end of turn.")
    private val mite = Cards.invent("Lure Mite C45", "{2}", "Artifact Creature — Insect", "{U/P}: Change a target of target spell or ability to this creature.", "1/1")

    private fun Scenario.miteChangesTheGift(which: String): Decision.ChooseOption {
        libraries()
        alice.battlefield(bear, mite, "Island")
        bob.hand(gift)
        turn(2, active = bob)
        bob.castsWithoutCosts(gift, targets = listOf(bear, bear))
        while (state.priority.holder != alice.id) passPriority()
        alice.activates(mite, target = gift)
        playOut()
        val asked = pending as? Decision.ChooseOption ?: fail("which of the two changes is asked: $pending")
        assertEquals(alice.id, asked.player)
        assertEquals(listOf("Target creature gains flying until end of turn.", "Target creature gets -3/-3 until end of turn."), asked.options)
        answer(Answer.Option(asked.options.single { which in it }))
        playOut()
        return asked
    }

    // CR 115.7b, 115.3: the Bear is two targets; Alice changes the one that would kill it
    @Test
    fun theChooserPicksWhichOfTwoTargetsOnOneCreatureChanges() = scenario(players = 3) {
        miteChangesTheGift("-3/-3")
        expect {
            alice.battlefield has bear
            alice.graveyard has mite
        }
        assertTrue(view()[card(bear)]!!.characteristics!!.hasKeyword(Keyword.Flying))
    }

    @Test
    fun orTheOtherOne() = scenario(players = 3) {
        miteChangesTheGift("flying")
        expect {
            alice.graveyard has bear
            alice.battlefield has mite
        }
        assertTrue(view()[card(mite)]!!.characteristics!!.hasKeyword(Keyword.Flying))
    }

    private val ember = Cards.invent("Forked Ember C45", "{2}{R}", "Sorcery", "Forked Ember C45 deals 4 damage divided as you choose among one or two targets.")
    private val turning = Cards.invent("Turning Wind C45", "{1}{U}", "Instant", "You may choose new targets for target spell.")

    private fun Scenario.emberTurned(vararg new: String) {
        libraries()
        alice.battlefield(ogre)
        bob.battlefield(bear, elf)
        alice.hand(turning)
        bob.hand(ember)
        turn(2, active = bob)
        bob.castsWithoutCosts(ember, targets = listOf(ogre, bear), divided = listOf(3, 1))
        while (state.priority.holder != alice.id) passPriority()
        alice.castsWithoutCosts(turning, target = ember)
        playOut()
        val d = pending as? Decision.Targets ?: fail("$pending")
        assertEquals(listOf(3, 1), d.amounts, "the question says what each gets")
        answer(Answer.Targets(new.map { target(it) }))
        playOut()
    }

    // CR 115.7f, 115.7e: the target of 3 becomes the Bear, the target of 1 the Elf
    @Test
    fun aDivisionStaysWithTheTargetsPlaces() = scenario(players = 3) {
        emberTurned(bear, elf)
        expect {
            bob.graveyard has bear
            bob.graveyard has elf
            alice.battlefield has ogre
        }
    }

    // CR 115.7e: the two targets swapped
    @Test
    fun twoTargetsOfADivisionCanBeSwapped() = scenario(players = 3) {
        emberTurned(bear, ogre)
        expect {
            bob.graveyard has bear
            alice.battlefield has ogre
        }
        assertEquals(1, state.objOrThrow(card(ogre)).damage)
    }

    // CR 115.7d: chosen as they were, nothing changes (right before the fix too)
    @Test
    fun targetsKeptKeepTheirShares() = scenario(players = 3) {
        emberTurned(ogre, bear)
        expect {
            alice.graveyard has ogre
            bob.battlefield has bear
        }
        assertEquals(1, state.objOrThrow(card(bear)).damage)
    }

    // ---- State triggers and simultaneous changes

    private val shrine = Cards.invent("Lonely Shrine C45", "{2}{B}", "Enchantment", "When you control no creatures, create a 2/2 black Zombie creature token.")
    private val veil = Cards.invent("Veil of Absence C45", "{2}{W}", "Instant", "All permanents you control phase out.")
    private val barter = Cards.invent("Even Barter C45", "{3}{U}", "Sorcery", "Exchange control of target creature you control and target creature an opponent controls.")

    // CR 603.8, 502.1, 702.26: the Shrine and the Cub phase out and in together, whichever entered first: it never sees no creature
    @Test
    fun aStateTriggerSeesNoHalfwayPhasing() {
        listOf(listOf(shrine, cub), listOf(cub, shrine)).forEach { order ->
            scenario(players = 3) {
                libraries()
                order.forEach { alice.battlefield(it) }
                alice.hand(veil)
                alice.castsWithoutCosts(veil)
                playOut()
                assertEquals(0, tokens(alice), "phased out: $order")
                advanceTo(TurnStep.PrecombatMain, turn = 4)
                playOut()
                expect { cub.zone shouldBe Zone.Battlefield }
                assertEquals(0, tokens(alice), "phased in: $order")
            }
        }
    }

    // CR 603.8, 701.12a: nor an exchange half made
    @Test
    fun aStateTriggerSeesNoHalfwayExchange() = scenario(players = 3) {
        libraries()
        alice.battlefield(shrine, cub)
        bob.battlefield(shrine, ogre)
        alice.hand(barter)
        alice.castsWithoutCosts(barter, targets = listOf(cub, ogre))
        playOut()
        expect {
            cub.controller shouldBe bob.id
            ogre.controller shouldBe alice.id
        }
        assertEquals(0, tokens(alice) + tokens(bob))
    }

    private val fade = Cards.invent("Fading Step C45", "{U}", "Instant", "Target creature phases out.")

    // CR 603.8: when the event leaves its controller without a creature, it triggers right after (right before the fix too)
    @Test
    fun aStateTriggerSeesWhatPhasingLeaves() = scenario(players = 3) {
        libraries()
        alice.battlefield(shrine, cub)
        alice.hand(fade)
        alice.castsWithoutCosts(fade, target = cub)
        playOut()
        assertEquals(1, tokens(alice))
    }
}
