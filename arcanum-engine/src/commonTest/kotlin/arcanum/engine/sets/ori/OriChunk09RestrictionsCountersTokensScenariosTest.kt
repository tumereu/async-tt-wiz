package arcanum.engine.sets.ori

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Magic Origins chunk 09: limits on attacking, countering, targeting and blocking, changed costs and targets, counterspells and tokens, played. */
class OriChunk09RestrictionsCountersTokensScenariosTest {
    private val serpent = Cards.invent("Tidehulk Serpent", "{4}{U}{U}", "Creature — Serpent",
        "This creature can't attack unless there are seven or more cards in your graveyard.", "6/6")
    private val automaton = Cards.invent("Frail Automaton", "{1}", "Artifact Creature — Construct", "This creature can't attack alone.", "2/1")
    private val stomper = Cards.invent("Ravine Stomper", "{3}{G}{G}{G}", "Creature — Beast",
        "This spell can't be countered.\nTrample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)", "8/8")
    private val orrery = Cards.invent("Wardkeeper's Orrery", "{5}", "Artifact",
        "You have hexproof. (You can't be the target of spells or abilities your opponents control.)\n" +
            "If a creature would deal damage to you, prevent 1 of that damage.")
    private val ghouls = Cards.invent("Hollow of Ghouls", "{B}{B}", "Creature — Horror",
        "This creature can't block.\n{B}{B}, Exile two other creature cards from your graveyard: Return this card from your graveyard to the battlefield.", "3/1")
    private val trickster = Cards.invent("Lodestone Trickster", "{2}{U}", "Creature — Vedalken Wizard",
        "Flash (You may cast this spell any time you could cast an instant.)\n" +
            "When this creature enters, you may change a target of target spell or ability to this creature.", "1/4")
    private val votary = Cards.invent("Votary of the Shrines", "{1}{G}", "Creature — Centaur Shaman",
        "Enchantment spells you cast cost {1} less to cast.\nWhenever you cast an enchantment spell, you gain 1 life.", "2/2")
    private val skysteed = Cards.invent("Skysteed of Tolls", "{2}{W}", "Creature — Pegasus", "Flying\nNoncreature spells cost {1} more to cast.", "2/1")
    private val cinders = Cards.invent("Cinders to Silence", "{2}{U}{U}", "Instant", "Counter target creature spell.\nDraw a card.")
    private val acolyte = Cards.invent("Acolyte of Seven Rings", "{3}{U}{U}", "Creature — Human Wizard", """
        {1}, Exile an instant or sorcery card from your graveyard: Choose one —
        • Counter target noncreature spell unless its controller pays {2}.
        • This creature gets +1/+1 until end of turn.
        • Tap target creature.
        • Untap target creature.
    """, "3/4")
    private val mirroring = Cards.invent("Emberglass Mirroring", "{3}{R}", "Enchantment",
        "Whenever a nontoken creature you control enters, you may pay {R}. If you do, create a token that's a copy of that creature. " +
            "That token gains haste. Exile it at the beginning of the next end step.")
    private val vashks = Cards.invent("Dalia and Joren Vashk", "{2}{R}{R}", "Legendary Creature — Human Artificer",
        "When Dalia and Joren Vashk enters, create two 1/1 colorless Thopter artifact creature tokens with flying.\n" +
            "{2}{R}, Sacrifice an artifact: Dalia and Joren Vashk deals 2 damage to any target.", "2/2")
    private val celebrant = Cards.invent("Celebrant of the Red Rite", "{3}{B}{B}", "Creature — Human Cleric",
        "When this creature enters, create a 5/5 black Demon creature token with flying.\nAt the beginning of your upkeep, you lose 2 life.", "2/2")
    private val seal = Cards.invent("Seal of the Vacant Dais", "{3}{W}{W}", "Enchantment",
        "Whenever you cast an enchantment spell, create a 4/4 white Angel creature token with flying.")
    private val mechanic = Cards.invent("Thopterwing Mechanic", "{2}{R}", "Creature — Human Artificer",
        "When this creature enters, create a 1/1 colorless Thopter artifact creature token with flying.\n" +
            "Artifact creatures you control have haste. (They can attack and {T} as soon as they come under your control.)", "1/3")
    private val lattice = Cards.invent("Thopter Eye Lattice", "{2}{U}{U}", "Enchantment",
        "At the beginning of your upkeep, if you control an artifact, create a 1/1 colorless Thopter artifact creature token with flying.\n" +
            "Whenever one or more artifact creatures you control deal combat damage to a player, draw a card.")
    private val smuggler = Cards.invent("Gearwing Smuggler", "{2}{U}{U}", "Creature — Human Rogue Artificer",
        "When this creature enters, create two 1/1 colorless Thopter artifact creature tokens with flying.\n" +
            "Tap two untapped artifacts you control: Target creature can't be blocked this turn.", "2/2")
    private val upheaval = Cards.invent("Zerrin's Upheaval", "{3}{G}{G}", "Enchantment",
        "Landfall — Whenever a land you control enters, create a 2/2 green Elemental creature token.")

