package arcanum.engine.sets.jou

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.CastScreen
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** JOU chunk 04: bestowed creatures that restrict or force the enchanted one, Heavenlent, costs by the creatures targeted, and extra turns for counters. */
class JouChunk04BestowDoubleEquipHeroicScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun bestowable(name: String, cost: String, type: String, pt: String, bestow: String, text: String) =
        Cards.invent(name, cost, "Enchantment Creature — $type", "Bestow $bestow (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)\n$text", pt)
    private val pugilist = bestowable("Eyeless Pugilist", "{1}{W}", "Human Warrior", "3/2", "{4}{W}",
        "This creature can't attack alone.\nEnchanted creature gets +3/+2 and can't attack alone.")
    private val quillspine = bestowable("Quillspine", "{2}{G}", "Beast", "4/1", "{4}{G}",
        "This creature blocks each combat if able.\nEnchanted creature gets +4/+1 and blocks each combat if able.")
    private val nautiloid = bestowable("Glassy Nautiloid", "{2}{U}", "Nautilus", "4/4", "{3}{U}{U}",
        "When this permanent becomes the target of a spell or ability, sacrifice it.\nEnchanted creature gets +4/+4 and has \"When this creature becomes the target of a spell or ability, sacrifice it.\"")
    private val scarhorn = bestowable("Knotted Scarhorn", "{B}", "Minotaur", "2/1", "{3}{B}", "This creature can't block.\nEnchanted creature gets +2/+1 and can't block.")
    private val siren = bestowable("Lulling Siren", "{U}", "Siren", "1/1", "{5}{U}{U}", "Flying\nYou control enchanted creature.\nEnchanted creature gets +1/+1 and has flying.")
    private val warhound = bestowable("Phobos's Warhound", "{1}{R}", "Dog", "2/2", "{2}{R}",
        "This creature attacks each combat if able.\nEnchanted creature gets +2/+2 and attacks each combat if able.")
    private val fellowship = Cards.invent("Fellowship of Champions", "{1}{G}", "Instant",
        "Strive — This spell costs {1}{G} more to cast for each target beyond the first.\nChoose any number of target creatures. Double the number of +1/+1 counters on each of them.")
    private val edict = Cards.invent("Edict of the Warring Twins", "{3}{R}{R}", "Enchantment",
        "Flash\nIf a source would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.")
    private val heavenlent = Cards.invent("Heavenlent", "{1}{W}{W}", "Legendary Artifact — Equipment", """
        Equipped creature gets +3/+3.
        Whenever equipped creature blocks or becomes blocked by one or more creatures, you may exile one of those creatures.
        Your opponents can't cast spells with the same name as a card exiled with Heavenlent.
        Equip {3}
    """)
    private val thaumaturge = Cards.invent("Warfield Thaumaturge", "{1}{U}", "Creature — Human Wizard", """
        Each instant and sorcery spell you cast costs {1} less to cast for each creature it targets.
        Heroic — Whenever you cast a spell that targets this creature, this creature gains hexproof until end of turn.
    """, "2/1")
    private val sage = Cards.invent("Sage of Epochs", "{1}{U}", "Creature — Human Wizard", """
        Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on it.
        Remove all +1/+1 counters from this creature: For each five counters removed this way, take an extra turn after this one.
    """, "1/1")
    private val hoplite = Cards.invent("Gorecrazed Hoplite", "{1}{B}", "Creature — Human Soldier", """
        Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on it.
        Whenever a +1/+1 counter is put on this creature, remove a +1/+1 counter from target creature an opponent controls.
    """, "2/1")
    private val watchman = Cards.invent("Jou4 Watchman", "{1}{W}", "Creature — Human Soldier", "This creature can block an additional creature each combat.", "1/4")

    /** [player] casts [name] for its bestow cost on [on] (CR 702.103a) and it resolves. */
    private fun Scenario.bestows(name: String, on: String, player: ScenarioPlayer = alice) {
        player.casts(name, way = alternativeOf(name, Keyword.Bestow.Kind), target = on)
        resolveAll()
    }
    private fun Scenario.attacksOf(vararg by: Pair<String, ScenarioPlayer>) = Input.DeclareAttackers(alice.id, by.map { (name, at) -> Attack(card(name), TargetRef.Player(at.id)) })

    // ---- Bestow

    // CR 506.5, 508.1c: the enchanted creature can't attack alone; another attacker, whichever player it attacks, is company enough
    @Test
    fun theEnchantedCreatureNeedsCompany() = scenario(players = 3) {
        alice.battlefield(Plain.bear, Plain.ogre, *Array(5) { "Plains" })
        alice.hand(pugilist)
        bestows(pugilist, on = Plain.bear)
        expect {
            Plain.bear.power shouldBe 5
            Plain.bear.toughness shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { perform(attacksOf(Plain.bear to bob)) }
        perform(attacksOf(Plain.bear to bob, Plain.ogre to carol))
        expect { Plain.bear.tapped shouldBe true }
    }

    // CR 702.103f, 508.1c: its creature gone, it is a creature that can't attack alone itself
    @Test
    fun unattachedItIsACreatureAgain() = scenario {
        alice.battlefield(Plain.elf, *Array(5) { "Plains" }, "Swamp")
        alice.hand(pugilist, Plain.doom)
        players.forEach { it.library("Island", "Island", "Island") }
        bestows(pugilist, on = Plain.elf)
        expect { (CardType.Creature in pugilist.types) shouldBe false }
        alice.casts(Plain.doom, target = Plain.elf)
        resolveAll()
        expect {
            alice.graveyard has Plain.elf
            (CardType.Creature in pugilist.types) shouldBe true
            pugilist.power shouldBe 3
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        assertFailsWith<IllegalArgumentException> { alice.attacks(pugilist) }
    }

    // CR 509.1c: as a creature it has to block, not to attack; a creature it can't block asks nothing of it
    @Test
    fun itHasToBlock() {
        scenario {
            alice.battlefield(Plain.giant)
            bob.battlefield(quillspine)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(Plain.giant)
            advanceTo(TurnStep.DeclareBlockers)
            assertFailsWith<IllegalArgumentException> { bob.blocks() }
            bob.blocks(quillspine to Plain.giant)
            advanceTo(TurnStep.EndOfCombat)
            expect { bob.graveyard has quillspine }
        }
        scenario {
            alice.battlefield(Plain.flyer)
            bob.battlefield(quillspine)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(Plain.flyer)
            advanceTo(TurnStep.EndOfCombat)
            expect { bob.life shouldBe 18 }
        }
    }

    // CR 509.1a, 509.1c, 702.103b: on an opponent's creature; it has to block when that opponent is attacked, not when another one is
    @Test
    fun anOpponentsEnchantedCreatureHasToBlock() {
        for (attacked in listOf(1, 2)) scenario(players = 3) {
            alice.battlefield(Plain.ogre, *Array(5) { "Forest" })
            bob.battlefield(Plain.bear)
            carol.battlefield(Plain.elf)
            alice.hand(quillspine)
            bestows(quillspine, on = Plain.bear)
            expect { Plain.bear.power shouldBe 6 }
            advanceTo(TurnStep.DeclareAttackers)
            perform(attacksOf(Plain.ogre to players[attacked]))
            advanceTo(TurnStep.DeclareBlockers)
            if (attacked == 1) {
                assertFailsWith<IllegalArgumentException> { bob.blocks() }
                bob.blocks(Plain.bear to Plain.ogre)
            } else carol.blocks()
            advanceTo(TurnStep.EndOfCombat)
            expect { players[attacked].life shouldBe if (attacked == 1) 20 else 17 }
        }
    }

    // CR 603.2, 115.1, 702.103f: targeted, the enchanted creature is sacrificed by its controller; the Nautiloid, not a target, stays as a creature until it is one
    @Test
    fun theEnchantedCreatureIsSacrificedOnceTargeted() = scenario {
        alice.battlefield(Plain.bear, *Array(5) { "Island" }, "Forest", "Forest")
        alice.hand(nautiloid, Plain.pump, Plain.growth)
        bestows(nautiloid, on = Plain.bear)
        expect {
            alice.battlefield has Plain.bear
            Plain.bear.power shouldBe 6
        }
        alice.casts(Plain.pump, target = Plain.bear)
        resolveAll()
        expect {
            alice.graveyard has Plain.bear
            alice.battlefield has nautiloid
            nautiloid.power shouldBe 4
        }
        alice.casts(Plain.growth, target = nautiloid)
        resolveAll()
        expect { alice.graveyard has nautiloid }
    }

    // CR 509.1b: on an opponent's creature
    @Test
    fun anOpponentsEnchantedCreatureCantBlock() = scenario {
        alice.battlefield(Plain.elf, *Array(4) { "Swamp" })
        bob.battlefield(Plain.bear)
        alice.hand(scarhorn)
        bestows(scarhorn, on = Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.elf)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            Plain.bear.power shouldBe 4
            bob.life shouldBe 19
        }
    }

    // CR 613.1b, 702.103f, 611.3a: the creature is yours while the Siren is attached to it, and goes back when the Siren leaves
    @Test
    fun theEnchantedCreatureIsYoursWhileItLasts() = scenario(players = 3) {
        val unravel = Cards.invent("Jou4 Unravel", "{W}", "Instant", "Destroy target enchantment.")
        alice.battlefield(*Array(7) { "Island" })
        bob.battlefield(Plain.ogre)
        carol.battlefield("Plains")
        carol.hand(unravel)
        alice.hand(siren)
        bestows(siren, on = Plain.ogre)
        expect {
            alice.battlefield has Plain.ogre
            Plain.ogre.power shouldBe 4
            Plain.ogre hasKeyword Keyword.Flying
        }
        alice.passes()
        bob.passes()
        carol.casts(unravel, target = siren)
        resolveAll()
        expect {
            alice.graveyard has siren
            bob.battlefield has Plain.ogre
            Plain.ogre.power shouldBe 3
        }
    }

    // CR 508.1d: on an opponent's creature: it has to attack on that player's turn, whomever it attacks
    @Test
    fun anOpponentsEnchantedCreatureHasToAttack() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        bob.battlefield(Plain.bear)
        alice.hand(warhound)
        players.forEach { it.library("Island", "Island") }
        bestows(warhound, on = Plain.bear)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        assertFailsWith<IllegalArgumentException> { bob.attacks() }
        bob.attacks(Plain.bear, defender = "carol")
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 16 }
    }

    // ---- Doubling

    // CR 601.2f, 701.10e: {3}{G}{G}{G} for three targets, whoever controls them: 1, 3 and no counters become 2, 6 and none
    @Test
    fun eachOfThemGetsAsManyAsItHas() = scenario {
        alice.battlefield(Plain.bear, counters = listOf(p1p1 to 1))
        alice.battlefield(Plain.elf, *Array(7) { "Forest" })
        bob.battlefield(Plain.ogre, counters = listOf(p1p1 to 3))
        alice.hand(fellowship)
        alice.casts(fellowship, targets = listOf(Plain.bear, Plain.ogre, Plain.elf))
        assertEquals(6, tappedOf(alice))
        resolveAll()
        expect {
            Plain.bear.counters(p1p1) shouldBe 2
            Plain.ogre.counters(p1p1) shouldBe 6
            Plain.elf.counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2b, 608.2h: one target gone, the other is still doubled, with the counters it has then; CR 115.6: none chosen, for {1}{G}
    @Test
    fun theTargetsLeftAreDoubled() = scenario {
        alice.battlefield(Plain.bear, counters = listOf(p1p1 to 2))
        alice.battlefield(Plain.elf, *Array(7) { "Forest" }, "Swamp")
        alice.hand(fellowship, fellowship, Plain.doom, Plain.growth)
        castsAtNothing(alice, fellowship)
        assertEquals(2, tappedOf(alice))
        resolveAll()
        alice.casts(fellowship, targets = listOf(Plain.bear, Plain.elf))
        alice.casts(Plain.growth, target = Plain.bear)
        alice.casts(Plain.doom, target = Plain.elf)
        resolveAll()
        expect {
            alice.graveyard has Plain.elf
            Plain.bear.counters(p1p1) shouldBe 6
        }
    }

    // CR 614.1a, 616.1, 616.1f: anybody's damage to anything, doubled by each of two
    @Test
    fun allDamageIsDoubledByEach() {
        for ((edicts, dealt) in listOf(1 to 2, 2 to 4)) scenario(players = 3) {
            alice.battlefield(*Array(edicts) { edict })
            bob.battlefield("Mountain", "Mountain")
            carol.battlefield(Plain.giant)
            bob.hand(Plain.bolt, Plain.bolt)
            turn(number = 2, active = bob)
            bob.casts(Plain.bolt, target = "alice")
            playOut()
            bob.casts(Plain.bolt, target = Plain.giant)
            playOut()
            expect {
                alice.life shouldBe 20 - dealt
                Plain.giant.view.obj?.damage shouldBe dealt
            }
        }
    }

    // ---- Heavenlent

    /** The creatures Heavenlent's trigger offers, each by name, sorted. */
    private fun Scenario.offered() = decision<Decision.ChooseObjects>().also { assertEquals(0 to 1, it.min to it.max) }.options.map { nameOf(state.objOrThrow(it))!! }.sorted()

    // CR 509.3e, 608.2d, 115.10a: one trigger for two blockers; one of the two, not a target, is exiled, and the other fights on
    @Test
    fun oneOfTheBlockersIsExiled() = scenario {
        val warded = Cards.invent("Jou4 Warded Wall", "{1}{W}", "Creature — Wall", "Defender, hexproof", "0/4")
        alice.battlefield(Plain.bear, heavenlent)
        attach(heavenlent, Plain.bear)
        bob.battlefield(warded, Plain.elf, Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(warded to Plain.bear, Plain.elf to Plain.bear)
        assertEquals(1, state.stack.size)
        resolve()
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        assertEquals(listOf(warded, Plain.elf).sorted(), offered())
        alice.chooses(warded)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            warded.zone shouldBe Zone.Exile
            bob.graveyard has Plain.elf
            bob.life shouldBe 20
        }
    }

    // CR 509.3a, 509.1a: blocking two attackers triggers it once too, whichever is chosen; none need be. "You" is the Equipment's controller (CR 301.5d)
    @Test
    fun blockingTwoAttackersTriggersItOnce() {
        for (exiled in listOf(Plain.ogre, null)) scenario(players = 3) {
            alice.battlefield(Plain.ogre, Plain.bear)
            bob.battlefield(watchman)
            carol.battlefield(heavenlent)
            attach(heavenlent, watchman)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(Plain.ogre, Plain.bear)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(watchman to Plain.ogre, watchman to Plain.bear)
            assertEquals(1, state.stack.size)
            resolve()
            assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
            assertEquals(listOf(Plain.ogre, Plain.bear).sorted(), offered())
            if (exiled == null) carol.chooses() else carol.chooses(exiled)
            expect {
                Plain.ogre.zone shouldBe if (exiled == null) Zone.Battlefield else Zone.Exile
                Plain.bear.zone shouldBe Zone.Battlefield
            }
        }
    }

    // CR 607.2a, 101.2, 201.2a: no opponent can cast a spell with the name of any card exiled with it; its controller can, and all can once it has left (CR 400.7)
    @Test
    fun theNamesOfTheExiledCardsAreBarred() {
        for (gone in listOf(false, true)) scenario(players = 3) {
            val shatter = Cards.invent("Jou4 Shatter", "{R}", "Instant", "Destroy target artifact.")
            alice.battlefield(Plain.giant, heavenlent, "Forest", "Forest", "Mountain")
            attach(heavenlent, Plain.giant)
            alice.hand(Plain.bear, shatter)
            bob.battlefield(Plain.bear, "Forest", "Forest")
            bob.hand(Plain.bear, Plain.elf)
            carol.battlefield(Plain.elf, "Forest", "Forest")
            carol.hand(Plain.bear, Plain.elf)
            players.forEach { it.library("Island", "Island", "Island", "Island", "Island") }
            fun exiles(name: String, of: ScenarioPlayer) {
                perform(attacksOf(Plain.giant to of))
                advanceTo(TurnStep.DeclareBlockers)
                of.blocks(name to Plain.giant)
                resolve()
                alice.chooses(name)
            }
            advanceTo(TurnStep.DeclareAttackers)
            exiles(Plain.bear, bob)
            advanceTo(TurnStep.PostcombatMain)
            assertEquals(setOf<String?>(Plain.bear, shatter), castable(alice).toSet())
            advanceTo(TurnStep.PrecombatMain, turn = 2)
            assertEquals(listOf<String?>(Plain.elf), castable(bob))
            advanceTo(TurnStep.PrecombatMain, turn = 3)
            assertEquals(listOf<String?>(Plain.elf), castable(carol))
            advanceTo(TurnStep.DeclareAttackers, turn = 4)
            exiles(Plain.elf, carol)
            advanceTo(TurnStep.PostcombatMain)
            if (gone) {
                alice.casts(shatter, target = heavenlent)
                resolveAll()
            }
            advanceTo(TurnStep.PrecombatMain, turn = 5)
            assertEquals(if (gone) setOf<String?>(Plain.bear, Plain.elf) else emptySet(), castable(bob).toSet())
        }
    }

    // ---- Costs by the creatures targeted

    private val twinVigor = Cards.invent("Jou4 Twin Vigor", "{2}{W}", "Instant", "Up to two target creatures each get +1/+1 until end of turn.")
    private val splitBolt = Cards.invent("Jou4 Split Bolt", "{2}{R}", "Sorcery", "Jou4 Split Bolt deals 1 damage to target creature and 1 damage to target player.")
    private val wingedMight = Cards.invent("Jou4 Winged Might", "{3}{W}", "Instant", "Target creature gains flying until end of turn. Target creature gets +2/+0 until end of turn.")
    private val xBurst = Cards.invent("Jou4 Burst", "{X}{2}{R}", "Sorcery", "Jou4 Burst deals X damage to target creature.")

    /** The lands [spell] taps cast at [targets] from seven of [land], with [thaumaturges]. */
    private fun costOf(spell: String, land: String, vararg targets: String, thaumaturges: Int = 1): Int {
        var cost = -1
        scenario {
            alice.battlefield(*Array(thaumaturges) { thaumaturge }, Plain.bear, *Array(7) { land })
            bob.battlefield(Plain.ogre)
            alice.hand(spell)
            alice.casts(spell, targets = targets.toList())
            assertEquals(null, pending)
            cost = tappedOf(alice)
        }
        return cost
    }

    // CR 601.2c, 601.2f, 118.7a: {1} for each creature it targets, whoever controls it; not for a player; generic mana only
    @Test
    fun eachCreatureTargetedTakesOneOff() {
        assertEquals(1, costOf(twinVigor, "Plains", Plain.bear, Plain.ogre))
        assertEquals(2, costOf(twinVigor, "Plains", Plain.bear))
        assertEquals(2, costOf(splitBolt, "Mountain", Plain.ogre, "bob"))
        assertEquals(1, costOf(Plain.growth, "Forest", Plain.bear))
        // two of them: {1} each for each creature
        assertEquals(1, costOf(twinVigor, "Plains", Plain.bear, thaumaturges = 2))
        // strive's increase first: {3}{G}{G}{G} less {3}
        assertEquals(3, costOf(fellowship, "Forest", Plain.bear, Plain.ogre, thaumaturge))
    }

    // CR 115.3: a creature chosen for both of its "target"s is one creature
    @Test
    fun aCreatureTargetedTwiceCountsOnce() {
        assertEquals(3, costOf(wingedMight, "Plains", Plain.bear, Plain.bear))
        assertEquals(2, costOf(wingedMight, "Plains", Plain.bear, Plain.ogre))
    }

    // CR 109.2: only instants and sorceries, only yours, and only creatures on the battlefield: not a creature spell or card, nor a permanent spell
    @Test
    fun otherSpellsAndTargetsCostAsPrinted() {
        val halo = Cards.invent("Jou4 Halo", "{1}{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
        val recall = Cards.invent("Jou4 Recall", "{1}{B}", "Sorcery", "Return target creature card from your graveyard to your hand.")
        val deny = Cards.invent("Jou4 Deny", "{1}{U}", "Instant", "Counter target creature spell.")
        assertEquals(2, costOf(halo, "Plains", Plain.bear))
        scenario {
            alice.battlefield(thaumaturge, "Swamp", "Swamp", "Island", "Island", "Forest", "Forest")
            alice.graveyard(Plain.elf)
            alice.hand(recall, deny, Plain.bear)
            alice.casts(recall, target = Plain.elf)
            assertEquals(2, tappedOf(alice))
            resolveAll()
            alice.casts(Plain.bear)
            alice.casts(deny, target = Plain.bear)
            assertEquals(6, tappedOf(alice))
        }
        scenario(players = 3) {
            alice.battlefield(thaumaturge)
            carol.battlefield("Plains", "Plains", "Plains", "Plains", Plain.bear)
            carol.hand(twinVigor)
            turn(number = 3, active = carol)
            carol.casts(twinVigor, targets = listOf(Plain.bear, thaumaturge))
            assertEquals(3, tappedOf(carol))
        }
    }

    // CR 603.2, 702.11b: its heroic too, and then opponents can't target it
    @Test
    fun heroicMakesItHexproof() = scenario {
        alice.battlefield(thaumaturge, "Forest")
        alice.hand(Plain.pump)
        alice.casts(Plain.pump, target = thaumaturge)
        assertEquals(2, state.stack.size)
        resolveAll()
        expect { thaumaturge hasKeyword Keyword.Hexproof }
    }

    // CR 601.2f, 107.3a: what is castable before the target is chosen, and how big X may get: one creature targeted takes {1} off, however many there are
    @Test
    fun aHandsSpellsWithTheReductionStillToCome() {
        for ((lands, able) in listOf(1 to setOf(twinVigor), 2 to setOf(twinVigor, xBurst), 0 to emptySet())) scenario {
            alice.battlefield(thaumaturge, Plain.bear, *Array(lands) { Cards.invent("Jou4 Plateau", null, "Land — Mountain Plains", "({T}: Add {R} or {W}.)") })
            bob.battlefield(Plain.ogre, Plain.elf, Plain.giant)
            alice.hand(twinVigor, xBurst, wingedMight)
            assertEquals(if (lands == 2) able + wingedMight else able, castable().toSet())
        }
        scenario {
            alice.battlefield(thaumaturge, Plain.bear, "Mountain", "Mountain", "Mountain")
            bob.battlefield(Plain.ogre, Plain.elf, Plain.giant)
            alice.hand(xBurst)
            perform(Input.Cast(alice.id, card(xBurst)))
            decision<Decision.Announce>()
            assertEquals(listOf(true, true, false, false), (0..3).map { CastScreen.announcedMayPay(state, it) })
        }
        // any number of targets: as many as there are creatures
        scenario {
            alice.battlefield(thaumaturge, Plain.bear, Plain.elf, "Forest", "Forest", "Forest")
            alice.hand(fellowship)
            assertEquals(listOf<String?>(fellowship), castable())
            alice.casts(fellowship, targets = listOf(thaumaturge, Plain.bear, Plain.elf))
            assertEquals(3, tappedOf(alice))
        }
    }

    // ---- Heroic and counters

    // CR 500.7, 602.2b, 113.7a: a turn for each five removed as the cost, right after this one, before the next player's; counters it gets later don't count
    @Test
    fun aTurnForEachFiveCountersRemoved() {
        for ((counters, turns) in listOf(10 to 2, 9 to 1, 4 to 0)) scenario(players = 3) {
            alice.battlefield(sage, counters = listOf(p1p1 to counters))
            alice.battlefield("Forest")
            alice.hand(Plain.growth)
            players.forEach { it.library("Island", "Island", "Island", "Island") }
            alice.activates(sage)
            expect { sage.counters(p1p1) shouldBe 0 }
            // in response: heroic's counter and the spell's own
            alice.casts(Plain.growth, target = sage)
            resolveAll()
            expect { sage.counters(p1p1) shouldBe 2 }
            assertEquals(List(turns) { alice.id }, state.turn.extraTurns)
            advanceTo(TurnStep.Upkeep, turn = 2 + turns)
            assertEquals(bob.id, state.turn.active)
        }
    }

    // CR 113.7a, 500.7: activated on an opponent's turn, the extra turn follows that one, though the Sage is gone
    @Test
    fun onAnotherPlayersTurnWithTheSageGone() = scenario(players = 3) {
        alice.battlefield(sage, counters = listOf(p1p1 to 5))
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        players.forEach { it.library("Island", "Island", "Island", "Island") }
        turn(number = 2, active = bob, priority = alice)
        alice.activates(sage)
        alice.passes()
        if (state.priority.holder == carol.id) carol.passes()
        bob.casts(Plain.doom, target = sage)
        resolveAll()
        expect { alice.graveyard has sage }
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(alice.id, state.turn.active)
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(carol.id, state.turn.active)
    }

    // CR 122.6, 603.2: heroic's counter and the spell's: one trigger each, none for the counters it removes
    @Test
    fun eachCounterPutOnItRemovesOne() = scenario {
        alice.battlefield(hoplite, "Forest")
        bob.battlefield(Plain.ogre, counters = listOf(p1p1 to 3))
        alice.hand(Plain.growth)
        alice.casts(Plain.growth, target = hoplite)
        playOut(Plain.ogre)
        expect {
            hoplite.counters(p1p1) shouldBe 2
            Plain.ogre.counters(p1p1) shouldBe 1
        }
    }
}
