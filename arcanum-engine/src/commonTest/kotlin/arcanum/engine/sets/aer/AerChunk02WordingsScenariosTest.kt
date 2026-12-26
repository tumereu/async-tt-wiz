package arcanum.engine.sets.aer

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.LoopStop
import arcanum.engine.decision.Share
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AER chunk 02 in play: the invented names carry the oracle text of Pia's Revolution, Winding Constrictor, Exquisite Archangel, Dark Intimations,
 * Scrounging Bandar, Ajani's Aid, Monstrous Onslaught, Quicksmith Rebel, Tezzeret the Schemer, Greenbelt Rampager, Lightning Runner, Illusionist's
 * Stratagem, Indomitable Creativity, Perilous Predicament, Secret Salvage and Baral. The chunk's other cards play as wordings other sets already
 * play and are parser tests only.
 */
class AerChunk02WordingsScenariosTest {
    private val uprising = Cards.invent("Sanna's Uprising", "{2}{R}", "Enchantment",
        "Whenever a nontoken artifact is put into your graveyard from the battlefield, return that card to your hand unless target opponent has this enchantment deal 3 damage to them.")
    private val marshback = Cards.invent("Coiling Marshback", "{B}{G}", "Creature — Snake", """
        If one or more counters would be put on an artifact or creature you control, that many plus one of each of those kinds of counters are put on that permanent instead.
        If you would get one or more counters, you get that many plus one of each of those kinds of counters instead.
    """, "2/3")
    private val veilcloth = Cards.invent("Echoing Veilcloth", "{2}{U}", "Enchantment", "You may have this enchantment enter as a copy of any enchantment on the battlefield.")
    private val budling = Cards.invent("Gladeheart Budling", "{2}{G}", "Enchantment Creature — Spirit", "This creature enters with two +1/+1 counters on it.", "1/1")
    private val lifewarden = Cards.invent("Radiant Lifewarden", "{5}{W}{W}", "Creature — Angel", """
        Flying
        If you would lose the game, instead exile this creature and your life total becomes equal to your starting life total.
    """, "5/5")
    private val foretokens = Cards.invent("Grim Foretokens", "{2}{U}{B}{R}", "Sorcery", """
        Each opponent sacrifices a creature or planeswalker of their choice, then discards a card. You return a creature or planeswalker card from your graveyard to your hand, then draw a card.
        When you cast a Bolas planeswalker spell, exile this card from your graveyard. That planeswalker enters with an additional loyalty counter on it.
    """)
    private val civet = Cards.invent("Rummaging Civet", "{1}{G}", "Creature — Cat Monkey", """
        This creature enters with two +1/+1 counters on it.
        At the beginning of your upkeep, you may move any number of +1/+1 counters from this creature onto another target creature.
    """, "0/0")
    private val succor = Cards.invent("Leonin's Succor", "{2}{G}{W}", "Enchantment", """
        When this enchantment enters, you may search your library and/or graveyard for a card named Orsan, Valiant Keeper, reveal it, and put it into your hand. If you search your library this way, shuffle.
        Sacrifice this enchantment: Prevent all combat damage a creature of your choice would deal this turn.
    """)
    private val barrage = Cards.invent("Titanic Barrage", "{3}{G}{G}", "Sorcery",
        "Titanic Barrage deals X damage divided as you choose among any number of target creatures, where X is the greatest power among creatures you control as you cast this spell.")
    private val insurgent = Cards.invent("Quickforge Insurgent", "{3}{R}", "Creature — Human Artificer",
        "When this creature enters, target artifact you control gains \"{T}: This artifact deals 2 damage to any target\" for as long as you control this creature.", "3/2")
    private val contriver = Cards.invent("Varrik the Contriver", "{2}{U}{B}", "Legendary Planeswalker — Tezzeret", """
        [+1]: Create a colorless artifact token named Brightmetal Cell with "{T}, Sacrifice this token: Add one mana of any color."
        [−2]: Target creature gets +X/-X until end of turn, where X is the number of artifacts you control.
        [−7]: You get an emblem with "At the beginning of combat on your turn, target artifact you control becomes an artifact creature with base power and toughness 5/5."
    """, loyalty = "5")
    private val stomper = Cards.invent("Verdant Stomper", "{G}", "Creature — Elephant",
        "When this creature enters, pay {E}{E} (two energy counters). If you can't, return this creature to its owner's hand and you get {E}.", "3/4")
    private val sprinter = Cards.invent("Thunderous Sprinter", "{3}{R}{R}", "Creature — Human Warrior", """
        Double strike, haste
        Whenever this creature attacks, you get {E}{E} (two energy counters), then you may pay eight {E}. If you pay, untap all creatures you control, and after this phase, there is an additional combat phase.
    """, "2/2")
    private val gambit = Cards.invent("Conjurer's Gambit", "{3}{U}", "Instant", """
        Exile up to two target creatures you control, then return those cards to the battlefield under their owner's control.
        Draw a card.
    """)
    private val invention = Cards.invent("Boundless Invention", "{X}{R}{R}{R}", "Sorcery",
        "Destroy X target artifacts and/or creatures. For each permanent destroyed this way, its controller reveals cards from the top of their library until an artifact or creature card is revealed and exiles that card. Those players put the exiled cards onto the battlefield, then shuffle.")
    private val quandary = Cards.invent("Dire Quandary", "{4}{B}", "Instant",
        "Each opponent sacrifices an artifact creature and a nonartifact creature of their choice.")
    private val reclamation = Cards.invent("Hidden Reclamation", "{3}{B}{B}", "Sorcery",
        "Exile target nonland card from your graveyard. Search your library for any number of cards with the same name as that card, reveal them, put them into your hand, then shuffle.")
    private val torvald = Cards.invent("Torvald, Warden of Edicts", "{1}{U}", "Legendary Creature — Human Wizard", """
        Instant and sorcery spells you cast cost {1} less to cast.
        Whenever a spell or ability you control counters a spell, you may draw a card. If you do, discard a card.
    """, "1/3")

