package arcanum.engine.sets.kld

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.payYes
import arcanum.engine.sets.dft.yes
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/**
 * Kaladesh chunk 13 (and 14's Diabolic Tutor) in play: looks and searches, life loss, conditional power and toughness, +1/+1 counters, each
 * player's sacrifice, tapping and untapping, and additional triggers. The invented names carry the oracle text of the chunk's cards.
 */
class KldChunk13SearchCountersSacrificeScenariosTest {
    private val crane = Cards.invent("Brasswing Crane", "{1}{U}", "Creature — Bird", """
        Flying
        When this creature enters, look at the top four cards of your library. You may reveal an artifact card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
    """, "1/3")
    private val harmonize = Cards.invent("Harmonize with Aether", "{G}", "Sorcery",
        "Search your library for a basic land card, reveal it, put it into your hand, then shuffle. You get {E}{E} (two energy counters).")
    private val drone = Cards.invent("Assembly Drone", "{5}", "Artifact Creature — Assembly-Worker",
        "When this creature enters, you may search your library for an Assembly-Worker creature card, reveal it, put it into your hand, then shuffle.", "4/4")
    private val tutelage = Cards.invent("Grim Tutelage", "{2}{B}{B}", "Sorcery",
        "Search your library for a card, put that card into your hand, then shuffle.")
    private val velmar = Cards.invent("Velmar, Tariff Consul", "{1}{W}{B}", "Legendary Creature — Human Advisor",
        "Whenever an opponent casts a noncreature spell, that player loses 2 life and you gain 2 life.", "2/3")
    private val watcher = Cards.invent("Bazaar Watcher", "{B}", "Creature — Human Rogue",
        "Whenever this creature becomes tapped, each opponent loses 1 life and you gain 1 life.", "1/1")
    private val schemes = Cards.invent("Backroom Schemes", "{1}{B}", "Enchantment", """
        Whenever an artifact you control enters, you may pay {1}. If you do, each opponent loses 1 life and you gain 1 life.
        {1}{B}, Sacrifice this enchantment: Destroy target creature. Activate only if you control two or more artifacts.
    """)
    private val foreman = Cards.invent("Foreman of the Forge", "{3}", "Artifact Creature — Construct",
        "Other artifact creatures you control get +1/+1.", "2/3")
    private val operative = Cards.invent("Smogalley Operative", "{1}{B}", "Creature — Human Rogue",
        "As long as you control an artifact, this creature gets +1/+0 and has deathtouch.", "2/2")
    private val bat = Cards.invent("Smokestack Bat", "{2}{B}", "Creature — Bat", """
        Flying
        This creature gets +1/+0 as long as you control an artifact.
    """, "2/1")
    private val helper = Cards.invent("Gearwright's Helper", "{R}", "Creature — Human Artificer",
        "This creature gets +1/+1 as long as you control an artifact.", "1/2")
    private val keeper = Cards.invent("Keeper of the Aether Root", "{3}{G}", "Creature — Elemental", """
        Reach (This creature can block creatures with flying.)
        As long as you control a Nissa planeswalker, this creature gets +2/+0 and has vigilance. (Attacking doesn't cause it to tap.)
    """, "2/4")
    private val trinketForeman = Cards.invent("Trinket Foreman", "{2}{W}", "Creature — Dwarf Artificer", """
        Servos and Thopters you control get +1/+1.
        {3}{W}: Create a 1/1 colorless Servo artifact creature token.
    """, "3/2")
    private val handiwork = Cards.invent("Sturdy Handiwork", "{1}{G}", "Enchantment", """
        Whenever a creature you control enters, you may pay {1}. If you do, put a +1/+1 counter on that creature.
        {5}{G}, Sacrifice this enchantment: Put a +1/+1 counter on each creature you control.
    """)
    private val rig = Cards.invent("Aether Moulding Rig", "{3}", "Artifact", """
        Whenever you get one or more {E} (energy counters), put a +1/+1 counter on target creature you control.
        {4}, {T}: You get {E}.
    """)
    private val cull = Cards.invent("Cull the Frail", "{3}{G}", "Sorcery",
        "Put a +1/+1 counter on target creature you control. Then that creature fights target creature you don't control. (Each deals damage equal to its power to the other.)")
    private val patrol = Cards.invent("Tenth Span Patrol", "{1}{W}", "Creature — Dwarf Soldier",
        "Whenever another creature you control leaves the battlefield, put a +1/+1 counter on this creature.", "1/1")
    private val smuggler = Cards.invent("Guild Smuggler", "{1}{B}", "Creature — Aetherborn Rogue",
        "{1}, Sacrifice an artifact: Put a +1/+1 counter on this creature. It gains indestructible until end of turn.", "3/1")
    private val bramble = Cards.invent("Bramble Gearhulk", "{3}{G}{G}", "Artifact Creature — Construct", """
        Trample
        When this creature enters, distribute four +1/+1 counters among any number of target creatures you control.
    """, "4/4")
    private val sundering = Cards.invent("Sundering Gearhulk", "{3}{W}{W}", "Artifact Creature — Construct", """
        Vigilance
        When this creature enters, each player chooses an artifact, a creature, an enchantment, and a planeswalker from among the nonland permanents they control, then sacrifices the rest.
    """, "4/5")
    private val jab = Cards.invent("Precise Jab", "{1}{W}", "Instant", """
        Tap target creature.
        Draw a card.
    """)
    private val rewind = Cards.invent("Theatrical Rewind", "{1}{U}", "Instant", "Untap all nonland permanents you control.")
    private val nerissa = Cards.invent("Nerissa, Living Force", "{3}{G}{G}", "Legendary Planeswalker — Nissa", """
        [+1]: Untap target land you control. Until your next turn, it becomes a 5/5 Elemental creature with haste. It's still a land.
        [−3]: Return target permanent card from your graveyard to your hand.
        [−6]: You get an emblem with "Whenever a land you control enters, you may draw a card."
    """, loyalty = "5")
    private val omni = Cards.invent("Omniharmonicon", "{4}", "Artifact",
        "If an artifact or creature entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.")

