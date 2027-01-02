package arcanum.engine.sets.m12

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * Magic 2012 chunk 04b in play: the invented names carry the oracle text of Arachnus Spinner, Stonehorn Dignitary, Autumn's Veil, Consume Spirit, Arbalest
 * Elite and Vengeful Pharaoh. Elixir of Immortality and Chandra's Phoenix are played in M14 (M14Chunk03bUnreadScenariosTest).
 */
class M12Chunk04bUnreadScenariosTest {
    private val ox = Cards.invent("Ashen Hill Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Marsh Path Boar", "{1}{G}", "Creature — Boar", "", "2/2")
    private val mammoth = Cards.invent("Pale Steppe Mammoth", "{4}{W}", "Creature — Elephant", "", "4/5")
    private val colossus = Cards.invent("Steppe Colossus of Orl", "{5}{G}", "Creature — Giant", "", "6/5")
    private val stoneOx = Cards.invent("Undying Basalt Ox", "{4}{G}", "Creature — Ox", "Indestructible", "3/3")
    private val sage = Cards.invent("Oruen, Quiet Sage", "{3}{W}", "Legendary Planeswalker — Oruen", "[+1]: You gain 1 life.", loyalty = "5")
    private val lance = Cards.invent("Jolting Thrice Lance", "{2}{R}", "Instant", "Jolting Thrice Lance deals 3 damage to any target.")
    private val blessing = Cards.invent("Veilmother's Blessing", "{W}", "Instant", "Prevent all damage that would be dealt to target creature this turn.")