    private val ox = Cards.invent("Aer02 Harbor Ox", "{3}{G}", "Creature — Ox", "", "4/4")
    private val cub = Cards.invent("Aer02 Moss Cub", "{G}", "Creature — Bear", "", "1/1")
    private val raider = Cards.invent("Aer02 Dust Raider", "{1}{R}", "Creature — Human Warrior", "", "2/2")
    private val scout = Cards.invent("Aer02 Dune Scout", "{1}{R}", "Creature — Human Scout", "", "2/2")
    private val brute = Cards.invent("Aer02 Veiled Brute", "{3}{B}", "Creature — Horror", "Hexproof", "4/4")
    private val kite = Cards.invent("Aer02 Warded Kite", "{1}{U}", "Creature — Bird", "Flying\nWard {2}", "2/2")
    private val golem = Cards.invent("Aer02 Brass Golem", "{4}", "Artifact Creature — Golem", "", "4/4")
    private val idol = Cards.invent("Aer02 Iron Idol", "{4}", "Artifact Creature — Golem", "Indestructible", "3/3")
    private val lantern = Cards.invent("Aer02 Tin Lantern", "{1}", "Artifact")
    private val cog = Cards.invent("Aer02 Copper Cog", "{1}", "Artifact")
    private val elder = Cards.invent("Aer02 Elder Schemer", "{2}{U}", "Legendary Planeswalker — Bolas", "[+1]: You gain 1 life.", loyalty = "4")
    private val rival = Cards.invent("Aer02 Rival Schemer", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: You gain 1 life.", loyalty = "4")

    private val breakdown = Cards.invent("Aer02 Clean Breakdown", "{R}", "Instant", "Destroy target artifact.")
    private val cut = Cards.invent("Aer02 Clean Cut", "{B}", "Instant", "Destroy target creature.")
    private val surge = Cards.invent("Aer02 Power Surge", "{G}", "Sorcery", "You get {E}{E}.")
    private val venom = Cards.invent("Aer02 Slow Venom", "{B}", "Instant", "Target player gets a poison counter.")
    private val rot = Cards.invent("Aer02 Spreading Rot", "{G}", "Instant", "Proliferate.")
    private val inferno = Cards.invent("Aer02 Wild Inferno", "{R}", "Sorcery", "Aer02 Wild Inferno deals 20 damage to each creature and each player.")
    private val insight = Cards.invent("Aer02 Brief Insight", "{U}", "Instant", "Draw a card.")
    private val verdict = Cards.invent("Aer02 Final Word", "{B}", "Sorcery", "Target player loses the game.")
    private val triumph = Cards.invent("Aer02 Sudden Triumph", "{B}", "Sorcery", "You win the game.")
    private val vigil = Cards.invent("Aer02 Endless Vigil", "{W}", "Enchantment", "If you would lose the game, instead you gain 1 life.")
    private val harbor = Cards.invent("Aer02 Calm Harbor", "{W}", "Enchantment", "Prevent all damage that would be dealt to you.")
    private val stay = Cards.invent("Aer02 Steadfast Vow", "{W}", "Enchantment", "You can't lose the game.")
    private val spark = Cards.invent("Aer02 Hot Spark", "{R}", "Instant", "Aer02 Hot Spark deals 3 damage to any target.")
    private val hex = Cards.invent("Aer02 Quiet Hex", "{U}", "Instant", "Counter target spell.")
    private val thread = Cards.invent("Aer02 Loose Thread", "{U}", "Instant", "Counter target activated or triggered ability.")
    private val primer = Cards.invent("Aer02 Dusty Primer", "{1}", "Artifact", "{T}: You gain 1 life.")
    private val fork = Cards.invent("Aer02 Echo Fork", "{U}", "Instant", "Copy target instant or sorcery spell.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val energy = CounterKind.Energy
    private val poison = CounterKind.Poison
    private fun Scenario.lost(player: ScenarioPlayer): Boolean = state.player(player.id).lost
    private fun Scenario.quiet() { assertNull(pending); assertTrue(state.stack.isEmpty()) }

    /** The open target decision answered with its only legal target (when it is asked), then the mana as suggested. */
    private fun Scenario.onlyTarget() {
        (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(it.options.single()))) }
        paySuggested()
    }