    private val recall = Cards.invent("Aether Recall Slip", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val sweep = Cards.invent("Level the Workforce", "{W}", "Sorcery", "Destroy all creatures.")
    private val greeter = Cards.invent("Workshop Greeter", "{W}", "Creature — Human", "When this creature enters, you gain 1 life.", "1/1")
    private val cog = Cards.invent("Greeting Cog", "{1}", "Artifact Creature — Construct", "When this creature enters, you gain 1 life.", "1/1")
    private val appraiser = Cards.invent("Loading Dock Appraiser", "{W}", "Creature — Human", """
        Whenever a creature enters, you gain 1 life.
        Whenever a land enters, you gain 5 life.
        Whenever a creature dies, you gain 10 life.
    """, "1/1")

    private fun ScenarioPlayer.lands(land: String, count: Int) = battlefield(*Array(count) { land })
    private fun Scenario.activations(player: ScenarioPlayer, name: String): Int =
        Engine.options(state, player.id).count { it is Input.Activate && it.source == card(name) }
    private fun loyalty(n: Int) = listOf(CounterKind.Loyalty to n)

    // ---- Look and search

    // CR 401.4: the artifact goes to hand, the others under the rest of the library; the fifth card isn't seen
    @Test
    fun craneTakesAnArtifactFromTheTopFour() = scenario {
        alice.lands("Island", 2)
        alice.hand(crane)
        alice.library(Plain.bear, Plain.idol, "Forest", "Plains", "Swamp")
        alice.casts(crane)
        resolveAll()
        assertEquals(listOf(card(Plain.idol)), decision<Decision.ChooseObjects>().options, "the artifact card only")
        alice.chooses(Plain.idol)
        if (pending is Decision.ChooseObjects) alice.chooses(Plain.bear, "Forest", "Plains")
        resolveAll()
        expect {
            alice.hand has Plain.idol
            alice.library.names.first() shouldBe "Swamp"
            alice.library.names.toSet() shouldBe setOf<String?>("Swamp", Plain.bear, "Forest", "Plains")
        }
    }

    // CR 608.2c, 107.14: the energy comes even when the library has no basic land card
    @Test
    fun harmonizeFindsABasicLandAndGivesEnergy() = scenario {
        alice.lands("Forest", 1)
        alice.hand(harmonize)
        alice.library(Plain.bear, "Island", Plain.idol)
        alice.casts(harmonize)
        resolveAll()
        assertEquals(listOf(card("Island")), decision<Decision.ChooseObjects>().options)
        alice.chooses("Island")
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf<String?>("Island")
            alice.counters(CounterKind.Energy) shouldBe 2
        }
    }

