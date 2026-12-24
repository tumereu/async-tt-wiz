package arcanum.engine.sets.reaudit7

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 7 batch 43 (push 2026-12-22): what a creature that left was attacking (CR 608.2h, 506.4), "you may play
 * lands" casting nothing and "cast spells" judged on the spell (CR 601.3, 716.3a, 702.168b, 712.9), attack triggers once for each planeswalker or
 * player attacked (CR 603.2c, 508.3e), a colour before an or-list (CR 105.2) and searching another player's library (CR 701.23a). Each scenario
 * fails before its fix unless its comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit7CrFixes43ScenariosTest {
    private val loyalty = CounterKind.Loyalty
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val whelp = Cards.invent("Ash Whelp C43", "{R}", "Creature — Dog", "", "1/1")
    private val runt = Cards.invent("Ash Runt C43", "{R}", "Creature — Dog", "", "1/1")
    private val stray = Cards.invent("Ash Stray C43", "{R}", "Creature — Dog", "", "1/1")
    private val bear = Cards.invent("Bramble Bear C43", "{1}{G}", "Creature — Bear", "", "2/2")
    private val keeper = Cards.invent("Vale Keeper C43", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "4")
    private val sage = Cards.invent("Hearth Sage C43", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "4")

    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }

    // ---- 1. What a creature that left the battlefield was attacking (CR 608.2h, 506.4)

    private val parade = Cards.invent("Ember Parade C43", "{1}{R}", "Enchantment",
        "Whenever a creature you control with power 1 or less attacks, this enchantment deals 1 damage to the player or planeswalker that creature is attacking.")
    private val pup = Cards.invent("Cinder Pup C43", "{R}", "Creature — Dog",
        "Whenever this creature attacks, it deals 1 damage to the player or planeswalker it's attacking.", "1/1")
    private val doom = Cards.invent("Swift Ending C43", "{B}", "Instant", "Destroy target creature.")
    private val vanish = Cards.invent("Vanishing Stride C43", "{U}", "Instant", "Target creature phases out.")
    private val charm = Cards.invent("Turncoat Charm C43", "{U}", "Instant", "Gain control of target creature until end of turn.")
    private val poach = Cards.invent("Loyalty Poached C43", "{U}", "Instant", "Gain control of target planeswalker until end of turn.")

    /** Alice attacks [defender] with [attacker]; each of [responses] (an instant of Bob's and its target) resolves above the attack trigger, then
     * the trigger does. */
    private fun Scenario.attackAnswered(attacker: String, defender: String, vararg responses: Pair<String, String>) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(attacker, defender = defender)
        for ((instant, target) in responses) {
            bob.castsWithoutCosts(instant, target = target)
            resolve()
        }
        playOut()
    }

    // CR 608.2h: the whelp that died is read as it last existed: it was attacking Carol, whom the parade still damages
    @Test
    fun aKilledAttackersPlayerIsStillDamaged() = scenario(players = 3) {
        alice.battlefield(parade, whelp)
        bob.hand(doom)
        attackAnswered(whelp, "carol", doom to whelp)
        expect {
            whelp.zone shouldBe Zone.Graveyard
            carol.life shouldBe 19
            bob.life shouldBe 20
        }
    }

    // CR 608.2h: the same for the planeswalker it was attacking; its controller loses no life
    @Test
    fun aKilledAttackersPlaneswalkerIsStillDamaged() = scenario(players = 3) {
        alice.battlefield(parade, whelp)
        carol.battlefield(keeper, counters = listOf(loyalty to 4))
        bob.hand(doom)
        attackAnswered(whelp, keeper, doom to whelp)
        expect {
            keeper.counters(loyalty) shouldBe 3
            carol.life shouldBe 20
        }
    }

    // CR 608.2h, 113.7a: a creature's own trigger, the creature killed in response
    @Test
    fun aKilledCreaturesOwnTriggerStillDealsItsDamage() = scenario(players = 3) {
        alice.battlefield(pup)
        bob.hand(doom)
        attackAnswered(pup, "carol", doom to pup)
        expect { carol.life shouldBe 19 }
    }

    // CR 702.26b, 608.2h: a creature that phased out while attacking is treated as though it didn't exist: what it was attacking as it phased out counts
    @Test
    fun aPhasedOutAttackersPlayerIsStillDamaged() = scenario(players = 3) {
        alice.battlefield(parade, whelp)
        bob.hand(vanish)
        attackAnswered(whelp, "carol", vanish to whelp)
        expect { carol.life shouldBe 19 }
    }

    // CR 506.4: a creature removed from combat but still on the battlefield (another player controls it now) attacks nothing. Passes before the fix too
    @Test
    fun aCreatureRemovedFromCombatAttacksNothing() = scenario(players = 3) {
        alice.battlefield(parade, whelp)
        bob.hand(charm)
        attackAnswered(whelp, "carol", charm to whelp)
        expect {
            whelp.zone shouldBe Zone.Battlefield
            carol.life shouldBe 20
        }
    }

    // CR 506.4, 608.2h: removed from combat first, it was attacking nothing as it died. Passes before the fix too
    @Test
    fun aCreatureThatDiedOutsideCombatAttackedNothing() = scenario(players = 3) {
        alice.battlefield(parade, whelp)
        bob.hand(charm, doom)
        attackAnswered(whelp, "carol", charm to whelp, doom to whelp)
        expect {
            whelp.zone shouldBe Zone.Graveyard
            carol.life shouldBe 20
        }
    }

    // CR 506.4, 506.4c: a planeswalker whose controller changed is removed from combat: its attacker still attacks, but nothing, dead or alive
    @Test
    fun anAttackerOfARemovedPlaneswalkerAttacksNothing() {
        for (responses in listOf(listOf(poach to keeper), listOf(poach to keeper, doom to whelp))) scenario(players = 3) {
            alice.battlefield(parade, whelp)
            carol.battlefield(keeper, counters = listOf(loyalty to 4))
            bob.hand(poach, doom)
            attackAnswered(whelp, keeper, *responses.toTypedArray())
            expect {
                keeper.controller shouldBe bob.id
                keeper.counters(loyalty) shouldBe 4
                carol.life shouldBe 20
                bob.life shouldBe 20
            }
        }
    }

    private val snare = Cards.invent("Briar Snare C43", "{W}", "Enchantment",
        "{W}, Sacrifice this enchantment: Exile target creature that's attacking you or a planeswalker you control.")
    private val window = Cards.invent("Shuttered Gate C43", "{3}{W}", "Artifact", "Creatures attacking you get -1/-0.")

    // CR 506.4c, 508.5: a creature whose attacked planeswalker was removed from combat attacks nobody, so it isn't "attacking you" for the
    // planeswalker's old controller. Passes before the fix too: it keeps the two wordings right with what "attacking" now leaves out
    @Test
    fun anAttackerOfARemovedPlaneswalkerIsntAttackingItsOldController() = scenario(players = 3) {
        alice.battlefield(bear, whelp)
        bob.hand(poach)
        carol.battlefield(keeper, counters = listOf(loyalty to 4))
        carol.battlefield(snare, window, "Plains")
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(bear), TargetRef.Player(carol.id)), Attack(card(whelp), TargetRef.Object(card(keeper))))))
        expect {
            bear.power shouldBe 1
            whelp.power shouldBe 1
        }
        bob.castsWithoutCosts(poach, target = keeper)
        resolve()
        expect { whelp.power shouldBe 1 }
        while (state.priority.holder != carol.id) passPriority()
        carol.activates(snare)
        assertEquals<List<TargetRef>>(listOf(TargetRef.Object(card(bear))), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(TargetRef.Object(card(bear)))))
        if (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        playOut()
        expect { bear.zone shouldBe Zone.Exile }
    }

    // ---- 2. "You may play lands" casts nothing; "cast spells" is every card's spells (CR 601.3, 716.3a, 702.168b, 305.9)

    private val harbor = Cards.inventFaces("Adventure",
        face("Saltglass Harbor C43", null, "Land — Town", "This land enters tapped.\n{T}: Add {U}.", null, null, null),
        face("Drowned Aria C43", "{4}{U}{U}", "Sorcery — Adventure", "Draw two cards.", null, null, null))
    private val orchard = Cards.invent("Hidden Orchard C43", null, "Land", "{T}: Add {G}.\nDisguise {3}")
    private val scholar = Cards.inventFaces("ModalDoubleFaced",
        face("Tidal Scholar C43", "{1}{U}", "Creature — Human Wizard", "", "2/1", null, null),
        face("Tidal Reef C43", null, "Land", "{T}: Add {U}.", null, null, null))
    private val archivist = Cards.invent("Rootbound Archivist C43", "{4}{G}{G}", "Creature — Elf Druid", "You may play lands from your graveyard.", "4/4")
    private val seer = Cards.invent("Skyglass Seer C43", "{3}{U}{U}{U}", "Enchantment", "You may play lands and cast spells from the top of your library.")
    private val debt = Cards.invent("Debtor's Spire C43", "{3}{B}{B}{B}", "Artifact", "You may play lands and cast spells from the top of your " +
        "library. If you cast a spell this way, pay life equal to its mana value rather than pay its mana cost.")
    private val bargain = Cards.invent("Midnight Bargain C43", "{2}{B}", "Sorcery", "Until end of turn, you may look at the top card of your library " +
        "any time and you may play cards from the top of your library. If you cast a spell this way, pay life equal to its mana value rather than pay its mana cost.")
    private val tally = Cards.invent("Falling Tally C43", "{1}{G}{W}{U}", "Enchantment",
        "You may cast spells from the top of your library by removing a counter from a creature you control in addition to paying their other costs.")
    private val flock = Cards.invent("Flock Caller C43", "{2}{G}", "Creature — Bird", "You may play lands and cast Bird spells from the top of your library.", "3/2")
    private val titan = Cards.invent("Mossgrave Titan C43", "{3}{B}{G}{U}", "Creature — Elemental",
        "During each of your turns, you may play a land and cast a permanent spell of each permanent type from your graveyard.", "6/6")
    private val raider = Cards.invent("Salvage Raider C43", "{1}{U}", "Creature — Pirate", "Whenever this creature deals combat damage to a player, " +
        "that player exiles that many cards from the top of their library. You may play lands from among those cards for as long as they remain exiled.", "2/2")

    private fun Scenario.castsOffered(name: String, player: ScenarioPlayer = alice): List<CastWay> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }

    /** The faces of [name] [player] may play as a land now. */
    private fun Scenario.landPlaysOffered(name: String, player: ScenarioPlayer = alice): List<Int> =
        Engine.options(state, player.id).filterIsInstance<Input.PlayLand>().filter { it.card == card(name) }.map { it.face }

    // CR 601.3, 716.3a, 702.168b: "you may play lands from your graveyard" lets a land there be played, but neither its Adventure be cast nor
    // the land face down
    @Test
    fun playingLandsFromTheGraveyardCastsNothing() = scenario {
        alice.battlefield(archivist, *lands("Island", 8))
        alice.graveyard(harbor, orchard)
        assertEquals(listOf(0), landPlaysOffered(harbor))
        assertEquals(listOf(0), landPlaysOffered(orchard))
        assertEquals(emptyList(), castsOffered(harbor), "Drowned Aria isn't a land")
        assertEquals(emptyList(), castsOffered(orchard), "a face-down creature spell isn't a land")
        assertFailsWith<IllegalArgumentException> { alice.casts(harbor, way = CastWay(face = 1)) }
        alice.plays(harbor)
        expect { harbor.zone shouldBe Zone.Battlefield }
    }

    // CR 712.9: a modal double-faced card in the graveyard is played as its face that is a land; the other face isn't cast
    @Test
    fun aModalCardsLandFaceIsPlayedFromTheGraveyard() = scenario {
        alice.battlefield(archivist, *lands("Island", 4))
        alice.graveyard(scholar)
        assertEquals(listOf(1), landPlaysOffered(scholar))
        assertEquals(emptyList(), castsOffered(scholar))
        alice.plays(scholar, face = 1)
        expect {
            scholar.zone shouldBe Zone.Battlefield
            scholar.types shouldBe listOf(CardType.Land)
        }
    }

    // CR 305.9, 716.3a, 702.168b: with "play lands and cast spells" both halves reach every card: a land with an Adventure or disguise on top is
    // played as a land or cast as that spell. Passes before the fix too: there the land half wrongly served the cast
    @Test
    fun playingLandsAndCastingSpellsFromTheTopReachesALandsOtherSpells() {
        for ((name, adventure) in listOf(harbor to true, orchard to false)) scenario {
            alice.battlefield(seer, *lands("Island", 8))
            alice.library(name)
            assertEquals(listOf(0), landPlaysOffered(name))
            val casts = castsOffered(name)
            assertTrue(casts.isNotEmpty() && casts.all { if (adventure) it.face == 1 else it.alternative != null }, "$name: $casts")
        }
    }

    // CR 601.3, 716.3a: "you may cast spells from the top … by removing a counter …" casts the Adventure of the land on top; the land isn't played with it
    @Test
    fun castingSpellsFromTheTopReachesALandsAdventure() = scenario {
        alice.battlefield(tally, *lands("Island", 8))
        alice.battlefield(bear, counters = listOf(p1p1 to 1))
        alice.library(harbor, "Island", "Island", "Island")
        assertEquals(emptyList(), landPlaysOffered(harbor))
        val ways = castsOffered(harbor)
        assertEquals(listOf(1), ways.map { it.face }.distinct())
        alice.casts(harbor, way = ways.first())
        playOut()
        expect {
            bear.counters(p1p1) shouldBe 0
            alice.hand has "Island"
        }
    }

    // CR 118.9, 601.3: spells cast from the top this way cost life rather than mana, the Adventure of a land too; never for its mana cost
    @Test
    fun aLandsAdventureFromTheTopIsCastForLife() {
        for (permission in listOf(debt, bargain)) scenario {
            if (permission == debt) alice.battlefield(debt) else alice.hand(bargain)
            alice.library(harbor, "Island", "Island", "Island")
            if (permission == bargain) { alice.castsWithoutCosts(bargain); playOut() }
            assertEquals(listOf(0), landPlaysOffered(harbor), permission)
            val ways = castsOffered(harbor)
            assertEquals(listOf(1), ways.map { it.face }, permission)
            alice.casts(harbor, way = ways.single())
            playOut()
            expect { alice.life shouldBe 14 }
        }
    }

    // CR 118.9: and with mana for it, it still can't be cast for its mana cost
    @Test
    fun aSpellCastForLifeIsntOfferedForMana() = scenario {
        alice.battlefield(debt, *lands("Island", 8))
        alice.library(harbor)
        val ways = castsOffered(harbor)
        assertEquals(1, ways.size, "$ways")
        alice.casts(harbor, way = ways.single())
        playOut()
        expect { alice.life shouldBe 14 }
    }

    // CR 601.3e: the Adventure isn't a Bird spell; the land on top is still played
    @Test
    fun aLandsAdventureIsntABirdSpell() = scenario {
        alice.battlefield(flock, *lands("Island", 8))
        alice.library(harbor)
        assertEquals(listOf(0), landPlaysOffered(harbor))
        assertEquals(emptyList(), castsOffered(harbor))
    }

    // CR 110.4b, 702.168b: "play a land and cast a permanent spell of each permanent type": the Adventure is no permanent spell; the disguised land is a
    // creature spell, cast with the creature permission
    @Test
    fun playingALandAndAPermanentSpellOfEachType() = scenario {
        alice.battlefield(titan, *lands("Island", 8))
        alice.graveyard(harbor, orchard)
        assertEquals(listOf(0), landPlaysOffered(harbor))
        assertEquals(emptyList(), castsOffered(harbor))
        assertTrue(castsOffered(orchard).isNotEmpty() && castsOffered(orchard).all { it.alternative != null }, "${castsOffered(orchard)}")
        // one land each turn: the second isn't played with the permission
        alice.plays(orchard)
        assertEquals(emptyList(), landPlaysOffered(harbor))
    }

    // CR 601.3, 716.3a: lands among another player's exiled cards are played, their Adventures aren't cast
    @Test
    fun playingLandsFromAmongExiledCardsCastsNothing() = scenario(players = 3) {
        alice.battlefield(raider, *lands("Island", 8))
        bob.library(harbor, "Forest", "Island")
        hits(raider)
        advanceTo(TurnStep.PostcombatMain)
        expect { harbor.zone shouldBe Zone.Exile }
        assertEquals(listOf(0), landPlaysOffered(harbor))
        assertEquals(emptyList(), castsOffered(harbor))
        assertEquals(emptyList(), landPlaysOffered(harbor, carol))
    }

    // ---- 4. "You may cast Zombie spells from your graveyard this turn" (CR 601.3e, 716.3a, 712.8c)

    private val summons = Cards.invent("Graveside Summons C43", "{1}{B}", "Sorcery", "You may cast Zombie spells from your graveyard this turn.")
    private val squire = Cards.inventFaces("Adventure",
        face("Bog Squire C43", "{B}", "Creature — Zombie Knight", "", "1/1", null, null),
        face("Grim Insight C43", "{2}{B}", "Instant — Adventure", "Draw a card.", null, null, null))
    private val tutor = Cards.inventFaces("ModalDoubleFaced",
        face("Grave Tutor C43", "{2}{B}", "Creature — Human Wizard", "", "2/2", null, null),
        face("Risen Tutor C43", "{3}{B}", "Creature — Zombie Wizard", "", "3/3", null, null))

    // CR 601.3e: the spell is judged, not the card in the graveyard: the Adventure (CR 716.3a) isn't a Zombie spell, a modal card's Zombie back is (CR 712.8c)
    @Test
    fun zombieSpellsFromTheGraveyardAreJudgedAsTheSpellCast() = scenario {
        alice.battlefield(*lands("Swamp", 8))
        alice.hand(summons)
        alice.graveyard(squire, tutor)
        alice.castsWithoutCosts(summons)
        playOut()
        assertEquals(listOf(0), castsOffered(squire).map { it.face }.distinct())
        assertEquals(listOf(1), castsOffered(tutor).map { it.face }.distinct())
    }

    // ---- 5. A colour before an or-list, then an alternative with an article of its own (CR 105.2)

    private val gauntlets = Cards.invent("Cinder Gauntlets C43", "{5}", "Artifact", "If a red instant or sorcery spell you control or a red planeswalker " +
        "you control would deal damage to a permanent or player, it deals that much damage plus 2 to that permanent or player instead.")
    private val tide = Cards.invent("Drowning Tide C43", "{2}{U}", "Sorcery", "Drowning Tide C43 deals 3 damage to any target.")
    private val wave = Cards.invent("Searing Wave C43", "{2}{R}", "Sorcery", "Searing Wave C43 deals 3 damage to any target.")

    // CR 105.2: "red" describes the instant and the sorcery: a blue sorcery deals no more, a red one 2 more
    @Test
    fun onlyRedSorceriesDealMore() = scenario(players = 3) {
        alice.battlefield(gauntlets)
        alice.hand(tide, wave)
        alice.castsWithoutCosts(tide, target = "bob")
        playOut()
        alice.castsWithoutCosts(wave, target = "carol")
        playOut()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 15
        }
    }

    // ---- 3. Attack triggers once for each planeswalker or player attacked (CR 603.2c, 508.3e)

    private val vow = Cards.invent("Vow of the Veil C43", "{1}{W}{B}", "Legendary Enchantment",
        "Whenever an opponent attacks a planeswalker you control with one or more creatures, Vow of the Veil C43 deals 2 damage to that player and you gain 2 life.")
    private val captain = Cards.invent("Banner Captain C43", "{1}{R}{W}", "Legendary Creature — Kor Warrior",
        "Whenever you attack a player with one or more equipped creatures, draw a card.", "3/3")
    private val broker = Cards.invent("Alley Broker C43", "{1}{G}{W}{U}", "Legendary Creature — Cat Citizen",
        "Whenever you attack a player or planeswalker with one or more creatures with power 1 or less, draw a card.", "2/2")
    private val blade = Cards.invent("Band Blade C43", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val dirk = Cards.invent("Band Dirk C43", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val pike = Cards.invent("Band Pike C43", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")

    /** Alice, or [by], attacks as [attacks] say: each creature with what it attacks. */
    private fun Scenario.declares(vararg attacks: Pair<String, TargetRef>, by: ScenarioPlayer = alice) {
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(by.id, attacks.map { (attacker, target) -> Attack(card(attacker), target) }))
        playOut()
    }

    // CR 603.2c: two creatures at one planeswalker are one attack on it, a creature at another a second; Carol's attacked planeswalker is none of Alice's
    @Test
    fun theVowTriggersOnceForEachPlaneswalkerAttacked() = scenario(players = 3) {
        alice.battlefield(vow)
        alice.battlefield(keeper, sage, counters = listOf(loyalty to 4))
        bob.battlefield(whelp, runt, bear)
        turn(number = 2, active = bob)
        declares(whelp to TargetRef.Object(card(keeper)), runt to TargetRef.Object(card(keeper)), bear to TargetRef.Object(card(sage)), by = bob)
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 24
        }
    }

    // CR 603.2c: once however many creatures attack the one planeswalker. Passes before the fix too
    @Test
    fun theVowTriggersOnceForSeveralAttackersOfOnePlaneswalker() = scenario(players = 3) {
        alice.battlefield(vow)
        alice.battlefield(keeper, counters = listOf(loyalty to 4))
        bob.battlefield(whelp, runt, bear)
        turn(number = 2, active = bob)
        declares(whelp to TargetRef.Object(card(keeper)), runt to TargetRef.Object(card(keeper)), bear to TargetRef.Player(alice.id), by = bob)
        expect {
            bob.life shouldBe 18
            alice.life shouldBe 22
        }
    }

    // CR 508.3e, 603.2c: "you attack a player with one or more equipped creatures": once for each player attacked so, however many attack them
    @Test
    fun attackingEachPlayerWithEquippedCreaturesDrawsForEach() = scenario(players = 3) {
        libraries()
        alice.battlefield(captain, whelp, runt, stray)
        alice.battlefield(blade, dirk, pike)
        attach(blade, to = whelp)
        attach(dirk, to = runt)
        attach(pike, to = stray)
        declares(whelp to TargetRef.Player(bob.id), runt to TargetRef.Player(bob.id), stray to TargetRef.Player(carol.id), captain to TargetRef.Player(carol.id))
        assertEquals(2, state.player(alice.id).hand.size)
    }

    // CR 508.3e, 603.2c: "you attack a player or planeswalker with …": once for each player and each planeswalker attacked
    @Test
    fun attackingPlayersAndAPlaneswalkerDrawsForEach() = scenario(players = 3) {
        libraries()
        alice.battlefield(broker, whelp, runt, stray, pup)
        bob.battlefield(keeper, counters = listOf(loyalty to 4))
        declares(whelp to TargetRef.Player(bob.id), runt to TargetRef.Object(card(keeper)), stray to TargetRef.Object(card(keeper)),
            pup to TargetRef.Player(carol.id), broker to TargetRef.Player(carol.id))
        assertEquals(3, state.player(alice.id).hand.size)
    }

    // ---- 6. Searching another player's library shows it to the searcher (CR 701.23a; owner, 2026-12-24)

    private val claim = Cards.invent("Rival's Claim C43", "{3}{U}{U}", "Sorcery",
        "Search target opponent's library for a creature card and put that card onto the battlefield under your control. Then that player shuffles.")
    private val lastPage = Cards.invent("Last Page C43", "{2}{B}{B}", "Instant", "Exile target creature or planeswalker. Search its controller's graveyard, hand, " +
        "and library for any number of cards with the same name as that permanent and exile them. That player shuffles, then draws a card for each card exiled from their hand this way.")
    private val survey = Cards.invent("Grove Survey C43", "{G}", "Sorcery", "Search your library for a creature card, reveal it, put it into your hand, then shuffle.")
    private val theft = Cards.invent("Boundless Theft C43", "{4}{U}{R}", "Sorcery", "For each player, search that player's library for a nonland card and " +
        "exile it, then that player shuffles. You may cast those cards without paying their mana costs.")

    /** The choices made without asking so far, for the hosts to show ([GameEvent.ChosenWithoutAsking]). */
    private val Scenario.unasked get() = applied.mapNotNull { (it as? Change.Happened)?.event as? GameEvent.ChosenWithoutAsking }

    // CR 701.23a: nothing matches: no choice to make, but Alice looked at Bob's whole library, so the hosts are told what she saw
    @Test
    fun aSearchOfAnotherLibraryThatFindsNothingShowsIt() = scenario(players = 3) {
        libraries()
        alice.hand(claim)
        val library = state.player(bob.id).library
        alice.castsWithoutCosts(claim, target = "bob")
        resolve()
        assertEquals(null, pending)
        val shown = unasked.single()
        assertEquals(alice.id, shown.player)
        assertEquals(emptyList(), shown.options + shown.chosen)
        assertEquals(library.toSet(), shown.others.toSet())
    }

    // CR 701.23a: something matches: the choice holds the library's other cards beside those she may find
    @Test
    fun aSearchOfAnotherLibraryShowsItsOtherCards() = scenario(players = 3) {
        libraries()
        bob.library(bear, "Forest")
        alice.hand(claim)
        val library = state.player(bob.id).library
        alice.castsWithoutCosts(claim, target = "bob")
        resolve()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(listOf<ObjectId>(card(bear)), asked.options)
        assertEquals((library - card(bear)).toSet(), asked.others.toSet())
        assertTrue(asked.among)
        alice.chooses(bear)
        expect { bear.controller shouldBe alice.id }
    }

    // CR 701.23a, b: the only card found is in Bob's graveyard (it must be found there): his library and hand are shown all the same
    @Test
    fun aCardFoundInTheGraveyardStillShowsTheLibrary() = scenario(players = 3) {
        libraries()
        bob.battlefield(bear)
        bob.graveyard(bear)
        bob.hand("Swamp")
        alice.hand(lastPage)
        val hidden = state.player(bob.id).let { it.library + it.hand }
        alice.castsWithoutCosts(lastPage, target = bear)
        resolve()
        val open = pending as? Decision.ChooseObjects
        val others = open?.others ?: unasked.single().others
        assertEquals(hidden.toSet(), others.toSet())
        if (open != null) answer(Answer.Objects(open.options))
        expect { alice.graveyard has lastPage }
        assertEquals(emptyList(), state.player(bob.id).graveyard)
    }

    // CR 701.23a: each other player's library is shown, those with nothing to find too; her own needs no showing (owner, 2026-12-24)
    @Test
    fun eachOtherPlayersLibraryIsShown() = scenario(players = 3) {
        libraries()
        carol.library(bear)
        alice.hand(theft)
        val bobs = state.player(bob.id).library
        val carols = state.player(carol.id).library
        alice.castsWithoutCosts(theft)
        resolve()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals((carols - card(bear)).toSet(), asked.others.toSet())
        alice.chooses(bear)
        playOut(may = false)
        assertEquals(listOf(bobs.toSet()), unasked.map { it.others.toSet() }, "Bob's library, not Alice's own")
    }

    // Her own library that holds nothing to find: nothing to show, she can look at it any time (owner, 2026-12-24). Passes before the fix too
    @Test
    fun aSearchOfHerOwnLibraryIsAsBefore() = scenario(players = 3) {
        libraries()
        alice.library(bear)
        alice.hand(survey, survey)
        alice.castsWithoutCosts(survey)
        resolve()
        assertEquals(emptyList(), decision<Decision.ChooseObjects>().others)
        alice.chooses(bear)
        playOut()
        alice.castsWithoutCosts(survey)
        playOut()
        assertEquals(emptyList(), unasked)
    }
}