    // ---- Sanna's Uprising (Pia's Revolution)

    /** Bob, the opponent Alice targets, lets the Uprising burn him: the Lantern's card stays in the graveyard. The next time he doesn't: the Cog's
     * card comes back. Carol is never asked. */
    // CR 118.12a (the player may do it; if they don't, the rest happens), 603.3d (the target is chosen as the trigger goes on the Stack)
    @Test
    fun uprisingReturnsTheArtifactUnlessTheTargetOpponentTakesTheDamage() = scenario(players = 3) {
        alice.battlefield(uprising, lantern, cog, "Mountain", "Mountain")
        alice.hand(breakdown, breakdown)
        alice.casts(breakdown, target = lantern)
        resolveAll()
        targets("bob")
        resolveAll()
        assertEquals(bob.id, decision<Decision.ChooseOption>().player)
        answer(Answer.Option("damage"))
        expect {
            bob.life shouldBe 17
            alice.graveyard has lantern
        }
        alice.casts(breakdown, target = cog)
        resolveAll()
        targets("bob")
        resolveAll()
        answer(Answer.Option("return"))
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 20
            alice.hand has cog
        }
    }

    /** Nothing can hurt Bob, but he chose the damage: the Lantern's card stays in the graveyard. */
    // CR 118.12 (what the player chose counts, whatever events occurred), 615.1a
    @Test
    fun uprisingsPreventedDamageWasStillChosen() = scenario {
        alice.battlefield(uprising, lantern, "Mountain")
        alice.hand(breakdown)
        bob.battlefield(harbor)
        alice.casts(breakdown, target = lantern)
        resolveAll()
        if (pending is Decision.Targets) targets("bob")
        resolveAll()
        answer(Answer.Option("damage"))
        expect {
            bob.life shouldBe 20
            alice.graveyard has lantern
            alice.hand.isEmpty()
        }
    }

    // ---- Coiling Marshback (Winding Constrictor)

    /** Two energy become three; the poison counter Bob gives Alice becomes two, the one Carol gets stays one. Proliferating, each kind Alice has and
     * the Golem's +1/+1 counter go up by two, Carol's poison by one. */
    // CR 614.1a, 122.1, 701.34a (proliferate puts one of each kind there), 616.1
    @Test
    fun marshbackAddsOneToEachKindOfCounterItsControllerGets() = scenario(players = 3) {
        alice.battlefield(marshback, "Forest", "Forest")
        alice.battlefield(golem, counters = listOf(p1p1 to 1))
        alice.hand(surge, rot)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(venom, venom)
        alice.casts(surge)
        resolveAll()
        expect { alice.counters(energy) shouldBe 3 }
        alice.passes()
        bob.casts(venom, target = "alice")
        resolveAll()
        alice.passes()
        bob.casts(venom, target = "carol")
        resolveAll()
        expect {
            alice.counters(poison) shouldBe 2
            carol.counters(poison) shouldBe 1
        }
        alice.casts(rot)
        resolveAll()
        targets("alice", "carol", golem)
        expect {
            alice.counters(energy) shouldBe 5
            alice.counters(poison) shouldBe 4
            carol.counters(poison) shouldBe 2
            golem.counters(p1p1) shouldBe 3
        }
    }

    // CR 614.12, 707.5, 122.6: as a copy of the Budling the Veilcloth will be a creature on the battlefield, so the Marshback adds one to the two
    // counters it enters with, though the card itself is no artifact or creature
    @Test
    fun marshbackAddsACounterToAnEnchantmentThatEntersAsACreature() = scenario {
        alice.battlefield(marshback, budling, "Island", "Island", "Island")
        alice.hand(veilcloth)
        alice.casts(veilcloth)
        playOut(budling)
        expect {
            card(veilcloth).view.name shouldBe budling
            veilcloth.counters(p1p1) shouldBe 3
        }
    }

    // ---- Radiant Lifewarden (Exquisite Archangel)

    /** The Inferno takes Alice to 0 life and deals the Lifewarden lethal damage: she doesn't lose, the Lifewarden is exiled instead of destroyed and
     * her life total is 20 again. The Cub dies, and Bob, whom nothing protects, loses. */
    // CR 614.1a, 704.3 (one check: the creature exiled isn't destroyed), 704.5a, 119.5
    @Test
    fun lifewardenIsExiledInsteadOfItsControllerLosing() = scenario(players = 3) {
        alice.battlefield(lifewarden, cub, "Mountain")
        alice.hand(inferno)
        carol.life = 30
        alice.casts(inferno)
        resolveAll()
        assertTrue(!lost(alice) && lost(bob) && !lost(carol))
        expect {
            alice.life shouldBe 20
            carol.life shouldBe 10
            alice.exile has lifewarden
            alice.graveyard has cub
            alice.graveyard lacks lifewarden
        }
    }

    /** At -1 life with an empty library drawn from, Alice would lose twice over: one Lifewarden replaces both, and the other stays. */
    // CR 704.7: one replacement for several state-based actions with the same result; 121.4, 704.5b
    @Test
    fun oneLifewardenReplacesEveryReasonToLoseAtOnce() = scenario {
        val drain = Cards.invent("Aer02 Costly Insight", "{B}", "Sorcery", "You draw a card and you lose 6 life.")
        alice.battlefield(lifewarden, "Swamp")
        alice.battlefield(lifewarden)
        alice.hand(drain)
        alice.life = 5
        alice.casts(drain)
        resolveAll()
        assertTrue(!lost(alice))
        expect {
            alice.life shouldBe 20
            alice.exile.size shouldBe 1
            alice.battlefield has lifewarden
        }
    }

    /** An effect that says Alice loses is replaced too; the poison that is still there makes her lose at the next check. Conceding isn't replaced. */
    // CR 104.3e, 614.1a; 704.5c (ten poison counters stay); 104.3a (a player who concedes loses)
    @Test
    fun lifewardenReplacesAnEffectButNotTheNextLossOrConceding() {
        scenario {
            alice.battlefield(lifewarden)
            alice.life = 7
            bob.battlefield("Swamp", "Swamp")
            bob.hand(verdict, verdict)
            turn(number = 2, active = bob)
            bob.casts(verdict, target = "alice")
            resolveAll()
            assertTrue(!lost(alice))
            expect {
                alice.life shouldBe 20
                alice.exile has lifewarden
            }
            bob.casts(verdict, target = "alice")
            resolveAll()
            assertTrue(lost(alice))
        }
        scenario {
            alice.battlefield(lifewarden, "Swamp")
            alice.counters(poison, 9)
            alice.hand(venom)
            alice.casts(venom, target = "alice")
            resolveAll()
            assertTrue(lost(alice))
        }
        scenario {
            alice.battlefield(lifewarden)
            perform(Input.Concede(alice.id))
            assertTrue(lost(alice))
        }
    }

    /** Bob wins by an effect: the game is over for Alice and Carol, Lifewarden or "You can't lose the game" or not. */
    // CR 104.1 (the game ends immediately when a player wins), 104.2b: nobody would lose the game, so there is nothing to replace or forbid
    @Test
    fun lifewardenDoesntStopAnotherPlayerWinning() = scenario(players = 3) {
        alice.battlefield(lifewarden)
        carol.battlefield(stay)
        bob.battlefield("Swamp")
        bob.hand(triumph)
        turn(number = 2, active = bob)
        bob.casts(triumph)
        resolveAll()
        assertTrue(lost(alice) && lost(carol) && !lost(bob))
    }

    /** The Vigil stays and so does the poison: the loss is replaced again at every check, for ever. The engine stops and asks, and it is a draw. */
    // CR 704.3 (the check is repeated), 104.4b (a loop of mandatory actions is a draw)
    @Test
    fun aLossReplacedForEverStopsAsALoop() = scenario {
        alice.battlefield(vigil, "Swamp")
        alice.counters(poison, 9)
        alice.hand(venom)
        alice.casts(venom, target = "alice")
        resolveAll()
        assertEquals(listOf(LoopStop.CONTINUE, LoopStop.DRAW), decision<Decision.ChooseOption>().options)
        answer(Answer.Option(LoopStop.DRAW))
        assertTrue(lost(alice) && lost(bob))
    }

    // ---- Grim Foretokens (Dark Intimations)

    /** In Alice's graveyard it sees her Bolas planeswalker spell: it is exiled and the planeswalker enters with 5 loyalty instead of 4. Her other
     * planeswalker spell does nothing, nor does Bob's Bolas. */
    // CR 113.6, 603.6 (it triggers on the cast, from the graveyard), 614.1c, 306.5b
    @Test
    fun foretokensGiveTheBolasPlaneswalkerAnotherLoyaltyCounter() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island")
        alice.graveyard(foretokens)
        alice.hand(rival, elder)
        alice.casts(rival)
        resolveAll()
        expect {
            rival.counters(CounterKind.Loyalty) shouldBe 4
            alice.graveyard has foretokens
        }
        alice.casts(elder)
        expect { stack.size shouldBe 2 }
        resolve()
        expect { alice.exile has foretokens }
        resolveAll()
        expect { elder.counters(CounterKind.Loyalty) shouldBe 5 }
    }

    // ---- Rummaging Civet (Scrounging Bandar)

    /** Any number from none to both counters: Alice moves both, so the Civet is a 0/0 and dies while the Cub is a 3/3. */
    // CR 122.5, 107.1c, 704.5f
    @Test
    fun civetMovesItsCountersOntoAnotherCreature() = scenario {
        alice.battlefield(civet, counters = listOf(p1p1 to 2))
        alice.battlefield(cub)
        beginStep(TurnStep.Upkeep)
        targetsIfAsked(cub)
        resolve()
        val number = decision<Decision.ChooseNumber>()
        assertEquals(0 to 2, number.min to number.max)
        answer(Answer.Number(2))
        settle()
        expect {
            cub.power shouldBe 3
            alice.graveyard has civet
        }
    }

    // ---- Leonin's Succor (Ajani's Aid)

    /** Two attackers: the hexproof Brute, chosen as the ability resolves and so not targeted, deals no combat damage; the Raider's goes through. */
    // CR 608.2d, 609.7, 615.1a
    @Test
    fun succorPreventsTheCombatDamageOfTheChosenCreature() = scenario {
        turn(number = 2, active = bob, step = TurnStep.BeginningOfCombat)
        alice.battlefield(succor)
        bob.battlefield(brute, raider)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(brute, raider)
        bob.passes()
        alice.activates(succor)
        resolveAll()
        alice.chooses(brute)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 18
            alice.graveyard has succor
        }
    }

    // ---- Titanic Barrage (Monstrous Onslaught)

    /** X is the Ox's 4 power as Alice casts it: 2 damage to each of two creatures, dealt although the Ox is destroyed in response. */
    // CR 601.2d (the division is announced as it is cast), 608.2h
    @Test
    fun barrageDividesTheGreatestPowerItWasCastWith() = scenario {
        alice.battlefield(ox, cub, "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(barrage)
        bob.battlefield(raider, scout, "Swamp")
        bob.hand(cut)
        alice.casts(barrage, targets = listOf(raider, scout))
        assertEquals(4, decision<Decision.Divide>().amount)
        answer(Answer.Division(listOf(Share(target(raider), 2), Share(target(scout), 2))))
        paySuggested()
        alice.passes()
        bob.casts(cut, target = ox)
        resolveAll()
        expect {
            alice.graveyard has ox
            bob.graveyard has raider
            bob.graveyard has scout
        }
    }

    // ---- Quickforge Insurgent (Quicksmith Rebel)

    /** The Lantern deals 2 damage, as the source of its own ability; once the Insurgent is gone it has no ability any more. */
    // CR 611.2b, 113.7a
    @Test
    fun insurgentArmsAnArtifactForAsLongAsItStays() = scenario {
        alice.battlefield(lantern, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(insurgent)
        bob.battlefield("Swamp")
        bob.hand(cut)
        alice.casts(insurgent)
        resolveAll()
        targetsIfAsked(lantern)
        resolveAll()
        alice.activates(lantern, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 18
            lantern.tapped shouldBe true
            (lantern.view.characteristics?.abilities?.size ?: 0) shouldBe 1
        }
        alice.passes()
        bob.casts(cut, target = insurgent)
        resolveAll()
        expect {
            alice.graveyard has insurgent
            (lantern.view.characteristics?.abilities?.size ?: 0) shouldBe 0
        }
    }

    // ---- Varrik the Contriver (Tezzeret the Schemer)

    /** The emblem's artifact is a 5/5 creature, still an artifact, and stays one on Bob's turn: the effect has no duration. */
    // CR 114.1, 611.2a, 205.1b
    @Test
    fun contriversEmblemMakesAnArtifactACreatureForGood() = scenario {
        alice.battlefield(contriver, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield(lantern)
        bob.library("Forest", "Forest")
        alice.activates(contriver, ability = 2)
        resolveAll()
        expect { alice.graveyard has contriver }
        advanceTo(TurnStep.BeginningOfCombat)
        targetsIfAsked(lantern)
        resolveAll()
        expect {
            lantern.power shouldBe 5
            lantern.toughness shouldBe 5
            lantern.types shouldBe listOf(CardType.Artifact, CardType.Creature)
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { lantern.power shouldBe 5 }
    }

    // ---- Verdant Stomper (Greenbelt Rampager)

    /** With none and then one energy Alice can't pay two: it goes back to her hand and she gets one each time. The third time she has two and pays them,
     * without being asked. */
    // CR 118.3 (a cost can't be paid in part), 608.2c
    @Test
    fun stomperComesBackToHandUntilItsEnergyIsThere() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(stomper)
        alice.casts(stomper)
        resolveAll()
        quiet()
        expect {
            alice.hand has stomper
            alice.counters(energy) shouldBe 1
        }
        alice.casts(stomper)
        resolveAll()
        quiet()
        expect {
            alice.hand has stomper
            alice.counters(energy) shouldBe 2
        }
        alice.casts(stomper)
        resolveAll()
        quiet()
        expect {
            alice.battlefield has stomper
            alice.counters(energy) shouldBe 0
        }
    }

    // ---- Thunderous Sprinter (Lightning Runner)

    /** The two energy it gives make eight: Alice pays them, both attackers untap, and the same turn has another combat. In that one she has only the two
     * it gives, so she can't pay. */
    // CR 118.12, 500.8, 506.3
    @Test
    fun sprinterPaysEightEnergyForAnotherCombat() = scenario {
        alice.counters(energy, 6)
        alice.battlefield(sprinter, ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sprinter, ox)
        resolveAll()
        assertTrue("If you pay, untap all creatures you control" in decision<Decision.May>().text)
        may(true)
        expect {
            alice.counters(energy) shouldBe 0
            sprinter.tapped shouldBe false
            ox.tapped shouldBe false
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 12 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sprinter)
        resolveAll()
        quiet()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 8
            alice.counters(energy) shouldBe 2
            sprinter.tapped shouldBe true
        }
        assertEquals(1, state.turn.number)
    }

    // ---- Conjurer's Gambit (Illusionist's Stratagem)

    /** Both creatures come back as new permanents, the damaged Ox without its damage and the Golem without its counters. */
    // CR 400.7
    @Test
    fun gambitReturnsBothCreatures() = scenario {
        alice.battlefield(ox, "Island", "Island", "Island", "Island", "Mountain")
        alice.battlefield(golem, counters = listOf(p1p1 to 1))
        alice.library("Forest")
        alice.hand(spark, gambit)
        alice.casts(spark, target = ox)
        resolveAll()
        alice.casts(gambit, targets = listOf(ox, golem))
        resolveAll()
        expect {
            ox.view.obj?.damage shouldBe 0
            golem.counters(p1p1) shouldBe 0
            alice.battlefield has ox
            alice.hand has "Forest"
        }
    }

    // ---- Boundless Invention (Indomitable Creativity)

    /** Alice destroys her own Lantern and two of Bob's creatures; Carol's Idol is indestructible. Alice finds the Ox; Bob, with two permanents
     * destroyed, reveals twice but has only the Kite to find; Carol reveals nothing. */
    // CR 701.8b (only those destroyed), 608.2h (the last controller), 701.20a, 609.3 (as much as possible)
    @Test
    fun inventionReplacesEachPermanentItDestroyed() = scenario(players = 3) {
        alice.battlefield(lantern, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(invention)
        alice.library("Forest", ox, "Island", golem)
        bob.battlefield(cub, raider)
        bob.library("Plains", kite, "Swamp")
        carol.battlefield(idol)
        carol.library(scout, "Forest")
        alice.casts(invention, targets = listOf(lantern, cub, raider, idol), x = 4)
        resolveAll()
        quiet()
        expect {
            alice.battlefield has ox
            alice.library has golem
            alice.library.size shouldBe 3
            bob.battlefield has kite
            bob.library.size shouldBe 2
            bob.graveyard.size shouldBe 2
            carol.battlefield has idol
            carol.library.size shouldBe 2
            alice.exile.isEmpty()
            bob.exile.isEmpty()
        }
    }

    // ---- Dire Quandary (Perilous Predicament)

    /** Bob picks which nonartifact creature goes with the Golem; Carol has only an artifact creature, so she sacrifices that one, indestructible or
     * not, and her Lantern, no creature, stays. Alice's Ox isn't touched. */
    // CR 101.4, 701.21a, 609.3
    @Test
    fun quandaryTakesOneOfEachKindFromEachOpponent() = scenario(players = 3) {
        alice.battlefield(ox, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(quandary)
        bob.battlefield(golem, raider, scout)
        carol.battlefield(idol, lantern)
        alice.casts(quandary)
        resolveAll()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(golem, raider)
        quiet()
        expect {
            bob.graveyard has golem
            bob.graveyard has raider
            bob.battlefield has scout
            carol.graveyard has idol
            carol.battlefield has lantern
            alice.battlefield has ox
        }
    }

    // ---- Hidden Reclamation (Secret Salvage)

    /** The Raider in the graveyard is exiled; Alice may find any number of the two in her library and takes both. */
    // CR 201.2, 701.23b
    @Test
    fun reclamationFindsAnyNumberOfTheSameName() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(raider, "Forest")
        alice.library(raider, scout, raider)
        alice.hand(reclamation)
        alice.casts(reclamation)
        onlyTarget()
        resolveAll()
        val found = decision<Decision.ChooseObjects>()
        assertEquals(2, found.options.size)
        assertEquals(0 to 2, found.min to found.max)
        answer(Answer.Objects(found.options))
        quiet()
        expect {
            alice.hand.size shouldBe 2
            alice.library.names shouldBe listOf(scout)
            alice.exile has raider
        }
    }

    // ---- Torvald, Warden of Edicts (Baral, Chief of Compliance)

    /** Alice counters her own spell: Torvald triggers, once. Her Loose Thread countering Bob's ability, and Bob countering her spell, do nothing. */
    // CR 701.6a, 603.2 (once for the spell, though it also moves to a graveyard)
    @Test
    fun torvaldTriggersOnceForASpellCounteredByHisController() = scenario {
        alice.battlefield(torvald, "Forest", "Forest", "Island", "Island")
        alice.library("Swamp", "Swamp")
        alice.hand(surge, surge, hex, thread)
        bob.battlefield(primer, "Island")
        bob.hand(hex)
        alice.casts(surge)
        alice.casts(hex, target = surge)
        resolveAll()
        may(true)
        alice.chooses("Swamp")
        quiet()
        expect {
            alice.graveyard.size shouldBe 3
            alice.hand.size shouldBe 2
        }
        alice.passes()
        bob.activates(primer)
        bob.passes()
        alice.casts(thread)
        onlyTarget()
        resolveAll()
        quiet()
        expect { bob.life shouldBe 20 }
        alice.casts(surge)
        alice.passes()
        bob.casts(hex, target = surge)
        resolveAll()
        quiet()
        expect { alice.counters(energy) shouldBe 0 }
    }

    /** A copy of a spell is a spell: countering it triggers Torvald, though nothing of the copy is left by then. The spell itself resolves. */
    // CR 707.10, 701.6a, 603.10e (what triggers on a spell being countered looks back in time)
    @Test
    fun torvaldTriggersForACounteredCopyOfASpell() = scenario {
        alice.battlefield(torvald, "Island", "Island", "Island")
        alice.library("Swamp", "Swamp", "Swamp")
        alice.hand(insight, fork, hex)
        alice.casts(insight)
        alice.casts(fork, target = insight)
        allPass()
        assertEquals(2, state.stack.size)
        val copy = state.stack.last()
        alice.casts(hex)
        answer(Answer.Targets(listOf(TargetRef.Object(copy))))
        paySuggested()
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        may(false)
        resolveAll()
        quiet()
        expect { alice.hand.size shouldBe 1 }
    }

    /** The Kite's ward counters Bob's Spark, which he can't pay for: an ability Alice controls countered a spell. */
    // CR 702.21a, 701.6a
    @Test
    fun torvaldTriggersForAWardCounteringASpell() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(torvald, kite)
        alice.library("Swamp", "Swamp")
        bob.battlefield("Mountain")
        bob.hand(spark)
        bob.casts(spark, target = kite)
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        may(false)
        quiet()
        expect {
            alice.battlefield has kite
            bob.graveyard has spark
            alice.hand.isEmpty()
        }
    }
}
