package arcanum.engine.sets.ala

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.bng.pairsOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ths.fightOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * ALA chunk 04 in play: the invented names carry the oracle text of Agony Warp, Ajani Vengeant, Blister Beetle, Bloodthorn Taunter, Glaze Fiend,
 * Godtoucher, Gustrider Exuberant, Infest, Manaplasm, Sarkhan Vol, Shore Snapper, Spearbreaker Behemoth, Titanic Ultimatum, Topan Ascetic, Tortoise
 * Formation and Welkin Guide.
 */
class AlaChunk04ApplyScenariosTest {
    private val withering = Cards.invent("Twofold Withering", "{U}{B}", "Instant", """
        Target creature gets -3/-0 until end of turn.
        Target creature gets -0/-3 until end of turn.
    """)
    private val verdict = Cards.invent("Ajani of the Red Verdict", "{2}{R}{W}", "Legendary Planeswalker — Ajani", """
        [+1]: Target permanent doesn't untap during its controller's next untap step.
        [−2]: Ajani of the Red Verdict deals 3 damage to any target and you gain 3 life.
        [−7]: Destroy all lands target player controls.
    """, loyalty = "3")
    private val beetle = Cards.invent("Sorepox Beetle", "{1}{B}", "Creature — Insect", "When this creature enters, target creature gets -1/-1 until end of turn.", "1/1")
    private val goader = Cards.invent("Briarpit Goader", "{1}{R}", "Creature — Human Scout", """
        Haste
        {T}: Target creature with power 5 or greater gains haste until end of turn.
    """, "1/1")
    private val fiend = Cards.invent("Etherglass Fiend", "{1}{B}", "Artifact Creature — Illusion", """
        Flying
        Whenever another artifact you control enters, this creature gets +2/+2 until end of turn.
    """, "0/1")
    private val handmaiden = Cards.invent("Titan's Handmaiden", "{3}{G}", "Creature — Elf Cleric",
        "{1}{W}, {T}: Prevent all damage that would be dealt to target creature with power 5 or greater this turn.", "2/2")
    private val reveler = Cards.invent("Zephyrdrunk Reveler", "{2}{W}", "Creature — Human Wizard", """
        Flying
        Sacrifice this creature: Creatures you control with power 5 or greater gain flying until end of turn.
    """, "1/2")
    private val blightmist = Cards.invent("Creeping Blightmist", "{1}{B}{B}", "Sorcery", "All creatures get -2/-2 until end of turn.")
    private val ooze = Cards.invent("Spellglut Ooze", "{2}{G}", "Creature — Ooze",
        "Whenever you cast a spell, this creature gets +X/+X until end of turn, where X is that spell's mana value.", "1/1")
    private val behemoth = Cards.invent("Lanceproof Behemoth", "{5}{G}{G}", "Creature — Beast", """
        Indestructible
        {1}: Target creature with power 5 or greater gains indestructible until end of turn.
    """, "5/5")
    private val ultimatum = Cards.invent("Colossal Ultimatum", "{R}{R}{G}{G}{G}{W}{W}", "Sorcery",
        "Until end of turn, creatures you control get +5/+5 and gain first strike, trample, and lifelink.")
    private val sarkhan = Cards.invent("Sarkhan of the Wild Hunt", "{2}{R}{G}", "Legendary Planeswalker — Sarkhan", """
        [+1]: Creatures you control get +1/+1 and gain haste until end of turn.
        [−2]: Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.
        [−6]: Create five 4/4 red Dragon creature tokens with flying.
    """, loyalty = "4")
    private val nipper = Cards.invent("Tidepool Nipper", "{2}{B}", "Creature — Beast",
        "{U}: This creature gains islandwalk until end of turn. (It can't be blocked as long as defending player controls an Island.)", "2/2")
    private val contemplative = Cards.invent("Hilltop Contemplative", "{2}{G}", "Creature — Human Monk",
        "Tap an untapped creature you control: This creature gets +1/+1 until end of turn.", "2/2")
    private val formation = Cards.invent("Closed Shell Formation", "{3}{U}", "Instant",
        "Creatures you control gain shroud until end of turn. (They can't be the targets of spells or abilities.)")
    private val shepherd = Cards.invent("Skylane Shepherd", "{4}{W}", "Creature — Bird Cleric", """
        Flying
        When this creature enters, target creature gets +2/+2 and gains flying until end of turn.
    """, "2/2")