    private val matron = Cards.invent("Loomweb Matron", "{5}{G}", "Creature — Spider", """
        Reach
        Tap an untapped Spider you control: Search your graveyard and/or library for a card named Loomweb Snare and put it onto the battlefield attached to target creature. If you search your library this way, shuffle.
    """, "5/7")
    private val snare = Cards.invent("Loomweb Snare", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't attack or block.
    """)
    private val warded = Cards.invent("Palewarded Drifter", "{1}{B}", "Creature — Spirit", "Protection from white", "2/2")

    private val envoy = Cards.invent("Basaltgate Envoy", "{3}{W}", "Creature — Rhino Soldier",
        "When this creature enters, target opponent skips their next combat phase.", "1/4")
    private val flicker = Cards.invent("Flicker of Basaltgate", "{W}", "Instant",
        "Exile target creature you control, then return it to the battlefield under your control.")
    private val surge = Cards.invent("Surge of the Second Charge", "{2}{R}{R}", "Sorcery",
        "Untap all creatures you control. After this main phase, there is an additional combat phase followed by an additional main phase.")

    private val hush = Cards.invent("Hush of the Understory", "{G}", "Instant",
        "Spells you control can't be countered by blue or black spells this turn, and creatures you control can't be the targets of blue or black spells this turn.")
    private val refusal = Cards.invent("Tidewise Refusal", "{1}{U}", "Instant", "Counter target spell. Draw a card.")
    private val veto = Cards.invent("Ember Veto of Orl", "{R}", "Instant", "Counter target spell.")
    private val adept = Cards.invent("Spellbreak Adept of Orl", "{1}{U}", "Creature — Merfolk Wizard", "{U}, {T}: Counter target spell.", "1/1")
    private val severance = Cards.invent("Gloomhand Severance", "{1}{B}", "Instant", "Destroy target creature. You gain 2 life.")

    private val drink = Cards.invent("Drink the Ember Soul", "{X}{1}{B}", "Sorcery", """
        Spend only black mana on X.
        Drink the Ember Soul deals X damage to any target and you gain X life.
    """)
    private val tithe = Cards.invent("Onyx Tithe Idol", "{3}", "Artifact", "Black spells you cast cost {2} less to cast.")
    private val yard = Cards.invent("Kindled Training Yard", "{1}", "Enchantment",
        "Activated abilities of creatures you control cost {2} less to activate. This effect can't reduce the mana in that cost to less than one mana.")
    private val rats = Cards.invent("Barrow Vermin", "{2}{B}", "Creature — Rat",
        "{X}: This creature deals X damage to each creature and each player. Spend only black mana on X.", "1/1")
    private val scholar = Cards.invent("Gravecall Scholar of Orl", "{1}{U}", "Creature — Human Wizard",
        "When this creature enters, target instant or sorcery card in your graveyard gains flashback until end of turn. The flashback cost is equal to its mana cost.", "2/1")

    private val arbalester = Cards.invent("Steadfast Arbalester", "{2}{W}{W}", "Creature — Human Archer",
        "{2}{W}, {T}: This creature deals 3 damage to target attacking or blocking creature. This creature doesn't untap during your next untap step.", "2/3")
    private val tyrant = Cards.invent("Sepulcher Tyrant of Ket", "{2}{B}{B}{B}", "Creature — Zombie", """
        Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
        Whenever combat damage is dealt to you or a planeswalker you control, if this card is in your graveyard, destroy target attacking creature, then put this card on top of your library.
    """, "5/4")

    private fun Scenario.fullLibraries() = players.forEach { it.library(*Array(10) { "Plains" }) }
    private fun lands(count: Int, name: String) = Array(count) { name }
    private fun Scenario.shuffles(player: ScenarioPlayer) = applied.count { it is Change.Shuffle && it.player == player.id }

    // ---- Loomweb Matron (Arachnus Spinner)

    private fun Scenario.weave(on: String) {
        alice.activates(matron, target = on, choosing = listOf(matron))
        allPass()
    }

    // CR 701.23a, b: one search of the graveyard alone: the card there must be found, the library isn't shuffled; 701.3a: attached to the target, under
    // Alice's control; 302.6: a Spider that just came can be tapped for it (no {T})
    @Test
    fun theMatronWeavesFromTheGraveyard() = scenario(players = 3) {
        alice.battlefield(matron, sick = true)
        alice.graveyard(snare)
        alice.library("Plains", snare, "Plains")
        bob.battlefield(ox)
        weave(ox)
        answer(Answer.Option("graveyard"))
        if (pending != null) {
            assertEquals(1, decision<Decision.ChooseObjects>().min)
            alice.chooses(snare)
        }
        playOut()
        expect {
            matron.tapped shouldBe true
            alice.graveyard lacks snare
            alice.library has snare
            alice.battlefield has snare
            shuffles(alice) shouldBe 0
        }
        assertEquals(TargetRef.Object(card(ox)), state.obj(card(snare, zone = Zone.Battlefield))!!.attachedTo)
    }

    // CR 701.23b: nothing needs to be found in the library; it was searched, so it is shuffled
    @Test
    fun theMatronMayFindNothingInTheLibrary() = scenario {
        alice.battlefield(matron)
        alice.library("Plains", snare, "Plains")
        bob.battlefield(ox)
        weave(ox)
        answer(Answer.Option("library"))
        assertEquals(0, decision<Decision.ChooseObjects>().min)
        alice.chooses()
        playOut()
        expect {
            alice.battlefield lacks snare
            shuffles(alice) shouldBe 1
        }
    }

    // CR 608.2b: the target gone, nothing is searched or shuffled
    @Test
    fun theMatronWithoutItsTargetSearchesNothing() = scenario {
        alice.battlefield(matron)
        alice.graveyard(snare)
        alice.library("Plains", "Plains")
        bob.battlefield(ox)
        alice.activates(matron, target = ox, choosing = listOf(matron))
        move(ox, Zone.Hand)
        allPass()
        assertEquals(null, pending)
        expect {
            alice.graveyard has snare
            shuffles(alice) shouldBe 0
        }
    }

    // CR 303.4i: a white Aura can't enchant a creature with protection from white: it stays where it is
    @Test
    fun theSnareStaysWhereItIsWhenItCantEnchantTheTarget() = scenario {
        alice.battlefield(matron)
        alice.graveyard(snare)
        alice.library("Plains", "Plains")
        bob.battlefield(warded)
        weave(warded)
        answer(Answer.Option("graveyard"))
        if (pending is Decision.ChooseObjects) alice.chooses(snare)
        playOut()
        expect { alice.graveyard has snare }
    }

    // ---- Basaltgate Envoy (Stonehorn Dignitary)

    /** Everyone passes in the main phase of [turn]: what begins next. */
    private fun Scenario.afterMain(turn: Int): TurnStep {
        advanceTo(TurnStep.PrecombatMain, turn = turn)
        allPass()
        return state.turn.step
    }

    private fun Scenario.skipsLeft() = state.effects.values.count { e -> Mechanic.SkipCombatPhase in e.mechanics }

    // CR 500.11, 506.1, 614.10a: Bob goes from his first main phase to his second once; Carol's turn and his next one are as usual
    @Test
    fun theEnvoySkipsOneCombatPhaseOfOneOpponent() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(*lands(4, "Plains"))
        alice.hand(envoy)
        bob.battlefield(ox)
        alice.casts(envoy)
        playOut("bob")
        assertEquals(1, skipsLeft())
        assertEquals(TurnStep.PostcombatMain, afterMain(2))
        assertEquals(0, skipsLeft())
        assertEquals(TurnStep.BeginningOfCombat, afterMain(3))
        assertEquals(TurnStep.BeginningOfCombat, afterMain(5))
        advanceTo(TurnStep.DeclareAttackers, turn = 5)
        bob.attacks(ox, defender = "alice")
        expect { ox.tapped shouldBe true }
    }

    // CR 614.10a: two of them skip his next two
    @Test
    fun twoEnvoysSkipTwoCombatPhases() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(*lands(5, "Plains"))
        alice.hand(envoy, flicker)
        alice.casts(envoy)
        playOut("bob")
        alice.casts(flicker, target = envoy)
        playOut("bob")
        assertEquals(2, skipsLeft())
        assertEquals(TurnStep.PostcombatMain, afterMain(2))
        assertEquals(1, skipsLeft())
        assertEquals(TurnStep.PostcombatMain, afterMain(5))
        assertEquals(TurnStep.BeginningOfCombat, afterMain(8))
    }

    // CR 614.10: a combat phase that has begun can't be skipped any more: the next one is
    @Test
    fun aCombatPhaseUnderWayGoesOn() = scenario(players = 3) {
        fullLibraries()
        turn(number = 2, active = bob, step = TurnStep.BeginningOfCombat)
        alice.battlefield("Plains", envoy)
        alice.hand(flicker)
        bob.battlefield(ox)
        bob.passes()
        carol.passes()
        alice.casts(flicker, target = envoy)
        playOut("bob")
        assertEquals(1, skipsLeft())
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ox, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) carol.blocks()
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 17 }
        assertEquals(TurnStep.PostcombatMain, afterMain(5))
    }

    // CR 614.10a, 500.8: the first combat phase to come is the additional one: it is skipped, the additional main phase after it happens, then the
    // turn's own combat phase
    @Test
    fun theAdditionalCombatPhaseComesFirstSoItIsTheOneSkipped() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(*lands(4, "Plains"))
        alice.hand(envoy)
        bob.battlefield(ox, *lands(4, "Mountain"))
        bob.hand(surge)
        alice.casts(envoy)
        playOut("bob")
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(surge)
        playOut()
        allPass()
        assertEquals(TurnStep.PostcombatMain, state.turn.step)
        assertEquals(0, skipsLeft())
        allPass()
        assertEquals(TurnStep.BeginningOfCombat, state.turn.step)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ox, defender = "carol")
        advanceTo(TurnStep.PostcombatMain)
        allPass()
        assertEquals(TurnStep.End, state.turn.step)
    }

    // CR 614.10a, 500.8: two skips: the additional one and the turn's own, and the main phase after each of them happens
    @Test
    fun twoSkipsTakeTheAdditionalCombatPhaseAndTheTurnsOwn() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(*lands(5, "Plains"))
        alice.hand(envoy, flicker)
        bob.battlefield(*lands(4, "Mountain"))
        bob.hand(surge)
        alice.casts(envoy)
        playOut("bob")
        alice.casts(flicker, target = envoy)
        playOut("bob")
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(surge)
        playOut()
        allPass()
        assertEquals(TurnStep.PostcombatMain to 1, state.turn.step to skipsLeft())
        allPass()
        assertEquals(TurnStep.PostcombatMain to 0, state.turn.step to skipsLeft())
        allPass()
        assertEquals(TurnStep.End, state.turn.step)
    }

    // ---- Hush of the Understory (Autumn's Veil)

    // CR 101.2, 611.2c: a spell cast later isn't countered by a blue spell, whose other instruction is followed (CR 608.2c); a red one counters
    @Test
    fun blueSpellsCantCounterYoursRedOnesCan() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(*lands(6, "Forest"))
        alice.hand(hush, boar, ox)
        bob.battlefield("Island", "Island")
        bob.hand(refusal)
        carol.battlefield("Mountain")
        carol.hand(veto)
        alice.casts(hush)
        playOut()
        alice.casts(boar)
        alice.passes()
        bob.casts(refusal, target = boar)
        playOut()
        expect {
            alice.battlefield has boar
            bob.graveyard has refusal
            bob.hand has "Plains"
        }
        alice.casts(ox)
        alice.passes()
        bob.passes()
        carol.casts(veto, target = ox)
        playOut()
        expect { alice.graveyard has ox }
    }

    // CR 113.9: a blue creature's ability isn't a blue spell; another player's spells aren't protected
    @Test
    fun abilitiesCounterAndOthersSpellsAreCountered() = scenario(players = 3) {
        alice.battlefield(*lands(3, "Forest"))
        alice.hand(hush, boar)
        bob.battlefield(adept, "Island", "Island", "Island")
        bob.hand(refusal)
        bob.library("Plains")
        carol.battlefield(*lands(3, "Mountain"))
        carol.hand(lance)
        alice.casts(hush)
        playOut()
        alice.passes()
        bob.passes()
        carol.casts(lance, target = "alice")
        carol.passes()
        alice.passes()
        bob.casts(refusal, target = lance, paying = listOf("Island", "Island#1"))
        playOut()
        expect { alice.life shouldBe 20; carol.graveyard has lance }
        alice.casts(boar)
        alice.passes()
        bob.activates(adept, target = boar)
        playOut()
        expect { alice.graveyard has boar }
    }

    // CR 608.2b: the black spell's only target is illegal as it resolves: nothing of it happens
    @Test
    fun aBlackSpellOnItsWayFailsToo() = scenario(players = 3) {
        alice.battlefield("Forest", ox)
        alice.hand(hush)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(severance)
        alice.passes()
        bob.casts(severance, target = ox)
        bob.passes()
        carol.passes()
        alice.casts(hush)
        playOut()
        expect {
            alice.battlefield has ox
            bob.graveyard has severance
            bob.life shouldBe 20
        }
    }

    // CR 115.1, 611.2c: your own black spell can't target your creature either, also one that came later; another player's creature it can
    @Test
    fun yourOwnBlackSpellCantTargetYourCreatures() = scenario(players = 3) {
        alice.battlefield(*lands(3, "Forest"), "Swamp", "Swamp")
        alice.hand(hush, boar, severance)
        carol.battlefield(ox)
        alice.casts(hush)
        playOut()
        alice.casts(boar, paying = listOf("Forest#1", "Forest#2"))
        playOut()
        assertFails { alice.casts(severance, target = boar) }
    }

    @Test
    fun yourBlackSpellCanTargetAnothersCreature() = scenario(players = 3) {
        alice.battlefield("Forest", "Swamp", "Swamp", boar)
        alice.hand(hush, severance)
        carol.battlefield(ox)
        alice.casts(hush)
        playOut()
        alice.casts(severance, target = ox)
        playOut()
        expect { carol.graveyard has ox; alice.life shouldBe 22 }
    }

    // ---- Drink the Ember Soul (Consume Spirit)

    // CR 107.3a, 601.2h: black mana for X and {B}, any for {1}
    @Test
    fun onlyBlackManaPaysForX() {
        scenario(players = 3) {
            alice.battlefield(*lands(3, "Swamp"), "Mountain")
            alice.hand(drink)
            alice.casts(drink, target = "carol", x = 2)
            playOut()
            expect { carol.life shouldBe 18; alice.life shouldBe 22; "Mountain".tapped shouldBe true }
        }
        scenario {
            alice.battlefield(*lands(2, "Swamp"), *lands(2, "Mountain"))
            alice.hand(drink)
            alice.casts(drink, target = "bob", x = 2)
            assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
        }
    }

    // CR 615.6, 608.2h: the life is X, whatever becomes of the damage; 608.2b: with its target gone nothing happens
    @Test
    fun theLifeDoesntDependOnTheDamage() {
        scenario {
            alice.battlefield(*lands(4, "Swamp"))
            alice.hand(drink)
            bob.battlefield(boar, "Plains")
            bob.hand(blessing)
            alice.casts(drink, target = boar, x = 2)
            alice.passes()
            bob.casts(blessing, target = boar)
            playOut()
            expect { bob.battlefield has boar; alice.life shouldBe 22 }
        }
        scenario {
            alice.battlefield(*lands(4, "Swamp"))
            alice.hand(drink)
            bob.battlefield(boar)
            alice.casts(drink, target = boar, x = 2)
            move(boar, Zone.Hand)
            playOut()
            expect { alice.life shouldBe 20; alice.graveyard has drink }
        }
    }

    // CR 107.4b, 118.7a: X is generic mana, so a reduction by generic mana takes it off: X = 3 less {2} is one black mana for X, {1} and {B}
    @Test
    fun aGenericReductionReducesTheRestrictedX() {
        scenario {
            alice.battlefield(tithe, *lands(2, "Swamp"), "Mountain")
            alice.hand(drink)
            alice.casts(drink, target = "bob", x = 3)
            playOut()
            expect { bob.life shouldBe 17; alice.life shouldBe 23; "Mountain".tapped shouldBe true }
        }
        // what is left of X is still paid with black mana only
        scenario {
            alice.battlefield(tithe, "Swamp", *lands(2, "Mountain"))
            alice.hand(drink)
            alice.casts(drink, target = "bob", x = 3)
            assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
        }
        // X = 1: the reduction takes off X and {1}, never {B}
        scenario {
            alice.battlefield(tithe, "Swamp")
            alice.hand(drink)
            alice.casts(drink, target = "bob", x = 1)
            playOut()
            expect { bob.life shouldBe 19 }
        }
    }

    // CR 118.7a, 602.2b: an ability's X paid with black mana only is reduced too, not below one mana, and that one is black
    @Test
    fun aGenericReductionReducesAnAbilitysRestrictedX() {
        scenario {
            alice.battlefield(yard, rats, "Swamp")
            alice.activates(rats, x = 3)
            playOut()
            expect { bob.life shouldBe 17 }
        }
        scenario {
            alice.battlefield(yard, rats, "Mountain")
            alice.activates(rats, x = 3)
            assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
        }
    }

    // CR 702.34a, 601.2h: cast for a flashback cost equal to its mana cost, X is paid with black mana too
    @Test
    fun theRestrictionHoldsForAFlashbackCostWithX() {
        fun flashback(vararg sources: String, then: Scenario.() -> Unit) = scenario {
            fullLibraries()
            alice.battlefield("Island", "Island", *sources)
            alice.hand(scholar)
            alice.graveyard(drink)
            alice.casts(scholar, paying = listOf("Island", "Island#1"))
            playOut(drink)
            alice.casts(drink, target = "bob", x = 2, way = permitted(drink))
            then()
        }
        flashback("Swamp", "Swamp", "Swamp", "Mountain") {
            playOut()
            expect { bob.life shouldBe 18; alice.exile has drink }
        }
        flashback("Swamp", "Swamp", "Mountain", "Mountain") { assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty()) }
    }

    // ---- Steadfast Arbalester (Arbalest Elite)

    private fun Scenario.shoots() {
        turn(number = 2, active = bob)
        fullLibraries()
        alice.battlefield(arbalester, *lands(3, "Plains"))
        bob.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ox)
        bob.passes()
        alice.activates(arbalester, target = ox)
    }

    // CR 502.3: it stays tapped through Alice's next untap step and untaps in the one after
    @Test
    fun theArbalesterStaysTappedThroughYourNextUntapStep() = scenario {
        shoots()
        playOut()
        expect { bob.graveyard has ox; alice.life shouldBe 20 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { arbalester.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect { arbalester.tapped shouldBe false }
    }

    // CR 608.2b: with its target gone the ability does nothing at all
    @Test
    fun theArbalesterUntapsWhenItsShotHadNoTarget() = scenario {
        shoots()
        move(ox, Zone.Hand)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { arbalester.tapped shouldBe false }
    }

    // CR 611.2a, 502.3: "your next untap step" is Alice's: under Bob's control it untaps in his
    @Test
    fun aStolenArbalesterUntapsForItsNewController() = scenario {
        shoots()
        playOut()
        val id = card(arbalester)
        change(Changes.effect(state) { ts ->
            EffectObject(EffectId("m12-control:$ts"), listOf(Mechanic.ControlledBy(Players.You)), affects = null, locked = listOf(id), source = null,
                controller = bob.id, timestamp = ts, createdTurn = state.turn.number, duration = Duration.Indefinitely)
        })
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { arbalester.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { arbalester.tapped shouldBe false }
    }

    // ---- Sepulcher Tyrant of Ket (Vengeful Pharaoh)

    /** Bob attacks, each attacker its defender; Alice's [blocks], blocker to attacker; combat damage is dealt. */
    private fun Scenario.strikes(vararg attacks: Pair<String, TargetRef>, blocks: List<Pair<String, String>> = emptyList()) {
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, attacks.map { (attacker, defender) -> Attack(card(attacker), defender) }))
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null && blocks.isNotEmpty()) alice.blocks(*blocks.toTypedArray())
        while (state.turn.step != TurnStep.CombatDamage) if (state.priority.holder == null) declareNone() else passPriority()
    }

    /** The triggers go on the Stack, each with the next of [targets]: how many there are. */
    private fun Scenario.triggers(vararg targets: String): Int {
        val left = ArrayDeque(targets.toList())
        while (true) when (val d = pending) {
            is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
            is Decision.Targets -> answer(Answer.Targets(listOf(target(left.removeFirst()))))
            else -> return state.stack.size
        }
    }

    private fun Scenario.bobsTurn(vararg creatures: String) {
        turn(number = 2, active = bob)
        fullLibraries()
        bob.battlefield(*creatures)
    }

    // CR 510.2, 603.2c: two creatures deal you combat damage at once: one trigger; the target needn't have dealt any of it
    @Test
    fun theTyrantTriggersOnceForAllTheDamageDealtToYou() = scenario(players = 3) {
        bobsTurn(ox, boar, mammoth)
        alice.graveyard(tyrant)
        strikes(ox to TargetRef.Player(alice.id), boar to TargetRef.Player(alice.id), mammoth to TargetRef.Player(carol.id))
        assertEquals(1, triggers(mammoth))
        playOut()
        expect {
            alice.life shouldBe 15
            bob.graveyard has mammoth
            bob.battlefield has ox
            alice.library.names.first() shouldBe tyrant
        }
    }

    // CR 603.2c, 603.4: once for you and once for your planeswalker; the card has left the graveyard when the second resolves, which does nothing
    @Test
    fun theTyrantTriggersForYourPlaneswalkerToo() = scenario(players = 3) {
        bobsTurn(ox, boar)
        alice.graveyard(tyrant)
        alice.battlefield(sage, counters = listOf(CounterKind.Loyalty to 5))
        strikes(ox to TargetRef.Player(alice.id), boar to TargetRef.Object(card(sage)))
        assertEquals(2, triggers(ox, boar))
        playOut()
        expect {
            sage.counters(CounterKind.Loyalty) shouldBe 3
            alice.library.names.first() shouldBe tyrant
            bob.graveyard.size shouldBe 1
            bob.battlefield.size shouldBe 1
        }
    }

    // CR 603.10: on the battlefield as the damage is dealt, it isn't in the graveyard then, though it dies of the same damage
    @Test
    fun theTyrantDyingInThatCombatDoesntTrigger() = scenario(players = 3) {
        bobsTurn(ox, colossus)
        alice.battlefield(tyrant)
        strikes(ox to TargetRef.Player(alice.id), colossus to TargetRef.Player(alice.id), blocks = listOf(tyrant to colossus))
        assertEquals(0, triggers())
        expect {
            alice.life shouldBe 17
            alice.graveyard has tyrant
            bob.graveyard has colossus
            bob.battlefield has ox
        }
    }

    // CR 608.2b: its target gone, it stays in the graveyard; 702.12b: an indestructible target isn't destroyed, and the card still goes on top
    @Test
    fun theTyrantNeedsItsTargetButNotItsDeath() {
        scenario {
            bobsTurn(ox)
            alice.graveyard(tyrant)
            strikes(ox to TargetRef.Player(alice.id))
            assertEquals(1, triggers(ox))
            move(ox, Zone.Hand)
            playOut()
            expect { alice.graveyard has tyrant }
        }
        scenario {
            bobsTurn(stoneOx)
            alice.graveyard(tyrant)
            strikes(stoneOx to TargetRef.Player(alice.id))
            assertEquals(1, triggers(stoneOx))
            playOut()
            expect { bob.battlefield has stoneOx; alice.library.names.first() shouldBe tyrant }
        }
    }

    // CR 603.2: not for noncombat damage, nor for combat damage dealt to another player
    @Test
    fun theTyrantIgnoresOtherDamage() = scenario(players = 3) {
        bobsTurn(ox, *lands(3, "Mountain"))
        bob.hand(lance)
        alice.graveyard(tyrant)
        bob.casts(lance, target = "alice")
        playOut()
        expect { alice.life shouldBe 17 }
        strikes(ox to TargetRef.Player(carol.id))
        assertEquals(0, triggers())
        expect { carol.life shouldBe 17; alice.graveyard has tyrant }
    }
}
