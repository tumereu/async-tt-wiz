package arcanum.engine.sets.dka

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** DKA chunk 09: discarding, drawing and gaining life by the graveyard, the captains of a creature type, moves between zones, counters, removal
 * from combat, tapping and untapping. */
class DkaChunk09DrawsCaptainsMovesScenariosTest {
    private val cat = Cards.invent("Gutter Cat", "{1}{B}", "Creature — Zombie Cat",
        "When this creature dies, target opponent discards a card at random.", "1/1")
    private val harvest = Cards.invent("Harvest of the Dead", "{5}{G}", "Sorcery", "Draw a card for each creature card in your graveyard.")
    private val whispers = Cards.invent("Whispers from the Crypt", "{2}{U}", "Enchantment",
        "Whenever you cast a spell from your graveyard, draw a card.")
    private val radiance = Cards.invent("Radiance of the Fallen", "{7}{W}", "Sorcery",
        "You gain 2 life for each card in your graveyard, then shuffle your graveyard into your library.")
    private val dryad = Cards.invent("Briarwood Dryad", "{1}{G}", "Creature — Dryad",
        "Forestwalk (This creature can't be blocked as long as defending player controls a Forest.)", "2/2")
    private val gravetide = Cards.invent("Gravetide Captain", "{1}{U}{B}", "Creature — Zombie Soldier", """
        Deathtouch
        Other Zombie creatures you control get +1/+1.
        Whenever another Zombie you control dies, target opponent loses 1 life.
    """, "2/2")
    private val mistveil = Cards.invent("Mistveil Captain", "{1}{W}{U}", "Creature — Spirit Soldier", """
        Flying
        Other Spirit creatures you control get +1/+1 and have hexproof. (They can't be the targets of spells or abilities your opponents control.)
    """, "2/2")
    private val bloodcrest = Cards.invent("Bloodcrest Captain", "{1}{B}{R}", "Creature — Vampire Soldier", """
        First strike
        Other Vampire creatures you control get +1/+1 and have first strike.
    """, "2/2")
    private val thief = Cards.invent("Duskborn Thief", "{3}{B}{B}", "Creature — Vampire Wizard", """
        Flying
        Whenever this creature deals combat damage to a player, that player exiles a card from their hand. You may play that card for as long as it remains exiled.
        Sacrifice a Human: Regenerate this creature.
    """, "3/3")
    private val gravecall = Cards.invent("Gravecall at Midnight", "{2}{B}", "Instant", """
        Put any number of target creature cards from your graveyard on top of your library.
        Draw a card.
    """)
    private val vault = Cards.invent("Vault of Silver Chains", "{3}", "Legendary Artifact", """
        {1}, {T}: Exile target creature you control.
        {7}, {T}: Exile target creature you don't control.
        When Vault of Silver Chains is put into a graveyard from the battlefield, return all cards exiled with it to the battlefield under their owners' control.
    """)
    private val sitting = Cards.invent("Midnight Sitting", "{2}{W}{W}", "Enchantment",
        "At the beginning of each upkeep, you may exile target creature card from your graveyard. If you do, create a token that's a copy of that card, except it's a Spirit in addition to its other types. Exile it at the beginning of the next end step.")
    private val heretic = Cards.invent("Barrow Heretic", "{1}{W}", "Creature — Human Wizard",
        "{T}: Exile target creature card from a graveyard.", "2/2")
    private val rising = Cards.invent("Rising of the Barrows", "{3}{B}{B}{B}", "Sorcery",
        "Return all Zombie creature cards from your graveyard to the battlefield tapped, then destroy all Humans.")
    private val outcast = Cards.invent("Howling Outcast", "{1}{G}", "Creature — Human Rogue",
        "{1}{G}, Sacrifice a Human: Put two +1/+1 counters on target creature.", "2/1")
    private val blademaster = Cards.invent("Redmoon Blademaster", "{1}{R}{R}", "Creature — Vampire Warrior", """
        Double strike (This creature deals both first-strike and regular combat damage.)
        Whenever this creature deals combat damage to a player, put a +1/+1 counter on it.
    """, "1/1")
    private val ooze = Cards.invent("Barrow-Glutton Ooze", "{G}{G}{G}", "Creature — Ooze", """
        Indestructible (Damage and effects that say "destroy" don't destroy this creature.)
        Whenever this creature attacks, put a +1/+1 counter on it.
        Whenever a creature dealt damage by this creature this turn dies, put a +1/+1 counter on this creature.
    """, "1/1")
    private val hollowfen = Cards.invent("Hollowfen Spirit", "{3}{W}", "Creature — Spirit", """
        Flash (You may cast this spell any time you could cast an instant.)
        Flying
        When this creature enters, remove target attacking or blocking creature from combat.
    """, "2/2")
    private val geists = Cards.invent("Oubliette Geists", "{2}{U}{U}", "Creature — Spirit", """
        Flying
        When this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's untap step for as long as you control this creature.
    """, "3/3")
    private val breath = Cards.invent("Wisp of the Breath", "{2}{U}", "Creature — Spirit", """
        Flying
        {U}, {T}: You may tap or untap target creature.
    """, "2/1")
    private val ashes = Cards.invent("Wisp of the Ashes", "{1}{W}", "Creature — Spirit", """
        Flying
        Whenever this creature attacks, you may tap target creature.
    """, "1/1")
    private val vigil = Cards.invent("Vigil Guard", "{2}{W}", "Creature — Human Soldier",
        "Whenever another creature enters, untap this creature.", "2/3")

