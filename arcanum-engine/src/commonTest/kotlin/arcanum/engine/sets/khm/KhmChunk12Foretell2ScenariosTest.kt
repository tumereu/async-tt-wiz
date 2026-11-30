package arcanum.engine.sets.khm

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * KHM chunk 12: foretell, part 2 (CR 702.143): a card foretold for {2} in one turn is cast for its foretell cost on a later
 * turn, with each card's own text. Invented cards with the real cards' oracle text.
 */
class KhmChunk12Foretell2ScenariosTest {
    private val reminder = "(During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)"
    private val bear = Cards.invent("Khm12 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm12 Plain Ogre", "{2}{G}", "Creature — Ogre", "", "4/4")
    private val elf = Cards.invent("Khm12 Plain Elf", "{G}", "Creature — Elf Warrior", "", "1/1")
    private val whisper = Cards.invent("Khm12 Quiet Whisper", "{U}", "Instant", "You gain 1 life.")
    private val whisper2 = Cards.invent("Khm12 Second Whisper", "{U}", "Instant", "You gain 1 life.")
    private val grandWhisper = Cards.invent("Khm12 Grand Whisper", "{4}{U}", "Instant", "You gain 1 life.")
    private val jolt = Cards.invent("Khm12 Ember Jolt", "{R}", "Instant", "Khm12 Ember Jolt deals 2 damage to target creature.")
    private val lull = Cards.invent("Khm12 Lull", "{U}", "Instant", "Tap target creature.")
    private val slay = Cards.invent("Khm12 Quick Slay", "{B}", "Instant", "Destroy target creature.")

