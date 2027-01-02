package arcanum.engine.sets.ala

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.ths.fightOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * ALA chunks 10 and 14 in play: the invented names carry the oracle text of Resounding Roar, Scream, Silence, Thunder and Wave, Savage Hunger,
 * Viscera Dragger, Angelsong, Quietus Spike, Sigil of Distinction, Memory Erosion, Salvage Titan, Steelclad Serpent and Jhessian Infiltrator.
 */
class AlaChunk10CyclingEquipCostsScenariosTest {
    private val bellow = Cards.invent("Thunderous Bellow", "{1}{G}", "Instant", """
        Target creature gets +3/+3 until end of turn.
        Cycling {5}{R}{G}{W} ({5}{R}{G}{W}, Discard this card: Draw a card.)
        When you cycle this card, target creature gets +6/+6 until end of turn.
    """)
    private val wail = Cards.invent("Thunderous Wail", "{2}{B}", "Sorcery", """
        Target player discards a card at random.
        Cycling {5}{U}{B}{R} ({5}{U}{B}{R}, Discard this card: Draw a card.)
        When you cycle this card, target player discards two cards at random.
    """)
    private val hush = Cards.invent("Thunderous Hush", "{3}{W}", "Instant", """
        Exile target attacking creature.
        Cycling {5}{G}{W}{U} ({5}{G}{W}{U}, Discard this card: Draw a card.)
        When you cycle this card, exile up to two target attacking creatures.
    """)
    private val crash = Cards.invent("Thunderous Crash", "{2}{R}", "Instant", """
        Thunderous Crash deals 3 damage to any target.
        Cycling {5}{B}{R}{G} ({5}{B}{R}{G}, Discard this card: Draw a card.)
        When you cycle this card, it deals 6 damage to any target.
    """)
    private val swell = Cards.invent("Thunderous Swell", "{2}{U}", "Instant", """
        Return target permanent to its owner's hand.
        Cycling {5}{W}{U}{B} ({5}{W}{U}{B}, Discard this card: Draw a card.)
        When you cycle this card, return two target permanents to their owners' hands.
    """)
    private val pelt = Cards.invent("Ravening Pelt", "{2}{G}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+0 and has trample.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """)
    private val brute = Cards.invent("Marrowhaul Brute", "{3}{B}", "Creature — Zombie Ogre Warrior", """
        Cycling {2} ({2}, Discard this card: Draw a card.)
        Unearth {1}{B} ({1}{B}: Return this card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)
    """, "3/3")
    private val hymn = Cards.invent("Hymn of Stayed Blades", "{1}{W}", "Instant", """
        Prevent all combat damage that would be dealt this turn.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """)
    private val barb = Cards.invent("Deathknell Barb", "{3}", "Artifact — Equipment", """
        Equipped creature has deathtouch.
        Whenever equipped creature deals combat damage to a player, that player loses half their life, rounded up.
        Equip {3}
    """)
    private val blade = Cards.invent("Blade of Waning Honors", "{X}", "Artifact — Equipment", """
        This Equipment enters with X charge counters on it.
        Equipped creature gets +1/+1 for each charge counter on this Equipment.
        Equip—Remove a charge counter from this Equipment.
    """)
    private val amnesia = Cards.invent("Creeping Amnesia", "{1}{U}{U}", "Enchantment", "Whenever an opponent casts a spell, that player mills two cards.")
    private val titan = Cards.invent("Scrapheap Titan", "{4}{B}{B}", "Artifact Creature — Golem", """
        You may sacrifice three artifacts rather than pay this spell's mana cost.
        Exile three artifact cards from your graveyard: Return this card from your graveyard to your hand.
    """, "6/4")
    private val seawyrm = Cards.invent("Plated Seawyrm", "{5}{U}", "Artifact Creature — Serpent",
        "This creature can't attack unless you control another artifact.", "4/5")
    private val prowler = Cards.invent("Vaelish Prowler", "{G}{U}", "Creature — Human Rogue", "This creature can't be blocked.", "2/2")