    private val bear = Cards.invent("Ala04 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Ala04 Ox", "{1}{W}", "Creature — Ox", "", "1/4")
    private val ogre = Cards.invent("Ala04 Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val giant = Cards.invent("Ala04 Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val wurm = Cards.invent("Ala04 Wurm", "{5}{G}", "Creature — Wurm", "", "8/4")
    private val trinket = Cards.invent("Ala04 Trinket", "{1}", "Artifact", "")
    private val vigor = Cards.invent("Ala04 Vigor", "{G}", "Instant", "Target creature gets +1/+1 until end of turn.")
    private val weaken = Cards.invent("Ala04 Weaken", "{B}", "Instant", "Target creature gets -1/-1 until end of turn.")
    private val hex = Cards.invent("Ala04 Hex", "{B}", "Instant", "Destroy target creature.")
    private val theft = Cards.invent("Ala04 Theft", "{U}", "Instant", "Gain control of target creature.")
    private val scorch = Cards.invent("Ala04 Scorch", "{R}", "Instant", "Ala04 Scorch deals 5 damage to any target.")
    private val flare = Cards.invent("Ala04 Flare", "{X}{R}", "Instant", "Ala04 Flare deals X damage to any target.")
    private val denial = Cards.invent("Ala04 Denial", "{U}", "Instant", "Counter target spell.")

    private val loyaltyCounter = CounterKind.Loyalty

    /** The others pass until [player] has priority. */
    private fun Scenario.untilPriority(player: ScenarioPlayer) {
        while (state.priority.holder != player.id) passPriority()
    }

    private fun Scenario.libraries() = players.forEach { it.library("Plains", "Plains", "Plains", "Plains") }

    /** What the open target decision offers. */
    private fun Scenario.offered() = decision<Decision.Targets>().options.toSet()

    // ---- Twofold Withering (Agony Warp)

    // CR 601.2c, 115.3: two creatures, or the same one for both
    @Test
    fun witheringTakesTwoCreaturesOrOneTwice() {
        scenario {
            alice.battlefield("Island", "Swamp")
            alice.hand(withering)
            bob.battlefield(ogre, giant)
            alice.casts(withering, targets = listOf(ogre, giant))
            resolveAll()
            expect {
                listOf(ogre.power, ogre.toughness) shouldBe listOf(1, 4)
                listOf(giant.power, giant.toughness) shouldBe listOf(5, 2)
            }
        }
        scenario {
            alice.battlefield("Island", "Swamp")
            alice.hand(withering)
            bob.battlefield(ogre, giant)
            alice.casts(withering, targets = listOf(giant, giant))
            resolveAll()
            expect {
                listOf(ogre.power, ogre.toughness) shouldBe listOf(4, 4)
                listOf(giant.power, giant.toughness) shouldBe listOf(2, 2)
            }
        }
    }

    // CR 608.2b: one target gone, the other is still affected
    @Test
    fun witheringStillWeakensTheTargetThatIsLeft() = scenario {
        alice.battlefield("Island", "Swamp")
        alice.hand(withering)
        bob.battlefield(ogre, giant, "Swamp")
        bob.hand(hex)
        alice.casts(withering, targets = listOf(ogre, giant))
        alice.passes()
        bob.casts(hex, target = ogre)
        resolveAll()
        expect {
            bob.graveyard has ogre
            listOf(giant.power, giant.toughness) shouldBe listOf(5, 2)
        }
    }

    // ---- Ajani of the Red Verdict (Ajani Vengeant)

    // CR 502.3, 606.4: Carol's land stays tapped in her next untap step only; Bob's untap step before it uses nothing up
    @Test
    fun ajaniKeepsALandTappedThroughItsControllersNextUntap() = scenario(players = 3) {
        alice.battlefield(verdict, counters = listOf(loyaltyCounter to 3))
        bob.battlefield("Swamp", tapped = true)
        carol.battlefield("Mountain", "Forest", tapped = true)
        libraries()
        alice.activates(verdict, 0, target = "Mountain")
        resolveAll()
        expect { verdict.counters(loyaltyCounter) shouldBe 4 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { "Swamp".tapped shouldBe false }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            "Mountain".tapped shouldBe true
            "Forest".tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect { "Mountain".tapped shouldBe false }
    }

    // CR 502.3, 611.2: its controller is whoever controls it as that untap step comes: Carol, who took the Ogre, not Bob
    @Test
    fun ajaniFollowsAPermanentToItsNewController() = scenario(players = 3) {
        alice.battlefield(verdict, counters = listOf(loyaltyCounter to 3))
        bob.battlefield(ogre, tapped = true)
        carol.battlefield("Island")
        carol.hand(theft)
        libraries()
        alice.activates(verdict, 0, target = ogre)
        resolveAll()
        untilPriority(carol)
        carol.casts(theft, target = ogre)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            ogre.controller shouldBe carol.id
            ogre.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect { ogre.tapped shouldBe false }
    }

    // CR 119.3, 608.2b: damage and life; with the only target gone neither happens
    @Test
    fun ajanisLifeComesOnlyWithALegalTarget() {
        scenario {
            alice.battlefield(verdict, counters = listOf(loyaltyCounter to 3))
            alice.activates(verdict, 1, target = "bob")
            resolveAll()
            expect {
                bob.life shouldBe 17
                alice.life shouldBe 23
                verdict.counters(loyaltyCounter) shouldBe 1
            }
        }
        scenario {
            alice.battlefield(verdict, counters = listOf(loyaltyCounter to 3))
            bob.battlefield(bear, "Swamp")
            bob.hand(hex)
            alice.activates(verdict, 1, target = bear)
            alice.passes()
            bob.casts(hex, target = bear)
            resolveAll()
            expect {
                bob.graveyard has bear
                alice.life shouldBe 20
            }
        }
    }

    // CR 701.8a, 704.5i: the lands Carol controls, nobody else's; the last loyalty counters are gone
    @Test
    fun ajaniDestroysTheLandsOfOnePlayer() = scenario(players = 3) {
        alice.battlefield(verdict, counters = listOf(loyaltyCounter to 7))
        alice.battlefield("Plains")
        bob.battlefield("Swamp")
        carol.battlefield("Mountain", "Forest", bear)
        alice.activates(verdict, 2, target = "carol")
        resolveAll()
        expect {
            carol.battlefield.names shouldBe listOf(bear)
            carol.graveyard.names.toSet() shouldBe setOf("Mountain", "Forest")
            alice.battlefield.names shouldBe listOf("Plains")
            alice.graveyard has verdict
            bob.battlefield has "Swamp"
        }
    }

    // ---- Sorepox Beetle (Blister Beetle)

    // CR 603.3d, 704.5f: "target creature" isn't optional: alone on the battlefield it has to target itself
    @Test
    fun beetleAloneKillsItself() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(beetle)
        alice.casts(beetle)
        playOut(beetle)
        expect { alice.graveyard has beetle }
    }

    // ---- Briarpit Goader (Bloodthorn Taunter)

    // CR 115.1, 702.10b: only creatures with power 5 or greater, anyone's; the Giant that came this turn can attack
    @Test
    fun goaderLetsABigNewcomerAttack() = scenario {
        alice.battlefield(goader, ogre)
        alice.battlefield(giant, sick = true)
        bob.battlefield(wurm, bear)
        alice.activates(goader)
        assertEquals(setOf(target(giant), target(wurm)), offered())
        targets(giant)
        resolveAll()
        expect { giant hasKeyword Keyword.Haste.kind }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 15 }
    }

