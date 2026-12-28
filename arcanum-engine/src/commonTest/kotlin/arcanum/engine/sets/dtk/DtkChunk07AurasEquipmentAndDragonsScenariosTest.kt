package arcanum.engine.sets.dtk

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** DTK chunk 07: an Aura that moves to each opponent's new creature, a copy for one combat, an Equipment for tough creatures only, creatures
 * that fight, and spells that look for a Dragon revealed or controlled as they were cast. */
class DtkChunk07AurasEquipmentAndDragonsScenariosTest {
    private val fancy = Cards.invent("Stolen Fancy", "{3}{U}{U}", "Enchantment — Aura", """
        Enchant creature
        You control enchanted creature.
        Whenever a creature an opponent controls enters, attach this Aura to that creature.
    """)
    private val reflection = Cards.invent("Jeering Reflection", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Whenever enchanted creature attacks, you may create a token that's a copy of that creature. Exile that token at end of combat.
    """)
    private val casement = Cards.invent("Glacial Casement", "{1}{U}", "Enchantment — Aura", """
        Flash (You may cast this spell any time you could cast an instant.)
        Enchant red or green creature
        When this Aura enters, tap enchanted creature.
        Enchanted creature doesn't untap during its controller's untap step.
    """)
    private val eyrie = Cards.invent("Nestled Eyrie", "{2}{G}", "Enchantment — Aura", """
        Enchant land
        Enchanted land has "{T}: Add two mana of any one color."
    """)
    private val ram = Cards.invent("Portcullis Ram", "{3}", "Artifact — Equipment", """
        This Equipment can be attached only to a creature with toughness 4 or greater.
        Equipped creature gets +3/+0 and has trample.
        Equip {3}
    """)
    private val matriarch = Cards.invent("Rival-Shredder Matriarch", "{5}{G}{G}", "Creature — Dragon", """
        Flying
        When this creature enters, you may have it fight target creature you don't control.
        Whenever a creature you control fights, put two +1/+1 counters on it at the beginning of the next end step.
    """, "4/5")
    private val decree = Cards.invent("Sunwing's Decree", "{G}{W}", "Instant", """
        Choose two —
        • Prevent all damage target instant or sorcery spell would deal this turn.
        • Target player sacrifices an enchantment of their choice.
        • Put a +1/+1 counter on target creature.
        • Target creature you control fights target creature you don't control.
    """)
    private val reveal = "As an additional cost to cast this spell, you may reveal a Dragon card from your hand."
    private val bellow = Cards.invent("Wyrmkin Bellow", "{1}{R}", "Instant", """
        $reveal
        Wyrmkin Bellow deals 3 damage to target creature. If you revealed a Dragon card or controlled a Dragon as you cast this spell, Wyrmkin Bellow deals 3 damage to that creature's controller.
    """)
    private val privilege = Cards.invent("Elderwyrm's Privilege", "{4}{U}{U}", "Instant", """
        $reveal
        If you revealed a Dragon card or controlled a Dragon as you cast this spell, this spell can't be countered.
        Draw four cards.
    """)
    private val wardens = Cards.invent("Hatchery Wardens", "{G}{G}", "Creature — Human Soldier", """
        $reveal
        This creature enters with a +1/+1 counter on it if you revealed a Dragon card or controlled a Dragon as you cast this spell.
    """, "2/3")
    private val contempt = Cards.invent("Venomscale's Contempt", "{U}{U}", "Instant", """
        $reveal
        Counter target spell unless its controller pays {1}. If you revealed a Dragon card or controlled a Dragon as you cast this spell, counter that spell instead.
    """)

    private val bear = Cards.invent("Dtk07 Steppe Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dtk07 Steppe Ox", "{3}{W}", "Creature — Ox", "", "2/5")
    private val boar = Cards.invent("Dtk07 Steppe Boar", "{2}{R}", "Creature — Boar", "", "3/3")
    private val wall = Cards.invent("Dtk07 Tundra Wall", "{2}{U}", "Creature — Wall", "", "0/6")
    private val paragon = Cards.invent("Dtk07 Wary Paragon", "{1}{G}", "Creature — Elf", "Protection from blue", "2/2")
    private val dragon = Cards.invent("Dtk07 Ember Dragon", "{4}{R}", "Creature — Dragon", "", "4/4")
    private val wither = Cards.invent("Dtk07 Withering Touch", "{B}", "Instant", "Target creature gets -0/-2 until end of turn.")
    private val slay = Cards.invent("Dtk07 Sudden Slaying", "{B}", "Instant", "Destroy target creature.")
    private val jolt = Cards.invent("Dtk07 Quick Jolt", "{R}", "Instant", "Dtk07 Quick Jolt deals 3 damage to any target.")
    private val brawl = Cards.invent("Dtk07 Tavern Brawl", "{G}", "Instant", "Target creature fights another target creature.")
    private val denial = Cards.invent("Dtk07 Flat Denial", "{U}", "Instant", "Counter target spell.")
    private val echo = Cards.invent("Dtk07 Twin Echo", "{R}", "Instant", "Copy target instant or sorcery spell you control. You may choose new targets for the copy.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // ---- Auras

    // CR 701.3a, 613.1b, 102.3: each creature an opponent controls takes the Aura along; the one before goes back to its owner
    @Test
    fun fancyMovesToEachOpponentsNewCreature() = scenario(players = 3) {
        alice.battlefield(fancy)
        bob.battlefield(ox)
        attach(fancy, ox)
        bob.battlefield("Forest", "Forest")
        bob.hand(bear)
        turn(number = 2, active = bob)
        expect { ox.controller shouldBe alice.id }
        bob.casts(bear)
        playOut()
        expect {
            bear.controller shouldBe alice.id
            ox.controller shouldBe bob.id
        }
    }

    // CR 603.2: a creature you control entering doesn't trigger it
    @Test
    fun fancyStaysWhenYourOwnCreatureEnters() = scenario {
        alice.battlefield(fancy, "Forest", "Forest")
        bob.battlefield(ox)
        attach(fancy, ox)
        alice.hand(bear)
        alice.casts(bear)
        playOut()
        expect { ox.controller shouldBe alice.id }
    }

    // CR 701.3b, 702.16c: it can't be attached to the creature with protection from it, so it doesn't move
    @Test
    fun fancyDoesntMoveToACreatureItCantEnchant() = scenario {
        alice.battlefield(fancy)
        bob.battlefield(ox, "Forest", "Forest")
        attach(fancy, ox)
        bob.hand(paragon)
        turn(number = 2, active = bob)
        bob.casts(paragon)
        playOut()
        expect {
            paragon.controller shouldBe bob.id
            ox.controller shouldBe alice.id
            fancy.zone shouldBe Zone.Battlefield
        }
    }

    // CR 508.4: created, not attacking; CR 511.1, 603.7a: exiled at end of combat
    @Test
    fun reflectionMakesACopyForTheCombat() = scenario {
        alice.battlefield(reflection)
        bob.battlefield(boar)
        attach(reflection, boar)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(boar)
        playOut(may = true)
        // the Aura's controller creates it, untapped and out of the attack
        expect {
            val copy = alice.battlefield.names.count { it == boar }
            copy shouldBe 1
        }
        advanceTo(TurnStep.EndOfCombat)
        playOut()
        expect {
            alice.battlefield.names.count { it == boar } shouldBe 0
            bob.battlefield has boar
        }
    }

    // CR 608.2c: without a token nothing waits for the end of combat
    @Test
    fun reflectionDeclinedMakesNothing() = scenario {
        alice.battlefield(reflection, boar)
        attach(reflection, boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        playOut(may = false)
        expect { alice.battlefield.names.count { it == boar } shouldBe 1 }
        advanceTo(TurnStep.EndOfCombat)
        expect { stack.isEmpty() }
    }

    // CR 702.5a, 303.4a: only a red or a green creature is a legal target
    @Test
    fun casementEnchantsOnlyRedOrGreen() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(casement)
        bob.battlefield(bear, boar, ox, wall)
        alice.casts(casement)
        assertEquals(setOf(target(bear), target(boar)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(boar))))
        playOut()
        expect {
            boar.tapped shouldBe true
            casement.zone shouldBe Zone.Battlefield
        }
    }

    // CR 106.1b, 605.1a: both mana are of the one colour chosen
    @Test
    fun eyrieAddsTwoOfOneColor() = scenario {
        alice.battlefield(eyrie, "Forest")
        attach(eyrie, "Forest")
        alice.activates("Forest", ability = 1, color = Color.Blue)
        assertEquals(listOf<Color?>(Color.Blue, Color.Blue), alice.pool.map { it.color })
    }

    // ---- Equipment

    // CR 301.5b, 702.6a: equip may target any creature you control, but the Equipment doesn't move to one it can't equip
    @Test
    fun ramEquipsOnlyToughCreatures() = scenario {
        alice.battlefield(ram, ox, bear, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.activates(ram, target = ox)
        playOut()
        expect {
            ox.power shouldBe 5
            ox hasKeyword Keyword.Trample.kind
        }
        alice.activates(ram, target = bear)
        playOut()
        expect {
            ox.power shouldBe 5
            bear.power shouldBe 2
        }
    }

    // CR 301.5c, 704.5n: it becomes unattached and stays on the battlefield when the toughness drops below 4
    @Test
    fun ramFallsOffAShrunkenCreature() = scenario {
        alice.battlefield(ram, ox)
        attach(ram, ox)
        bob.battlefield("Swamp")
        bob.hand(wither)
        turn(active = alice, priority = bob)
        expect { ox.power shouldBe 5 }
        bob.casts(wither, target = ox)
        playOut()
        expect {
            ox.toughness shouldBe 3
            ox.power shouldBe 2
            ram.zone shouldBe Zone.Battlefield
        }
        assertEquals(null, state.objOrThrow(card(ram)).attachedTo)
    }

    // ---- Fight

    private fun Scenario.toEndStep() {
        advanceTo(TurnStep.End)
        playOut()
    }

    // CR 701.14a, 603.7c: the Dragon itself fights; its counters come at the end step
    @Test
    fun matriarchGrowsAfterItsOwnFight() = scenario {
        alice.battlefield(*Array(7) { "Forest" })
        alice.hand(matriarch)
        bob.battlefield(boar)
        alice.casts(matriarch)
        playOut(boar, may = true)
        expect {
            boar.zone shouldBe Zone.Graveyard
            matriarch.counters(p1p1) shouldBe 0
        }
        toEndStep()
        expect { matriarch.counters(p1p1) shouldBe 2 }
    }

    // CR 603.2c: two creatures you control fight each other: each of them fought
    @Test
    fun matriarchGrowsBothOfYourFighters() = scenario {
        alice.battlefield(matriarch, ox, wall, "Forest")
        alice.hand(brawl)
        alice.casts(brawl, targets = listOf(ox, wall))
        playOut()
        toEndStep()
        expect {
            ox.counters(p1p1) shouldBe 2
            wall.counters(p1p1) shouldBe 2
            matriarch.counters(p1p1) shouldBe 0
        }
    }

    // CR 603.2: an opponent's spell makes it fight; only yours counts, with several opponents too
    @Test
    fun matriarchSeesAFightAnOpponentStarts() = scenario(players = 3) {
        alice.battlefield(matriarch, ox)
        carol.battlefield(wall)
        bob.battlefield("Forest")
        bob.hand(brawl)
        turn(active = alice, priority = bob)
        bob.casts(brawl, targets = listOf(wall, ox))
        playOut()
        toEndStep()
        expect {
            ox.counters(p1p1) shouldBe 2
            wall.counters(p1p1) shouldBe 0
        }
    }

    // CR 701.14b: with one of them gone neither fights
    @Test
    fun matriarchSeesNoFightWithoutBothCreatures() = scenario {
        alice.battlefield(matriarch, ox, "Forest")
        alice.hand(brawl)
        bob.battlefield(boar, "Swamp")
        bob.hand(slay)
        alice.casts(brawl, targets = listOf(ox, boar))
        alice.passes()
        bob.casts(slay, target = boar)
        playOut()
        toEndStep()
        expect { ox.counters(p1p1) shouldBe 0 }
    }

    // CR 701.14c: a creature fighting itself fights once, dealing itself twice its power
    @Test
    fun matriarchCountsAFightWithItselfOnce() = scenario {
        // "Target creature fights itself."
        val creature = arcanum.api.Objects.Target("creature")
        val duel = Cards.define("Dtk07 Shadow Duel", arcanum.api.CardDefinition(arcanum.api.Layout.Normal, listOf(arcanum.api.FaceDefinition("Dtk07 Shadow Duel",
            arcanum.api.ManaCost.parse("{G}"), types = listOf(arcanum.api.CardType.Instant), abilities = listOf(arcanum.api.Ability.Spell(arcanum.api.Instructions(
                targets = listOf(arcanum.api.TargetSlot("creature", arcanum.api.TargetKind.Objects(arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Creature)),
                    min = arcanum.api.Value.Fixed(1), max = arcanum.api.Value.Fixed(1))),
                steps = listOf(arcanum.api.Step.Do(arcanum.api.Effect.Fight(creature, creature))))))))))
        alice.battlefield(matriarch, ox, "Forest")
        alice.hand(duel)
        alice.casts(duel, target = ox)
        playOut()
        expect { ox.view.obj?.damage shouldBe 4 }
        toEndStep()
        expect { ox.counters(p1p1) shouldBe 2 }
    }

    // CR 615.1, 700.2d: the damage of the spell it targets; and a counter
    @Test
    fun decreePreventsASpellsDamageAndAddsACounter() = scenario {
        alice.battlefield(bear, "Forest", "Plains")
        alice.hand(decree)
        bob.battlefield("Mountain")
        bob.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = bear)
        bob.passes()
        alice.casts(decree, modes = listOf(0, 2), targets = listOf(jolt, bear))
        playOut()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.power shouldBe 3
            jolt.zone shouldBe Zone.Graveyard
        }
    }

    // CR 608.2c, 701.21a, 701.14a: the modes in the order written: the sacrifice, then the fight
    @Test
    fun decreeSacrificesAnEnchantmentAndFights() = scenario {
        alice.battlefield(ox, "Forest", "Plains")
        alice.hand(decree)
        bob.battlefield(bear, reflection)
        attach(reflection, bear)
        alice.casts(decree, modes = listOf(1, 3), targets = listOf("bob", ox, bear))
        playOut()
        expect {
            reflection.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Graveyard
            ox.zone shouldBe Zone.Battlefield
        }
    }

    // ---- A Dragon revealed or controlled as the spell was cast

    // CR 601.2b: a Dragon card revealed
    @Test
    fun bellowHitsTheControllerWithADragonRevealed() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(bellow, dragon)
        bob.battlefield(bear)
        alice.casts(bellow, target = bear, kicked = 1, choosing = listOf(dragon))
        playOut(dragon)
        expect {
            bear.zone shouldBe Zone.Graveyard
            bob.life shouldBe 17
            alice.hand has dragon
        }
    }

    // CR 601.2i: controlled as it was cast, though gone before it resolves
    @Test
    fun bellowRemembersADragonThatDiedSince() = scenario(players = 3) {
        alice.battlefield(dragon, "Mountain", "Mountain")
        alice.hand(bellow)
        bob.battlefield("Swamp")
        bob.hand(slay)
        carol.battlefield(bear)
        alice.casts(bellow, target = bear, kicked = 0)
        alice.passes()
        bob.casts(slay, target = dragon)
        playOut()
        expect {
            dragon.zone shouldBe Zone.Graveyard
            carol.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // An opponent's Dragon, or a Dragon card kept hidden, is none
    @Test
    fun bellowWithoutADragonHitsOnlyTheCreature() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(bellow, dragon)
        bob.battlefield(bear, wall)
        bob.battlefield(dragon)
        alice.casts(bellow, target = bear, kicked = 0)
        playOut()
        expect {
            bear.zone shouldBe Zone.Graveyard
            bob.life shouldBe 20
        }
    }

    // CR 707.10: a copy keeps the revealed Dragon, a choice made for the original
    @Test
    fun aCopyOfBellowKeepsTheRevealedDragon() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(bellow, echo, dragon)
        bob.battlefield(wall)
        alice.casts(bellow, target = wall, kicked = 1, choosing = listOf(dragon))
        alice.casts(echo, target = bellow)
        playOut(wall, dragon)
        expect { bob.life shouldBe 14 }
    }

    // CR 707.10: a copy isn't cast, so a Dragon controlled is no Dragon controlled as it was cast
    @Test
    fun aCopyOfBellowWasntCastWithADragon() = scenario {
        alice.battlefield(dragon, "Mountain", "Mountain", "Mountain")
        alice.hand(bellow, echo)
        bob.battlefield(wall)
        alice.casts(bellow, target = wall, kicked = 0)
        alice.casts(echo, target = bellow)
        playOut(wall)
        expect { bob.life shouldBe 17 }
    }

    // CR 101.2, 701.6a
    @Test
    fun privilegeCantBeCounteredWithADragon() = scenario {
        alice.battlefield(dragon, *Array(6) { "Island" })
        alice.hand(privilege)
        alice.library(*Array(5) { "Swamp" })
        bob.battlefield("Island")
        bob.hand(denial)
        alice.casts(privilege, kicked = 0)
        alice.passes()
        bob.casts(denial, target = privilege)
        playOut()
        expect { alice.hand.size shouldBe 4 }
    }

    @Test
    fun privilegeIsCounteredWithoutADragon() = scenario {
        alice.battlefield(*Array(6) { "Island" })
        alice.hand(privilege)
        alice.library(*Array(5) { "Swamp" })
        bob.battlefield("Island")
        bob.hand(denial)
        alice.casts(privilege, kicked = 0)
        alice.passes()
        bob.casts(denial, target = privilege)
        playOut()
        expect { alice.hand.size shouldBe 0 }
    }

    // CR 614.1c, 400.7d: the permanent knows how its spell was cast
    @Test
    fun wardensEnterWithACounterForADragon() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(wardens, dragon)
        alice.casts(wardens, kicked = 1, choosing = listOf(dragon))
        playOut(dragon)
        expect { wardens.counters(p1p1) shouldBe 1 }
    }

    @Test
    fun wardensEnterWithACounterForAControlledDragonOnly() = scenario {
        alice.battlefield(dragon, "Forest", "Forest")
        alice.hand(wardens)
        alice.casts(wardens, kicked = 0)
        playOut()
        expect { wardens.counters(p1p1) shouldBe 1 }
    }

    @Test
    fun wardensEnterPlainWithoutADragon() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(wardens)
        alice.casts(wardens, kicked = 0)
        playOut()
        expect {
            wardens.zone shouldBe Zone.Battlefield
            wardens.counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2c: countered at once, whatever its controller could pay
    @Test
    fun contemptCountersOutrightWithADragon() = scenario {
        alice.battlefield("Island", "Island", dragon)
        alice.hand(contempt)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = "alice")
        bob.passes()
        alice.casts(contempt, target = jolt, kicked = 0)
        playOut(may = true)
        expect { alice.life shouldBe 20 }
    }

    // CR 118.12a
    @Test
    fun contemptLetsItsControllerPayWithoutADragon() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(contempt)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = "alice")
        bob.passes()
        alice.casts(contempt, target = jolt, kicked = 0)
        playOut(may = true)
        expect { alice.life shouldBe 17 }
    }
}
