package arcanum.engine.sets.hou

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Hour of Devastation chunks 12 and 13 in play: -1/-1 counters and who put them (once for each creature, 3 players), "another permanent" that
 * isn't the creature named before, 1 damage of each source prevented for planeswalkers, searches that must or needn't find, Deserts counted after
 * the lands entered, a power and toughness that grow with the sacrificed creature, and a creature untapped to block two attackers. */
class HouChunk12CountersSearchesAndUntapsScenariosTest {
    private val m1m1 = CounterKind.PowerToughness(-1, -1)

    private val haze = Cards.invent("Hou12 Haze of Knives", "{1}{R}", "Instant",
        "Put a -1/-1 counter on target creature. Hou12 Haze of Knives deals 2 damage to that creature's controller.")
    private val wallower = Cards.invent("Hou12 Lava Wallower", "{3}{R}", "Creature — Elemental", """
        At the beginning of your upkeep, put a -1/-1 counter on this creature.
        Whenever you cast a noncreature spell, remove a -1/-1 counter from this creature.
    """, "5/5")
    private val spider = Cards.invent("Hou12 Pillar Spider", "{1}{B}{G}", "Creature — Spider", """
        Reach
        Whenever this creature deals combat damage to a creature, put a -1/-1 counter on that creature.
        Whenever you put one or more -1/-1 counters on a creature, each opponent loses 1 life and you gain 1 life.
    """, "1/4")
    private val agony = Cards.invent("Hou12 Agony of Venom", "{2}{B}{B}", "Instant",
        "Put three -1/-1 counters on target creature. Its controller loses 3 life unless they sacrifice another nonland permanent of their choice or discard a card.")
    private val barrens = Cards.invent("Hou12 Ember Barrens", null, "Land", """
        This land enters tapped.
        {T}: Add {B} or {R}.
    """)
    private val stream = Cards.invent("Hou12 Thicket Stream", null, "Land", """
        This land enters tapped.
        {T}: Add {G} or {U}.
    """)
    private val khefru = Cards.invent("Hou12 Khefru", "{3}{W}{W}", "Legendary Creature — Human Warrior", """
        Vigilance
        When Hou12 Khefru enters, you may search your library for a planeswalker card, reveal it, put it into your hand, then shuffle.
        If a source would deal damage to a planeswalker you control, prevent 1 of that damage.
    """, "4/3")
    private val pledges = Cards.invent("Hou12 Hour of Pledges", "{4}{G}", "Sorcery",
        "Search your library for up to two land cards, put them onto the battlefield tapped, then shuffle. Then if you control three or more Deserts, create two 2/2 black Zombie creature tokens.")
    private val azgoroth = Cards.invent("Hou12 Azgoroth", "{5}{B}{B}{B}", "Legendary Creature — Demon", """
        Flying, trample
        Pay 2 life, Sacrifice another creature: Search your library for a card, put that card into your hand, then shuffle.
    """, "8/8")
    private val visage = Cards.invent("Hou12 Visage", "{4}", "Artifact", """
        When this artifact enters, you may search your library and/or graveyard for a card named Hou12 Sekhmar, the Deceiver, reveal it, and put it into your hand. If you search your library this way, shuffle.
        {T}: Add {U}, {B}, or {R}.
    """)
    private val sekhmar = Cards.invent("Hou12 Sekhmar, the Deceiver", "{5}{U}{B}{R}", "Legendary Planeswalker — Bolas", "[+1]: Draw a card.", loyalty = "5")
    private val demon = Cards.invent("Hou12 End-Times Demon", "{4}{B}{B}", "Creature — Demon", """
        Flying
        Hou12 End-Times Demon's power and toughness are each equal to the number of cards in your graveyard.
        At the beginning of your upkeep, tap this creature unless you sacrifice another creature.
    """, "*/*")
    private val deed = Cards.invent("Hou12 Deed of Valor", "{1}{W}", "Instant",
        "Untap target creature. It gets +2/+2 until end of turn and can block an additional creature this turn.")
    private val aven = Cards.invent("Hou12 Fearless Aven", "{2}{W}", "Creature — Bird Warrior", """
        Flying
        Whenever this creature attacks, untap target creature you control.
    """, "2/1")
    private val rite = Cards.invent("Hou12 Azgoroth's Rite", "{3}{B}{B}", "Sorcery", """
        Search your library for a card, put that card into your hand, then shuffle.
        Cycling {B} ({B}, Discard this card: Draw a card.)
    """)