    private val bear = Cards.invent("Dka09 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dka09 Ox", "{3}{G}", "Creature — Ox", "", "2/4")
    private val elk = Cards.invent("Dka09 Elk", "{3}{G}", "Creature — Elk", "", "3/3")
    private val ghoul = Cards.invent("Dka09 Ghoul", "{0}", "Creature — Zombie", "", "2/2")
    private val shambler = Cards.invent("Dka09 Shambler", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val priest = Cards.invent("Dka09 Risen Priest", "{1}{B}", "Creature — Zombie Human", "When this creature dies, you gain 1 life.", "1/1")
    private val sprite = Cards.invent("Dka09 Sprite", "{W}", "Creature — Spirit", "", "1/1")
    private val thrall = Cards.invent("Dka09 Thrall", "{B}", "Creature — Vampire", "", "1/1")
    private val villager = Cards.invent("Dka09 Villager", "{W}", "Creature — Human Peasant", "", "1/1")
    private val pilgrim = Cards.invent("Dka09 Pilgrim", "{W}", "Creature — Human Cleric", "", "1/1")
    private val guard = Cards.invent("Dka09 Guard", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val grove = Cards.invent("Dka09 Grove", null, "Land — Forest Plains", "({T}: Add {G} or {W}.)")
    private val relic = Cards.invent("Dka09 Relic", "{0}", "Artifact", "")
    private val echo = Cards.invent("Dka09 Echo", "{0}", "Instant", """
        You gain 1 life.
        Flashback {0} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
    """)
    private val gift = Cards.invent("Dka09 Gift", "{G}", "Sorcery", "You gain 2 life.")
    private val slay = Cards.invent("Dka09 Slay", "{0}", "Instant", "Destroy target creature.")
    private val shatter = Cards.invent("Dka09 Shatter", "{0}", "Instant", "Destroy target artifact.")
    private val rouse = Cards.invent("Dka09 Rouse", "{0}", "Instant", "Untap target artifact.")
    private val withdraw = Cards.invent("Dka09 Withdraw", "{0}", "Instant", "Return target permanent you control to its owner's hand.")
    private val claim = Cards.invent("Dka09 Claim", "{0}", "Sorcery", "Gain control of target creature.")
    private val swell = Cards.invent("Dka09 Swell", "{0}", "Instant", "Target creature gets +0/+2 until end of turn.")
    private val wrath = Cards.invent("Dka09 Wrath", "{0}", "Sorcery", "Destroy all creatures.")

    private val plus = CounterKind.PowerToughness(1, 1)

    private fun Scenario.lives() = players.map { it.life }

    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })

    /** [player] attacks [defender] (the next player by default) with [names], and everyone passes on until the blocks are declared. */
    private fun Scenario.attackToBlocks(player: ScenarioPlayer, vararg names: String, defender: String? = null) {
        advanceTo(TurnStep.DeclareAttackers)
        player.attacks(*names, defender = defender)
        resolveAll()
        allPass()
        assertEquals(TurnStep.DeclareBlockers, state.turn.step)
    }

    // ---- The graveyard counted, and cast from

