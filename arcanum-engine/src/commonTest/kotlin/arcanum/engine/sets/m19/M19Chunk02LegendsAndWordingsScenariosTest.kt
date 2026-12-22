package arcanum.engine.sets.m19

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.chooseNone
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.hits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * M19 chunk 02, played: counters a creature or a player can't get, a target for each player, reflexive triggers after paying {X} and after
 * putting a creature onto the battlefield, playing a revealed card without paying, an ability of a creature or land, a player becoming a
 * target, an Aura spell that targets this creature, a power list, "that player's next untap step" and the last-known power of a sacrificed
 * source. The cards are invented, with the real cards' oracle text.
 */
class M19Chunk02LegendsAndWordingsScenariosTest {
    private val wand = Cards.invent("Wand of Wild Chances", "{3}", "Artifact",
        "{4}, {T}: Target opponent exiles cards from the top of their library until they exile an instant or sorcery card. You may cast that card without paying its mana cost. Then put the exiled cards that weren't cast this way on the bottom of that library in a random order.")
    private val cleric = Cards.invent("Dawnscour Cleric", "{1}{W}", "Creature — Human Cleric", """
        When this creature enters, choose one —
        • Remove all counters from target creature. It can't have counters put on it for as long as this creature remains on the battlefield.
        • Target opponent loses all counters. That player can't get counters for as long as this creature remains on the battlefield.
    """, "1/4")
    private val vaeloth = Cards.invent("Vaeloth Ashmane, the Grim", "{3}{B}{R}{G}", "Legendary Creature — Elder Dragon", """
        Flying
        Whenever Vaeloth Ashmane attacks, for each player, choose target permanent that player controls. Those players sacrifice those permanents. Each player who sacrificed a permanent this way reveals the top card of their library, then puts it onto the battlefield if it's a permanent card.
    """, "6/6")
    private val orvane = Cards.invent("Orvane, the Tactician", "{1}{G}{W}{U}", "Legendary Creature — Elder Dragon", """
        Flying, vigilance
        Whenever a creature you control with defender enters, draw a card.
        Each creature you control with defender assigns combat damage equal to its toughness rather than its power and can attack as though it didn't have defender.
    """, "3/5")
    private val lich = Cards.invent("Reliquary Lich", "{B}{B}{B}", "Creature — Zombie", """
        Indestructible
        As this creature enters, put a phylactery counter on an artifact you control.
        When you control no permanents with phylactery counters on them, sacrifice this creature.
    """, "5/5")
    private val archivist = Cards.invent("Grim Archivist M19c2", "{4}{U}{B}", "Legendary Planeswalker — Bolas", """
        [+2]: Draw two cards.
        [−12]: Exile all but the bottom card of target player's library.
    """, loyalty = "7")
    private val mira = Cards.invent("Mira, Selfless Captain", "{4}{W}{W}", "Legendary Creature — Human Knight", """
        When Mira enters, create a 1/1 white Soldier creature token for each nontoken creature you control.
        Sacrifice Mira: Creatures you control with power less than Mira's power gain indestructible until end of turn.
    """, "3/3")
    private val dominion = Cards.invent("Unraveling Dominion", "{3}{B}{B}", "Sorcery",
        "Each player loses half their life, then discards half the cards in their hand, then sacrifices half the creatures they control of their choice. Round up each time.")
    private val isolde = Cards.invent("Isolde the Reviver", "{1}{B}{B}", "Legendary Creature — Human Wizard", """
        Deathtouch
        Whenever Isolde attacks, you may pay {X}. When you do, return target creature card with mana value X from your graveyard to the battlefield with a corpse counter on it. If that creature would leave the battlefield, exile it instead of putting it anywhere else.
    """, "3/3")
    private val djinn = Cards.invent("Wishgranter Djinn", "{3}{U}{U}", "Creature — Djinn", """
        Flying
        This creature enters with three wish counters on it.
        {2}{U}{U}, Remove a wish counter from this creature: Reveal the top card of your library. You may play that card without paying its mana cost. If you don't, exile it.
    """, "4/4")
    private val morwen = Cards.invent("Morwen, the Necromancer", "{3}{B}{B}", "Legendary Planeswalker — Liliana", """
        [+1]: Target player loses 2 life.
        [−1]: Return target creature card from your graveyard to your hand.
        [−7]: Destroy up to two target creatures. Put up to two creature cards from graveyards onto the battlefield under your control.
    """, loyalty = "4")
    private val summons = Cards.invent("Wildcaller's Summons", "{5}{G}{G}", "Sorcery",
        "Look at the top seven cards of your library. You may put a creature card from among them onto the battlefield. Put the rest on the bottom of your library in a random order. When a creature is put onto the battlefield this way, it deals damage equal to its power to target creature an opponent controls.")
    private val hellion = Cards.invent("Cinderstorm Hellion", "{3}{R}", "Creature — Hellion", """
        Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
        At the beginning of each end step, if this creature attacked or blocked this turn, its owner shuffles it into their library.
    """, "7/3")
    private val slumberfall = Cards.invent("Slumberfall", "{2}{U}{U}", "Sorcery",
        "Tap all creatures target player controls. Those creatures don't untap during that player's next untap step.")
    private val armasaur = Cards.invent("Glyphback Armasaur", "{1}{G}{G}", "Creature — Dinosaur",
        "Whenever an opponent activates an ability of a creature or land that isn't a mana ability, you may draw a card.", "2/5")
    private val charm = Cards.invent("Charm of Safekeeping", "{2}", "Artifact", """
        Whenever you become the target of a spell or ability an opponent controls, counter that spell or ability unless its controller pays {1}.
        Creature tokens get -1/-0.
    """)
    private val druid = Cards.invent("Druid of Antlers", "{3}{G}", "Creature — Human Druid",
        "Whenever you cast an Aura spell that targets this creature, create a 3/3 green Beast creature token.", "2/3")
    private val unsealing = Cards.invent("Dragonlord's Unsealing", "{3}{R}", "Enchantment", """
        Whenever you cast a creature spell with power 4, 5, or 6, this enchantment deals 4 damage to any target.
        Whenever you cast a creature spell with power 7 or greater, this enchantment deals 4 damage to each opponent and each creature and planeswalker they control.
    """)

