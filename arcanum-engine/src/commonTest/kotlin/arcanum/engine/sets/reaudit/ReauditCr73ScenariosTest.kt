package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ObjectMark
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerStatus
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 73 (from an independent review), played: an effect's cost of "its mana value" for the spell as it is cast (CR 601.2f, 719.3b), a
 * number counted by an ability backup gave (CR 702.165a), the X of a disguise cost in other abilities (CR 702.168e), plotting the top card of a library while a mana
 * ability draws or mills (CR 702.170f), a copied gift ability (CR 702.174b, 607.5), max speed abilities below max speed (CR 702.178a), the copy of a warped spell
 * (CR 702.185a, 707.10), web-slinging given to the spells a player casts (CR 702.188a, 601.2a), a creature tapped for teamwork and returned for beam me up (CR
 * 601.2h) and an empty draw made instead of losing (CR 704.5b). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr73ScenariosTest {
    private val bear = Cards.invent("Ridge Bear C73", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Hill Brute C73", "{2}{R}", "Creature — Giant", "", "3/3")
    private val colossus = Cards.invent("Plain Colossus C73", "{4}{G}", "Creature — Giant", "", "5/5")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.life(player: ScenarioPlayer) = state.player(player.id).life
    private fun Scenario.pt(name: String) = view()[card(name)]!!.characteristics!!.let { it.power to it.toughness }

    // ---- 1. "An amount of {E} equal to its mana value" is the spell's (CR 601.2f, 719.3b, 716.3b)

    private val scavenger = Cards.invent("Stormfang Scavenger C73", "{1}{R}", "Creature — Lizard", """
        When this creature enters, you get {E}{E} (two energy counters). Then if you cast it from your hand, exile cards from the top of your library until you exile a nonland card. You may cast that card by paying an amount of {E} equal to its mana value rather than paying its mana cost.
    """, "2/2")
    private val hulk = Cards.invent("Clockwork Hulk C73", "{7}", "Artifact Creature — Construct", "Prototype {1}{B}{B} — 3/3", "6/6")
    private val sage = Cards.inventFaces("Adventure",
        face("Trail Sage C73", "{5}{G}", "Creature — Elf Druid", "", "4/4", null, null),
        face("Quick Lesson C73", "{1}{U}", "Sorcery — Adventure", "Draw a card.", null, null, null),
    )

    @Test
    fun aPrototypedSpellCostsItsOwnManaValueInEnergy() = scenario {
        alice.library("Island", hulk, "Island")
        alice.hand(scavenger)
        alice.counters(CounterKind.Energy, 1)
        alice.castsWithoutCosts(scavenger)
        playOut(options = listOf("Cast it prototyped"))
        expect { alice.battlefield has hulk }
        assertEquals(3 to 3, pt(hulk))
        assertEquals(0, alice.counters(CounterKind.Energy))
    }

    @Test
    fun cardCastAsItselfCostsTheCardsManaValue() = scenario {
        alice.library("Island", hulk, "Island")
        alice.hand(scavenger)
        alice.counters(CounterKind.Energy, 6)
        alice.castsWithoutCosts(scavenger)
        playOut(options = listOf("Cast it normally"))
        assertEquals(6 to 6, pt(hulk))
        assertEquals(1, alice.counters(CounterKind.Energy))
    }

    private val citadel = Cards.invent("Hungering Spire C73", "{3}{B}{B}{B}", "Legendary Artifact", """
        You may look at the top card of your library any time.
        You may play lands and cast spells from the top of your library. If you cast a spell this way, pay life equal to its mana value rather than pay its mana cost.
    """)

    @Test
    fun aPrototypedSpellCostsItsOwnManaValueInLife() = scenario {
        alice.battlefield(citadel)
        alice.library(hulk, "Island")
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().single { it.card == card(hulk) && it.way.alternative != null })
        playOut()
        assertEquals(3 to 3, pt(hulk))
        assertEquals(17, life(alice))
    }

    @Test
    fun anAdventureCostsItsOwnManaValueInEnergy() = scenario {
        alice.library("Island", sage, "Forest", "Island")
        alice.hand(scavenger)
        alice.castsWithoutCosts(scavenger)
        playOut(options = listOf("Quick Lesson C73"))
        assertEquals(0, alice.counters(CounterKind.Energy))
        expect { alice.hand has "Forest" }
    }

    // ---- 2. The number in an ability backup gave is counted as that ability resolves (CR 702.165a, 608.2h)

    private val marshal = Cards.invent("Rubble Marshal C73", "{3}{R}", "Creature — Giant Warrior", """
        Backup 1 (When this creature enters, put a +1/+1 counter on target creature. If that's another creature, it gains the following ability until end of turn.)
        Whenever this creature attacks, count the number of +1/+1 counters on creatures you control. Creatures your opponents control with power less than or equal to that number can't block this turn.
    """, "3/3")
    private val feast = Cards.invent("Growing Feast C73", "{G}", "Sorcery", "Put three +1/+1 counters on target creature you control.")

    @Test
    fun aNumberInAGrantedAbilityIsCountedAsItResolves() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear)
        alice.hand(marshal, feast)
        bob.battlefield(brute, colossus)
        alice.castsWithoutCosts(marshal)
        playOut(bear)
        alice.castsWithoutCosts(feast, target = bear)
        playOut()
        assertEquals(4, state.objOrThrow(card(bear)).counters(p1p1))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        // four counters: power 4 or less can't block
        assertFailsWith<IllegalArgumentException> { bob.blocks(brute to bear) }
        bob.blocks(colossus to bear)
    }

    // ---- 3. X of a disguise cost in other abilities (CR 702.168e, 708.11)

    private val hidden = Cards.invent("Hidden Colossus C73", "{4}{G}", "Creature — Giant", """
        Disguise {X}{G}{G} (You may cast this card face down for {3} as a 2/2 creature with ward {2}. Turn it face up any time for its disguise cost.)
        As this creature is turned face up, put X +1/+1 counters on it.
        When this creature dies, each opponent loses X life.
    """, "2/2")
    private val end = Cards.invent("Plain End C73", "{B}", "Instant", "Destroy target creature.")

    @Test
    fun otherAbilitiesReadTheXOfTheDisguiseCost() = scenario(players = 3) {
        libraries()
        lands(alice, "Forest", 6)
        alice.battlefield(hidden, faceDown = true)
        alice.hand(end)
        val id = card(hidden)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == id })
        answer(Answer.Number(4))
        playOut()
        assertFalse(state.objOrThrow(id).faceDown)
        assertEquals(4, state.objOrThrow(id).counters(p1p1))
        assertEquals(6 to 6, pt(hidden))
        val before = life(bob) to life(carol)
        alice.castsWithoutCosts(end, target = hidden)
        playOut()
        assertEquals(before.first - 4 to before.second - 4, life(bob) to life(carol))
    }

    // ---- 4. A card plotted from the top of the library is exiled first (CR 702.170a, f, 734.1)

    private val oracle = Cards.invent("Mesa Oracle C73", "{1}{U}{U}", "Creature — Homunculus", """
        The top card of your library has plot. The plot cost is equal to its mana cost.
        You may plot nonland cards from the top of your library.
    """, "1/1")
    /** "Whenever you tap a Mountain for mana, add an additional {R} and [does]": made from the wording that gains 1 life; a mana ability whatever it does (CR 605.1b). */
    private fun rite(name: String, does: Effect): String {
        val read = Cards.definition(Cards.invent("$name Pattern", "{2}", "Enchantment", "Whenever you tap a Mountain for mana, add an additional {R} and you gain 1 life."))
        return Cards.define(name, read.copy(faces = read.faces.map { f -> f.copy(name = name, abilities = f.abilities.map { a ->
            (a as Ability.Triggered).copy(text = null, instructions = a.instructions.copy(steps = a.instructions.steps.map { if ((it as? Step.Do)?.effect is Effect.GainLife) Step.Do(does) else it }
                .also { check(Step.Do(does) in it) { "No life gained by $a" } })) }) }))
    }
    private val drawing = rite("Dune Reading Rite C73", Effect.Draw(Players.You, Value.Fixed(1)))
    private val milling = rite("Dune Sifting Rite C73", Effect.Mill(Players.You, Value.Fixed(1)))
    private val raid = Cards.invent("Dust Raid C73", "{1}{R}", "Sorcery", "Dust Raid C73 deals 2 damage to any target.")
    private val ambusher = Cards.invent("Gulch Ambusher C73", "{2}{R}", "Creature — Human Rogue", "Plot {1}{R}", "3/2")
    private val pit = Cards.invent("Bartering Pit C73", null, "Land", "{T}, Discard a card: Add {C}{C}.")

    private fun Scenario.plot(name: String) =
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(name) })

    private fun Scenario.plotted(name: String) = state.objOrThrow(card(name)).let { it.zone == Zone.Exile && ObjectMark.Plotted in it.marks }

    @Test
    fun aManaAbilityThatDrawsTakesTheCardUnderThePlottedOne() = scenario {
        alice.battlefield(oracle, "Mountain", drawing)
        alice.library(raid, "Swamp", "Island")
        plot(raid)
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        assertTrue(plotted(raid))
        expect { alice.hand has "Swamp" }
    }

    @Test
    fun aManaAbilityThatMillsTakesTheCardUnderThePlottedOne() = scenario {
        alice.battlefield(oracle, "Mountain", milling)
        alice.library(raid, "Swamp", "Island")
        plot(raid)
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        assertTrue(plotted(raid))
        expect { alice.graveyard has "Swamp" }
    }

    // CR 734.1: the card discarded to pay for its own plotting can't be plotted any more
    @Test
    fun aCardDiscardedForManaIsNotPlotted() = scenario {
        alice.battlefield("Mountain", "Mountain", pit)
        alice.hand(ambusher)
        plot(ambusher)
        val mountain = decision<Decision.ManaPayment>().options.filterIsInstance<ManaUse.Ability>().first { it.source == card("Mountain") }
        val origin = view()[card(pit)]!!.characteristics!!.abilities.first { it.ability is Ability.Activated }.origin
        val discarding = ManaUse.Ability(card(pit), origin, answers = listOf(Answer.Objects(listOf(card(ambusher)))))
        assertTrue("taken away by the mana abilities" in assertFailsWith<IllegalArgumentException> { answer(Answer.ManaPayment(listOf(mountain, discarding))) }.message!!)
        assertEquals(Zone.Hand, state.objOrThrow(card(ambusher)).zone)
    }

    // ---- 5. A copied gift ability isn't linked to the gift promised (CR 702.174b, 607.2i, 607.5)

    private val ferret = Cards.invent("Mirror Ferret C73", "{3}{U}", "Creature — Shapeshifter", """
        Gift a card (You may promise an opponent a gift as you cast this spell. If you do, when it enters, they draw a card.)
        You may have this creature enter as a copy of any creature on the battlefield.
    """, "0/0")
    private val harbor = Cards.invent("Harbor Colossus C73", "{4}{U}", "Creature — Otter",
        "Gift an Octopus (You may promise an opponent a gift as you cast this spell. If you do, when it enters, they create an 8/8 blue Octopus creature token.)", "4/4")

    @Test
    fun aCopiedGiftWasNeverPromised() = scenario(players = 3) {
        libraries()
        lands(alice, "Island", 4)
        alice.hand(ferret)
        carol.battlefield(harbor)
        alice.casts(ferret, kicked = 1)
        if (pending is Decision.ChoosePlayer) answer(Answer.Player(bob.id))
        val hand = state.player(bob.id).hand.size
        playOut(harbor)
        assertEquals(2, state.battlefield.count { view()[it]?.characteristics?.name == harbor })
        assertEquals(0, state.battlefield.count { state.objOrThrow(it).token })
        assertEquals(hand, state.player(bob.id).hand.size)
    }

    // ---- 6. Below max speed an object doesn't have its max speed ability (CR 702.178a)

    private val oval = Cards.invent("Redline Oval C73", null, "Land", "Start your engines!\n{T}: Add {C}.\nMax speed — {T}: Add {R}{R}.")
    private val shoal = Cards.invent("Mirror Shoal C73", null, "Land", "{T}: Add one mana of any type that a land you control could produce.")
    private val racer = Cards.invent("Late Racer C73", "{1}{U}", "Creature — Human Pilot", "Start your engines!\nMax speed — {T}: Draw a card.", "2/2")
    private val stop = Cards.invent("Full Stop C73", "{B}", "Instant", "Destroy target creature that has an activated ability with {T} in its cost.")

    private fun Scenario.maxSpeed() = change(Change.PlayerStatusChanged(alice.id, PlayerStatus.Speed(1), PlayerStatus.Speed(4)))
    private fun Scenario.couldProduce(name: String): List<Color?> {
        val snap = arcanum.engine.casting.Snapshot(state)
        return arcanum.engine.mana.Mana.couldProduce(snap, snap.evaluator(alice.id), listOf(card(name)))
    }

    @Test
    fun whatALandCouldProduceIsWithoutItsMaxSpeedAbilityBelowMaxSpeed() = scenario {
        alice.battlefield(oval, shoal)
        settle()
        assertEquals(listOf<Color?>(null), couldProduce(oval))
        assertEquals(listOf<Color?>(null), couldProduce(shoal))
        maxSpeed()
        assertEquals(setOf(null, Color.Red), couldProduce(shoal).toSet())
    }

    @Test
    fun aMaxSpeedTapAbilityIsHadOnlyAtMaxSpeed() = scenario {
        alice.battlefield(racer)
        bob.battlefield("Swamp")
        bob.hand(stop)
        settle()
        fun offered() = Engine.options(state, bob.id).filterIsInstance<Input.Cast>().any { it.card == card(stop) }
        alice.passes()
        assertFalse(offered())
        maxSpeed()
        assertTrue(offered())
    }

    // ---- 7. The copy of a warped spell wasn't cast (CR 702.185a, 707.10)

    private val warpling = Cards.invent("Orbit Warpling C73", "{3}{G}", "Creature — Elf", "Warp {G}", "4/4")
    private val echo = Cards.invent("Mirrorfold Echo C73", "{1}{U}{U}", "Instant", "Copy target creature spell.")
    private val burn = Cards.invent("Full Burn C73", "{R}", "Instant",
        "Target creature you control gets +3/+2 until end of turn. If that creature was cast for its warp cost, it also gains trample and haste until end of turn.")

    @Test
    fun theTokenOfAWarpedSpellWasNotCastForItsWarpCost() = scenario {
        libraries()
        alice.battlefield("Forest", "Mountain", "Mountain")
        alice.hand(warpling, echo, burn, burn)
        alice.casts(warpling, way = alternativeOf(warpling, Keyword.Warp.Kind))
        alice.castsWithoutCosts(echo, target = warpling)
        playOut()
        val (token, card) = state.battlefield.filter { view()[it]?.characteristics?.name == warpling }.partition { state.objOrThrow(it).token }.let { (a, b) -> a.single() to b.single() }
        fun burnOn(id: ObjectId) {
            alice.casts(burn)
            answer(Answer.Targets(listOf(TargetRef.Object(id))))
            playOut()
        }
        burnOn(token)
        burnOn(card)
        fun keywords(id: ObjectId) = view()[id]!!.characteristics!!.let { it.power to it.hasKeyword(Keyword.Trample) }
        assertEquals(7 to false, keywords(token))
        assertEquals(7 to true, keywords(card))
    }

    // ---- 8. Web-slinging given to "spells you cast" goes by who casts it (CR 702.188a, 601.2a)

    private val patron = Cards.invent("Webweaver Patron C73", "{1}{G}{W}{U}", "Legendary Creature — Spider Human", """
        Each legendary spell you cast that's one or more colors has web-slinging {G}{W}{U}. (You may cast a spell for its web-slinging cost if you also return a tapped creature you control to its owner's hand.)
    """, "3/3")
    private val tyrant = Cards.invent("Gremlin Tyrant C73", "{3}{B}{R}", "Legendary Creature — Gremlin", "", "5/5")
    private val pocket = Cards.invent("Pocket the Plans C73", "{2}{U}", "Sorcery", POCKET)

    private fun Scenario.webSlung(player: ScenarioPlayer) = Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(tyrant) && it.way.alternative != null }

    @Test
    fun webSlingingIsForTheSpellsItsControllerCastsOfAnyOwner() = scenario(players = 3) {
        alice.library("Island", "Island")
        carol.library("Island", "Island")
        bob.library(tyrant, "Island")
        alice.battlefield(patron, "Forest", "Plains", "Island")
        alice.battlefield(bear, tapped = true)
        alice.hand(pocket)
        alice.castsWithoutCosts(pocket, target = "bob")
        playOut()
        assertEquals(Zone.Exile, state.objOrThrow(card(tyrant)).zone)
        alice.casts(tyrant, way = webSlung(alice).single().way, choosing = listOf(bear))
        playOut()
        expect {
            alice.battlefield has tyrant
            alice.hand has bear
        }
    }

    @Test
    fun anotherPlayersSpellDoesNotGetIt() = scenario(players = 3) {
        alice.library(tyrant, "Island")
        carol.library("Island", "Island")
        bob.library("Island", "Island")
        turn(active = bob)
        alice.battlefield(patron)
        bob.battlefield("Forest", "Plains", "Island", "Swamp", "Mountain")
        bob.battlefield(bear, tapped = true)
        bob.hand(pocket)
        bob.castsWithoutCosts(pocket, target = "alice")
        playOut()
        assertEquals(Zone.Exile, state.objOrThrow(card(tyrant)).zone)
        // for its mana cost only
        assertEquals(emptyList(), webSlung(bob))
        assertTrue(Engine.options(state, bob.id).filterIsInstance<Input.Cast>().any { it.card == card(tyrant) })
        val given = view()[card(tyrant)]!!.characteristics!!.abilities.first { inst ->
            (inst.ability as? arcanum.api.Ability.Static)?.mechanics?.any { it is arcanum.api.Mechanic.AlternativeCost } == true }.origin
        val permission = Engine.options(state, bob.id).filterIsInstance<Input.Cast>().first { it.card == card(tyrant) }.way
        assertFailsWith<IllegalArgumentException> { perform(Input.Cast(bob.id, card(tyrant), permission.copy(alternative = given))) }
    }

    @Test
    fun aPlayersOwnSpellDoesNotGetAnothers() = scenario(players = 3) {
        alice.library("Island")
        bob.library("Island")
        carol.library("Island")
        turn(active = bob)
        alice.battlefield(patron)
        bob.battlefield("Forest", "Plains", "Island", "Swamp", "Mountain")
        bob.battlefield(bear, tapped = true)
        bob.hand(tyrant)
        assertEquals(emptyList(), webSlung(bob))
        assertTrue(Engine.options(state, bob.id).filterIsInstance<Input.Cast>().any { it.card == card(tyrant) })
    }

    // ---- 9. A creature tapped for teamwork, then returned for beam me up (CR 601.2h, 702.194a, 702.196a)

    private val quinn = Cards.invent("Quinn, Relay Chief C73", "{1}{U}{U}", "Legendary Creature — Human Artificer", """
        During your main phase, each card in your graveyard has beam me up. The beam me up cost is equal to that spell's mana cost. Quinn can't be beamed up to cast a spell this way.
    """, "2/3")
    private val volley = Cards.invent("Joint Volley C73", "{1}{R}", "Instant", """
        Teamwork 3 (As an additional cost to cast this spell, you may tap any number of creatures you control with total power 3 or more.)
        Joint Volley C73 deals 2 damage to target creature. If this spell was cast using teamwork, it deals 4 damage to that creature instead.
    """)

    @Test
    fun aCreatureIsTappedForTeamworkBeforeItIsReturned() = scenario {
        lands(alice, "Mountain", 2)
        alice.battlefield(quinn, brute)
        alice.graveyard(volley)
        bob.battlefield(colossus)
        alice.casts(volley, target = colossus, kicked = 1)
        // tapped for teamwork and returned for beam me up
        playOut(brute)
        expect {
            alice.hand has brute
            alice.exile has volley
        }
        assertEquals(4, state.objOrThrow(card(colossus)).damage)
    }

    // ---- 10. An empty draw made by what replaces a loss counts at the next check (CR 704.3, 704.5b)

    private val lifeline = Cards.invent("Last Lifeline C73", "{2}{W}", "Enchantment", "If you would lose the game, instead exile this enchantment, draw three cards, and your life total becomes 10.")
    private val insight = Cards.invent("Brief Insight C73", "{U}", "Sorcery", "Draw a card.")

    @Test
    fun anEmptyDrawMadeInsteadOfLosingLosesNext() = scenario(players = 3) {
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        alice.battlefield(lifeline)
        alice.hand(insight)
        alice.castsWithoutCosts(insight)
        resolve()
        assertTrue(state.player(alice.id).lost)
        assertFalse(state.player(bob.id).lost)
    }

    @Test
    fun withCardsToDrawThePlayerStays() = scenario {
        alice.library("Island", "Island", "Island", "Island")
        bob.library("Island")
        alice.battlefield(lifeline)
        change(arcanum.engine.change.Changes.life(state, alice.id, -50))
        settle()
        assertFalse(state.player(alice.id).lost)
        assertEquals(10, life(alice))
    }

    private companion object {
        const val POCKET = "Target opponent exiles the top three cards of their library. Until the end of your next turn, you may play those cards. If you cast a spell this way, mana of any type can be spent to cast it."
    }
}