    // CR 701.9b, 603.3d: one card of the chosen opponent's hand, picked at random among all of it
    @Test
    fun theCatTakesARandomCardFromTheChosenOpponent() = scenario(players = 3) {
        alice.battlefield(cat)
        alice.hand(slay)
        bob.hand(elk)
        carol.hand(bear, ox, relic)
        random({ kind ->
            assertEquals(setOf(card(bear), card(ox), card(relic)), (kind as RandomKind.Objects).among.toSet())
            Answer.RandomObjects(listOf(card(ox)))
        })
        alice.casts(slay, target = cat)
        resolveAll()
        targets("carol")
        resolveAll()
        expect {
            carol.graveyard.names shouldBe listOf<String?>(ox)
            carol.hand.size shouldBe 2
            bob.hand has elk
        }
    }

    // CR 121.1: three creature cards, not the artifact card, the spell itself or an opponent's creature card
    @Test
    fun theHarvestDrawsForYourCreatureCards() = scenario {
        lands(alice, "Forest", 6)
        alice.hand(harvest)
        alice.graveyard(bear, ox, ghoul, relic)
        alice.library("Island", "Swamp", "Plains", "Mountain")
        bob.graveyard(elk)
        alice.casts(harvest)
        resolveAll()
        expect {
            alice.hand.size shouldBe 3
            alice.library.names shouldBe listOf<String?>("Mountain")
        }
    }