    private val boar = Cards.invent("Bramble Boar O9", "{1}{G}", "Creature — Boar", "", "2/2")
    private val ogre = Cards.invent("Quarry Ogre O9", "{3}{R}", "Creature — Ogre", "", "3/4")
    private val elf = Cards.invent("Glade Elf O9", "{G}", "Creature — Elf", "", "1/1")
    private val hound = Cards.invent("Tin Hound O9", "{1}", "Artifact Creature — Dog", "", "1/1")
    private val ram = Cards.invent("Tin Ram O9", "{1}", "Artifact Creature — Sheep", "", "1/1")
    private val spark = Cards.invent("Stray Spark O9", "{R}", "Instant", "Stray Spark O9 deals 2 damage to any target.")
    private val verse = Cards.invent("Quiet Verse O9", "{1}{U}", "Sorcery", "You gain 2 life.")
    private val dirge = Cards.invent("Low Dirge O9", "{B}", "Sorcery", "Target player loses 2 life.")
    private val shrine = Cards.invent("Mossy Shrine O9", "{1}{G}", "Enchantment", "")
    private val wand = Cards.invent("Ember Wand O9", "{2}", "Artifact", "{T}: This artifact deals 2 damage to any target.")
    private val locket = Cards.invent("Spare Locket O9", "{1}", "Artifact", "Sacrifice this artifact: You gain 1 life.")

    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun Scenario.canActivate(name: String) = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(name) }
    private fun Scenario.tappedLands(name: String, count: Int) = (0 until count).count { state.obj(card(name, it))?.tapped == true }
    private fun Scenario.tokens(player: ScenarioPlayer = alice) =
        state.battlefield.filter { state.obj(it)!!.token && view()[it]!!.controller == player.id }
    private fun Scenario.tokenNames() = tokens().map { nameOf(state.obj(it)!!) }

    // ---- Attacking and blocking

    // CR 508.1c: only its controller's graveyard counts
    @Test
    fun serpentWaitsForSevenCards() = scenario(players = 3) {
        alice.battlefield(serpent)
        alice.graveyard(*lands("Island", 6))
        bob.graveyard(*lands("Island", 7))
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(serpent, defender = "bob") }
    }

    @Test
    fun serpentAttacksWithSevenCards() = scenario {
        alice.battlefield(serpent)
        alice.graveyard(*lands("Island", 7))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(serpent)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 14 }
    }

    // CR 508.1c, 506.5
    @Test
    fun automatonStaysHomeAlone() = scenario {
        alice.battlefield(automaton, boar)
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(automaton) }
    }

    @Test
    fun automatonAttacksInCompany() = scenario {
        alice.battlefield(automaton, boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(automaton, boar)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
    }

    // CR 509.1b: the creature beside it may block, it may not
    @Test
    fun ghoulsCantBlock() = scenario {
        alice.battlefield(ogre)
        bob.battlefield(ghouls, boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(ghouls to ogre) }
    }

    // ---- Countering and targeting

    // CR 101.2, 608.2c: the Stomper can be targeted but isn't countered; the card is drawn all the same
    @Test
    fun stomperIsNotCountered() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield(*lands("Forest", 6))
        bob.hand(stomper)
        alice.battlefield(*lands("Island", 4))
        alice.hand(cinders)
        alice.library("Plains")
        bob.casts(stomper)
        bob.passes()
        alice.casts(cinders, target = stomper)
        playOut()
        expect {
            bob.battlefield has stomper
            alice.graveyard has cinders
            alice.hand has "Plains"
        }
    }

    // CR 701.6a, 608.2c
    @Test
    fun cindersCountersACreatureAndDraws() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield(*lands("Forest", 2))
        bob.hand(boar)
        alice.battlefield(*lands("Island", 4))
        alice.hand(cinders)
        alice.library("Plains")
        bob.casts(boar)
        bob.passes()
        alice.casts(cinders, target = boar)
        playOut()
        expect {
            bob.graveyard has boar
            alice.hand has "Plains"
        }
    }

    // CR 115.1: a sorcery isn't a creature spell
    @Test
    fun cindersNeedsACreatureSpell() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield(*lands("Island", 2))
        bob.hand(verse)
        alice.battlefield(*lands("Island", 4))
        alice.hand(cinders)
        bob.casts(verse)
        bob.passes()
        assertFails { alice.casts(cinders, target = verse) }
    }

    // CR 702.11c: an opponent can't target her
    @Test
    fun orreryKeepsOpponentsFromTargetingYou() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(orrery)
        bob.battlefield("Mountain")
        bob.hand(spark)
        assertFails { bob.casts(spark, target = "alice") }
    }

    // CR 702.11c, 615.1: hexproof isn't shroud, and a spell's damage isn't a creature's
    @Test
    fun orreryLetsYourOwnSpellThrough() = scenario {
        alice.battlefield(orrery, "Mountain")
        alice.hand(spark)
        alice.casts(spark, target = "alice")
        playOut()
        expect { alice.life shouldBe 18 }
    }

    // CR 615.1, 616.1: 1 from each creature's damage (2 + 3 is 1 + 2), and nothing from what a creature deals another player
    @Test
    fun orreryPreventsOneFromEachCreature() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(orrery)
        bob.battlefield(boar, ogre, elf)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(boar), TargetRef.Player(alice.id)), Attack(card(ogre), TargetRef.Player(alice.id)),
            Attack(card(elf), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 17
            carol.life shouldBe 19
        }
    }

    // CR 115.7b: an ability's target becomes the Trickster
    @Test
    fun tricksterDrawsAnAbility() = scenario(players = 3) {
        turn(number = 2, active = bob)
        bob.battlefield(wand)
        alice.battlefield(*lands("Island", 3))
        alice.hand(trickster)
        bob.activates(wand, target = "carol")
        bob.passes()
        carol.passes()
        alice.casts(trickster)
        playOut()
        expect {
            carol.life shouldBe 20
            trickster.view.obj?.damage shouldBe 2
        }
    }

    // CR 603.5: it may be left as it is
    @Test
    fun tricksterMayLeaveTheTarget() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield(wand)
        alice.battlefield(*lands("Island", 3))
        alice.hand(trickster)
        bob.activates(wand, target = "alice")
        bob.passes()
        alice.casts(trickster)
        playOut(may = false)
        expect {
            alice.life shouldBe 18
            trickster.view.obj?.damage shouldBe 0
        }
    }

    // CR 115.7a: a creature is no legal target for "target player", so the target stays
    @Test
    fun tricksterIsNoPlayer() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield("Swamp")
        bob.hand(dirge)
        alice.battlefield(*lands("Island", 3))
        alice.hand(trickster)
        bob.casts(dirge, target = "alice")
        bob.passes()
        alice.casts(trickster)
        playOut()
        expect {
            alice.battlefield has trickster
            alice.life shouldBe 18
        }
    }

    // ---- Costs

    // CR 118.3, 404.1: two creature cards of her own graveyard, never itself, a noncreature card or another player's cards
    @Test
    fun ghoulsReturnForTwoCreatureCards() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(ghouls, boar, elf, verse, ogre)
        alice.activates(ghouls, ability = 0)
        playOut(boar, ogre)
        expect {
            alice.battlefield has ghouls
            alice.exile has boar
            alice.exile has ogre
            alice.graveyard has elf
            alice.graveyard has verse
            card(ghouls).tapped shouldBe false
        }
    }

    @Test
    fun ghoulsNeedCreatureCardsOfYourOwn() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(ghouls, boar, verse)
        bob.graveyard(ogre, elf)
        carol.graveyard(hound, ram)
        assertFalse(canActivate(ghouls), "one other creature card of her own isn't two")
    }

    // CR 601.2f, 603.2: {1} less, and the life comes as the spell is cast
    @Test
    fun votaryHelpsEnchantments() = scenario {
        alice.battlefield(votary, "Forest", "Forest")
        alice.hand(shrine)
        alice.casts(shrine)
        assertEquals(1, tappedLands("Forest", 2))
        playOut()
        expect {
            alice.battlefield has shrine
            alice.life shouldBe 21
        }
    }

    // CR 601.2f: a creature spell costs what it costs and gains nothing
    @Test
    fun votaryHelpsNothingElse() = scenario {
        alice.battlefield(votary, "Forest", "Forest")
        alice.hand(boar)
        alice.casts(boar)
        playOut()
        assertEquals(2, tappedLands("Forest", 2))
        expect { alice.life shouldBe 20 }
    }

    // CR 109.5: "you" is its controller alone
    @Test
    fun votaryDoesNothingForOpponents() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(votary)
        bob.battlefield("Forest", "Forest")
        bob.hand(shrine)
        bob.casts(shrine)
        playOut()
        assertEquals(2, tappedLands("Forest", 2))
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // CR 601.2f: every player's noncreature spells, an artifact creature is a creature spell
    @Test
    fun skysteedTaxesEveryNoncreatureSpell() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(skysteed)
        bob.battlefield(*lands("Island", 5))
        bob.hand(verse, hound)
        bob.casts(verse)
        assertEquals(3, tappedLands("Island", 5))
        playOut()
        bob.casts(hound)
        assertEquals(4, tappedLands("Island", 5))
        playOut()
        expect {
            bob.life shouldBe 22
            bob.battlefield has hound
        }
    }

    @Test
    fun skysteedTaxesItsControllerToo() = scenario {
        alice.battlefield(skysteed, *lands("Island", 3))
        alice.hand(verse)
        alice.casts(verse)
        assertEquals(3, tappedLands("Island", 3))
    }

    // ---- The Acolyte's modes

    /** Bob casts the Verse with [islands] Islands, and Alice answers with the Acolyte's first mode. */
    private fun acolyteAgainstAVerse(islands: Int, check: Scenario.() -> Unit) = scenario {
        turn(number = 2, active = bob)
        bob.battlefield(*lands("Island", islands))
        bob.hand(verse)
        alice.battlefield(acolyte, "Plains")
        alice.graveyard(dirge, boar)
        bob.casts(verse)
        bob.passes()
        alice.activates(acolyte, modes = listOf(0), target = verse)
        playOut()
        check()
    }

    // CR 700.2a, 118.12: the instant or sorcery card is exiled, the creature card stays
    @Test
    fun acolyteCountersAnUnpaidSpell() = acolyteAgainstAVerse(islands = 2) {
        expect {
            bob.graveyard has verse
            bob.life shouldBe 20
            alice.exile has dirge
            alice.graveyard has boar
        }
    }

    @Test
    fun acolyteLetsAPaidSpellResolve() = acolyteAgainstAVerse(islands = 4) {
        assertEquals(4, tappedLands("Island", 4))
        expect { bob.life shouldBe 22 }
    }

    // CR 613.4c
    @Test
    fun acolyteGrows() = scenario {
        alice.battlefield(acolyte, "Plains")
        alice.graveyard(dirge)
        alice.activates(acolyte, modes = listOf(1))
        playOut()
        expect {
            acolyte.power shouldBe 4
            acolyte.toughness shouldBe 5
        }
    }

    // CR 701.26a-b
    @Test
    fun acolyteTapsAndUntaps() = scenario {
        alice.battlefield(acolyte, "Plains", "Plains")
        alice.battlefield(boar, tapped = true)
        alice.graveyard(dirge, verse)
        bob.battlefield(ogre)
        alice.activates(acolyte, modes = listOf(2), target = ogre)
        playOut(dirge)
        alice.activates(acolyte, modes = listOf(3), target = boar)
        playOut(verse)
        expect {
            ogre.tapped shouldBe true
            boar.tapped shouldBe false
            alice.exile has dirge
            alice.exile has verse
        }
    }

    // CR 118.3
    @Test
    fun acolyteNeedsAnInstantOrSorceryCardOfYourOwn() = scenario(players = 3) {
        alice.battlefield(acolyte, "Plains")
        alice.graveyard(boar)
        bob.graveyard(dirge)
        assertFalse(canActivate(acolyte), "no instant or sorcery card in her graveyard")
    }

    // ---- Tokens

    // CR 707.2, 702.10b, 603.7b: one token, though Red mana for another is left: a token doesn't trigger it again
    @Test
    fun mirroringMakesAHastyCopyForTheTurn() = scenario {
        alice.battlefield(mirroring, "Forest", "Mountain", "Mountain")
        alice.hand(elf)
        alice.casts(elf)
        playOut()
        assertEquals(listOf<String?>(elf), tokenNames())
        assertEquals(1, tappedLands("Mountain", 2))
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(tokens().single(), TargetRef.Player(bob.id)))))
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 19 }
        advanceTo(TurnStep.End)
        playOut()
        assertTrue(tokens().isEmpty(), "the token is exiled")
        expect { alice.battlefield has elf }
    }

    // CR 118.12: no payment, no token
    @Test
    fun mirroringNeedsThePayment() = scenario {
        alice.battlefield(mirroring, "Forest", "Mountain")
        alice.hand(elf)
        alice.casts(elf)
        playOut(may = false)
        assertTrue(tokens().isEmpty())
    }

    // CR 603.2, 109.5: another player's creature doesn't trigger it
    @Test
    fun mirroringIgnoresOpponentsCreatures() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(mirroring, "Mountain")
        bob.battlefield("Forest")
        bob.hand(elf)
        bob.casts(elf)
        playOut()
        assertTrue(tokens().isEmpty())
        assertEquals(0, tappedLands("Mountain", 1))
    }

    // CR 608.2h: a creature gone before the ability resolves is copied as it last existed
    @Test
    fun mirroringCopiesACreatureThatDied() = scenario {
        alice.battlefield(mirroring, "Forest", "Mountain", "Mountain")
        alice.hand(elf, spark)
        alice.casts(elf)
        allPass()
        alice.casts(spark, target = elf)
        playOut()
        expect { alice.graveyard has elf }
        assertEquals(listOf<String?>(elf), tokenNames())
    }

    // CR 111.4, 601.2h: a Thopter pays for 2 damage
    @Test
    fun vashksThrowAThopter() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 7))
        alice.hand(vashks)
        alice.casts(vashks)
        playOut()
        assertEquals(listOf<String?>("Thopter Token", "Thopter Token"), tokenNames())
        alice.activates(vashks, target = "carol")
        playOut("Thopter Token")
        assertEquals(1, tokens().size)
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
        }
    }

    // CR 118.3: with no artifact there is nothing to sacrifice
    @Test
    fun vashksNeedAnArtifact() = scenario {
        alice.battlefield(vashks, *lands("Mountain", 3))
        assertFalse(canActivate(vashks))
    }

    // CR 111.4, 503.1a: 2 life in her own upkeep, none in Bob's
    @Test
    fun celebrantBringsADemonAndABill() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.hand(celebrant)
        alice.library(*lands("Island", 3))
        bob.library(*lands("Island", 3))
        alice.casts(celebrant)
        playOut()
        expect {
            "Demon Token".power shouldBe 5
            "Demon Token".toughness shouldBe 5
            "Demon Token" hasKeyword Keyword.Flying
        }
        advanceTo(TurnStep.End, turn = 2)
        expect { alice.life shouldBe 20 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect { alice.life shouldBe 18 }
    }

    // CR 603.2, 603.3b: the Angel comes before the enchantment spell resolves
    @Test
    fun sealAnswersTheCast() = scenario {
        alice.battlefield(seal, "Forest", "Forest")
        alice.hand(shrine)
        alice.casts(shrine)
        allPass()
        assertEquals(listOf<String?>("Angel Token"), tokenNames())
        expect {
            stack has shrine
            "Angel Token".power shouldBe 4
            "Angel Token" hasKeyword Keyword.Flying
        }
    }

    // CR 113.6: on the Stack itself it doesn't work yet
    @Test
    fun sealMissesItsOwnCast() = scenario {
        alice.battlefield(*lands("Plains", 5))
        alice.hand(seal)
        alice.casts(seal)
        playOut()
        expect { alice.battlefield has seal }
        assertTrue(tokens().isEmpty())
    }

    // CR 702.10b, 302.6: the new Thopter attacks at once, the Mechanic, no artifact, has no haste
    @Test
    fun mechanicsThopterAttacksAtOnce() = scenario {
        alice.battlefield(*lands("Mountain", 3))
        alice.hand(mechanic)
        bob.battlefield(hound)
        alice.casts(mechanic)
        playOut()
        expect {
            "Thopter Token" hasKeyword Keyword.Haste
            mechanic lacksKeyword Keyword.Haste
            hound lacksKeyword Keyword.Haste
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Thopter Token")
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 19 }
    }

    private fun Scenario.aliceNextUpkeep() = advanceTo(TurnStep.Upkeep, turn = 3)

    // CR 603.4: with an artifact at the upkeep
    @Test
    fun latticeBuildsBesideAnArtifact() = scenario {
        alice.battlefield(lattice, locket)
        alice.library(*lands("Island", 3))
        bob.library(*lands("Island", 3))
        aliceNextUpkeep()
        playOut()
        assertEquals(listOf<String?>("Thopter Token"), tokenNames())
    }

    // CR 603.4: another player's artifact doesn't count, and nothing triggers
    @Test
    fun latticeNeedsYourArtifact() = scenario {
        alice.battlefield(lattice)
        bob.battlefield(locket)
        alice.library(*lands("Island", 3))
        bob.library(*lands("Island", 3))
        aliceNextUpkeep()
        assertTrue(state.stack.isEmpty())
    }

    // CR 603.4: the condition is checked again as it resolves
    @Test
    fun latticeChecksAgain() = scenario {
        alice.battlefield(lattice, locket)
        alice.library(*lands("Island", 3))
        bob.library(*lands("Island", 3))
        aliceNextUpkeep()
        assertEquals(1, state.stack.size)
        alice.activates(locket)
        playOut()
        assertTrue(tokens().isEmpty())
    }

    // CR 603.2c: two hit Bob and one hits Carol: a card for each player hit; the Elf, no artifact, adds none
    @Test
    fun latticeDrawsOncePerPlayerHit() = scenario(players = 4) {
        alice.battlefield(lattice, hound, ram, automaton, elf)
        alice.library(*lands("Island", 5))
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(hound), TargetRef.Player(bob.id)), Attack(card(ram), TargetRef.Player(bob.id)),
            Attack(card(automaton), TargetRef.Player(carol.id)), Attack(card(elf), TargetRef.Player(dave.id)))))
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            dave.life shouldBe 19
            alice.hand.size shouldBe 2
        }
    }

    // CR 118.3, 302.6: new Thopters can be tapped for it (no {T} cost), tapped ones can't be tapped again; 509.1b
    @Test
    fun smugglerTapsTwoThoptersForAnUnblockableAttack() = scenario {
        alice.battlefield(boar, *lands("Island", 4))
        alice.hand(smuggler)
        bob.battlefield(ogre)
        alice.casts(smuggler)
        playOut()
        alice.activates(smuggler, target = boar)
        playOut("Thopter Token", "Thopter Token")
        assertEquals(2, tokens().count { state.obj(it)!!.tapped })
        assertFalse(canActivate(smuggler), "both artifacts are tapped")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 118.3: one untapped artifact of hers, a tapped one and Bob's aren't enough
    @Test
    fun smugglerNeedsTwoUntappedArtifactsOfYourOwn() = scenario(players = 3) {
        alice.battlefield(smuggler, locket)
        alice.battlefield(wand, tapped = true)
        bob.battlefield(hound, ram)
        assertFalse(canActivate(smuggler))
    }

    // CR 603.2, 207.2c
    @Test
    fun upheavalAnswersYourLand() = scenario {
        alice.battlefield(upheaval)
        alice.hand("Forest")
        alice.plays("Forest")
        playOut()
        assertEquals(listOf<String?>("Elemental Token"), tokenNames())
        expect { "Elemental Token".power shouldBe 2 }
    }

    @Test
    fun upheavalIgnoresOpponentsLands() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(upheaval)
        bob.hand("Forest")
        bob.plays("Forest")
        assertTrue(state.stack.isEmpty())
        assertTrue(tokens().isEmpty())
    }
}