    // CR 608.2b: with power 4 as the ability resolves the Giant is no legal target any more
    @Test
    fun goaderChecksThePowerAgainAsItResolves() = scenario {
        alice.battlefield(goader, giant)
        bob.battlefield("Swamp")
        bob.hand(weaken)
        alice.activates(goader, target = giant)
        alice.passes()
        bob.casts(weaken, target = giant)
        resolveAll()
        expect {
            giant.power shouldBe 4
            giant lacksKeyword Keyword.Haste.kind
        }
    }

    // ---- Etherglass Fiend (Glaze Fiend)

    // CR 603.2, 514.2: not its own entering and not Bob's artifact; each other artifact of Alice's adds +2/+2, until end of turn
    @Test
    fun fiendGrowsWithEachOtherArtifactOfItsController() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(fiend, trinket, trinket)
        bob.hand(trinket)
        libraries()
        alice.casts(fiend)
        resolveAll()
        expect { fiend.power shouldBe 0 }
        bob.castsWithoutCosts(trinket)
        resolveAll()
        expect {
            bob.battlefield has trinket
            fiend.power shouldBe 0
        }
        repeat(2) {
            alice.casts(trinket)
            resolveAll()
        }
        expect { listOf(fiend.power, fiend.toughness) shouldBe listOf(4, 5) }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { listOf(fiend.power, fiend.toughness) shouldBe listOf(0, 1) }
    }

    // ---- Titan's Handmaiden (Godtoucher)

    // CR 615.1a, 608.2b: the power counts as the ability resolves, not when the damage comes; the other Giant isn't protected, nor this one next turn
    @Test
    fun handmaidensProtectionLastsTheTurnWhateverThePower() = scenario {
        alice.battlefield(handmaiden, giant, wurm, "Plains", "Plains")
        bob.battlefield("Swamp", "Mountain", "Mountain")
        bob.hand(weaken, scorch, scorch, scorch)
        libraries()
        alice.activates(handmaiden, target = giant)
        resolveAll()
        alice.passes()
        bob.casts(weaken, target = giant)
        resolveAll()
        for (struck in listOf(giant, wurm)) {
            untilPriority(bob)
            bob.casts(scorch, target = struck)
            resolveAll()
        }
        expect {
            alice.battlefield has giant
            giant.view.obj?.damage shouldBe 0
            alice.graveyard has wurm
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(scorch, target = giant)
        resolveAll()
        expect { alice.graveyard has giant }
    }

    // ---- Zephyrdrunk Reveler (Gustrider Exuberant)

    // CR 611.2c: Alice's creatures with power 5 or greater as it resolves: the Giant keeps flying with power 4, the Ogre made 5/5 later doesn't get it
    @Test
    fun revelerGivesFlyingToWhatIsBigAsItResolves() = scenario {
        alice.battlefield(reveler, giant, ogre, "Swamp", "Forest")
        alice.hand(weaken, vigor)
        bob.battlefield(wurm)
        alice.activates(reveler)
        expect { alice.graveyard has reveler }
        resolveAll()
        alice.casts(weaken, target = giant)
        resolveAll()
        alice.casts(vigor, target = ogre)
        resolveAll()
        expect {
            giant.power shouldBe 4
            giant hasKeyword Keyword.Flying.kind
            ogre.power shouldBe 5
            ogre lacksKeyword Keyword.Flying.kind
            wurm lacksKeyword Keyword.Flying.kind
        }
    }

    // ---- Creeping Blightmist (Infest)

    // CR 611.2c, 704.5f: every player's creatures on the battlefield as it resolves, not one that comes later
    @Test
    fun blightmistShrinksEveryPlayersCreatures() = scenario(players = 3) {
        alice.battlefield(bear, "Swamp", "Swamp", "Swamp")
        alice.hand(blightmist)
        bob.battlefield(bear, ox)
        bob.hand(reveler)
        carol.battlefield(goader, giant)
        alice.casts(blightmist)
        resolveAll()
        bob.castsWithoutCosts(reveler)
        resolveAll()
        expect {
            alice.graveyard has bear
            bob.graveyard has bear
            carol.graveyard has goader
            listOf(ox.power, ox.toughness) shouldBe listOf(-1, 2)
            listOf(giant.power, giant.toughness) shouldBe listOf(3, 3)
            listOf(reveler.power, reveler.toughness) shouldBe listOf(1, 2)
        }
    }

    // ---- Spellglut Ooze (Manaplasm)

    // CR 202.3e, 603.2: X counts in the mana value of the spell on the Stack; the Ooze grows before that spell resolves; Bob's spells don't count
    @Test
    fun oozeGrowsByTheManaValueWithX() = scenario {
        alice.battlefield(ooze, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(flare)
        bob.battlefield(bear, "Mountain")
        bob.hand(scorch)
        alice.casts(flare, target = "bob", x = 3)
        expect { stack.size shouldBe 2 }
        allPass()
        expect {
            stack.size shouldBe 1
            listOf(ooze.power, ooze.toughness) shouldBe listOf(5, 5)
        }
        resolveAll()
        alice.passes()
        bob.casts(scorch, target = bear)
        resolveAll()
        expect {
            bob.life shouldBe 17
            ooze.power shouldBe 5
        }
    }

    // CR 608.2h: countered before the ability resolves, the spell's mana value is what it last was on the Stack, X included
    @Test
    fun oozeGrowsByASpellThatWasCountered() = scenario {
        alice.battlefield(ooze, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(flare)
        bob.battlefield("Island")
        bob.hand(denial)
        alice.casts(flare, target = "bob", x = 3)
        alice.passes()
        bob.casts(denial, target = flare)
        allPass()
        expect {
            alice.graveyard has flare
            stack.size shouldBe 1
        }
        resolveAll()
        expect {
            listOf(ooze.power, ooze.toughness) shouldBe listOf(5, 5)
            bob.life shouldBe 20
        }
    }

    // ---- Lanceproof Behemoth (Spearbreaker Behemoth)

    // CR 702.12b
    @Test
    fun behemothSavesABigCreature() = scenario {
        alice.battlefield(behemoth, giant, "Plains")
        bob.battlefield(wurm, bear, "Swamp")
        bob.hand(hex)
        alice.activates(behemoth)
        assertEquals(setOf(target(behemoth), target(giant), target(wurm)), offered())
        targets(giant)
        playOut()
        alice.passes()
        bob.casts(hex, target = giant)
        resolveAll()
        expect {
            bob.graveyard has hex
            alice.battlefield has giant
        }
    }

    // ---- Colossal Ultimatum (Titanic Ultimatum)

    // CR 702.7b, 702.19b, 702.15b: 7 damage first: 4 kills the blocking Wurm before it deals its 8, 3 tramples over, and Alice gains all 7
    @Test
    fun ultimatumsAttackerStrikesFirstTramplesAndGainsLife() = scenario {
        alice.battlefield(bear, "Mountain", "Mountain", "Forest", "Forest", "Forest", "Plains", "Plains")
        alice.hand(ultimatum)
        bob.battlefield(wurm)
        alice.casts(ultimatum)
        resolveAll()
        expect { listOf(bear.power, bear.toughness) shouldBe listOf(7, 7) }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wurm to bear)
        fightOut()
        expect {
            bob.graveyard has wurm
            alice.battlefield has bear
            bob.life shouldBe 17
            alice.life shouldBe 27
        }
    }

    // ---- Sarkhan of the Wild Hunt (Sarkhan Vol)

    // CR 611.2c, 702.10b: the creatures Alice controls as it resolves, one that came this turn too; not a later one
    @Test
    fun sarkhanGivesPowerAndHaste() = scenario {
        alice.battlefield(sarkhan, counters = listOf(loyaltyCounter to 4))
        alice.battlefield(bear, sick = true)
        alice.hand(ogre)
        bob.battlefield(ox)
        alice.activates(sarkhan, 0)
        resolveAll()
        alice.castsWithoutCosts(ogre)
        resolveAll()
        expect {
            sarkhan.counters(loyaltyCounter) shouldBe 5
            listOf(bear.power, bear.toughness) shouldBe listOf(3, 3)
            ogre.power shouldBe 4
            ogre lacksKeyword Keyword.Haste.kind
            ox.power shouldBe 1
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 613.1b, 702.10b, 514.2: Bob's tapped Giant untaps, attacks Carol for Alice and is Bob's again after the turn
    @Test
    fun sarkhanBorrowsACreature() = scenario(players = 3) {
        alice.battlefield(sarkhan, counters = listOf(loyaltyCounter to 4))
        bob.battlefield(giant, tapped = true)
        libraries()
        alice.activates(sarkhan, 1, target = giant)
        resolveAll()
        expect {
            sarkhan.counters(loyaltyCounter) shouldBe 2
            giant.controller shouldBe alice.id
            giant.tapped shouldBe false
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant, defender = "carol")
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 15 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { giant.controller shouldBe bob.id }
    }

    // CR 111.3, 704.5i
    @Test
    fun sarkhanMakesFiveDragons() = scenario {
        alice.battlefield(sarkhan, counters = listOf(loyaltyCounter to 6))
        alice.activates(sarkhan, 2)
        resolveAll()
        expect {
            alice.battlefield.names shouldBe List(5) { "Dragon Token" }
            alice.graveyard has sarkhan
            val dragon = card("Dragon Token")
            listOf(dragon.power, dragon.toughness) shouldBe listOf(4, 4)
            dragon.colors shouldBe listOf(Color.Red)
            dragon hasKeyword Keyword.Flying.kind
        }
    }

    // ---- Tidepool Nipper (Shore Snapper)

    // CR 702.14c: the defending player's Islands count, not those of Alice or of the player who isn't attacked
    @Test
    fun nipperPassesTheAttackedPlayersBlockersIfThatPlayerHasAnIsland() {
        for ((attacked, pairs) in listOf("carol" to setOf(ox to bear), "bob" to setOf(ox to bear, ox to nipper))) scenario(players = 3) {
            alice.battlefield(nipper, bear, "Island")
            bob.battlefield(ox)
            carol.battlefield(ox, "Island")
            alice.activates(nipper)
            resolveAll()
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(nipper, bear, defender = attacked)
            advanceTo(TurnStep.DeclareBlockers)
            assertEquals(pairs, pairsOf(if (attacked == "carol") carol else bob))
        }
    }

    // ---- Hilltop Contemplative (Topan Ascetic)

    // CR 302.6, 118.3: no {T} in the cost: it may tap itself and another creature that came this turn, each only once
    @Test
    fun contemplativeTapsNewcomersItselfIncluded() = scenario {
        alice.battlefield(contemplative, bear, sick = true)
        bob.battlefield(ox)
        alice.activates(contemplative, choosing = listOf(contemplative))
        resolveAll()
        alice.activates(contemplative, choosing = listOf(bear))
        resolveAll()
        expect {
            contemplative.tapped shouldBe true
            bear.tapped shouldBe true
            ox.tapped shouldBe false
            listOf(contemplative.power, contemplative.toughness) shouldBe listOf(4, 4)
        }
        assertFails { alice.activates(contemplative) }
    }

    // ---- Closed Shell Formation (Tortoise Formation)

    // CR 702.18a, 608.2b, 611.2c: Bob's spell loses its target; Alice herself can't target them either, only a creature that came later and Bob's
    @Test
    fun formationShieldsFromEveryPlayersSpells() = scenario {
        alice.battlefield(bear, ox, "Island", "Island", "Island", "Island", "Forest")
        alice.hand(formation, vigor, ogre)
        bob.battlefield(giant, "Swamp")
        bob.hand(hex)
        turn(number = 2, active = bob)
        bob.casts(hex, target = bear)
        bob.passes()
        alice.casts(formation)
        resolveAll()
        expect {
            bob.graveyard has hex
            alice.battlefield has bear
        }
        alice.castsWithoutCosts(ogre)
        resolveAll()
        untilPriority(alice)
        alice.casts(vigor)
        assertEquals(setOf(target(ogre), target(giant)), offered())
    }

    // ---- Skylane Shepherd (Welkin Guide)

    // CR 603.3d, 514.2: any creature, itself and Bob's too; until end of turn
    @Test
    fun shepherdLiftsACreatureForTheTurn() = scenario {
        alice.battlefield(bear, "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(shepherd)
        bob.battlefield(ogre)
        libraries()
        alice.casts(shepherd)
        resolveAll()
        assertEquals(setOf(target(shepherd), target(bear), target(ogre)), offered())
        targets(bear)
        resolveAll()
        expect {
            listOf(bear.power, bear.toughness) shouldBe listOf(4, 4)
            bear hasKeyword Keyword.Flying.kind
            shepherd.power shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            bear.power shouldBe 2
            bear lacksKeyword Keyword.Flying.kind
        }
    }
}
