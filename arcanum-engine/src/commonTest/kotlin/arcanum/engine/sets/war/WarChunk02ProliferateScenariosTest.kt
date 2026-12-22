package arcanum.engine.sets.war

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import kotlin.test.Test
import kotlin.test.assertEquals

/** War of the Spark chunk 02: proliferate in play: after a counter put by the same spell, twice in a row from a dies trigger, as a mode
 * chosen several times (tokens that are all colors, one target chosen for two modes), from a land's activated ability and a dies trigger,
 * with players' counters among the choices. */
class WarChunk02ProliferateScenariosTest {
    private val reminder = "(Choose any number of permanents and/or players, then give each another counter of each kind already there.)"
    private val valor = Cards.invent("Valor in Peril", "{2}{G}", "Sorcery", "Put a +1/+1 counter on target creature, then proliferate. $reminder")
    private val festival = Cards.invent("Realmwide Festival", "{5}{G}{G}", "Sorcery", """
        Choose four. You may choose the same mode more than once.
        • Create a 2/2 Citizen creature token that's all colors.
        • Return target permanent card from your graveyard to your hand.
        • Proliferate. $reminder
        • You gain 4 life.
    """.trimIndent())
    private val vorlesk = Cards.invent("Vorlesk, Apex Splice", "{2}{G}{G}{U}", "Legendary Creature — Human Mutant", """
        Flying, trample
        When Vorlesk enters, put two +1/+1 counters on another target creature you control.
        When Vorlesk dies, proliferate, then proliferate again. (Choose any number of permanents and/or players, then give each another counter of each kind already there. Then do it again.)
    """.trimIndent(), "4/5")
    private val redoubt = Cards.invent("Golem's Redoubt", null, "Land", """
        {T}: Add {C}.
        {4}, {T}: Proliferate. $reminder
    """.trimIndent())
    private val martyr = Cards.invent("Martyr of the Banner", "{1}{W}", "Creature — Human Soldier", "When this creature dies, proliferate. $reminder", "2/2")
    private val scholar = Cards.invent("War02 Echo Scholar", "{1}{U}", "Creature — Human Wizard", "Whenever you proliferate, draw a card.", "1/1")
    private val bear = Cards.invent("War02 Hill Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("War02 Field Ox", "{2}{W}", "Creature — Ox", "", "2/4")
    private val ruin = Cards.invent("War02 Sudden Ruin", "{1}{B}", "Instant", "Destroy target creature.")
    private val jolt = Cards.invent("War02 Searing Jolt", "{R}", "Instant", "War02 Searing Jolt deals 2 damage to any target.")
    private val seer = Cards.invent("War02 Ember Seer", "{2}{R}", "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.", loyalty = "3")
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val m1m1 = CounterKind.PowerToughness(-1, -1)

    /** Answers one proliferate with [names] (permanents, or players by name). */
    private fun Scenario.proliferating(vararg names: String) {
        assertEquals("proliferate", decision<Decision.Targets>().slot)
        targets(*names)
    }

    /** The counter is put before the proliferate, so the creature that had none gets two; each player with counters is a choice of its
     * own, and one left out gets none (Bob). */
    // CR 608.2c, 701.34a
    @Test
    fun valorProliferatesTheCounterItJustPut() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.battlefield(bear)
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        bob.counters(CounterKind.Poison, 1)
        carol.counters(CounterKind.Poison, 2)
        alice.hand(valor)
        alice.casts(valor, target = bear)
        resolveAll()
        proliferating(bear, "carol")
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 2
            ox.counters(p1p1) shouldBe 1
            bob.counters(CounterKind.Poison) shouldBe 1
            carol.counters(CounterKind.Poison) shouldBe 3
        }
    }

    /** Two Citizen tokens, each all five colours, then a proliferate and 4 life: four modes, one of them twice, in printed order. */
    // CR 700.2d, 105.1, 111.3, 701.34a
    @Test
    fun festivalChoosesTheTokenModeTwice() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        alice.hand(festival)
        alice.casts(festival, modes = listOf(0, 0, 2, 3))
        resolveAll()
        proliferating(ox)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == "Citizen Token" } shouldBe 2
            card("Citizen Token", 0).colors shouldBe listOf(Color.White, Color.Blue, Color.Black, Color.Red, Color.Green)
            card("Citizen Token", 1).colors shouldBe listOf(Color.White, Color.Blue, Color.Black, Color.Red, Color.Green)
            ox.counters(p1p1) shouldBe 2
            alice.life shouldBe 24
        }
    }

    /** The return mode twice: two cards come back, or one card chosen for both comes back once (the second finds it gone); the life
     * mode twice gains 8. */
    // CR 700.2d, 608.2b, 400.7
    @Test
    fun festivalReturnsTwoCardsOrOneTargetedTwice() {
        scenario {
            alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
            alice.graveyard(bear, ox)
            alice.hand(festival)
            alice.casts(festival, modes = listOf(1, 1, 3, 3), targets = listOf(bear, ox))
            resolveAll()
            expect {
                alice.hand has bear
                alice.hand has ox
                alice.life shouldBe 28
            }
        }
        scenario {
            alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
            alice.graveyard(bear, ox)
            alice.hand(festival)
            alice.casts(festival, modes = listOf(1, 1, 3, 3), targets = listOf(bear, bear))
            resolveAll()
            expect {
                alice.hand has bear
                alice.graveyard has ox
                alice.life shouldBe 28
            }
        }
    }

    /** Vorlesk's enters trigger puts two counters on the Bear; when Vorlesk dies, two proliferates follow one another: the Bear ends with
     * four, Carol (chosen once) gets one poison counter more, and "whenever you proliferate" triggers twice. */
    // CR 701.34a, 608.2c, 603.6c, 603.2
    @Test
    fun vorleskDiesAndProliferatesTwice() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Island", "Island", "Island", "Swamp", "Swamp")
        alice.battlefield(bear, scholar)
        alice.library("Island", "Island", "Island")
        carol.counters(CounterKind.Poison, 1)
        alice.hand(vorlesk, ruin)
        alice.casts(vorlesk, paying = listOf("Forest", "Forest#1", "Island", "Island#1", "Island#2"))
        resolveAll()
        targetsIfAsked(bear)
        resolveAll()
        expect { bear.counters(p1p1) shouldBe 2 }
        alice.casts(ruin, target = vorlesk)
        resolveAll()
        proliferating(bear)
        resolveAll()
        proliferating(bear, "carol")
        resolveAll()
        expect {
            vorlesk.zone shouldBe Zone.Graveyard
            bear.counters(p1p1) shouldBe 4
            carol.counters(CounterKind.Poison) shouldBe 2
            alice.hand.size shouldBe 2
        }
    }

    /** The land's {4}, {T} ability proliferates a planeswalker's loyalty and leaves out a -1/-1 counter on an opponent's creature. */
    // CR 602.2, 701.34a, 122.1
    @Test
    fun redoubtProliferatesLoyaltyAndLeavesTheRestOut() = scenario {
        alice.battlefield(redoubt, "Island", "Island", "Island", "Island")
        alice.battlefield(seer, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(ox, counters = listOf(m1m1 to 1))
        alice.activates(redoubt, ability = 1)
        resolveAll()
        proliferating(seer)
        resolveAll()
        expect {
            seer.counters(CounterKind.Loyalty) shouldBe 4
            ox.counters(m1m1) shouldBe 1
            redoubt.tapped shouldBe true
        }
    }

    /** Killed by damage, the Martyr's dies trigger proliferates Bob's -1/-1 counter and Alice's +1/+1 counter. */
    // CR 603.6c, 603.10a, 701.34a
    @Test
    fun martyrProliferatesWhenItDies() = scenario {
        alice.battlefield("Mountain")
        alice.battlefield(martyr)
        alice.battlefield(bear, counters = listOf(p1p1 to 1))
        bob.battlefield(ox, counters = listOf(m1m1 to 1))
        alice.hand(jolt)
        alice.casts(jolt, target = martyr)
        resolveAll()
        proliferating(bear, ox)
        resolveAll()
        expect {
            martyr.zone shouldBe Zone.Graveyard
            bear.counters(p1p1) shouldBe 2
            ox.counters(m1m1) shouldBe 2
        }
    }
}
