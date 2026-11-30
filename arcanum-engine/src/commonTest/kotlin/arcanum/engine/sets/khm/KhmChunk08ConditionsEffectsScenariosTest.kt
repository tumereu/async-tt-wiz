package arcanum.engine.sets.khm

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * KHM chunk 08: conditions and effects the engine hadn't played: an opponent's dying creature exiled with an ice counter and cast from exile
 * with snow mana as any colour, an opponent's counters halved, damage redirected to a chosen creature until your next turn, a granted trigger
 * destroying an Equipment attached to it, a creature returning as an Aura attached to a Forest, colorless mana for each snow mana spent kept
 * until end of turn, a counter only when snow mana of the spell's colours was spent, "the second spell you cast this turn" on entering,
 * mana that only foretells or casts instants and sorceries, and "counter unless its controller pays" when you or your permanent is targeted.
 */
class KhmChunk08ConditionsEffectsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val ice = CounterKind.Named("ice")
    private val bear = Cards.invent("Khm08 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm08 Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val wisp = Cards.invent("Khm08 Blue Wisp", "{U}", "Creature — Spirit", "", "1/1")
    private val rimeIsle = Cards.invent("Khm08 Rime Isle", null, "Snow Land", "{T}: Add {U}.")
    private val rimePeak = Cards.invent("Khm08 Rime Peak", null, "Snow Land", "{T}: Add {R}.")
    private val rimeGrove = Cards.invent("Khm08 Rime Grove", null, "Snow Land", "{T}: Add {G}.")
    private val shock = Cards.invent("Khm08 Shock", "{R}", "Instant", "Khm08 Shock deals 2 damage to target creature.")
    private val dart = Cards.invent("Khm08 Lava Dart", "{R}", "Instant", "Khm08 Lava Dart deals 2 damage to target player.")
    private val doom = Cards.invent("Khm08 Doom", "{B}", "Instant", "Destroy target creature.")
    private val boost = Cards.invent("Khm08 Triple Boost", "{G}", "Instant", "Put three +1/+1 counters on target creature.")
    private val boon = Cards.invent("Khm08 Quick Boon", "{0}", "Instant", "Target creature gets +1/+1 until end of turn.")
    private val blade = Cards.invent("Khm08 Rune Blade", "{2}", "Artifact — Equipment", "Equip {2}")
    private val raven = Cards.invent("Khm08 Omen Raven", "{1}{U}", "Creature — Bird", "Foretell {1}{U}", "1/1")

    private val gravecaller = Cards.invent("Rimebound Gravecaller", "{3}{B}", "Snow Creature — Zombie Cleric", """
        If a nontoken creature an opponent controls would die, exile that card with an ice counter on it instead.
        You may cast spells from among cards in exile your opponents own with ice counters on them, and you may spend mana from snow sources as though it were mana of any color to cast those spells.
    """, "4/4")
    private val vorvex = Cards.invent("Vorvex, Lopsided Raider", "{4}{G}{G}", "Legendary Creature — Phyrexian Praetor", """
        Trample, haste
        If you would put one or more counters on a permanent or player, put twice that many of each of those kinds of counters on that permanent or player instead.
        If an opponent would put one or more counters on a permanent or player, they put half that many of each of those kinds of counters on that permanent or player instead, rounded down.
    """, "6/6")
    private val climb = Cards.invent("Climb of the Valiant", "{1}{W}{B}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I, II — Choose a creature you control. Until your next turn, all damage that would be dealt to creatures you control is dealt to that creature instead.
        III — Return target creature card from your graveyard to the battlefield with a flying counter on it. That creature is an Angel Warrior in addition to its other types.
    """)
    private val fetters = Cards.invent("Fetters of Betrayal", "{2}{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. Until end of turn, it gains haste and \"Whenever this creature deals damage, destroy target Equipment attached to it.\"")
    private val troll = Cards.invent("Elderbark Troll", "{G}{G}{G}", "Creature — Troll Warrior", """
        Trample
        When Elderbark Troll dies, if it was a creature, return it to the battlefield. It's an Aura enchantment with enchant Forest you control and "Enchanted Forest has '{T}: Add {G}{G}' and '{1}, {T}, Sacrifice this land: Create a tapped 4/4 green Troll Warrior creature token with trample.'"
    """, "4/4")
    private val vent = Cards.invent("Permafrost Vent", "{1}{R}{R}", "Snow Sorcery",
        "Permafrost Vent deals 4 damage to target creature or planeswalker. Add {C} for each {S} spent to cast this spell. Until end of turn, you don't lose this mana as steps and phases end. ({S} is mana from a snow source.)")
    private val rider = Cards.invent("Hoarfrost Rider", "{2}{G}", "Snow Creature — Elf Warrior",
        "Whenever you cast a creature spell, if {S} of any of that spell's colors was spent to cast it, that creature enters with an additional +1/+1 counter on it. ({S} is mana from a snow source.)", "3/2")
    private val acolyte = Cards.invent("Runeword Acolyte", "{W}", "Creature — Human Cleric", """
        Vigilance
        When this creature enters, if it was the second spell you cast this turn, put a +1/+1 counter on target creature.
    """, "1/1")
    private val herald = Cards.invent("Fjord Herald", "{1}{U}", "Creature — Zombie Wizard",
        "{T}: Add {U}. Spend this mana only to foretell a card from your hand or cast an instant or sorcery spell.", "1/3")
    private val bulwark = Cards.invent("Skjoldra, Warden's Bulwark", "{3}{W}", "Legendary Artifact", """
        If a source an opponent controls would deal damage to you or a permanent you control, prevent 1 of that damage.
        Whenever you or another permanent you control becomes the target of a spell or ability an opponent controls, counter that spell or ability unless its controller pays {1}.
    """)

    // CR 614.1a, 700.4, 122.6: the opponent's creature goes to exile with an ice counter; CR 601.2a, 609.4b, 106.3: cast from there, snow mana
    // paying {G}
    @Test
    fun opponentsCreatureIsExiledWithIceAndCastWithSnowMana() = scenario {
        alice.battlefield(gravecaller, "Mountain", rimeIsle, rimeIsle)
        bob.battlefield(bear)
        alice.hand(shock)
        alice.casts(shock, target = bear, paying = listOf("Mountain"))
        allPass()
        expect {
            bear.zone shouldBe Zone.Exile
            bear.counters(ice) shouldBe 1
        }
        alice.casts(bear, paying = listOf(rimeIsle, "$rimeIsle#1"))
        allPass()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.controller shouldBe alice.id
        }
    }

    // CR 609.4b: only mana from snow sources is spent as though it were any colour; Islands can't pay {G}
    @Test
    fun nonSnowManaDoesNotPayAnyColor() = scenario {
        alice.battlefield(gravecaller, "Mountain", "Island", "Island")
        bob.battlefield(bear)
        alice.hand(shock)
        alice.casts(shock, target = bear, paying = listOf("Mountain"))
        allPass()
        alice.casts(bear)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 614.1a, 107.1a: an opponent putting three counters puts one (half, rounded down); three players
    @Test
    fun opponentPutsHalfTheCountersRoundedDown() = scenario(players = 3) {
        alice.battlefield(vorvex)
        bob.battlefield(bear, "Forest")
        bob.hand(boost)
        turn(number = 2, active = bob)
        bob.casts(boost, target = bear)
        allPass()
        expect { bear.counters(p1p1) shouldBe 1 }
    }

    // CR 614.1a, 614.9: damage to another creature you control is dealt to the chosen creature instead
    @Test
    fun damageToYourCreaturesIsDealtToTheChosenOne() = scenario {
        alice.battlefield("Plains", "Swamp", "Plains", bear, ogre)
        alice.hand(climb)
        bob.battlefield("Mountain")
        bob.hand(shock)
        alice.casts(climb)
        allPass()
        playOut(ogre)
        alice.passes()
        bob.casts(shock, target = bear)
        allPass()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.view.obj?.damage shouldBe 0
            ogre.view.obj?.damage shouldBe 2
        }
    }

    // CR 715.3b (chapter III), CR 122.1b (a flying counter), CR 205.1b (Angel Warrior in addition to its other types)
    @Test
    fun chapterThreeReturnsAnAngelWarriorWithAFlyingCounter() = scenario {
        alice.graveyard(bear)
        loreChapter(climb, 3)
        playOut(bear)
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.counters(CounterKind.Keyword(Keyword.Flying)) shouldBe 1
            bear hasKeyword Keyword.Flying.kind
            bear.subtypes shouldBe listOf(Subtype("Bear"), Subtype("Angel"), Subtype("Warrior"))
        }
    }

    // CR 613.1f, 603.2: the granted trigger; CR 301.5: it destroys the Equipment attached to the stolen creature
    @Test
    fun stolenCreatureDestroysItsEquipmentWhenItDealsDamage() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(fetters)
        bob.battlefield(ogre, blade, tapped = true)
        attach(blade, ogre)
        alice.casts(fetters, target = ogre)
        allPass()
        hits(ogre)
        playOut(blade)
        expect {
            blade.zone shouldBe Zone.Graveyard
            bob.life shouldBe 17
        }
    }

    // CR 603.10a, 205.1a, 303.4f: it returns as an Aura attached to the Forest, which has its two abilities (CR 613.1f)
    @Test
    fun trollReturnsAsAnAuraOnAForest() = scenario {
        alice.battlefield(troll, "Forest", "Swamp")
        alice.hand(doom)
        alice.casts(doom, target = troll, paying = listOf("Swamp"))
        playOut("Forest")
        expect {
            troll.zone shouldBe Zone.Battlefield
            troll.types shouldBe listOf(CardType.Enchantment)
            troll.subtypes shouldBe listOf(Subtype("Aura"))
        }
        alice.activates("Forest", ability = 1)
        expect { alice.pool.size shouldBe 2 }
    }

    // CR 303.4f: with no Forest you control to enchant, it stays in the graveyard
    @Test
    fun trollWithNoForestStaysInTheGraveyard() = scenario {
        alice.battlefield(troll, "Swamp")
        alice.hand(doom)
        alice.casts(doom, target = troll, paying = listOf("Swamp"))
        playOut()
        expect { troll.zone shouldBe Zone.Graveyard }
    }

    // CR 106.3, 107.4h: {C} for each snow mana spent, CR 106.4: kept until end of turn
    @Test
    fun addsColorlessForEachSnowManaKeptThroughTheTurn() = scenario {
        alice.battlefield(rimePeak, rimePeak, "Mountain")
        alice.hand(vent)
        bob.battlefield(ogre)
        alice.casts(vent, target = ogre, paying = listOf(rimePeak, "$rimePeak#1", "Mountain"))
        allPass()
        advanceTo(TurnStep.BeginningOfCombat)
        expect {
            ogre.zone shouldBe Zone.Graveyard
            alice.pool.size shouldBe 2
        }
    }

    // CR 603.4, 105.2, 106.3: snow green mana spent on a green spell gives the counter
    @Test
    fun snowManaOfTheSpellsColorGivesACounter() = scenario {
        alice.battlefield(rider, rimeGrove, "Forest")
        alice.hand(bear)
        alice.casts(bear, paying = listOf(rimeGrove, "Forest"))
        playOut()
        expect { bear.counters(p1p1) shouldBe 1 }
    }

    // CR 603.4, 105.2: snow blue mana spent on a green spell isn't of its colours: no counter
    @Test
    fun snowManaOfAnotherColorGivesNoCounter() = scenario {
        alice.battlefield(rider, rimeIsle, "Forest")
        alice.hand(bear)
        alice.casts(bear, paying = listOf(rimeIsle, "Forest"))
        playOut()
        expect { bear.counters(p1p1) shouldBe 0 }
    }

    // CR 603.4, 400.7d, 601.2i: entering as the second spell cast this turn
    @Test
    fun secondSpellPutsACounter() = scenario {
        alice.battlefield(bear, "Plains")
        alice.hand(boon, acolyte)
        alice.casts(boon, target = bear)
        allPass()
        alice.casts(acolyte)
        playOut(bear)
        expect { bear.counters(p1p1) shouldBe 1 }
    }

    // CR 603.4: as the first spell, it doesn't trigger
    @Test
    fun firstSpellPutsNoCounter() = scenario {
        alice.battlefield(bear, "Plains")
        alice.hand(acolyte)
        alice.casts(acolyte)
        playOut(bear)
        expect { bear.counters(p1p1) shouldBe 0 }
    }

    // CR 106.6, 702.143a: the mana pays foretelling's special action, but not a creature spell
    @Test
    fun manaForetellsButDoesNotCastACreature() = scenario {
        alice.battlefield(herald, "Island")
        alice.hand(raven, wisp)
        alice.takesSpecialAction(raven, "foretell", paying = listOf(herald, "Island"))
        expect { raven.zone shouldBe Zone.Exile }
    }

    // CR 106.6: a creature spell can't be paid with it
    @Test
    fun manaDoesNotPayACreatureSpell() = scenario {
        alice.battlefield(herald)
        alice.hand(wisp)
        alice.casts(wisp)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 603.2, 115.10, 118.12: targeting your creature triggers; unpaid, the spell is countered; three players
    @Test
    fun targetingYourCreatureIsCounteredUnlessPaid() = scenario(players = 3) {
        alice.battlefield(bulwark, ogre)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(shock)
        turn(number = 2, active = bob)
        bob.casts(shock, target = ogre, paying = listOf("Mountain"))
        playOut(may = false)
        expect {
            ogre.view.obj?.damage shouldBe 0
            shock.zone shouldBe Zone.Graveyard
        }
    }

    // CR 115.10: targeting you triggers too; paid, it resolves; CR 615.1a, 615.7: 1 of its 2 damage is prevented
    @Test
    fun targetingYouPaidDealsOneLess() = scenario(players = 3) {
        alice.battlefield(bulwark)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(dart)
        turn(number = 2, active = bob)
        bob.casts(dart, target = "alice", paying = listOf("Mountain"))
        playOut(may = true)
        expect { alice.life shouldBe 19 }
    }
}