    private val dualStrike = Cards.invent("Twin Flare", "{R}{R}", "Instant", """
        When you next cast an instant or sorcery spell with mana value 4 or less this turn, copy that spell. You may choose new targets for the copy.
        Foretell {R} $reminder
    """)
    private val dwarvenReinforcements = Cards.invent("Axe Muster", "{3}{R}", "Sorcery", """
        Create two 2/1 red Dwarf Berserker creature tokens.
        Foretell {1}{R} $reminder
    """)
    private val godsHallGuardian = Cards.invent("Hall Sentinel", "{5}{W}", "Creature — Cat", """
        Vigilance
        Foretell {3}{W} $reminder
    """, "3/6")
    private val ironVerdict = Cards.invent("Steel Sentence", "{2}{W}", "Instant", """
        Steel Sentence deals 5 damage to target tapped creature.
        Foretell {W} $reminder
    """)
    private val jarl = Cards.invent("Jarl of the Fallen", "{3}{B}", "Creature — Zombie Cleric", """
        Flash
        When this creature enters, destroy target creature or planeswalker an opponent controls that was dealt damage this turn.
        Foretell {1}{B} $reminder
    """, "3/2")
    private val kayasOnslaught = Cards.invent("Dawnrider's Surge", "{2}{W}", "Instant", """
        Target creature gets +1/+1 and gains double strike until end of turn.
        Foretell {W} $reminder
    """)
    private val mammothGrowth = Cards.invent("Behemoth Swell", "{2}{G}", "Instant", """
        Target creature gets +4/+4 until end of turn.
        Foretell {G} $reminder
    """)
    private val ravenform = Cards.invent("Crowtide", "{2}{U}", "Sorcery", """
        Exile target artifact or creature. Its controller creates a 1/1 blue Bird creature token with flying.
        Foretell {U} $reminder
    """)
    private val returnUponTheTide = Cards.invent("Ebb Recall", "{4}{B}", "Sorcery", """
        Return target creature card from your graveyard to the battlefield. If it's an Elf, create two 1/1 green Elf Warrior creature tokens.
        Foretell {3}{B} $reminder
    """)
    private val riseOfTheDreadMarn = Cards.invent("Rise of the Dim Fen", "{2}{B}", "Instant", """
        Create X 2/2 black Zombie Berserker creature tokens, where X is the number of nontoken creatures that died this turn.
        Foretell {B} $reminder
    """)
    private val sarulfsPackmate = Cards.invent("Hollow Packmate", "{3}{G}", "Creature — Wolf", """
        When this creature enters, draw a card.
        Foretell {1}{G} $reminder
    """, "3/3")
    private val sawItComing = Cards.invent("Foreseen Denial", "{1}{U}{U}", "Instant", """
        Counter target spell.
        Foretell {1}{U} $reminder
    """)
    private val scornEffigy = Cards.invent("Mocking Effigy", "{3}", "Artifact Creature — Scarecrow", """
        Foretell {0} $reminder
    """, "2/3")
    private val shepherd = Cards.invent("Shepherd of the Stars", "{4}{W}{W}", "Creature — Angel Warrior", """
        Flying
        When this creature enters, return target permanent card with mana value 2 or less from your graveyard to the battlefield.
        Foretell {3}{W} $reminder
    """, "3/3")
    private val tergridsShadow = Cards.invent("Hollow Shade", "{3}{B}{B}", "Instant", """
        Each player sacrifices two creatures.
        Foretell {2}{B}{B} $reminder
    """)
    private val vengefulReaper = Cards.invent("Grudge Reaper", "{3}{B}", "Creature — Angel Cleric", """
        Flying, deathtouch, haste
        Foretell {1}{B} $reminder
    """, "2/3")
    private val warhornBlast = Cards.invent("Horn Surge", "{4}{W}", "Instant", """
        Creatures you control get +2/+1 until end of turn.
        Foretell {2}{W} $reminder
    """)

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }

    /** Foretells [card] on turn 1 with [lands] and waits for the controller's next turn ([turn]), CR 702.143a. */
    private fun Scenario.foretoldBy(player: ScenarioPlayer, card: String, vararg lands: String, turn: Int = 3) {
        libraries()
        player.takesSpecialAction(card, "foretell", paying = lands.toList())
        advanceTo(TurnStep.PrecombatMain, turn = turn)
    }

    // CR 603.7, 707.10: the next instant or sorcery with mana value 4 or less is copied, once
    @Test
    fun dualStrikeCopiesOnlyTheNextSmallSpell() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Island", "Island")
        alice.hand(dualStrike, whisper, whisper2)
        foretoldBy(alice, dualStrike, "Mountain", "Mountain")
        alice.casts(dualStrike)
        resolveAll()
        alice.casts(whisper)
        resolveAll()
        alice.casts(whisper2)
        resolveAll()
        expect { alice.life shouldBe 20 + 2 + 1 }
    }

    // CR 202.3: a spell with mana value 5 isn't copied, and it doesn't use the trigger up (the next small spell is)
    @Test
    fun dualStrikeIgnoresASpellWithManaValueFive() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(dualStrike, grandWhisper, whisper)
        foretoldBy(alice, dualStrike, "Mountain", "Mountain")
        alice.casts(dualStrike)
        resolveAll()
        alice.casts(grandWhisper)
        resolveAll()
        assertEquals(21, alice.life)
        alice.casts(whisper)
        resolveAll()
        expect { alice.life shouldBe 21 + 2 }
    }

    // CR 707.10c: "may choose new targets": the copy of a targeted spell asks for new targets and they may stay the same
    @Test
    fun dualStrikeCopyOfATargetedSpellMayKeepItsTarget() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(ogre, bear)
        alice.hand(dualStrike, jolt)
        foretoldBy(alice, dualStrike, "Mountain", "Mountain")
        alice.casts(dualStrike)
        resolveAll()
        alice.casts(jolt, target = bear)
        playOut(bear, may = false)
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // CR 111.1: two Dwarf Berserker tokens, cast for the foretell cost {1}{R} (4 lands would pay {3}{R} too, but 2 are tapped to foretell)
    @Test
    fun dwarvenReinforcementsMakesTwoDwarves() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(dwarvenReinforcements)
        foretoldBy(alice, dwarvenReinforcements, "Mountain", "Mountain")
        alice.casts(dwarvenReinforcements)
        resolveAll()
        expect { alice.battlefield.names.count { it == "Dwarf Berserker Token" } shouldBe 2 }
    }

    // CR 702.143a: a {5}{W} creature cast for {3}{W} with four lands; CR 702.20 vigilance
    @Test
    fun godsHallGuardianIsCastForItsForetellCost() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(godsHallGuardian)
        foretoldBy(alice, godsHallGuardian, "Plains", "Plains")
        alice.casts(godsHallGuardian)
        resolveAll()
        expect {
            godsHallGuardian.zone shouldBe Zone.Battlefield
            godsHallGuardian hasKeyword Keyword.Vigilance.kind
        }
    }

    // CR 702.143a: the foretell cost {W} for 5 damage to a tapped creature; the untapped one isn't a legal target
    @Test
    fun ironVerdictForetoldKillsATappedCreature() = scenario {
        alice.battlefield("Plains", "Plains", "Island")
        alice.hand(ironVerdict, lull)
        bob.battlefield(ogre, bear)
        foretoldBy(alice, ironVerdict, "Plains", "Plains")
        alice.casts(lull, target = ogre)
        resolveAll()
        alice.casts(ironVerdict, target = ogre)
        resolveAll()
        expect {
            ogre.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 120.1, 603.4: only a creature dealt damage this turn (by any source) is destroyed; CR 702.36 flash from the foretold card
    @Test
    fun jarlDestroysADamagedCreature() = scenario {
        alice.battlefield("Mountain", "Swamp", "Swamp", "Swamp")
        alice.hand(jarl, jolt)
        bob.battlefield(ogre, bear)
        foretoldBy(alice, jarl, "Swamp", "Swamp")
        alice.casts(jolt, target = ogre)
        resolveAll()
        alice.casts(jarl)
        resolveAll()
        targetsIfAsked(ogre)
        resolveAll()
        expect {
            ogre.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Battlefield
            jarl.zone shouldBe Zone.Battlefield
        }
    }

    // CR 611.2a: +1/+1 and double strike until end of turn
    @Test
    fun kayasOnslaughtForetold() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(kayasOnslaught)
        foretoldBy(alice, kayasOnslaught, "Plains", "Plains")
        alice.casts(kayasOnslaught, target = bear)
        resolveAll()
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 3
            bear hasKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 611.2a: +4/+4 until end of turn for {G}
    @Test
    fun mammothGrowthForetold() = scenario {
        alice.battlefield("Forest", "Forest", bear)
        alice.hand(mammothGrowth)
        foretoldBy(alice, mammothGrowth, "Forest", "Forest")
        alice.casts(mammothGrowth, target = bear)
        resolveAll()
        expect {
            bear.power shouldBe 6
            bear.toughness shouldBe 6
        }
    }

    // CR 400.7, 608.2h: "its controller" is the one who controlled the creature while it was on the battlefield: bob, not the caster
    @Test
    fun ravenformGivesTheBirdToTheCreaturesController() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(ravenform)
        bob.battlefield(ogre)
        foretoldBy(alice, ravenform, "Island", "Island")
        alice.casts(ravenform, target = ogre)
        resolveAll()
        expect {
            ogre.zone shouldBe Zone.Exile
            bob.battlefield.names.count { it == "Bird Token" } shouldBe 1
            alice.battlefield.names.count { it == "Bird Token" } shouldBe 0
        }
    }

    // CR 603.6a, 205.3m: an Elf returned brings two Elf Warriors
    @Test
    fun returnUponTheTideWithAnElfMakesTwoTokens() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(elf)
        alice.hand(returnUponTheTide)
        foretoldBy(alice, returnUponTheTide, "Swamp", "Swamp")
        alice.casts(returnUponTheTide, target = elf)
        resolveAll()
        expect {
            elf.zone shouldBe Zone.Battlefield
            alice.battlefield.names.count { it == "Elf Warrior Token" } shouldBe 2
        }
    }

    // CR 608.2c: not an Elf: just the return
    @Test
    fun returnUponTheTideWithANonElfMakesNoTokens() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(bear)
        alice.hand(returnUponTheTide)
        alice.casts(returnUponTheTide, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            alice.battlefield.names.count { it == "Elf Warrior Token" } shouldBe 0
        }
    }

    // CR 700.4: X counts the nontoken creatures that died this turn, whoever's
    @Test
    fun riseOfTheDreadMarnCountsCreaturesThatDiedThisTurn() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", bear)
        bob.battlefield(ogre)
        alice.hand(riseOfTheDreadMarn, slay, slay2)
        foretoldBy(alice, riseOfTheDreadMarn, "Swamp", "Swamp")
        alice.casts(slay, target = ogre)
        resolveAll()
        alice.casts(slay2, target = bear)
        resolveAll()
        alice.casts(riseOfTheDreadMarn)
        resolveAll()
        expect { alice.battlefield.names.count { it == "Zombie Berserker Token" } shouldBe 2 }
    }

    // CR 603.6a: ETB draw from a foretold creature
    @Test
    fun sarulfsPackmateDrawsWhenForetoldAndCast() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(sarulfsPackmate)
        foretoldBy(alice, sarulfsPackmate, "Forest", "Forest")
        val before = alice.hand.size
        alice.casts(sarulfsPackmate)
        resolveAll()
        expect {
            sarulfsPackmate.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe before + 1
        }
    }

    // CR 701.6a: counters the spell; cast for the foretell cost {1}{U} on the player's own turn
    @Test
    fun sawItComingForetoldCountersASpell() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(sawItComing, whisper)
        foretoldBy(alice, sawItComing, "Island", "Island")
        alice.casts(whisper)
        alice.casts(sawItComing, target = whisper)
        resolveAll()
        expect {
            alice.life shouldBe 20
            whisper.zone shouldBe Zone.Graveyard
            sawItComing.zone shouldBe Zone.Graveyard
        }
    }

    // CR 702.143a: a foretell cost of {0}: cast with no mana
    @Test
    fun scornEffigyIsCastForNothing() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(scornEffigy)
        foretoldBy(alice, scornEffigy, "Island", "Island")
        alice.casts(scornEffigy)
        resolveAll()
        expect { scornEffigy.zone shouldBe Zone.Battlefield }
    }

    // CR 603.6a, 202.3: a land (mana value 0) and a 2-drop may be returned; the 3-drop is not a legal target
    @Test
    fun shepherdOfTheCosmosReturnsASmallPermanent() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.graveyard(bear, ogre, "Forest")
        alice.hand(shepherd)
        foretoldBy(alice, shepherd, "Plains", "Plains")
        alice.casts(shepherd)
        resolveAll()
        targetsIfAsked(bear)
        resolveAll()
        expect {
            shepherd.zone shouldBe Zone.Battlefield
            shepherd hasKeyword Keyword.Flying.kind
            bear.zone shouldBe Zone.Battlefield
            ogre.zone shouldBe Zone.Graveyard
        }
    }

    // CR 701.21 (sacrifice), 101.4: each of three players sacrifices two creatures of their own choice, a player with fewer sacrifices the one
    @Test
    fun tergridsShadowForetoldMakesEveryPlayerSacrifice() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", bear)
        alice.hand(tergridsShadow)
        bob.battlefield(ogre, elf, wisp)
        carol.battlefield(wisp2)
        foretoldBy(alice, tergridsShadow, "Swamp", "Swamp", turn = 4)
        alice.casts(tergridsShadow)
        resolveAll()
        bob.chooses(elf, wisp)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            ogre.zone shouldBe Zone.Battlefield
            elf.zone shouldBe Zone.Graveyard
            wisp.zone shouldBe Zone.Graveyard
            wisp2.zone shouldBe Zone.Graveyard
        }
    }

    // CR 702.9, 702.2, 702.10: flying, deathtouch and haste from a foretold creature
    @Test
    fun vengefulReaperForetold() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(vengefulReaper)
        foretoldBy(alice, vengefulReaper, "Swamp", "Swamp")
        alice.casts(vengefulReaper)
        resolveAll()
        expect {
            vengefulReaper hasKeyword Keyword.Flying.kind
            vengefulReaper hasKeyword Keyword.Deathtouch.kind
            vengefulReaper hasKeyword Keyword.Haste.kind
        }
    }

    // CR 611.2a: +2/+1 for every creature its caster controls, not the opponent's
    @Test
    fun warhornBlastForetold() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", bear, ogre)
        bob.battlefield(elf)
        alice.hand(warhornBlast)
        foretoldBy(alice, warhornBlast, "Plains", "Plains")
        alice.casts(warhornBlast)
        resolveAll()
        expect {
            bear.power shouldBe 4
            ogre.toughness shouldBe 5
            elf.power shouldBe 1
        }
    }

    private val slay2 = Cards.invent("Khm12 Second Slay", "{B}", "Instant", "Destroy target creature.")
    private val wisp = Cards.invent("Khm12 Plain Wisp", "{1}", "Creature — Spirit", "", "1/1")
    private val wisp2 = Cards.invent("Khm12 Plain Wisp Two", "{1}", "Creature — Spirit", "", "1/1")
}