    // CR 701.23b, 205.3m: an Assembly-Worker creature card; it may be left unfound
    @Test
    fun droneFindsAnotherAssemblyWorker() = scenario {
        alice.lands("Plains", 5)
        alice.hand(drone)
        alice.library(Plain.golem, drone, "Island")
        alice.casts(drone)
        resolveAll()
        may(true)
        val search = decision<Decision.ChooseObjects>()
        assertEquals(1, search.options.size)
        assertEquals(0, search.min, "a card of a stated quality needn't be found")
        answer(Answer.Objects(search.options))
        resolveAll()
        expect { alice.hand.names shouldBe listOf<String?>(drone) }
    }

    // CR 701.23d: "a card" states no quality, so one must be found while the library has one
    @Test
    fun tutelageMustFindACard() = scenario {
        alice.lands("Swamp", 4)
        alice.hand(tutelage)
        alice.library(Plain.golem, "Island")
        alice.casts(tutelage)
        resolveAll()
        assertEquals(1, decision<Decision.ChooseObjects>().min)
        assertFails { answer(Answer.Objects(emptyList())) }
        alice.chooses("Island")
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf<String?>("Island")
            alice.library.names shouldBe listOf<String?>(Plain.golem)
        }
    }

    // CR 609.3: an empty library: nothing is found, and the spell still finishes
    @Test
    fun tutelageWithAnEmptyLibraryFindsNothing() = scenario {
        alice.lands("Swamp", 4)
        alice.hand(tutelage)
        alice.casts(tutelage)
        resolveAll()
        assertNull(pending)
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard has tutelage
        }
    }

    // ---- Life

    // CR 603.2, 102.3: the caster alone loses life, and before the spell resolves; a creature spell and your own spells don't count
    @Test
    fun velmarTaxesTheOpponentWhoCast() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(velmar)
        alice.lands("Plains", 1)
        alice.hand(Plain.heal)
        carol.lands("Forest", 3)
        carol.hand(Plain.bear, Plain.pump)
        carol.casts(Plain.bear)
        resolveAll()
        expect { carol.life shouldBe 20 }
        carol.casts(Plain.pump, target = Plain.bear)
        expect { stack.size shouldBe 2 }
        resolveAll()
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
            alice.life shouldBe 22
        }
        carol.passes()
        alice.casts(Plain.heal)
        resolveAll()
        expect { alice.life shouldBe 24 }
    }

    // CR 603.2e, 508.1f: attacking taps it; a creature already tapped doesn't become tapped
    @Test
    fun watcherDrainsWhenItAttacksAndNotWhenAlreadyTapped() = scenario(players = 3) {
        alice.battlefield(watcher)
        alice.lands("Plains", 2)
        alice.hand(jab)
        alice.library("Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(watcher, defender = "bob")
        resolveAll()
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
        alice.casts(jab, target = watcher)
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.hand has "Island"
        }
    }

    // CR 118.12, 603.2: paid once for each artifact that enters; declined, nothing
    @Test
    fun schemesDrainsWhenPaid() = scenario(players = 3) {
        alice.battlefield(schemes)
        alice.lands("Swamp", 7)
        alice.hand(Plain.idol, Plain.golem)
        alice.casts(Plain.idol)
        resolveAll()
        payYes()
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.battlefield has Plain.idol
        }
        alice.casts(Plain.golem)
        resolveAll()
        yes(false)
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 19
        }
    }

    // CR 602.5b: checked as it is activated, with your artifacts alone
    @Test
    fun schemesDestroysOnlyWithTwoArtifacts() = scenario {
        alice.battlefield(schemes, Plain.idol)
        alice.lands("Swamp", 4)
        alice.hand(Plain.idol)
        bob.battlefield(Plain.golem, Plain.giant)
        assertEquals(0, activations(alice, schemes))
        alice.casts(Plain.idol)
        resolveAll()
        yes(false)
        assertEquals(1, activations(alice, schemes))
        alice.activates(schemes, target = Plain.giant)
        expect { alice.graveyard has schemes }
        resolveAll()
        expect { bob.graveyard has Plain.giant }
    }

    // ---- Power and toughness

    // CR 613.4c: not itself, not an artifact that's no creature, not an opponent's; two of them pump each other
    @Test
    fun foremenPumpOtherArtifactCreatures() = scenario {
        alice.battlefield(foreman, Plain.golem, Plain.bear)
        bob.battlefield(foreman, foreman)
        expect {
            card(foreman, 0).power shouldBe 2
            Plain.golem.power shouldBe 4
            Plain.golem.toughness shouldBe 4
            Plain.bear.power shouldBe 2
            card(foreman, 1).power shouldBe 3
            card(foreman, 2).toughness shouldBe 4
        }
    }

    // CR 611.3a: the bonuses last exactly as long as you control an artifact; an opponent's doesn't count
    @Test
    fun artifactBonusesComeAndGoWithYourArtifact() = scenario {
        alice.battlefield(operative, bat, helper, smuggler)
        alice.lands("Swamp", 3)
        alice.hand(Plain.idol)
        bob.battlefield(Plain.idol)
        expect {
            operative.power shouldBe 2
            operative lacksKeyword Keyword.Deathtouch.kind
            bat.power shouldBe 2
            helper.toughness shouldBe 2
        }
        alice.casts(Plain.idol, paying = listOf("Swamp", "Swamp#1"))
        resolveAll()
        expect {
            operative.power shouldBe 3
            operative.toughness shouldBe 2
            operative hasKeyword Keyword.Deathtouch.kind
            bat.power shouldBe 3
            bat.toughness shouldBe 1
            helper.power shouldBe 2
            helper.toughness shouldBe 3
        }
        alice.activates(smuggler, choosing = listOf(Plain.idol))
        expect {
            operative.power shouldBe 2
            operative lacksKeyword Keyword.Deathtouch.kind
            bat.power shouldBe 2
            helper.power shouldBe 1
        }
        resolveAll()
        expect {
            smuggler.power shouldBe 4
            smuggler.toughness shouldBe 2
            smuggler hasKeyword Keyword.Indestructible.kind
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            smuggler lacksKeyword Keyword.Indestructible.kind
            smuggler.power shouldBe 4
        }
    }

    // CR 508.1f, 702.20b: with a Nissa it attacks without tapping
    @Test
    fun keeperHasVigilanceWithANissa() = scenario {
        alice.battlefield(keeper)
        alice.battlefield(nerissa, counters = loyalty(5))
        bob.battlefield(keeper)
        expect {
            card(keeper, 0).power shouldBe 4
            card(keeper, 1).power shouldBe 2
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(keeper)
        expect { card(keeper, 0).tapped shouldBe false }
    }

    // CR 205.3m, 613.4c: each Servo made gets the bonus; Thopter creatures too; an opponent's doesn't
    @Test
    fun trinketForemanPumpsItsServos() = scenario {
        val thopter = Cards.invent("Whirring Thopter", "{2}", "Artifact Creature — Thopter", "Flying", "1/1")
        alice.battlefield(trinketForeman, thopter)
        alice.lands("Plains", 4)
        bob.battlefield(thopter)
        alice.activates(trinketForeman)
        resolveAll()
        val servo = tokens("Servo Token").single()
        assertEquals(2, view()[servo]!!.characteristics!!.power)
        assertEquals(2, view()[servo]!!.characteristics!!.toughness)
        expect {
            card(thopter, 0).power shouldBe 2
            card(thopter, 1).power shouldBe 1
            trinketForeman.power shouldBe 3
        }
    }

    // ---- +1/+1 counters

    // CR 603.2, 118.12: the counter goes on the creature that entered; the sacrifice then gives one to each of yours
    @Test
    fun handiworkCountsUpTheEnteringCreatureThenAll() = scenario {
        alice.battlefield(handiwork, Plain.elf)
        alice.lands("Forest", 9)
        alice.hand(Plain.bear)
        bob.battlefield(Plain.ogre)
        alice.casts(Plain.bear)
        resolveAll()
        payYes()
        expect {
            Plain.bear.counters(Plain.p1p1) shouldBe 1
            Plain.elf.counters(Plain.p1p1) shouldBe 0
        }
        alice.activates(handiwork)
        resolveAll()
        expect {
            alice.graveyard has handiwork
            Plain.bear.counters(Plain.p1p1) shouldBe 2
            Plain.elf.counters(Plain.p1p1) shouldBe 1
            Plain.ogre.counters(Plain.p1p1) shouldBe 0
        }
    }

    // CR 118.12, 608.2h: the creature gone in response: the payment is still offered, and no creature gets a counter
    @Test
    fun handiworkAfterTheCreatureLeft() = scenario {
        alice.battlefield(handiwork, Plain.elf)
        alice.lands("Forest", 3)
        alice.hand(Plain.bear)
        bob.lands("Swamp", 1)
        bob.hand(Plain.doom)
        alice.casts(Plain.bear)
        allPass()
        alice.passes()
        bob.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        payYes()
        expect {
            alice.graveyard has Plain.bear
            Plain.elf.counters(Plain.p1p1) shouldBe 0
        }
    }

    // CR 603.2c, 122.6: two energy counters at once are one event: one trigger; its own ability gives one more; an opponent's energy none
    @Test
    fun rigTriggersOnceForTwoEnergy() = scenario {
        alice.battlefield(rig, Plain.bear, Plain.elf)
        alice.lands("Forest", 5)
        alice.hand(harmonize)
        alice.library("Island")
        bob.battlefield(rig, Plain.ogre)
        alice.casts(harmonize)
        resolveAll()
        alice.chooses("Island")
        targets(Plain.bear)
        expect { stack.size shouldBe 1 }
        resolveAll()
        assertNull(pending)
        expect {
            alice.counters(CounterKind.Energy) shouldBe 2
            Plain.bear.counters(Plain.p1p1) shouldBe 1
            Plain.elf.counters(Plain.p1p1) shouldBe 0
            Plain.ogre.counters(Plain.p1p1) shouldBe 0
        }
        alice.activates(rig)
        resolveAll()
        targets(Plain.elf)
        resolveAll()
        expect {
            alice.counters(CounterKind.Energy) shouldBe 3
            Plain.elf.counters(Plain.p1p1) shouldBe 1
        }
    }

    // CR 701.14a: the counter comes first, so the 3/3 Bear kills the Ogre and dies too
    @Test
    fun cullFightsWithTheCounter() = scenario {
        alice.battlefield(Plain.bear)
        alice.lands("Forest", 4)
        alice.hand(cull)
        bob.battlefield(Plain.ogre)
        alice.casts(cull, targets = listOf(Plain.bear, Plain.ogre))
        resolveAll()
        expect {
            alice.graveyard has Plain.bear
            bob.graveyard has Plain.ogre
        }
    }

    // CR 608.2b, 701.14b: the other creature gone: the counter still comes, without a fight
    @Test
    fun cullWithoutAnOpponentStillPutsTheCounter() = scenario {
        alice.battlefield(Plain.bear)
        alice.lands("Forest", 4)
        alice.hand(cull)
        bob.battlefield(Plain.ogre)
        bob.lands("Island", 1)
        bob.hand(recall)
        alice.casts(cull, targets = listOf(Plain.bear, Plain.ogre))
        alice.passes()
        bob.casts(recall, target = Plain.ogre)
        resolveAll()
        expect {
            alice.battlefield has Plain.bear
            Plain.bear.counters(Plain.p1p1) shouldBe 1
        }
    }

    // CR 603.6c: any way of leaving, a token's too; not an opponent's creature
    @Test
    fun patrolGrowsWhenAnotherCreatureOfYoursLeaves() = scenario {
        alice.battlefield(patrol, Plain.bear)
        alice.lands("Island", 1)
        alice.lands("Swamp", 1)
        alice.hand(recall, Plain.doom)
        bob.battlefield(Plain.ogre)
        alice.casts(recall, target = Plain.bear)
        resolveAll()
        expect { patrol.counters(Plain.p1p1) shouldBe 1 }
        alice.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect {
            bob.graveyard has Plain.ogre
            patrol.counters(Plain.p1p1) shouldBe 1
        }
    }

    // CR 603.10a: it sees the creatures leaving with it, but is gone when the triggers resolve
    @Test
    fun patrolLeavingWithTheOthersGetsNothing() = scenario {
        alice.battlefield(patrol, Plain.bear)
        alice.lands("Plains", 1)
        alice.hand(sweep)
        alice.casts(sweep)
        allPass()
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect {
            alice.graveyard has patrol
            alice.graveyard has Plain.bear
        }
    }

    // CR 601.2d, 603.3d: divided as it is put on the Stack, at least one each; itself may be a target
    @Test
    fun brambleDividesItsCounters() = scenario {
        alice.battlefield(Plain.bear, Plain.elf)
        alice.lands("Forest", 5)
        alice.hand(bramble)
        bob.battlefield(Plain.ogre)
        alice.casts(bramble)
        resolveAll()
        assertEquals(3, decision<Decision.Targets>().options.size, "yours only")
        targets(bramble, Plain.bear)
        val divide = decision<Decision.Divide>()
        assertEquals(4, divide.amount)
        assertEquals(1, divide.minEach)
        answer(Answer.Division(listOf(Share(target(bramble), 1), Share(target(Plain.bear), 3))))
        resolveAll()
        expect {
            bramble.power shouldBe 5
            Plain.bear.power shouldBe 5
            Plain.elf.power shouldBe 1
        }
    }

    // CR 601.2d: four counters can't give five targets one each, so at most four are chosen
    @Test
    fun brambleHasAtMostFourTargets() = scenario {
        alice.battlefield(Plain.bear, Plain.elf, Plain.ogre, Plain.giant)
        alice.lands("Forest", 5)
        alice.hand(bramble)
        alice.casts(bramble)
        resolveAll()
        val choice = decision<Decision.Targets>()
        assertEquals(5, choice.options.size)
        assertEquals(4, choice.max)
        assertFails { targets(bramble, Plain.bear, Plain.elf, Plain.ogre, Plain.giant) }
    }

    // CR 115.6: any number includes none: no counters
    @Test
    fun brambleMayTargetNothing() = scenario {
        alice.lands("Forest", 5)
        alice.hand(bramble)
        alice.casts(bramble)
        resolveAll()
        assertEquals(0, decision<Decision.Targets>().min)
        targets()
        resolveAll()
        assertNull(pending)
        expect { bramble.power shouldBe 4 }
    }

    // CR 601.2d, 608.2b: a target gone by then loses its share: it isn't dealt out again
    @Test
    fun brambleLosesTheShareOfATargetThatLeft() = scenario {
        alice.battlefield(Plain.bear)
        alice.lands("Forest", 5)
        alice.hand(bramble)
        bob.lands("Island", 1)
        bob.hand(recall)
        alice.casts(bramble)
        resolveAll()
        targets(bramble, Plain.bear)
        answer(Answer.Division(listOf(Share(target(bramble), 1), Share(target(Plain.bear), 3))))
        alice.passes()
        bob.casts(recall, target = Plain.bear)
        resolveAll()
        expect { bramble.counters(Plain.p1p1) shouldBe 1 }
    }

    // ---- Sacrifice

    // CR 101.4, 701.21a: each player, you too, in turn order; one permanent may stand for two types; lands stay
    @Test
    fun sunderingLeavesOneOfEachTypeToEveryPlayer() = scenario(players = 3) {
        alice.battlefield(Plain.idol, Plain.bear)
        alice.lands("Plains", 5)
        alice.hand(sundering)
        bob.battlefield(Plain.golem, Plain.idol, Plain.ogre, Plain.charm, "Forest")
        carol.battlefield(Plain.elf, Plain.giant)
        carol.battlefield(Plain.walker, counters = loyalty(3))
        alice.casts(sundering)
        resolveAll()
        val asked = mutableListOf<ScenarioPlayer>()
        while (pending is Decision.ChooseObjects) {
            val d = decision<Decision.ChooseObjects>()
            val player = player(d.player)
            asked += player
            when (player.id) {
                // the Gearhulk as both the artifact and the creature
                alice.id -> alice.chooses(sundering)
                bob.id -> bob.chooses(Plain.golem)
                else -> carol.chooses(Plain.giant)
            }
        }
        resolveAll()
        assertEquals(listOf(alice.id, bob.id, carol.id), asked.map { it.id }.distinct(), "in turn order")
        expect {
            alice.battlefield.names.filter { it != "Plains" } shouldBe listOf<String?>(sundering)
            alice.battlefield.names.count { it == "Plains" } shouldBe 5
            alice.graveyard.names.toSet() shouldBe setOf<String?>(Plain.idol, Plain.bear)
            bob.battlefield.names.toSet() shouldBe setOf<String?>(Plain.golem, Plain.charm, "Forest")
            carol.battlefield.names.toSet() shouldBe setOf<String?>(Plain.giant, Plain.walker)
        }
    }

    // CR 608.2d: the artifact and the creature chosen may be two different permanents, an artifact creature being either
    @Test
    fun sunderingMayKeepTwoPermanentsForTwoTypes() = scenario {
        alice.battlefield(Plain.idol)
        alice.lands("Plains", 5)
        alice.hand(sundering)
        alice.casts(sundering)
        resolveAll()
        val first = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(Plain.idol), card(sundering)), first.options.toSet())
        alice.chooses(Plain.idol)
        if (pending is Decision.ChooseObjects) alice.chooses(sundering)
        resolveAll()
        expect {
            alice.battlefield has Plain.idol
            alice.battlefield has sundering
        }
    }

    // ---- Tap and untap

    // CR 701.26a, 608.2c
    @Test
    fun jabTapsAndDraws() = scenario {
        alice.lands("Plains", 2)
        alice.hand(jab)
        alice.library("Island")
        bob.battlefield(Plain.ogre)
        alice.casts(jab, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.ogre.tapped shouldBe true
            alice.hand has "Island"
        }
    }

    // CR 701.26b, 110.4: every kind of permanent but lands (an artifact land is a land), yours only
    @Test
    fun rewindUntapsYourNonlandPermanents() = scenario {
        val artifactLand = Cards.invent("Plated Causeway", null, "Artifact Land", "{T}: Add {C}.")
        alice.battlefield(Plain.idol, Plain.bear, Plain.charm, artifactLand, tapped = true)
        alice.lands("Island", 2)
        alice.hand(rewind)
        bob.battlefield(Plain.ogre, tapped = true)
        alice.casts(rewind, paying = listOf("Island", "Island#1"))
        resolveAll()
        expect {
            Plain.idol.tapped shouldBe false
            Plain.bear.tapped shouldBe false
            Plain.charm.tapped shouldBe false
            artifactLand.tapped shouldBe true
            card("Island", 0).tapped shouldBe true
            Plain.ogre.tapped shouldBe true
        }
    }

    // CR 205.1b, 611.2a: a 5/5 creature that's still a land through the opponents' turns, until your next turn begins; 3 players
    @Test
    fun nerissaAnimatesALandUntilYourNextTurn() = scenario(players = 3) {
        alice.battlefield(nerissa, counters = loyalty(5))
        alice.battlefield("Forest", tapped = true, sick = true)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        alice.activates(nerissa, target = "Forest")
        resolveAll()
        expect {
            nerissa.loyalty shouldBe 6
            "Forest".tapped shouldBe false
            "Forest".power shouldBe 5
            "Forest".types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            "Forest" hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.End, turn = 3)
        expect { "Forest".toughness shouldBe 5 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            "Forest".types shouldBe listOf(CardType.Land)
            "Forest".zone shouldBe Zone.Battlefield
        }
    }

    // CR 115.1, 110.4a: a permanent card, no sorcery
    @Test
    fun nerissaReturnsAPermanentCard() = scenario {
        alice.battlefield(nerissa, counters = loyalty(5))
        alice.graveyard("Forest", Plain.bear, Plain.study)
        bob.graveyard(Plain.ogre)
        alice.activates(nerissa, ability = 1)
        assertEquals(setOf(target("Forest"), target(Plain.bear)), decision<Decision.Targets>().options.toSet())
        targets("Forest")
        resolveAll()
        expect {
            alice.hand has "Forest"
            nerissa.loyalty shouldBe 2
        }
    }

    // CR 114.2, 114.4: the emblem outlasts Nerissa and draws for your lands only
    @Test
    fun nerissasEmblemDrawsForLands() = scenario {
        alice.battlefield(nerissa, counters = loyalty(6))
        alice.hand("Forest")
        alice.library("Island", "Swamp")
        alice.activates(nerissa, ability = 2)
        resolveAll()
        expect { alice.graveyard has nerissa }
        alice.plays("Forest")
        resolveAll()
        may(true)
        resolveAll()
        expect { alice.hand.names shouldBe listOf<String?>("Island") }
    }

    // ---- Triggers an additional time

    // CR 603.2d: an entering creature's own ability and your watcher's both trigger twice; an artifact creature is one permanent entering, so
    // twice and not three times
    @Test
    fun omniDoublesEnterTriggers() = scenario {
        alice.battlefield(omni, appraiser)
        alice.lands("Plains", 2)
        alice.hand(greeter, cog)
        alice.casts(greeter)
        resolveAll()
        expect { alice.life shouldBe 24 }
        alice.casts(cog)
        resolveAll()
        expect { alice.life shouldBe 28 }
    }

    // CR 603.2d: a land entering and a creature dying aren't an artifact or creature entering; an opponent's creature entering is, but only
    // your permanents' abilities trigger again (3 players)
    @Test
    fun omniLeavesOtherEventsAndOtherPlayersAlone() = scenario(players = 3) {
        alice.battlefield(omni, appraiser)
        alice.lands("Swamp", 1)
        alice.hand("Forest", Plain.doom)
        bob.lands("Plains", 1)
        bob.hand(greeter)
        carol.battlefield(appraiser, Plain.bear)
        bob.library("Island")
        alice.plays("Forest")
        resolveAll()
        expect {
            alice.life shouldBe 25
            carol.life shouldBe 25
        }
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            alice.life shouldBe 35
            carol.life shouldBe 35
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(greeter)
        resolveAll()
        expect {
            alice.life shouldBe 37
            bob.life shouldBe 21
            carol.life shouldBe 36
        }
    }

    // CR 603.2d: two of them: two additional times, three triggers in all
    @Test
    fun twoOmnisTriggerThreeTimes() = scenario {
        alice.battlefield(omni, omni)
        alice.lands("Plains", 1)
        alice.hand(greeter)
        alice.casts(greeter)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // CR 603.2d, 603.6a: it doubles the triggers its own entering causes, being on the battlefield as they trigger
    @Test
    fun omniDoublesTriggersOfItsOwnEntering() = scenario {
        alice.battlefield(schemes)
        alice.lands("Swamp", 6)
        alice.hand(omni)
        alice.casts(omni)
        resolveAll()
        payYes()
        payYes()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 18
        }
    }
}
