package arcanum.engine.sets.znr

import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The ZNR condition and party cards of chunk 05, played: the invented names carry the oracle text of Nimble Trapfinder, Hagra Mauling,
 * Spikefield Hazard, Lullmage's Domination, Relic Amulet, Zareth San, Nahiri, Heir of the Ancients, Drana, the Last Bloodchief and Kargan
 * Intimidator.
 */
class ZnrChunk05ConditionsAndPartyScenariosTest {
    private val charge = CounterKind.Named("charge")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val snarewalker = Cards.invent("Deft Snarewalker", "{1}{U}", "Creature — Human Rogue", """
        This creature can't be blocked if you had another Cleric, Rogue, Warrior, or Wizard enter the battlefield under your control this turn.
        At the beginning of combat on your turn, if you have a full party, creatures you control gain "Whenever this creature deals combat damage to a player, draw a card" until end of turn.
    """, "2/1")
    private val rending = Cards.inventFaces("ModalDoubleFaced",
        face("Grisly Rending", "{2}{B}{B}", "Instant", """
            This spell costs {1} less to cast if an opponent controls no basic lands.
            Destroy target creature.
        """, null, null, null),
        face("Grisly Hollow", null, "Land", """
            This land enters tapped.
            {T}: Add {B}.
        """, null, null, null),
    )
    private val peril = Cards.inventFaces("ModalDoubleFaced",
        face("Shardfield Peril", "{R}", "Instant",
            "Shardfield Peril deals 1 damage to any target. If a permanent dealt damage this way would die this turn, exile it instead.", null, null, null),
        face("Shardfield Grotto", null, "Land", """
            This land enters tapped.
            {T}: Add {R}.
        """, null, null, null),
    )
    private val seizure = Cards.invent("Tidecaller's Seizure", "{X}{U}{U}{U}", "Sorcery", """
        This spell costs {3} less to cast if it targets a creature whose controller has eight or more cards in their graveyard.
        Gain control of target creature with mana value X.
    """)
    private val trinket = Cards.invent("Charged Trinket", "{2}", "Artifact", """
        Whenever you cast an instant, sorcery, or Wizard spell, put a charge counter on this artifact.
        {2}, {T}, Remove all charge counters from this artifact: It deals that much damage to target creature.
    """)
    private val swindler = Cards.invent("Orrin Vale, the Swindler", "{3}{U}{B}", "Legendary Creature — Merfolk Rogue", """
        Flash
        {2}{U}{B}, Return an unblocked attacking Rogue you control to its owner's hand: Put this card from your hand onto the battlefield tapped and attacking.
        Whenever Orrin Vale deals combat damage to a player, you may put target permanent card from that player's graveyard onto the battlefield under your control.
    """, "4/4")
    private val tessaly = Cards.invent("Tessaly, Scion of Elders", "{2}{R}{W}", "Legendary Planeswalker — Nahiri", """
        [+1]: Create a 1/1 white Kor Warrior creature token. You may attach an Equipment you control to it.
        [−2]: Look at the top six cards of your library. You may reveal a Warrior or Equipment card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        [−3]: Tessaly deals damage to target creature or planeswalker equal to twice the number of Equipment you control.
    """, loyalty = "4")
    private val vessra = Cards.invent("Vessra, the Final Bloodlord", "{3}{B}{B}", "Legendary Creature — Vampire Cleric", """
        Flying
        Whenever Vessra attacks, defending player chooses a nonlegendary creature card in your graveyard. You return that card to the battlefield with an additional +1/+1 counter on it. The creature is a Vampire in addition to its other types.
    """, "4/4")
    private val bully = Cards.invent("Ridgeback Bully", "{1}{R}", "Creature — Human Warrior", """
        Cowards can't block Warriors.
        {1}: Choose one that hasn't been chosen this turn —
        • This creature gets +1/+1 until end of turn.
        • Target creature becomes a Coward until end of turn.
        • Target Warrior gains trample until end of turn.
    """, "3/1")