    // CR 601.2i, 702.34a: a spell cast from your hand doesn't count, nor an opponent's from theirs; the draw comes before the spell resolves
    @Test
    fun theWhispersFollowYourSpellsFromTheGraveyard() = scenario {
        alice.battlefield(whispers)
        alice.hand(echo)
        alice.library("Island", "Swamp", "Plains")
        bob.graveyard(echo)
        alice.casts(echo)
        resolveAll()
        expect { alice.hand.size shouldBe 0 }
        alice.casts(echo)
        allPass()
        expect {
            alice.hand has "Island"
            alice.life shouldBe 21
            stack has echo
        }
        resolveAll()
        alice.passes()
        bob.casts(echo)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            lives() shouldBe listOf(22, 21)
        }
    }

    // CR 608.2c, 608.2n: every card counts, the spell not among them: it is put into the graveyard only once the others are shuffled away
    @Test
    fun theRadianceCountsThenEmptiesTheGraveyard() = scenario {
        lands(alice, "Plains", 8)
        alice.hand(radiance)
        alice.graveyard(bear, slay, relic)
        alice.library("Island")
        bob.graveyard(elk)
        alice.casts(radiance)
        resolveAll()
        expect {
            lives() shouldBe listOf(26, 20)
            alice.graveyard.names shouldBe listOf<String?>(radiance)
            alice.library.size shouldBe 4
            alice.library has bear
            bob.graveyard has elk
        }
    }

    // ---- Forestwalk

    // CR 702.14c: any land with the Forest type, of the player it attacks
    @Test
    fun theDryadWalksThroughADualForest() = scenario(players = 3) {
        alice.battlefield(dryad)
        bob.battlefield(grove, ox)
        carol.battlefield("Plains", elk)
        attackToBlocks(alice, dryad, defender = "bob")
        assertFailsWith<IllegalArgumentException> { bob.blocks(ox to dryad) }
    }

    // CR 702.14c: neither the attacker's own Forest nor another opponent's helps it
    @Test
    fun theDryadIsBlockedWhereNoForestStands() = scenario(players = 3) {
        alice.battlefield(dryad, "Forest")
        bob.battlefield("Forest", ox)
        carol.battlefield("Plains", elk)
        attackToBlocks(alice, dryad, defender = "carol")
        carol.blocks(elk to dryad)
        advanceTo(TurnStep.PostcombatMain)
        expect { alice.graveyard has dryad }
    }

    // ---- The captains

    // CR 613.4c, 603.10a: dying at the same time the Captain sees the other two Zombies die, not itself, the Bear or an opponent's Zombie
    @Test
    fun gravetideLeadsAndAvengesItsZombies() = scenario(players = 3) {
        alice.battlefield(gravetide, ghoul, shambler, bear)
        alice.hand(wrath)
        bob.battlefield(priest)
        expect {
            ghoul.power shouldBe 3
            shambler.toughness shouldBe 3
            gravetide.power shouldBe 2
            bear.power shouldBe 2
            priest.power shouldBe 1
        }
        alice.casts(wrath)
        playOut("carol")
        expect {
            alice.graveyard has gravetide
            // the Priest's own ability gave Bob 1 life
            lives() shouldBe listOf(20, 21, 18)
        }
    }

    // CR 702.11b: the Sprite can't be an opponent's target while the Captain is there, the Captain can, and its controller may target both
    @Test
    fun mistveilShieldsOnlyTheOthers() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(mistveil, sprite)
        alice.hand(swell)
        bob.battlefield(bear)
        bob.hand(slay, slay)
        bob.passes()
        alice.casts(swell, target = sprite)
        resolveAll()
        expect {
            sprite.power shouldBe 2
            sprite.toughness shouldBe 4
            mistveil.power shouldBe 2
            mistveil lacksKeyword Keyword.Hexproof
        }
        bob.casts(slay)
        assertEquals(setOf(target(mistveil), target(bear)), decision<Decision.Targets>().options.toSet())
        targets(mistveil)
        resolveAll()
        expect {
            alice.graveyard has mistveil
            sprite lacksKeyword Keyword.Hexproof
        }
        bob.casts(slay, target = sprite)
        resolveAll()
        expect { alice.graveyard has sprite }
    }

    // CR 613.4c, 702.11b: each Captain is another Spirit to the other
    @Test
    fun twoCaptainsShieldEachOther() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(mistveil, mistveil)
        bob.battlefield(bear, ox)
        bob.hand(slay)
        expect {
            card(mistveil, 0).power shouldBe 3
            card(mistveil, 1).power shouldBe 3
            card(mistveil, 0) hasKeyword Keyword.Hexproof
            card(mistveil, 1) hasKeyword Keyword.Hexproof
        }
        bob.casts(slay)
        assertEquals(setOf(target(bear), target(ox)), decision<Decision.Targets>().options.toSet())
    }

    // CR 702.7b: the 1/1 Vampire, a 2/2 with first strike, kills the Bear unharmed
    @Test
    fun bloodcrestTeachesItsVampiresToStrikeFirst() = scenario {
        alice.battlefield(bloodcrest, thrall)
        bob.battlefield(bear)
        attackToBlocks(alice, thrall)
        bob.blocks(bear to thrall)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.graveyard has bear
            alice.battlefield has thrall
            bloodcrest.power shouldBe 2
        }
    }

    // ---- Duskborn Thief

    // CR 608.2d: the damaged player chooses; CR 305.2: the stolen land is that turn's land, played under your control
    @Test
    fun theThiefsVictimChoosesAndTheLandIsPlayed() = scenario {
        alice.battlefield(thief)
        alice.hand("Island")
        bob.hand("Swamp", elk)
        attackToBlocks(alice, thief)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, asked.player)
        assertEquals(setOf(card("Swamp"), card(elk)), asked.options.toSet())
        bob.chooses("Swamp")
        resolveAll()
        expect {
            bob.life shouldBe 17
            bob.exile has "Swamp"
            bob.hand has elk
        }
        advanceTo(TurnStep.PostcombatMain)
        alice.plays("Swamp")
        expect { "Swamp".controller shouldBe alice.id }
        assertFailsWith<IllegalArgumentException> { alice.plays("Island") }
    }

    // CR 611.2a: the permission outlasts the Thief, and the mana is still owed
    @Test
    fun theStolenCardStaysPlayableWithoutTheThief() = scenario(players = 3) {
        alice.battlefield(thief, "Forest")
        alice.hand(slay)
        bob.hand(ox)
        carol.hand(gift)
        attackToBlocks(alice, thief, defender = "carol")
        advanceTo(TurnStep.CombatDamage)
        playOut(gift)
        expect {
            carol.exile has gift
            bob.hand has ox
        }
        alice.casts(slay, target = thief)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(gift)
        resolveAll()
        expect {
            lives() shouldBe listOf(22, 20, 17)
            "Forest".tapped shouldBe true
            carol.graveyard has gift
        }
    }

    // CR 701.21a, 701.19a: only your own Humans can be sacrificed; the next destruction is replaced, and the Thief is tapped
    @Test
    fun aHumanKeepsTheThiefAlive() = scenario {
        alice.battlefield(thief, villager, pilgrim, bear)
        alice.hand(slay)
        bob.battlefield(guard)
        alice.activates(thief)
        assertEquals(setOf(card(villager), card(pilgrim)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(villager)
        resolveAll()
        alice.casts(slay, target = thief)
        resolveAll()
        expect {
            alice.graveyard has villager
            alice.battlefield has pilgrim
            alice.battlefield has thief
            thief.tapped shouldBe true
        }
    }

    // ---- Gravecall at Midnight

    // CR 401.4: you order the cards, and draw the one on top
    @Test
    fun theGravecallDrawsTheCardPutOnTop() = scenario {
        lands(alice, "Swamp", 3)
        alice.hand(gravecall)
        alice.graveyard(bear, ox, relic)
        alice.library("Island")
        alice.casts(gravecall, targets = listOf(bear, ox))
        resolveAll()
        alice.chooses(ox, bear)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf<String?>(ox)
            alice.library.names shouldBe listOf<String?>(bear, "Island")
            alice.graveyard has relic
        }
    }

    // CR 115.1: only creature cards of your own graveyard; CR 608.2b: with its only target gone the spell doesn't resolve, so no card is drawn
    @Test
    fun theHereticSilencesTheGravecall() = scenario {
        lands(alice, "Swamp", 3)
        alice.hand(gravecall)
        alice.graveyard(bear, ox, relic)
        alice.library("Island")
        bob.battlefield(heretic)
        bob.graveyard(elk)
        alice.casts(gravecall)
        assertEquals(setOf(target(bear), target(ox)), decision<Decision.Targets>().options.toSet())
        targets(bear)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        alice.passes()
        bob.activates(heretic, target = bear)
        resolveAll()
        expect {
            alice.exile has bear
            alice.graveyard has ox
            alice.hand.size shouldBe 0
            alice.library.size shouldBe 1
            heretic.tapped shouldBe true
        }
    }

    // ---- Vault of Silver Chains

    // CR 607.2a, 110.2a: what either ability exiled comes back, each to its owner
    @Test
    fun theVaultFreesEveryoneItHolds() = scenario {
        alice.battlefield(vault, bear)
        lands(alice, "Plains", 8)
        alice.hand(rouse, shatter)
        bob.battlefield(elk)
        alice.activates(vault, ability = 0, target = bear)
        resolveAll()
        alice.casts(rouse, target = vault)
        resolveAll()
        alice.activates(vault, ability = 1, target = elk)
        resolveAll()
        expect {
            alice.exile has bear
            bob.exile has elk
        }
        alice.casts(shatter, target = vault)
        resolveAll()
        expect {
            alice.graveyard has vault
            bear.controller shouldBe alice.id
            elk.controller shouldBe bob.id
        }
    }

    // CR 607.2a, 608.2c: destroyed in response, the Vault frees nothing yet, and the creature exiled afterwards never comes back
    @Test
    fun aVaultBrokenTooEarlyFreesNobody() = scenario {
        alice.battlefield(vault, bear, "Plains")
        alice.hand(shatter)
        alice.activates(vault, ability = 0, target = bear)
        alice.casts(shatter, target = vault)
        resolveAll()
        expect {
            alice.graveyard has vault
            alice.exile has bear
            alice.battlefield lacks bear
        }
    }

    // ---- Midnight Sitting

    // CR 603.2b: in an opponent's upkeep too; CR 707.9b: a Spirit besides what it was; CR 603.7c: gone at that turn's end step, the card still exiled
    @Test
    fun theSittingCallsASpiritForATurn() = scenario {
        alice.battlefield(sitting)
        alice.graveyard(elk, bear, slay)
        bob.library("Forest", "Forest")
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(setOf(target(elk), target(bear)), decision<Decision.Targets>().options.toSet())
        playOut(elk)
        expect {
            alice.exile has elk
            tokens(elk).size shouldBe 1
            elk.controller shouldBe alice.id
            elk.power shouldBe 3
            elk.subtypes.toSet() shouldBe setOf(Subtype("Elk"), Subtype("Spirit"))
        }
        advanceTo(TurnStep.PostcombatMain)
        expect { tokens(elk).size shouldBe 1 }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            tokens(elk).size shouldBe 0
            alice.exile has elk
        }
    }

    // CR 118.12: declined, the card stays and no token is made
    @Test
    fun theSittingMayBeDeclined() = scenario {
        alice.battlefield(sitting)
        alice.graveyard(elk, bear)
        bob.library("Forest", "Forest")
        advanceTo(TurnStep.Upkeep, turn = 2)
        playOut(elk, may = false)
        expect {
            alice.graveyard has elk
            alice.graveyard has bear
            tokens(elk).size shouldBe 0
        }
    }

    // CR 608.2b: the card exiled in response is no target any more
    @Test
    fun theHereticBreaksTheSitting() = scenario {
        alice.battlefield(sitting)
        alice.graveyard(elk)
        bob.battlefield(heretic)
        bob.library("Forest", "Forest")
        advanceTo(TurnStep.Upkeep, turn = 2)
        targetsIfAsked(elk)
        bob.activates(heretic, target = elk)
        resolveAll()
        expect {
            alice.exile has elk
            tokens(elk).size shouldBe 0
        }
    }

    // ---- Rising of the Barrows

    // CR 608.2c: the returned Zombie Human is on the battlefield when all Humans are destroyed; only your graveyard gives up its Zombies
    @Test
    fun theRisingReturnsZombiesThenKillsHumans() = scenario {
        lands(alice, "Swamp", 6)
        alice.battlefield(villager)
        alice.hand(rising)
        alice.graveyard(ghoul, shambler, priest, bear)
        bob.battlefield(guard, elk)
        bob.graveyard(cat)
        alice.casts(rising)
        resolveAll()
        expect {
            ghoul.tapped shouldBe true
            shambler.tapped shouldBe true
            alice.battlefield has ghoul
            alice.battlefield has shambler
            alice.graveyard has priest
            alice.graveyard has bear
            alice.graveyard has villager
            bob.graveyard has guard
            bob.graveyard has cat
            bob.battlefield has elk
            // the Priest died, so it had returned
            lives() shouldBe listOf(21, 20)
        }
    }

    // ---- Counters

    // CR 701.21a (audit): the opponent's Human isn't offered; the Outcast itself is, and its ability resolves without it (CR 113.7a)
    @Test
    fun theOutcastMaySacrificeOnlyYourHumans() = scenario {
        alice.battlefield(outcast, villager, bear, "Forest", "Forest")
        bob.battlefield(guard)
        alice.activates(outcast, target = bear)
        assertEquals(setOf(card(outcast), card(villager)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(outcast)
        playOut()
        expect {
            alice.graveyard has outcast
            alice.battlefield has villager
            bob.battlefield has guard
            bear.counters(plus) shouldBe 2
            bear.power shouldBe 4
        }
    }

    // CR 510.4, 702.4b: the counter from the first combat damage step adds to the second
    @Test
    fun theBlademasterGrowsBetweenItsStrikes() = scenario {
        alice.battlefield(blademaster)
        attackToBlocks(alice, blademaster)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.life shouldBe 19
            blademaster.counters(plus) shouldBe 1
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 17
            blademaster.counters(plus) shouldBe 2
        }
    }

    // CR 702.12b, 704.5g: lethal damage doesn't destroy the Ooze; CR 603.10a: the Ox it damaged dies later in the turn, the Elk it never touched
    // gives nothing
    @Test
    fun theOozeFeedsOnWhatItDamaged() = scenario {
        alice.battlefield(ooze)
        alice.hand(slay, slay)
        bob.battlefield(ox, elk)
        attackToBlocks(alice, ooze)
        expect { ooze.power shouldBe 2 }
        bob.blocks(ox to ooze)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.battlefield has ooze
            bob.battlefield has ox
            ooze.counters(plus) shouldBe 1
        }
        alice.casts(slay, target = elk)
        resolveAll()
        expect { ooze.counters(plus) shouldBe 1 }
        alice.casts(slay, target = ox)
        resolveAll()
        expect { ooze.counters(plus) shouldBe 2 }
    }

    // ---- Hollowfen Spirit

    // CR 506.4, 702.8a: flashed in on another player's turn, it takes the attacker out of combat, tapped and harmless
    @Test
    fun theHollowfenSpiritCallsOffAnAttacker() = scenario {
        turn(number = 2, active = bob)
        lands(alice, "Plains", 4)
        alice.hand(hollowfen)
        bob.battlefield(elk)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(elk)
        bob.passes()
        alice.casts(hollowfen)
        playOut(elk)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.battlefield has hollowfen
            lives() shouldBe listOf(20, 20)
            elk.tapped shouldBe true
        }
    }

    // CR 509.1h: the attacker stays blocked though its blocker is gone from combat, so it deals no damage, and is dealt none
    @Test
    fun anAttackerStaysBlockedWithoutItsBlocker() = scenario {
        lands(alice, "Plains", 4)
        alice.battlefield(bear)
        alice.hand(hollowfen)
        bob.battlefield(elk)
        attackToBlocks(alice, bear)
        bob.blocks(elk to bear)
        alice.casts(hollowfen)
        resolveAll()
        assertEquals(setOf(target(bear), target(elk)), decision<Decision.Targets>().options.toSet())
        targets(elk)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.battlefield has bear
            bob.battlefield has elk
            lives() shouldBe listOf(20, 20)
        }
    }

    // ---- Tapping and untapping

    // CR 611.2b: back in its owner's hand, the Geists hold nothing; CR 502.3: the Elk untaps only in its controller's next untap step
    @Test
    fun theGeistsHoldACreatureAsLongAsTheyStay() = scenario {
        lands(alice, "Island", 4)
        alice.hand(geists, withdraw)
        alice.library("Forest", "Forest")
        bob.battlefield(elk)
        bob.library("Forest", "Forest")
        alice.casts(geists)
        playOut(elk)
        expect { elk.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { elk.tapped shouldBe true }
        bob.passes()
        alice.casts(withdraw, target = geists)
        resolveAll()
        expect {
            alice.hand has geists
            elk.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { elk.tapped shouldBe false }
    }

    // CR 611.2b: it lasts for as long as you control them, not as long as they are on the battlefield
    @Test
    fun theGeistsLetGoUnderAnotherPlayer() = scenario {
        lands(alice, "Island", 4)
        alice.hand(geists)
        alice.library("Forest", "Forest")
        bob.battlefield(elk)
        bob.hand(claim)
        bob.library("Forest", "Forest")
        alice.casts(geists)
        playOut(elk)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { elk.tapped shouldBe true }
        bob.casts(claim, target = geists)
        resolveAll()
        expect { geists.controller shouldBe bob.id }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { elk.tapped shouldBe false }
    }

    // CR 608.2d: tap or untap is chosen as the ability resolves
    @Test
    fun theBreathUntapsYourCreature() = scenario {
        alice.battlefield(breath, "Island")
        alice.battlefield(bear, tapped = true)
        bob.battlefield(elk)
        alice.activates(breath, target = bear)
        playOut(options = listOf("untap"))
        expect {
            bear.tapped shouldBe false
            breath.tapped shouldBe true
        }
    }

    // CR 608.2d, 608.2c: the other choice, and neither
    @Test
    fun theBreathMayDoNothing() = scenario {
        alice.battlefield(breath, "Island")
        bob.battlefield(elk)
        alice.activates(breath, target = elk)
        playOut(may = false)
        expect {
            elk.tapped shouldBe false
            breath.tapped shouldBe true
        }
    }

    // CR 701.26a
    @Test
    fun theBreathTapsAnOpponentsCreature() = scenario {
        alice.battlefield(breath, "Island")
        bob.battlefield(elk)
        alice.activates(breath, target = elk)
        playOut(options = listOf("tap"))
        expect { elk.tapped shouldBe true }
    }

    // CR 508.3a, 509.1a: the creature tapped as the Wisp attacks can't block
    @Test
    fun theAshesTapABlocker() = scenario {
        alice.battlefield(ashes, bear)
        bob.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ashes, bear)
        playOut(ox)
        expect { ox.tapped shouldBe true }
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 17 }
    }

    // CR 603.5: declined, the target stays untapped and may block
    @Test
    fun theAshesMayLeaveTheBlocker() = scenario {
        alice.battlefield(ashes, bear)
        bob.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ashes, bear)
        playOut(ox, may = false)
        expect { ox.tapped shouldBe false }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to bear)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 19 }
    }

    // CR 603.6a: an opponent's creature wakes the Guard, an artifact doesn't
    @Test
    fun theVigilGuardWakesForAnyCreature() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(vigil, tapped = true)
        bob.hand(relic, ghoul)
        bob.casts(relic)
        resolveAll()
        expect { vigil.tapped shouldBe true }
        bob.casts(ghoul)
        resolveAll()
        expect { vigil.tapped shouldBe false }
    }
}