    private val bear = Cards.invent("Brush Bear M19c2", "{1}{G}", "Creature — Bear", "", "2/2")
    private val pup = Cards.invent("Cinder Pup M19c2", "{1}{R}", "Creature — Dog", "", "2/2")
    private val ogre = Cards.invent("Hill Ogre M19c2", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val bat = Cards.invent("Night Bat M19c2", "{1}{B}", "Creature — Bat", "Flying", "1/1")
    private val behemoth = Cards.invent("Grove Behemoth M19c2", "{G}", "Creature — Beast", "", "5/5")
    private val brute = Cards.invent("Ridge Brute M19c2", "{R}", "Creature — Giant", "", "3/5")
    private val titan = Cards.invent("Titan of Thickets M19c2", "{G}", "Creature — Giant", "", "7/7")
    private val doom = Cards.invent("Doom Bolt M19c2", "{B}", "Instant", "Destroy target creature.")
    private val shatter = Cards.invent("Shatter Spark M19c2", "{R}", "Instant", "Destroy target artifact.")
    private val trinket = Cards.invent("Brass Trinket M19c2", "{1}", "Artifact", "")
    private val growth = Cards.invent("Growth Spark M19c2", "{G}", "Instant", "Put a +1/+1 counter on target creature.")
    private val venom = Cards.invent("Venom Mist M19c2", "{B}", "Instant", "Each opponent gets a poison counter.")
    private val jab = Cards.invent("Spark Jab M19c2", "{R}", "Instant", "This spell deals 1 damage to any target.")
    private val seize = Cards.invent("Seized Loyalty M19c2", "{2}{U}", "Instant", "Gain control of target creature.")
    private val imp = Cards.invent("Tinker Imp M19c2", "{1}{B}", "Creature — Imp", "{T}: You gain 1 life.", "1/1")
    private val cyclewing = Cards.invent("Cyclewing M19c2", "{3}{U}", "Creature — Bird", """
        Flying
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """, "2/2")
    private val mantle = Cards.invent("Bark Mantle M19c2", "{G}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
    """)
    private val tidalWall = Cards.invent("Tidal Wall M19c2", "{1}{U}", "Creature — Wall", "Defender", "0/4")
    private val reefWall = Cards.invent("Reef Wall M19c2", "{U}", "Creature — Wall", "Defender", "0/3")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Resolves the Stack, answering each "you may" with [yes], paying as suggested, choosing [x] for a number and [targets] in order. */
    private fun Scenario.drive(x: Int = 0, yes: Boolean = true, vararg targets: String) {
        val left = targets.toMutableList()
        var guard = 80
        while (guard-- > 0) {
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(yes))
                is Decision.ChooseNumber -> answer(Answer.Number(x))
                is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                is Decision.Targets -> answer(Answer.Targets(listOf(target(left.removeAt(0)))))
                is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
                null -> if (state.stack.isEmpty()) return else allPass()
                else -> return
            }
        }
    }

    // CR 118.9: Alice casts Carol's exiled instant without paying (at Bob); CR 608.2c: the land and creature exiled before it go to the bottom
    // of Carol's library, below the card that was under them
    @Test
    fun wandCastsTheExiledInstantAndPutsTheRestOnTheBottom() = scenario(players = 3) {
        alice.battlefield(wand, "Island", "Island", "Island", "Island")
        carol.library("Forest", bear, jab, "Swamp")
        alice.activates(wand, target = "carol")
        resolveAll()
        may(true)
        targets("bob")
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.graveyard has jab
            carol.exile.isEmpty()
            carol.library.size shouldBe 3
            carol.library.names.first() shouldBe "Swamp"
        }
    }

    // CR 122.1: the creature loses both its counters; CR 611.2b: while the Cleric stays a +1/+1 counter put on it does nothing, after the
    // Cleric has left one is put on it
    @Test
    fun clericKeepsCountersOffACreatureWhileItStays() = scenario {
        alice.battlefield("Plains", "Plains", "Forest", "Forest")
        alice.hand(cleric, growth, growth)
        bob.battlefield(ogre, counters = listOf(p1p1 to 2))
        alice.casts(cleric)
        resolveAll()
        modes(0)
        targets(ogre)
        resolveAll()
        expect { ogre.counters(p1p1) shouldBe 0 }
        alice.casts(growth, target = ogre)
        resolveAll()
        expect { ogre.counters(p1p1) shouldBe 0 }
        move(cleric, arcanum.api.Zone.Graveyard)
        alice.casts(growth, target = ogre)
        resolveAll()
        expect { ogre.counters(p1p1) shouldBe 1 }
    }

    // CR 122.1: Carol, the target, loses her poison and energy counters without choosing them one by one (CR 608.2d); while the Cleric stays
    // she gets no poison counter, Bob still does
    @Test
    fun clericTakesAnOpponentsCountersAndKeepsNewOnesOff() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Swamp")
        alice.hand(cleric, venom)
        carol.counters(CounterKind.Poison, 3)
        carol.counters(CounterKind.Energy, 2)
        alice.casts(cleric)
        resolveAll()
        modes(1)
        targets("carol")
        resolveAll()
        assertNull(pending)
        assertEquals(0, carol.counters(CounterKind.Poison))
        assertEquals(0, carol.counters(CounterKind.Energy))
        alice.casts(venom)
        resolveAll()
        assertEquals(1, bob.counters(CounterKind.Poison))
        assertEquals(0, carol.counters(CounterKind.Poison))
    }

    // CR 601.2c, 603.3d: a target for Alice's and Bob's permanents, none for Carol, who controls none; CR 701.21a: each sacrifices theirs;
    // Bob's revealed creature card enters under his control, Alice's instant stays on top; Carol reveals nothing
    @Test
    fun vaelothMakesEachPlayerSacrificeTheTargetAndPutTheirTopCard() = scenario(players = 3) {
        alice.battlefield(vaeloth, "Mountain")
        bob.battlefield(bear)
        alice.library(doom)
        bob.library(pup)
        carol.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(vaeloth, defender = "bob")
        resolveAll()
        decision<Decision.Targets>()
        targets("Mountain")
        targetsIfAsked(bear)
        resolveAll()
        expect {
            alice.graveyard has "Mountain"
            bob.graveyard has bear
            bob.battlefield has pup
            pup.controller shouldBe bob.id
            alice.library has doom
            carol.library has "Island"
        }
    }

    // CR 603.6a: a creature with defender entering draws a card; CR 702.3b, 510.1a: a 0/4 creature with defender attacks and deals 4 damage
    @Test
    fun orvaneLetsDefendersAttackForTheirToughness() = scenario {
        alice.battlefield(orvane, tidalWall, "Island")
        alice.hand(reefWall)
        alice.library("Island")
        alice.casts(reefWall)
        resolveAll()
        expect { alice.hand has "Island" }
        hits(tidalWall)
        expect { bob.life shouldBe 16 }
    }

    // CR 614.12, 614.1c: as the Lich enters its counter goes on Alice's artifact; CR 603.8: once that artifact is destroyed she controls no
    // permanent with one and the Lich is sacrificed, indestructible or not (CR 702.12b)
    @Test
    fun lichIsSacrificedWhenItsPhylacteryIsGone() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Mountain", trinket)
        alice.hand(lich, shatter)
        alice.casts(lich, paying = listOf("Swamp", "Swamp#1", "Swamp#2"))
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses(trinket)
        resolveAll()
        expect {
            alice.battlefield has lich
            trinket.counters(CounterKind.Named("phylactery")) shouldBe 1
        }
        alice.casts(shatter, target = trinket)
        resolveAll()
        expect { alice.graveyard has lich }
    }

    // CR 614.12: with no artifact the Lich enters with no counter anywhere, and is sacrificed at once (CR 603.8)
    @Test
    fun lichWithoutAnArtifactIsSacrificedAtOnce() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(lich)
        alice.casts(lich)
        resolveAll()
        expect { alice.graveyard has lich }
    }

    // All of Carol's library but its bottom card is exiled
    @Test
    fun archivistExilesAllButTheBottomCardOfALibrary() = scenario(players = 3) {
        alice.battlefield(archivist, counters = listOf(CounterKind.Loyalty to 12))
        carol.library("Island", "Forest", "Swamp")
        alice.activates(archivist, ability = 1, target = "carol")
        resolveAll()
        expect {
            carol.library.names shouldBe listOf("Swamp")
            carol.exile has "Island"
            carol.exile has "Forest"
        }
    }

    // CR 608.2h: Mira's power as she last existed (4, with her +1/+1 counter): the 2/2 gains indestructible, the 4/4 doesn't
    @Test
    fun miraGivesIndestructibleToCreaturesWeakerThanSheWas() = scenario {
        alice.battlefield(mira, counters = listOf(p1p1 to 1))
        alice.battlefield(bear, ogre)
        alice.activates(mira)
        resolveAll()
        expect {
            alice.graveyard has mira
            bear hasKeyword Keyword.Indestructible.kind
            ogre lacksKeyword Keyword.Indestructible.kind
        }
    }

    // CR 107.1a: halves rounded up: Bob (15 life, 3 cards, 3 creatures) loses 8 and keeps 1 card and 1 creature, Carol (1 creature) sacrifices
    // it, Alice loses 10; CR 101.4: every player does each part
    @Test
    fun dominionHalvesEveryPlayersLifeHandAndCreaturesRoundedUp() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(dominion)
        bob.life = 15
        bob.hand("Island", "Island", "Island")
        bob.battlefield(bear, pup, bat)
        carol.battlefield(ogre)
        alice.casts(dominion)
        resolveAll()
        var guard = 10
        while (guard-- > 0) {
            val d = pending as? Decision.ChooseObjects ?: break
            answer(Answer.Objects(d.options.take(d.min)))
            resolveAll()
        }
        expect {
            alice.life shouldBe 10
            bob.life shouldBe 7
            carol.life shouldBe 10
            bob.hand.size shouldBe 1
            carol.graveyard has ogre
        }
        assertEquals(1, listOf(bear, pup, bat).count { name -> state.battlefield.any { id -> state.obj(id)?.let { nameOf(it) } == name } })
    }

    // CR 107.3, 603.12: Alice pays {2} as Isolde attacks and returns the creature card with mana value 2 with a corpse counter (CR 122.6);
    // CR 614.1a: destroyed later, it is exiled instead
    @Test
    fun isoldeReturnsACreatureThatIsExiledWhenItWouldLeave() = scenario {
        alice.battlefield(isolde, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(bear)
        alice.hand(doom)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(isolde)
        drive(2, true, bear)
        expect {
            alice.battlefield has bear
            bear.counters(CounterKind.Named("corpse")) shouldBe 1
        }
        alice.casts(doom, target = bear)
        resolveAll()
        expect {
            alice.exile has bear
            alice.graveyard lacks bear
        }
    }

    // CR 118.9: Alice plays the revealed land without paying (a land play she has left); the next time she declines the revealed creature
    // card, and it is exiled (CR 608.2c)
    @Test
    fun djinnPlaysTheRevealedCardOrExilesIt() = scenario {
        alice.battlefield(djinn, counters = listOf(CounterKind.Named("wish") to 3))
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.library("Forest", bear)
        alice.activates(djinn)
        drive()
        expect {
            alice.battlefield has "Forest"
            djinn.counters(CounterKind.Named("wish")) shouldBe 2
        }
        alice.activates(djinn)
        drive(yes = false)
        expect {
            alice.exile has bear
            djinn.counters(CounterKind.Named("wish")) shouldBe 1
        }
    }

    // CR 608.2c: the two creatures destroyed first are put onto the battlefield under Alice's control from Bob's graveyard
    @Test
    fun morwenDestroysTwoCreaturesAndTakesThemBack() = scenario {
        alice.battlefield(morwen, counters = listOf(CounterKind.Loyalty to 7))
        bob.battlefield(bear, pup)
        alice.activates(morwen, ability = 2)
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(bear), target(pup))))
        resolveAll()
        alice.chooses(bear, pup)
        resolveAll()
        expect {
            bear.controller shouldBe alice.id
            pup.controller shouldBe alice.id
            alice.graveyard has morwen
        }
    }

    // CR 603.12: the creature put onto the battlefield deals damage equal to its power (5) to Bob's 3/5; the other six cards go to the bottom
    @Test
    fun summonsCreatureDealsItsPowerToAnOpponentsCreature() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(summons)
        alice.library(behemoth, "Island", "Island", "Island", "Swamp", "Swamp", "Swamp")
        bob.battlefield(brute)
        alice.casts(summons)
        resolveAll()
        alice.chooses(behemoth)
        resolveAll()
        targetsIfAsked(brute)
        resolveAll()
        expect {
            alice.battlefield has behemoth
            bob.graveyard has brute
            alice.library.size shouldBe 6
        }
    }

    // CR 603.12: putting no creature onto the battlefield, there is no reflexive trigger: no target is asked and Bob's creature is unharmed
    @Test
    fun summonsWithoutACreaturePutDealsNoDamage() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(summons)
        alice.library(behemoth, "Island", "Island", "Island", "Swamp", "Swamp", "Swamp")
        bob.battlefield(brute)
        alice.casts(summons)
        resolveAll()
        chooseNone()
        resolveAll()
        assertNull(pending)
        expect {
            bob.battlefield has brute
            alice.library.size shouldBe 7
        }
    }

    // CR 603.4, 509.1a: having blocked on Bob's turn, the Hellion is shuffled into Alice's library at that turn's end step
    @Test
    fun hellionThatBlockedIsShuffledAwayAtTheEndStep() = scenario {
        alice.battlefield(hellion)
        bob.battlefield(bear)
        turn(active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(hellion to bear)
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.library has hellion
            bob.graveyard has bear
        }
    }

    // CR 502.3: the creatures Carol controls stay tapped through her next untap step; the one Bob gained control of untaps in his own untap
    // step, which comes first (the effect is on Carol's step), and Carol's untaps in her untap step after that
    @Test
    fun slumberfallKeepsTheTargetPlayersCreaturesTappedThroughTheirNextUntap() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(slumberfall)
        bob.battlefield("Island", "Island", "Island")
        bob.hand(seize)
        carol.battlefield(bear, pup)
        listOf(alice, bob, carol).forEach { it.library("Plains", "Plains", "Plains") }
        alice.casts(slumberfall, target = "carol")
        resolveAll()
        expect {
            bear.tapped shouldBe true
            pup.tapped shouldBe true
        }
        alice.passes()
        bob.casts(seize, target = pup)
        resolveAll()
        expect { pup.controller shouldBe bob.id }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { pup.tapped shouldBe false }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { bear.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect { bear.tapped shouldBe false }
    }

    // CR 109.2, 605.1a: an ability of Bob's creature triggers it; cycling a creature card in his hand and tapping his land for mana don't
    @Test
    fun armasaurDrawsOnAnOpponentsCreatureOrLandAbilityOnly() = scenario {
        alice.battlefield(armasaur)
        alice.library("Island", "Island")
        bob.battlefield(imp, "Forest", "Forest", "Forest")
        bob.hand(cyclewing)
        bob.library("Swamp")
        turn(active = bob)
        bob.activates(imp)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            bob.life shouldBe 21
        }
        bob.activates(cyclewing, paying = listOf("Forest", "Forest#1"))
        resolveAll()
        expect {
            bob.hand has "Swamp"
            alice.hand.size shouldBe 1
        }
        assertNull(pending)
    }

    // CR 118.12: Bob's spell targeting Alice is countered when he doesn't pay {1}; his spell targeting her creature doesn't trigger it
    @Test
    fun charmCountersASpellThatTargetsYouUnlessItsControllerPays() = scenario {
        alice.battlefield(charm, bat)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(jab, jab)
        turn(active = bob)
        bob.casts(jab, target = "alice", paying = listOf("Mountain"))
        drive(yes = false)
        expect {
            alice.life shouldBe 20
            bob.graveyard has jab
        }
        bob.casts(jab, target = bat, paying = listOf("Mountain#1"))
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard has bat }
    }

    // CR 303.4a, 601.2i: an Aura spell targeting the Druid makes a 3/3 Beast; one targeting another creature doesn't
    @Test
    fun druidMakesABeastForAnAuraSpellThatTargetsIt() = scenario {
        alice.battlefield(druid, bear, "Forest", "Forest")
        alice.hand(mantle, mantle)
        alice.casts(mantle, target = druid)
        resolveAll()
        expect { alice.battlefield has "Beast Token" }
        alice.casts(mantle, target = bear)
        resolveAll()
        assertEquals(1, state.battlefield.count { id -> state.obj(id)?.let { nameOf(it) } == "Beast Token" })
    }

    // CR 601.2i: a power-5 creature spell: 4 damage to Bob; a power-3 one: nothing; a power-7 one: 4 damage to each opponent and each of their
    // creatures (Bob's bat, Carol's ogre), not to Alice's creatures
    @Test
    fun unsealingDealsDamageForBigCreatureSpells() = scenario(players = 3) {
        alice.battlefield(unsealing, "Forest", "Forest", "Mountain")
        alice.hand(behemoth, brute, titan)
        bob.battlefield(bat)
        carol.battlefield(ogre)
        alice.casts(behemoth)
        resolveAll()
        targets("bob")
        resolveAll()
        expect { bob.life shouldBe 16 }
        alice.casts(brute)
        resolveAll()
        assertNull(pending)
        alice.casts(titan)
        resolveAll()
        expect {
            bob.life shouldBe 12
            carol.life shouldBe 16
            alice.life shouldBe 20
            bob.graveyard has bat
            carol.graveyard has ogre
            alice.battlefield has behemoth
        }
        assertTrue(state.stack.isEmpty())
    }

}