    private val bear = Cards.invent("Hou12 Reed Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hou12 Shale Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val ox = Cards.invent("Hou12 Yoke Ox", "{2}{W}", "Creature — Ox", "", "1/6")
    private val trinket = Cards.invent("Hou12 Trinket", "{1}", "Artifact")
    private val salve = Cards.invent("Hou12 Salve", "{W}", "Instant", "You gain 2 life.")
    private val spark = Cards.invent("Hou12 Spark", "{R}", "Instant", "Hou12 Spark deals 3 damage to any target.")
    private val pinprick = Cards.invent("Hou12 Pinprick", "{R}", "Instant", "Hou12 Pinprick deals 1 damage to any target.")
    private val walker = Cards.invent("Hou12 Dune Walker", "{2}{G}", "Legendary Planeswalker — Nissa", "[+1]: You gain 1 life.", loyalty = "5")
    private val desert = Cards.invent("Hou12 Plain Desert", null, "Land — Desert", "{T}: Add {C}.")
    private val plague = Cards.invent("Hou12 Plague", "{B}", "Sorcery", "Put two -1/-1 counters on each creature.")
    private val creeping = Cards.invent("Hou12 Creeping Rot", "{B}", "Sorcery", "Each opponent blights 1.")
    private val toll = Cards.invent("Hou12 Rot Toll", "{B}", "Sorcery", "Target opponent puts a -1/-1 counter on a creature they control.")
    private val witherer = Cards.invent("Hou12 Witherer", "{B}", "Creature — Imp", """
        Wither
        {T}: This creature deals 2 damage to target creature.
    """, "1/1")
    private val muster = Cards.invent("Hou12 Muster", "{W}", "Instant", "Create a 1/1 white Soldier creature token.")

    private fun loyal(n: Int) = listOf(CounterKind.Loyalty to n)
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Counters

    // CR 608.2c, 704.5f: the counter and the damage come in one resolution: the 2/2's controller takes 2, nobody else; a creature the counter
    // kills still has its controller damaged
    @Test
    fun hazeHurtsTheCreaturesController() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(haze, haze)
        carol.battlefield(bear)
        alice.casts(haze, target = bear)
        resolveAll()
        expect {
            bear.counters(m1m1) shouldBe 1
            carol.life shouldBe 18
        }
        alice.casts(haze, target = bear)
        resolveAll()
        expect {
            carol.graveyard has bear
            carol.life shouldBe 16
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 603.2, 503.1a: a counter in its controller's upkeep; a noncreature spell they cast takes one off before that spell resolves (CR 405.5)
    @Test
    fun wallowerShrinksInUpkeepAndGrowsWithSpells() = scenario {
        alice.battlefield(wallower, "Plains", "Forest", "Forest", "Plains")
        alice.hand(salve, bear, salve)
        aliceUpkeep("Plains")
        resolveAll()
        expect {
            wallower.counters(m1m1) shouldBe 1
            wallower.power shouldBe 4
        }
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(bear, paying = listOf("Forest", "Forest#1"))
        resolveAll()
        expect { wallower.counters(m1m1) shouldBe 1 }
        alice.casts(salve)
        allPass()
        expect {
            wallower.counters(m1m1) shouldBe 0
            wallower.toughness shouldBe 5
            alice.life shouldBe 20
        }
        resolveAll()
        // CR 122.1, 609.3: no counter left: nothing to remove
        alice.casts(salve)
        resolveAll()
        expect {
            wallower.counters(m1m1) shouldBe 0
            wallower.power shouldBe 5
        }
    }

    // CR 503.1a, 603.2: neither another player's upkeep nor their spell matters to it
    @Test
    fun wallowerIgnoresTheOtherPlayers() = scenario {
        alice.battlefield(wallower, counters = listOf(m1m1 to 1))
        bob.battlefield("Plains")
        bob.hand(salve)
        bob.library("Island", "Island")
        turn(number = 1, step = TurnStep.PostcombatMain)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(salve)
        resolveAll()
        expect { wallower.counters(m1m1) shouldBe 1 }
    }

    // CR 510.3a, 603.2: the damaged blocker gets the counter, and putting it drains each opponent (carol too)
    @Test
    fun spiderCountersWhatItFightsAndDrainsEachOpponent() = scenario(players = 3) {
        alice.battlefield(spider)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(spider, defender = "bob")
        allPass()
        bob.blocks(ogre to spider)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            ogre.counters(m1m1) shouldBe 1
            ogre.power shouldBe 2
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 21
        }
    }

    // CR 603.10a, 609.3: a blocker the damage killed is gone: no counter is put, so nothing is drained
    @Test
    fun spiderDrainsNothingForADeadCreature() = scenario {
        alice.battlefield(spider)
        bob.battlefield(witherer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(spider)
        allPass()
        bob.blocks(witherer to spider)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.graveyard has witherer
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 603.2c, 122.6 (the audit's question): two counters on each of three creatures at once: once for each creature, not once for all of
    // them nor once for each counter
    @Test
    fun spiderTriggersOnceForEachCreature() = scenario(players = 3) {
        alice.battlefield(spider, "Swamp")
        alice.hand(plague)
        bob.battlefield(ogre)
        carol.battlefield(ox)
        alice.casts(plague)
        resolveAll()
        expect {
            ox.counters(m1m1) shouldBe 2
            bob.life shouldBe 17
            carol.life shouldBe 17
            alice.life shouldBe 23
        }
    }

    // CR 603.2: another player's counters aren't yours
    @Test
    fun spiderIgnoresAnOpponentsCounters() = scenario {
        alice.battlefield(spider)
        bob.battlefield("Swamp")
        bob.hand(plague)
        turn(number = 2, active = bob)
        bob.casts(plague)
        resolveAll()
        expect {
            spider.counters(m1m1) shouldBe 2
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // CR 701.68a (the audit's question): told to blight by an opponent's spell, you put the counter; told by your spell, they do
    @Test
    fun spiderAsksWhoPutTheCounter() {
        scenario(players = 3) {
            alice.battlefield(spider)
            bob.battlefield("Swamp")
            bob.hand(creeping)
            turn(number = 2, active = bob)
            bob.casts(creeping)
            playOut(spider)
            expect {
                spider.counters(m1m1) shouldBe 1
                alice.life shouldBe 21
                bob.life shouldBe 19
                carol.life shouldBe 19
            }
        }
        scenario {
            alice.battlefield(spider, "Swamp")
            alice.hand(creeping)
            bob.battlefield(ox)
            alice.casts(creeping)
            playOut(ox)
            expect {
                ox.counters(m1m1) shouldBe 1
                alice.life shouldBe 20
                bob.life shouldBe 20
            }
        }
    }

    // CR 122.6, 608.2c: "target opponent puts a counter": that player puts it, not the spell's controller
    @Test
    fun spiderSeesTheOpponentToldToPutACounter() {
        scenario(players = 3) {
            alice.battlefield(spider)
            bob.battlefield("Swamp")
            bob.hand(toll)
            turn(number = 2, active = bob)
            bob.casts(toll, target = "alice")
            playOut(spider)
            expect {
                spider.counters(m1m1) shouldBe 1
                alice.life shouldBe 21
                bob.life shouldBe 19
                carol.life shouldBe 19
            }
        }
        scenario {
            alice.battlefield(spider, "Swamp")
            alice.hand(toll)
            bob.battlefield(ox)
            alice.casts(toll, target = "bob")
            playOut(ox)
            expect {
                ox.counters(m1m1) shouldBe 1
                alice.life shouldBe 20
                bob.life shouldBe 20
            }
        }
    }

    // CR 120.3d, 702.80a: the controller of a source with wither puts the counters its damage makes: two at once, one trigger
    @Test
    fun spiderCountsWitherDamage() = scenario {
        alice.battlefield(spider, witherer)
        bob.battlefield(ox)
        alice.activates(witherer, target = ox)
        resolveAll()
        expect {
            ox.counters(m1m1) shouldBe 2
            bob.life shouldBe 19
            alice.life shouldBe 21
        }
    }

    // CR 118.12a, 608.2c (the audit's misread): the creature with the counters can't be the permanent sacrificed; its controller chooses
    // among their other nonland permanents
    @Test
    fun agonyWantsAnotherPermanent() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", trinket)
        alice.hand(agony)
        carol.battlefield(ox, trinket, bear, "Plains")
        val offered = setOf(card(trinket, owner = carol), card(bear))
        alice.casts(agony, target = ox)
        resolveAll()
        assertEquals(carol.id, decision<Decision.May>().player)
        may(true)
        if (pending is Decision.ChooseOption) option("sacrifice")
        assertEquals(offered, decision<Decision.ChooseObjects>().options.toSet())
        carol.chooses(bear)
        expect {
            ox.counters(m1m1) shouldBe 3
            ox.toughness shouldBe 3
            carol.graveyard has bear
            carol.life shouldBe 20
        }
    }

    // CR 118.12a, 118.3: with no other nonland permanent and no card in hand, that creature can't be given up: 3 life
    @Test
    fun agonyCostsLifeWhenOnlyThatCreatureIsLeft() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(agony)
        bob.battlefield(ogre, "Plains")
        alice.casts(agony, target = ogre)
        playOut(ogre)
        expect {
            bob.graveyard has ogre
            bob.battlefield has "Plains"
            bob.life shouldBe 17
        }
    }

    // CR 118.12a, 701.9b: a card discarded pays too; declining costs the life
    @Test
    fun agonyIsPaidWithACardOrDeclined() {
        scenario {
            alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
            alice.hand(agony)
            bob.battlefield(ox)
            bob.hand(salve)
            alice.casts(agony, target = ox)
            playOut(salve, options = listOf("discard"))
            expect {
                bob.graveyard has salve
                bob.battlefield has ox
                bob.life shouldBe 20
            }
        }
        scenario {
            alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
            alice.hand(agony)
            bob.battlefield(ox, trinket)
            alice.casts(agony, target = ox)
            playOut(may = false)
            expect {
                bob.battlefield has trinket
                bob.life shouldBe 17
            }
        }
    }

    // ---- Lands

    // CR 614.1c, 106.1b: tapped as it enters; once untapped it makes one of its two colours
    @Test
    fun twoColorLandsEnterTapped() {
        for ((land, colors) in listOf(barrens to setOf(Color.Black, Color.Red), stream to setOf(Color.Green, Color.Blue))) {
            scenario {
                alice.hand(land)
                alice.plays(land)
                expect { land.tapped shouldBe true }
                assertFalse(canActivate(alice, land))
            }
            scenario {
                alice.battlefield(land)
                alice.activates(land)
                assertEquals(colors, decision<Decision.ChooseColor>().among.toSet())
                answer(Answer.ColorChoice(colors.last()))
                expect {
                    alice.pool.map { it.color } shouldBe listOf<Color?>(colors.last())
                    land.tapped shouldBe true
                }
            }
        }
    }

    // ---- Khefru

    // CR 701.23b: a planeswalker card needn't be found; only one may be
    @Test
    fun khefruFindsAPlaneswalker() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(khefru)
        alice.library("Island", walker, bear, "Swamp")
        val planeswalker = card(walker)
        alice.casts(khefru)
        resolveAll()
        may(true)
        val d = decision<Decision.ChooseObjects>()
        assertEquals(listOf(planeswalker), d.options)
        assertEquals(0, d.min)
        alice.chooses(walker)
        resolveAll()
        expect {
            alice.hand has walker
            alice.library.names.size shouldBe 3
        }
    }

    // CR 615.1a, 306.8: 1 less from a source any player controls, only for your planeswalkers, not for you nor another player's planeswalker
    @Test
    fun khefruShieldsOnlyYourPlaneswalkers() = scenario(players = 3) {
        alice.battlefield(khefru)
        alice.battlefield(walker, counters = loyal(5))
        alice.battlefield("Mountain")
        alice.hand(spark)
        bob.battlefield(sekhmar, counters = loyal(5))
        bob.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.hand(spark, pinprick, spark, spark)
        turn(number = 2, active = bob)
        bob.casts(spark, target = walker)
        resolveAll()
        expect { walker.loyalty shouldBe 3 }
        // all of a source's 1 damage is prevented
        bob.casts(pinprick, target = walker)
        resolveAll()
        expect { walker.loyalty shouldBe 3 }
        bob.casts(spark, target = "alice")
        resolveAll()
        bob.casts(spark, target = sekhmar)
        resolveAll()
        expect {
            alice.life shouldBe 17
            sekhmar.loyalty shouldBe 2
        }
        // her own source too
        passPriority()
        passPriority()
        alice.casts(spark, target = walker)
        resolveAll()
        expect { walker.loyalty shouldBe 1 }
    }

    // CR 615.1a, 510.2: 1 of each source's damage, also when they deal it at the same time
    @Test
    fun khefruPreventsOneFromEachAttacker() = scenario {
        alice.battlefield(khefru)
        alice.battlefield(walker, counters = loyal(5))
        bob.battlefield(ogre, bear)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, bear, defender = walker)
        allPass()
        alice.blocks()
        advanceTo(TurnStep.PostcombatMain)
        // 3 - 1 and 2 - 1
        expect { walker.loyalty shouldBe 2 }
    }

    // ---- Searches

    // CR 608.2c, 701.23b: the two Deserts found make three, so two Zombies; the lands are tapped, the Zombies aren't
    @Test
    fun pledgesCountTheDesertsJustFound() = scenario {
        alice.battlefield(desert, "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(pledges)
        alice.library(desert, "Island", bear, desert)
        alice.casts(pledges, paying = listOf("Forest", "Forest#1", "Forest#2", "Forest#3", "Forest#4"))
        resolveAll()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(3, d.options.size)
        assertEquals(0, d.min)
        assertEquals(2, d.max)
        alice.chooses(desert, desert)
        resolveAll()
        val deserts = state.battlefield.filter { nameOf(state.obj(it)!!) == desert }
        assertEquals(3, deserts.size)
        assertEquals(2, deserts.count { state.obj(it)!!.tapped })
        assertEquals(2, tokens("Zombie Token").size)
        assertTrue(tokens("Zombie Token").none { state.obj(it)!!.tapped })
    }

    // CR 608.2c: two Deserts aren't three; other players' Deserts don't count
    @Test
    fun pledgesWithTwoDesertsMakeNoZombies() = scenario {
        alice.battlefield(desert, "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(pledges)
        alice.library(desert, "Island", bear)
        bob.battlefield(desert, desert)
        alice.casts(pledges, paying = listOf("Forest", "Forest#1", "Forest#2", "Forest#3", "Forest#4"))
        resolveAll()
        alice.chooses("Island", desert)
        resolveAll()
        expect {
            alice.battlefield has "Island"
            tokens("Zombie Token").size shouldBe 0
        }
    }

    // CR 701.23b, 608.2c: nothing found, but three Deserts already there: the Zombies come anyway
    @Test
    fun pledgesFindingNothingStillCountDeserts() = scenario {
        alice.battlefield(desert, desert, desert, "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(pledges)
        alice.library("Island", bear)
        alice.casts(pledges, paying = listOf("Forest", "Forest#1", "Forest#2", "Forest#3", "Forest#4"))
        resolveAll()
        answer(Answer.Objects(emptyList()))
        resolveAll()
        expect {
            alice.library has "Island"
            tokens("Zombie Token").size shouldBe 2
        }
    }

    // CR 602.2b, 119.4, 701.21a: 2 life and another creature paid at once; CR 701.23d: "a card" must be found, whatever it is
    @Test
    fun azgorothTradesACreatureForAnyCard() = scenario {
        alice.battlefield(azgoroth, bear)
        alice.library("Island", salve, ogre)
        alice.activates(azgoroth, choosing = listOf(bear))
        expect {
            alice.life shouldBe 18
            alice.graveyard has bear
        }
        resolveAll()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(3, d.options.size)
        assertEquals(1, d.min)
        alice.chooses(salve)
        resolveAll()
        expect {
            alice.hand has salve
            alice.library.names.size shouldBe 2
        }
        // CR 701.21a: "another creature": not the Demon itself
        assertFalse(canActivate(alice, azgoroth))
    }

    // CR 119.4: 1 life doesn't pay 2, 2 life does (and loses the game, CR 704.5a)
    @Test
    fun azgorothNeedsTwoLife() {
        scenario {
            alice.life = 1
            alice.battlefield(azgoroth, bear)
            assertFalse(canActivate(alice, azgoroth))
        }
        scenario {
            alice.life = 2
            alice.battlefield(azgoroth, bear)
            assertTrue(canActivate(alice, azgoroth))
        }
    }

    // CR 701.23d, 609.3 (the audit's question): a card must be found if the library has any; with an empty library nothing is, and no card is drawn
    @Test
    fun riteMustFindACard() {
        scenario {
            alice.battlefield(*Array(5) { "Swamp" })
            alice.hand(rite)
            alice.library("Island", bear)
            alice.casts(rite)
            resolveAll()
            val d = decision<Decision.ChooseObjects>()
            assertEquals(1, d.min)
            assertEquals(1, d.max)
            assertFails { answer(Answer.Objects(emptyList())) }
            alice.chooses(bear)
            resolveAll()
            expect {
                alice.hand has bear
                alice.library.names shouldBe listOf<String?>("Island")
            }
        }
        scenario {
            alice.battlefield(*Array(5) { "Swamp" })
            alice.hand(rite)
            alice.casts(rite)
            resolveAll()
            assertEquals(null, pending)
            expect {
                alice.hand.isEmpty()
                alice.graveyard has rite
            }
        }
    }

    // CR 701.23a, 701.24a, 201.2: the named planeswalker is taken from the library; CR 605.3b: one mana of a chosen colour
    @Test
    fun visageFindsItsPlaneswalkerAndMakesMana() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(visage)
        alice.library("Swamp", sekhmar, walker)
        alice.casts(visage)
        resolveAll()
        may(true)
        option("library")
        if (pending is Decision.ChooseObjects) alice.chooses(sekhmar)
        resolveAll()
        expect { alice.hand.names shouldBe listOf<String?>(sekhmar) }
        alice.activates(visage)
        assertEquals(setOf(Color.Blue, Color.Black, Color.Red), decision<Decision.ChooseColor>().among.toSet())
        answer(Answer.ColorChoice(Color.Red))
        expect { alice.pool.map { it.color } shouldBe listOf<Color?>(Color.Red) }
    }

    // ---- The Demon

    // CR 604.3, 118.12a: a creature card sacrificed stays the Demon's tapping and makes it bigger; only your own graveyard counts
    @Test
    fun demonGrowsWithTheSacrificedCreature() = scenario(players = 3) {
        alice.battlefield(demon, bear)
        alice.graveyard("Island", salve, ogre)
        bob.graveyard("Swamp", "Swamp")
        expect {
            demon.power shouldBe 3
            demon.toughness shouldBe 3
        }
        aliceUpkeep("Plains")
        playOut(bear)
        expect {
            demon.tapped shouldBe false
            demon.power shouldBe 4
            demon.toughness shouldBe 4
            alice.graveyard has bear
        }
    }

    // CR 118.12a, 111.7: declined, or with nothing but itself to sacrifice, it is tapped; a token sacrificed leaves no card in the graveyard
    @Test
    fun demonIsTappedUnlessACreatureIsSacrificed() {
        scenario {
            alice.battlefield(demon, bear)
            alice.graveyard("Island", salve)
            aliceUpkeep("Plains")
            playOut(may = false)
            expect {
                demon.tapped shouldBe true
                alice.battlefield has bear
            }
        }
        scenario {
            alice.battlefield(demon)
            alice.graveyard("Island", salve)
            aliceUpkeep("Plains")
            playOut(demon)
            expect {
                demon.tapped shouldBe true
                alice.battlefield has demon
            }
        }
        scenario {
            alice.battlefield(demon, "Plains")
            alice.graveyard("Island")
            alice.hand(muster)
            alice.library("Island", "Island")
            aliceUpkeep("Plains")
            alice.casts(muster)
            allPass()
            playOut("Soldier Token")
            expect {
                demon.tapped shouldBe false
                // the Island and the Muster
                demon.power shouldBe 2
            }
        }
    }

    // ---- Untapping

    // CR 509.1a, 701.26b: untapped after attackers are declared, the Ox blocks two of three attackers, not all three
    @Test
    fun deedLetsATappedCreatureBlockTwo() = scenario {
        alice.battlefield(ogre, bear, aven)
        bob.battlefield(ox, tapped = true)
        bob.battlefield("Plains", "Plains")
        bob.hand(deed)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre, bear, aven)
        playOut(bear)
        alice.passes()
        bob.casts(deed, target = ox)
        resolveAll()
        expect {
            ox.tapped shouldBe false
            ox.power shouldBe 3
            ox.toughness shouldBe 8
        }
        allPass()
        assertFails { bob.blocks(ox to ogre, ox to bear, ox to aven) }
        bob.blocks(ox to ogre, ox to bear)
        allPass()
        // CR 510.1d: the Ox divides its 3 damage among the two it blocks
        divideAsSuggested()
        advanceTo(TurnStep.PostcombatMain)
        // only the Aven got through; 5 damage doesn't kill an 8-toughness Ox
        expect {
            bob.life shouldBe 18
            bob.battlefield has ox
        }
    }

    // CR 508.1f, 506.4, 701.26b: a creature you control, itself or another attacker: untapped, it still attacks
    @Test
    fun avenUntapsAnAttacker() {
        for (untapped in listOf(ogre, aven)) scenario {
            alice.battlefield(aven, ogre)
            bob.battlefield(bear)
            val mine = setOf<TargetRef>(TargetRef.Object(card(aven)), TargetRef.Object(card(ogre)))
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(aven, ogre)
            assertEquals(mine, decision<Decision.Targets>().options.toSet())
            targets(untapped)
            resolveAll()
            expect {
                aven.tapped shouldBe (untapped != aven)
                ogre.tapped shouldBe (untapped != ogre)
            }
            allPass()
            bob.blocks()
            advanceTo(TurnStep.PostcombatMain)
            expect { bob.life shouldBe 15 }
        }
    }
}