    private val bear = Cards.invent("Ala10 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Ala10 Ox", "{1}{W}", "Creature — Ox", "", "1/4")
    private val ogre = Cards.invent("Ala10 Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val giant = Cards.invent("Ala10 Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val warded = Cards.invent("Ala10 Warded Cat", "{1}{W}", "Creature — Cat", "Protection from red", "1/1")
    private val trinket = Cards.invent("Ala10 Trinket", "{1}", "Artifact", "")
    private val bauble = Cards.invent("Ala10 Bauble", "{1}", "Artifact", "")
    private val gizmo = Cards.invent("Ala10 Gizmo", "{1}", "Artifact", "")
    private val cog = Cards.invent("Ala10 Cog", "{1}", "Artifact", "")
    private val walker = Cards.invent("Ala10 Walker", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "5")
    private val notes = Cards.invent("Ala10 Notes", "{U}", "Sorcery", "Draw a card.")
    private val spark = Cards.invent("Ala10 Spark", "{R}", "Instant", "Ala10 Spark deals 2 damage to any target.")
    private val shatter = Cards.invent("Ala10 Shatter", "{R}", "Instant", "Destroy target artifact.")

    private val charge = CounterKind.Named("charge")

    private fun lands(name: String, count: Int) = Array(count) { name }

    private fun Scenario.names(ids: List<ObjectId>) = ids.map { nameOf(state.objOrThrow(it)) }

    /** What the open target decision offers, permanents by name and players by theirs. */
    private fun Scenario.offered() = decision<Decision.Targets>().options.map { t ->
        when (t) {
            is TargetRef.Object -> nameOf(state.objOrThrow(t.id))
            is TargetRef.Player -> t.id.value
        }
    }.toSet()

    /** The others pass until [player] has priority. */
    private fun Scenario.untilPriority(player: ScenarioPlayer) {
        while (state.priority.holder != player.id) passPriority()
    }

    // ---- Thunderous Bellow (Resounding Roar)

    // CR 702.29c, 603.3b: the trigger goes on the Stack above the cycling ability, so the creature grows before the card is drawn
    @Test
    fun theCycledBellowGrowsTheCreatureBeforeTheDraw() = scenario {
        alice.battlefield(bear, "Mountain", "Plains", *lands("Forest", 6))
        alice.hand(bellow)
        alice.library("Island")
        bob.battlefield(ogre)
        alice.activates(bellow)
        assertEquals(setOf<String?>(bear, ogre), offered())
        targets(bear)
        expect { alice.graveyard.names shouldBe listOf(bellow) }
        allPass()
        expect {
            listOf(bear.power, bear.toughness) shouldBe listOf(8, 8)
            alice.hand.isEmpty()
            stack.size shouldBe 1
        }
        allPass()
        expect { alice.hand.names shouldBe listOf("Island") }
    }

    // CR 603.3d: with no creature to target the trigger is removed; the card is drawn all the same
    @Test
    fun theBellowCycledWithoutACreatureStillDraws() = scenario {
        alice.battlefield("Mountain", "Plains", *lands("Forest", 6))
        alice.hand(bellow)
        alice.library("Island")
        alice.activates(bellow)
        expect { stack.size shouldBe 1 }
        resolveAll()
        assertNull(pending)
        expect { alice.hand.names shouldBe listOf("Island") }
    }

    // ---- Thunderous Wail (Resounding Scream)

    // CR 701.9b: cast one card, cycled two, picked at random from the target player's whole hand; nobody chooses
    @Test
    fun theWailTakesCardsAtRandom() {
        for ((cycled, lost) in listOf(false to listOf(ogre), true to listOf(ogre, trinket))) scenario(players = 3) {
            alice.battlefield("Island", "Mountain", *lands("Swamp", 6))
            alice.hand(wail, ox)
            alice.library("Plains")
            bob.hand(giant)
            carol.hand(bear, ogre, trinket)
            var asked: RandomKind.Objects? = null
            random({ kind ->
                asked = kind as RandomKind.Objects
                Answer.RandomObjects(lost.map { card(it) })
            })
            if (cycled) { alice.activates(wail); targets("carol") } else alice.casts(wail, target = "carol")
            resolveAll()
            assertNull(pending)
            assertEquals(3 to lost.size, asked?.let { it.among.size to it.count })
            expect {
                carol.graveyard.names.toSet() shouldBe lost.toSet()
                carol.hand.size shouldBe 3 - lost.size
                bob.hand.names shouldBe listOf(giant)
                alice.hand.names shouldBe if (cycled) listOf(ox, "Plains") else listOf(ox)
            }
        }
    }

    // CR 701.9b, 609.3: a hand of one card loses that one
    @Test
    fun theCycledWailTakesAHandOfOneCard() = scenario {
        alice.battlefield("Island", "Mountain", *lands("Swamp", 6))
        alice.hand(wail)
        alice.library("Plains")
        bob.hand(bear)
        alice.activates(wail)
        targets("bob")
        resolveAll()
        expect {
            bob.hand.isEmpty()
            bob.graveyard.names shouldBe listOf(bear)
            alice.hand.names shouldBe listOf("Plains")
        }
    }

    // ---- Thunderous Hush (Resounding Silence)

    /** Bob's turn: the Ogre attacks Alice, the Ox attacks Carol, the Bear stays home, and Alice has priority. */
    private fun bobAttacksBothOpponents(then: Scenario.() -> Unit) = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield("Forest", "Island", *lands("Plains", 6))
        alice.hand(hush)
        alice.library("Swamp")
        bob.battlefield(ogre, ox, bear)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(ogre), TargetRef.Player(alice.id)), Attack(card(ox), TargetRef.Player(carol.id)))))
        untilPriority(alice)
        then()
    }

    // CR 506.4, 115.1: any attacking creature, whomever it attacks; not one that stays home
    @Test
    fun theHushExilesOneAttacker() = bobAttacksBothOpponents {
        alice.casts(hush)
        assertEquals(setOf<String?>(ogre, ox), offered())
        targets(ogre)
        decision<Decision.ManaPayment>().let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        fightOut()
        expect {
            bob.exile.names shouldBe listOf(ogre)
            listOf(alice.life, carol.life) shouldBe listOf(20, 19)
        }
    }

    // CR 115.6, 702.29c
    @Test
    fun theCycledHushExilesUpToTwoAttackers() {
        for (taken in listOf(listOf(ogre, ox), listOf(ox), emptyList())) bobAttacksBothOpponents {
            alice.activates(hush)
            decision<Decision.Targets>().let { assertEquals(0 to 2, it.min to it.max) }
            assertEquals(setOf<String?>(ogre, ox), offered())
            targets(*taken.toTypedArray())
            resolveAll()
            assertNull(pending)
            fightOut()
            expect {
                bob.exile.names.toSet() shouldBe taken.toSet()
                bob.battlefield has bear
                alice.hand.names shouldBe listOf("Swamp")
                listOf(alice.life, carol.life) shouldBe listOf(if (ogre in taken) 20 else 16, if (ox in taken) 20 else 19)
            }
        }
    }

    // ---- Thunderous Crash (Resounding Thunder)

    // CR 702.29c, 113.7a, 702.16b: the cycled card in the graveyard, a red one, deals the damage: never to a creature with protection from red
    @Test
    fun theCycledCrashDealsSixFromTheGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Forest", *lands("Mountain", 6))
        alice.hand(crash)
        alice.library("Plains")
        bob.battlefield(giant, warded)
        alice.activates(crash)
        assertEquals(setOf<String?>(giant, "alice", "bob", "carol"), offered())
        targets(giant)
        resolveAll()
        expect {
            log mentions "Thunderous Crash dealt 6 damage"
            bob.graveyard.names shouldBe listOf(giant)
            alice.graveyard.names shouldBe listOf(crash)
            alice.hand.names shouldBe listOf("Plains")
        }
    }

    // ---- Thunderous Swell (Resounding Wave)

    // CR 601.2c, 400.3: exactly two different permanents, anyone's, each to its owner: the Ogre Bob took from Carol goes to Carol
    @Test
    fun theCycledSwellReturnsTwoPermanentsToTheirOwners() = scenario(players = 3) {
        alice.battlefield("Plains", "Swamp", *lands("Island", 6))
        alice.hand(swell)
        alice.library("Forest")
        bob.battlefield(trinket)
        carol.battlefield(ogre)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(ogre), duration = Duration.Indefinitely)
        alice.activates(swell)
        decision<Decision.Targets>().let { assertEquals(2 to 2, it.min to it.max) }
        targets(ogre, trinket)
        allPass()
        expect {
            bob.hand.names shouldBe listOf(trinket)
            carol.hand.names shouldBe listOf(ogre)
            alice.hand.isEmpty()
        }
        allPass()
        expect { alice.hand.names shouldBe listOf("Forest") }
    }

    // ---- Ravening Pelt (Savage Hunger)

    // CR 303.4, 702.19b: 5 power, 2 enough for the blocking Bear, 3 tramples over
    @Test
    fun thePeltMakesAnOgreTrample() = scenario {
        alice.battlefield(ogre, *lands("Forest", 3))
        alice.hand(pelt)
        bob.battlefield(bear)
        alice.casts(pelt, target = ogre)
        resolveAll()
        expect { listOf(ogre.power, ogre.toughness) shouldBe listOf(5, 4) }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to ogre)
        fightOut()
        expect {
            bob.graveyard.names shouldBe listOf(bear)
            bob.life shouldBe 17
        }
    }

    // ---- Marrowhaul Brute (Viscera Dragger)

    // CR 702.29a, 702.84a: cycled from the hand, then unearthed from the graveyard the same turn, each ability only in its own zone
    @Test
    fun theBruteIsCycledThenUnearthed() = scenario {
        alice.battlefield(*lands("Swamp", 4))
        alice.hand(brute)
        alice.library("Island")
        assertEquals(1, activatable().count { it == brute })
        alice.activates(brute)
        resolveAll()
        expect {
            alice.graveyard.names shouldBe listOf(brute)
            alice.hand.names shouldBe listOf("Island")
        }
        assertEquals(1, activatable().count { it == brute })
        alice.activates(brute, ability = 1)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute)
        fightOut()
        expect { bob.life shouldBe 17 }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.exile.names shouldBe listOf(brute) }
    }

    // ---- Hymn of Stayed Blades (Angelsong)

    // CR 615.1, 615.6: cast, no player, planeswalker or creature is dealt combat damage, by anyone's creature, while other damage is dealt;
    // cycled, it is never cast and prevents nothing
    @Test
    fun theHymnStaysEveryBladeOnlyWhenCast() {
        for (cast in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(giant, ogre, ox, "Mountain")
            alice.hand(spark)
            bob.battlefield(bear, "Plains", "Plains")
            bob.hand(hymn)
            bob.library("Island")
            carol.battlefield(walker, counters = listOf(CounterKind.Loyalty to 5))
            advanceTo(TurnStep.DeclareAttackers)
            perform(Input.DeclareAttackers(alice.id, listOf(
                Attack(card(giant), TargetRef.Player(bob.id)),
                Attack(card(ogre), TargetRef.Object(card(walker))),
                Attack(card(ox), TargetRef.Player(carol.id)),
            )))
            untilPriority(bob)
            if (cast) bob.casts(hymn) else bob.activates(hymn)
            resolveAll()
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(bear to giant)
            fightOut()
            expect {
                bob.hand.names shouldBe if (cast) emptyList() else listOf("Island")
                walker.counters(CounterKind.Loyalty) shouldBe if (cast) 5 else 1
                carol.life shouldBe if (cast) 20 else 19
                giant.view.obj?.damage shouldBe if (cast) 0 else 2
                bob.graveyard.names.toSet() shouldBe if (cast) setOf(hymn) else setOf(hymn, bear)
            }
            alice.casts(spark, target = "carol")
            resolveAll()
            expect { carol.life shouldBe if (cast) 18 else 17 }
        }
    }

    // ---- Deathknell Barb (Quietus Spike)

    // CR 119.3, 107.1a, 608.2h: the player dealt the damage loses half of what is left after it, rounded up: 21, then 19, then 9
    @Test
    fun theBarbHalvesThePlayerItHits() = scenario(players = 3) {
        alice.battlefield(barb, bear, *lands("Forest", 3))
        carol.life = 21
        alice.activates(barb, target = bear)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "carol")
        fightOut()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 9) }
    }

    // CR 702.2b: blocked, it destroys the Giant and takes nobody's life
    @Test
    fun theBarbKillsABlocker() = scenario {
        alice.battlefield(barb, bear)
        attach(barb, bear)
        bob.battlefield(giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(giant to bear)
        fightOut()
        expect {
            bob.graveyard.names shouldBe listOf(giant)
            bob.life shouldBe 20
            alice.battlefield has barb
        }
    }

    // ---- Blade of Waning Honors (Sigil of Distinction)

    // CR 107.3m, 614.1c, 118.3, 601.2h: X counters; each equip takes one as it is activated, never another artifact's, until none is left to pay with
    @Test
    fun theBladeWanesWithEveryEquip() = scenario {
        alice.battlefield(bear, ogre, *lands("Mountain", 3))
        alice.battlefield(trinket, counters = listOf(charge to 2))
        alice.hand(blade)
        alice.casts(blade, x = 3)
        resolveAll()
        expect { blade.counters(charge) shouldBe 3 }
        alice.activates(blade, target = bear)
        expect { blade.counters(charge) shouldBe 2 }
        resolveAll()
        expect { listOf(bear.power, bear.toughness) shouldBe listOf(4, 4) }
        alice.activates(blade, target = ogre)
        resolveAll()
        expect {
            listOf(bear.power, bear.toughness) shouldBe listOf(2, 2)
            listOf(ogre.power, ogre.toughness) shouldBe listOf(5, 5)
        }
        assertEquals(1, activatable().count { it == blade })
        alice.activates(blade, target = bear)
        resolveAll()
        assertEquals(0, activatable().count { it == blade })
        expect {
            blade.counters(charge) shouldBe 0
            trinket.counters(charge) shouldBe 2
            listOf(bear.power, ogre.power) shouldBe listOf(2, 4)
        }
    }

    // ---- Creeping Amnesia (Memory Erosion)

    // CR 603.2, 701.17a: only the opponent who casts mills, before their spell resolves
    @Test
    fun theCasterMillsBeforeTheSpellResolves() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(amnesia)
        alice.library("Forest", "Forest", "Forest")
        bob.library("Forest", "Forest", "Forest")
        carol.battlefield("Island")
        carol.hand(notes)
        carol.library("Plains", "Swamp", "Mountain")
        carol.casts(notes)
        allPass()
        expect {
            carol.graveyard.names.toSet() shouldBe setOf("Plains", "Swamp")
            stack has notes
        }
        resolveAll()
        expect {
            carol.hand.names shouldBe listOf("Mountain")
            listOf(alice.library.size, bob.library.size) shouldBe listOf(3, 3)
        }
    }

    // CR 109.5: your own spells don't; 701.17b: a library of one card mills that one
    @Test
    fun yourOwnSpellsMillNothing() {
        scenario {
            alice.battlefield(amnesia, "Island")
            alice.hand(notes)
            alice.library("Plains", "Swamp", "Mountain")
            alice.casts(notes)
            resolveAll()
            expect {
                alice.graveyard.names shouldBe listOf(notes)
                alice.library.size shouldBe 2
            }
        }
        scenario {
            turn(number = 2, active = bob)
            alice.battlefield(amnesia)
            bob.battlefield("Mountain")
            bob.hand(spark)
            bob.library("Plains")
            bob.casts(spark, target = "alice")
            resolveAll()
            expect {
                bob.library.isEmpty()
                bob.graveyard.names.toSet() shouldBe setOf("Plains", spark)
                alice.life shouldBe 18
            }
        }
    }

    // ---- Scrapheap Titan (Salvage Titan)

    // CR 118.9, 118.3, 701.21a: three artifacts you control, without any mana; an opponent's is never among them, so with two it can't be cast
    @Test
    fun theTitanIsCastForThreeOfYourArtifacts() {
        scenario {
            alice.battlefield(trinket, bauble, gizmo, cog, bear)
            alice.hand(titan)
            bob.battlefield(barb)
            assertEquals(listOf<String?>(titan), castable())
            alice.casts(titan, way = ownAlternative(titan))
            decision<Decision.ChooseObjects>().let {
                assertEquals(setOf<String?>(trinket, bauble, gizmo, cog), names(it.options).toSet())
                assertEquals(3 to 3, it.min to it.max)
            }
            alice.chooses(trinket, bauble, cog)
            resolveAll()
            assertNull(pending)
            expect {
                alice.graveyard.names.toSet() shouldBe setOf(trinket, bauble, cog)
                alice.battlefield.names.toSet() shouldBe setOf(gizmo, bear, titan)
            }
        }
        scenario {
            alice.battlefield(trinket, bauble, bear)
            alice.hand(titan)
            bob.battlefield(barb)
            assertEquals(emptyList(), castable())
        }
    }

    // CR 118.3, 404.1: the cost takes cards of your own graveyard only, the Titan itself among them; CR 400.7: exiled to pay, it doesn't return
    @Test
    fun theTitanReturnsForThreeArtifactCards() {
        for (paidWith in listOf(listOf(trinket, bauble, gizmo), listOf(titan, trinket, bauble))) scenario {
            alice.graveyard(titan, trinket, bauble, gizmo, bear)
            bob.graveyard(cog)
            alice.activates(titan)
            assertEquals(setOf<String?>(titan, trinket, bauble, gizmo), names(decision<Decision.ChooseObjects>().options).toSet())
            alice.chooses(*paidWith.toTypedArray())
            expect { alice.exile.names.toSet() shouldBe paidWith.toSet() }
            resolveAll()
            assertNull(pending)
            expect {
                alice.hand.names shouldBe if (titan in paidWith) emptyList() else listOf(titan)
                alice.exile.names.toSet() shouldBe paidWith.toSet()
                alice.graveyard.names.toSet() shouldBe if (titan in paidWith) setOf(gizmo, bear) else setOf(bear)
                bob.graveyard.names shouldBe listOf(cog)
            }
        }
    }

    // CR 118.3: an opponent's artifact cards don't help, so with two of yours, the Titan one of them, there is nothing to pay with
    @Test
    fun theTitanCantReturnWithAnOpponentsCards() {
        for (third in listOf(false, true)) scenario {
            alice.graveyard(titan, trinket)
            if (third) alice.graveyard(bauble)
            bob.graveyard(gizmo, cog)
            assertEquals(third, titan in activatable())
        }
    }

    // ---- Plated Seawyrm (Steelclad Serpent)

    // CR 508.1c, 109.5: neither itself nor an opponent's artifact is "another artifact you control"
    @Test
    fun theSeawyrmNeedsAnotherArtifactOfYours() = scenario {
        alice.battlefield(seawyrm, bear)
        bob.battlefield(trinket)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(seawyrm) }
    }

    // CR 508.1c, 506.4: asked only as attackers are declared: with the artifact gone it goes on attacking
    @Test
    fun theSeawyrmGoesOnAttackingWithoutTheArtifact() = scenario {
        alice.battlefield(seawyrm, trinket)
        bob.battlefield("Mountain")
        bob.hand(shatter)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(seawyrm)
        alice.passes()
        bob.casts(shatter, target = trinket)
        resolveAll()
        fightOut()
        expect {
            alice.graveyard.names shouldBe listOf(trinket)
            bob.life shouldBe 16
        }
    }

    // ---- Vaelish Prowler (Jhessian Infiltrator)

    // CR 509.1b
    @Test
    fun theProwlerCantBeBlockedTheBearCan() = scenario {
        alice.battlefield(prowler, bear)
        bob.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(prowler, bear)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ox to prowler) }
        bob.blocks(ox to bear)
        fightOut()
        expect { bob.life shouldBe 18 }
    }
}