    private val cleric = Cards.invent("Snareguild Acolyte", "{W}", "Creature — Kor Cleric", "", "1/1")
    private val rogue = Cards.invent("Snareguild Cutpurse", "{1}{B}", "Creature — Human Rogue", "", "2/1")
    private val warrior = Cards.invent("Snareguild Brawler", "{1}{R}", "Creature — Kor Warrior", "", "2/2")
    private val wizard = Cards.invent("Snareguild Scholar", "{U}", "Creature — Merfolk Wizard", "", "1/1")
    private val hound = Cards.invent("Snareguild Hound", "{1}{G}", "Creature — Dog", "", "2/2")
    private val ox = Cards.invent("Snareguild Ox", "{2}{G}", "Creature — Ox", "", "4/4")
    private val matron = Cards.invent("Snareguild Matron", "{1}{B}", "Legendary Creature — Human Cleric", "", "2/2")
    private val quickcast = Cards.invent("Snareguild Quickcast", "{U}", "Instant", "Draw a card.")
    private val blade = Cards.invent("Snareguild Blade", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+1.
        Equip {1}
    """)
    private val seer = Cards.invent("Snareguild Seer", "{3}{U}", "Legendary Planeswalker — Snareguild", "[+1]: Draw a card.", loyalty = "3")

    // CR 509.1b, 603.10a ("another": this creature entering doesn't count, CR 400.7); another Rogue entering under your control does
    @Test
    fun snarewalkerIsUnblockableOnlyAfterAnotherPartyCreatureEnters() = scenario {
        alice.battlefield("Island", "Island", "Swamp", "Swamp")
        alice.hand(snarewalker, rogue)
        alice.casts(snarewalker)
        resolveAll()
        expect { snarewalker lacksMechanic { it == Mechanic.CantBeBlocked } }
        alice.casts(rogue, paying = listOf("Swamp", "Swamp"))
        resolveAll()
        expect { snarewalker hasMechanic { it == Mechanic.CantBeBlocked } }
    }

    // CR 700.8c, 603.4: with a full party at the beginning of combat, every creature you control gets the trigger (the Dog too, CR 611.2c);
    // its combat damage to a player draws a card
    @Test
    fun snarewalkerFullPartyGivesCreaturesACardDrawTrigger() = scenario {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(snarewalker, cleric, warrior, wizard, hound)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound)
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.hand.size shouldBe 1
        }
    }

    // CR 603.4: without a full party (no Wizard) the beginning-of-combat trigger does nothing: no card drawn
    @Test
    fun snarewalkerWithoutFullPartyGivesNothing() = scenario {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(snarewalker, cleric, warrior, hound)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound)
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.hand.size shouldBe 0
        }
    }

    // CR 601.2f, 102.3: one opponent (carol) with no basic land is enough: the spell costs {1}{B}{B}, three Swamps pay it
    @Test
    fun rendingCostsLessWhenOneOpponentHasNoBasicLand() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        bob.battlefield("Forest", ox)
        alice.hand(rending)
        alice.casts("Grisly Rending", target = ox)
        resolveAll()
        expect { bob.graveyard has ox }
    }

    // CR 601.2f: every opponent controls a basic land: the full {2}{B}{B}, which three Swamps can't pay
    @Test
    fun rendingCostsFullWhenEveryOpponentHasABasicLand() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        bob.battlefield("Forest", ox)
        carol.battlefield("Plains")
        alice.hand(rending)
        alice.casts("Grisly Rending", target = ox)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 700.4, 614.1a: a planeswalker put into the graveyard by state-based actions (no loyalty, CR 704.5i) after 1 damage dies, so it is
    // exiled instead
    @Test
    fun perilExilesAPlaneswalkerItKills() = scenario {
        alice.battlefield("Mountain")
        bob.battlefield(seer, counters = listOf(CounterKind.Loyalty to 1))
        alice.hand(peril)
        alice.casts("Shardfield Peril", target = seer)
        resolveAll()
        expect {
            bob.exile has seer
            bob.graveyard lacks seer
        }
    }

    // CR 601.2f, 601.2c: the target's controller (carol, three players) has eight cards in their graveyard: X = 2 costs only {U}{U}{U}
    // (the reduction takes the generic part only, CR 601.2f)
    @Test
    fun seizureCostsLessForACreatureWhoseControllerHasEightCardsInTheirGraveyard() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        carol.battlefield(rogue)
        carol.graveyard("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(seizure)
        alice.casts(seizure, target = rogue, x = 2)
        resolveAll()
        expect { rogue.controller shouldBe alice.id }
    }

    // CR 601.2f: seven cards (and another opponent's eight don't count): the full {2}{U}{U}{U}
    @Test
    fun seizureCostsFullWithSevenCards() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        carol.battlefield(rogue)
        carol.graveyard("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        bob.graveyard("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(seizure)
        alice.casts(seizure, target = rogue, x = 2)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 601.2h, 602.2b: the cost removes all its charge counters; "that much" is the number removed (2), not the counters it has when the
    // ability resolves (a charge counter added in response)
    @Test
    fun trinketDealsDamageEqualToTheCountersRemoved() = scenario {
        players.forEach { it.library("Island", "Island") }
        alice.battlefield("Island", "Island", "Island")
        alice.battlefield(trinket, counters = listOf(charge to 2))
        bob.battlefield(ox)
        alice.hand(quickcast)
        alice.activates(trinket, ability = 0, target = ox)
        expect { trinket.counters(charge) shouldBe 0 }
        alice.casts(quickcast)
        resolveAll()
        expect {
            trinket.counters(charge) shouldBe 1
            card(ox).view.obj?.damage shouldBe 2
        }
    }

    // CR 113.6m, 509.1h, 508.4: after blockers, an unblocked attacking Rogue returns to hand and the card enters tapped and attacking; with
    // three players its controller picks carol (not ninjutsu: not necessarily the returned creature's defender, CR 702.49c). Its combat damage
    // to carol puts a permanent card from carol's graveyard onto the battlefield under alice's control (CR 603.2)
    @Test
    fun swindlerSwapsInForAnUnblockedRogueAndStealsFromTheDamagedPlayer() = scenario(players = 3) {
        players.forEach { it.library("Island", "Island") }
        alice.battlefield(rogue, "Island", "Island", "Swamp", "Swamp")
        alice.hand(swindler)
        bob.graveyard(ox)
        carol.graveyard(hound)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rogue, defender = "bob")
        assertFails { alice.activates(swindler, choosing = listOf(rogue)) }
        advanceTo(TurnStep.DeclareBlockers)
        alice.activates(swindler, choosing = listOf(rogue))
        expect { alice.hand has rogue }
        resolve()
        val attackable = decision<Decision.Targets>()
        answer(Answer.Targets(listOf(target("carol"))))
        assertTrue(attackable.options.containsAll(listOf(target("bob"), target("carol"))))
        expect {
            swindler.zone shouldBe Zone.Battlefield
            swindler.tapped shouldBe true
        }
        advanceTo(TurnStep.CombatDamage)
        // the only permanent card in carol's graveyard is the lone legal target (bob's Ox isn't one)
        while (pending == null && state.stack.isNotEmpty()) resolve()
        answer(Answer.YesNo(true))
        expect {
            carol.life shouldBe 16
            hound.controller shouldBe alice.id
            hound.zone shouldBe Zone.Battlefield
        }
    }

    // CR 701.3a, 608.2c: the +1 token gets the Equipment alice chooses moved onto it ("it" is the token)
    @Test
    fun tessalyAttachesAnEquipmentToTheNewToken() = scenario {
        alice.battlefield(tessaly, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(hound, blade)
        attach(blade, hound)
        alice.activates(tessaly, ability = 0)
        resolveAll()
        alice.chooses(blade)
        expect {
            "Kor Warrior Token".power shouldBe 2
            hound.power shouldBe 2
            tessaly.loyalty shouldBe 5
        }
    }

    // CR 506.2, 608.2d: carol, the player Vessra attacks, chooses among alice's nonlegendary creature cards; the card enters with one more
    // +1/+1 counter and is a Vampire in addition to its types as it enters (CR 611.2e, 205.1b)
    @Test
    fun vessraReturnsTheCardTheDefendingPlayerChooses() = scenario(players = 3) {
        alice.battlefield(vessra)
        alice.graveyard(ox, hound, matron)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(vessra, defender = "carol")
        while (pending == null && state.stack.isNotEmpty()) resolve()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, choice.player)
        assertFalse(card(matron) in choice.options)
        carol.chooses(hound)
        expect {
            hound.zone shouldBe Zone.Battlefield
            hound.controller shouldBe alice.id
            hound.counters(p1p1) shouldBe 1
            hound.power shouldBe 3
            hound.subtypes shouldBe listOf(Subtype("Dog"), Subtype("Vampire"))
            alice.graveyard has ox
        }
    }

    // CR 700.2: a mode chosen this turn isn't available again this turn; CR 205.1a: "becomes a Coward" replaces its creature types, so the
    // Warrior is no longer one and, a Coward, can't block the Bully (CR 509.1b)
    @Test
    fun bullyModesOncePerTurnAndCowardCantBlockIt() = scenario {
        alice.battlefield(bully, "Mountain", "Mountain", "Mountain")
        bob.battlefield(warrior)
        alice.activates(bully, modes = listOf(0))
        resolveAll()
        expect { bully.power shouldBe 4 }
        alice.activates(bully, modes = listOf(1), target = warrior)
        resolveAll()
        expect { warrior.subtypes shouldBe listOf(Subtype("Coward")) }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bully)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(warrior to bully) }
        advanceTo(TurnStep.PostcombatMain)
        alice.activates(bully)
        val modes = decision<Decision.Modes>()
        assertEquals(listOf(false, false, true), modes.options.map { it.available })
    }
}
