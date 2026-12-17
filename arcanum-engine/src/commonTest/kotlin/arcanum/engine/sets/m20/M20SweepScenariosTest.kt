package arcanum.engine.sets.m20

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test

/** M20 sweep: siblings of the set's fixes, played. "If you don't put it onto the battlefield" after an optional put inside a condition
 * (Risen Reef); "that player" named only through "an opponent controls" on another part of the event (Leyline of Combustion); "dealt damage
 * this way / by this" as this damage only and a dying permanent of any type (Chandra's "dealt damage this way"); and "if they do" / "that
 * card" naming what an earlier instruction did. Invented cards with real cards' oracle wordings. */
class M20SweepScenariosTest {
    // --- an optional put inside a condition, then "if you don't put it" (Risen Reef's class)
    private val rebirth = Cards.invent("Second Dawning M20sw", "{G}{W}{U}", "Instant", """
        Choose target permanent card in your graveyard. If it has mana value 3 or less, you may put it onto the battlefield. If you don't put it onto the battlefield, put it into your hand.
        You gain 3 life.
    """.trimIndent())
    private val beast = Cards.invent("Burrow Beast M20sw", "{1}{G}{U}", "Creature — Beast", """
        {1}, {T}: Look at the top card of your library. If it's a land card, you may put it onto the battlefield. If you don't put the card onto the battlefield, put it into your hand.
    """.trimIndent(), "2/3")
    private val cub = Cards.invent("Moss Cub M20sw", "{1}{G}", "Creature — Bear", "", "2/2")

    /** Put onto the battlefield, so not put into the hand too. */
    // CR 608.2c, 118.12
    @Test
    fun anAcceptedPutInsideAConditionIsNotFollowedByTheHand() = scenario {
        alice.graveyard(cub)
        alice.hand(rebirth)
        alice.castsWithoutCosts(rebirth, target = cub)
        resolveAll()
        playOut(may = true)
        expect {
            alice.battlefield has cub
            alice.life shouldBe 23
        }
    }

    /** Declined: the card goes into the hand. */
    // CR 608.2c
    @Test
    fun aDeclinedPutInsideAConditionSendsTheCardToTheHand() = scenario {
        alice.graveyard(cub)
        alice.hand(rebirth)
        alice.castsWithoutCosts(rebirth, target = cub)
        resolveAll()
        playOut(may = false)
        expect { alice.hand has cub }
    }

    /** The activated ability's "the card" wording: the land put onto the battlefield isn't also put into the hand. */
    // CR 608.2c, 118.12
    @Test
    fun anActivatedLookPutsAnAcceptedLandOnlyOntoTheBattlefield() = scenario {
        alice.battlefield(beast, "Forest")
        alice.library("Plains", "Island")
        alice.activatesWithoutCosts(beast)
        resolveAll()
        playOut(may = true)
        expect {
            alice.hand.names shouldBe emptyList()
            alice.battlefield.names.count { it == "Plains" } shouldBe 1
        }
    }

    // --- "that player": the player named through "an opponent controls" (Leyline of Combustion's class)
    private val truthSeeker = Cards.invent("Sora, Grudge Keeper M20sw", "{3}{W}", "Legendary Creature — Human Samurai",
        "Whenever a source an opponent controls deals damage to you, that player sacrifices a permanent of their choice.", "2/2")
    private val reckoner = Cards.invent("Scale Warden M20sw", "{3}{W}{W}", "Creature — Dragon",
        "Whenever a Dragon you control becomes the target of a spell or ability an opponent controls, destroy target nonland permanent that player controls.", "4/4")
    private val purge = Cards.invent("Mind Backlash M20sw", "{1}{U}", "Sorcery",
        "Target creature gets -1/-1 until end of turn.\nWhen a spell or ability an opponent controls causes you to discard this card, that player loses 5 life.")
    private val zap = Cards.invent("Sudden Zap M20sw", "{R}", "Instant", "This spell deals 2 damage to any target.")
    private val snare = Cards.invent("Quick Snare M20sw", "{U}", "Instant", "Tap target creature.")
    private val rip = Cards.invent("Mind Rip M20sw", "{B}", "Sorcery", "Target player discards a card.")
    private val bobBear = Cards.invent("Ember Bear M20sw", "{1}{R}", "Creature — Bear", "", "2/2")
    private val carolBear = Cards.invent("Frost Bear M20sw", "{1}{U}", "Creature — Bear", "", "2/2")

    /** Bob's spell damages Alice: Bob, the source's controller, sacrifices; not Alice, the damaged player. */
    // CR 115.10, 120.3, 701.21a
    @Test
    fun damageFromAnOpponentsSourceMakesThatSourcesControllerSacrifice() = scenario(players = 3) {
        alice.battlefield(truthSeeker)
        bob.battlefield(bobBear)
        carol.battlefield(carolBear)
        bob.hand(zap)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(zap, target = "alice")
        playOut(bobBear)
        expect {
            alice.life shouldBe 18
            bob.graveyard has bobBear
            alice.battlefield has truthSeeker
            carol.battlefield has carolBear
        }
    }

    /** Bob's spell targets Alice's Dragon: the target is a nonland permanent Bob controls, not Carol's. */
    // CR 115.10, 608.2h
    @Test
    fun aTargetThatPlayerControlsIsAPermanentOfTheTargetingSpellsController() = scenario(players = 3) {
        alice.battlefield(reckoner)
        bob.battlefield(bobBear)
        carol.battlefield(carolBear)
        bob.hand(snare)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(snare, target = reckoner)
        playOut(carolBear, bobBear)
        expect {
            bob.graveyard has bobBear
            carol.battlefield has carolBear
        }
    }

    /** Bob's spell makes Alice discard the card: Bob, the spell's controller, loses 5 life. */
    // CR 115.10, 608.2h, 701.9a
    @Test
    fun aDiscardCausedByAnOpponentsSpellMakesThatSpellsControllerLoseLife() = scenario(players = 3) {
        alice.hand(purge)
        bob.hand(rip)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(rip, target = "alice")
        playOut(purge)
        expect {
            alice.graveyard has purge
            bob.life shouldBe 15
            alice.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // --- "dealt damage this way" / "dealt damage by this": this damage only, any permanent dying (Chandra's class)
    private val torch = Cards.invent("Kindle the Keep", "{1}{R}", "Instant", """
        Kindle the Keep deals 2 damage to target creature or planeswalker.
        If a permanent dealt damage by Kindle the Keep would die this turn, exile it instead.
    """.trimIndent())
    private val walker = Cards.invent("Ilsa, Hearth Keeper M20sw", "{2}{W}", "Legendary Planeswalker — Ilsa", "[+1]: You gain 1 life.", loyalty = "2")
    private val tapper = Cards.invent("Jolt Sentry M20sw", "{2}{R}", "Creature — Human Shaman", """
        {1}: This creature deals 1 damage to target creature.
        {2}: This creature deals 1 damage to target creature. Tap each creature dealt damage this way.
    """.trimIndent(), "1/1")
    private val wallA = Cards.invent("Granite Wall M20sw", "{2}{W}", "Creature — Wall", "Defender", "0/5")
    private val wallB = Cards.invent("Basalt Wall M20sw", "{2}{W}", "Creature — Wall", "Defender", "0/5")

    /** A planeswalker put into the graveyard by losing its loyalty dies too, so it's exiled instead. */
    // CR 700.4, 614.1a, 704.5i
    @Test
    fun aPlaneswalkerDealtDamageByTheSpellIsExiledInsteadOfDying() = scenario {
        alice.hand(torch)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 2))
        alice.castsWithoutCosts(torch, target = walker)
        resolveAll()
        expect { bob.exile has walker }
    }

    /** "Tap each creature dealt damage this way" on a permanent's ability: only the creature this activation damaged, not one the same
     * creature damaged earlier in the turn. */
    // CR 608.2c, 120.1
    @Test
    fun onlyTheCreatureThisAbilityDamagedIsTapped() = scenario {
        alice.battlefield(tapper)
        bob.battlefield(wallA, wallB)
        alice.activatesWithoutCosts(tapper, ability = 0, target = wallA)
        resolveAll()
        alice.activatesWithoutCosts(tapper, ability = 1, target = wallB)
        resolveAll()
        expect {
            wallB.tapped shouldBe true
            wallA.tapped shouldBe false
        }
    }

    // --- "if they do" / "that card" after another player's action
    private val shovel = Cards.invent("Gravedigger's Spade M20sw", "{2}{B}", "Artifact — Equipment", """
        Whenever equipped creature attacks, defending player sacrifices a creature of their choice. If they do, you create a 2/2 black Zombie creature token.
        Equip {4}
    """.trimIndent())
    private val fiend = Cards.invent("Shade of Secrets M20sw", "{2}{B}", "Creature — Vampire", """
        Whenever this creature deals combat damage to a player, that player exiles a card from their hand. You may play that card for as long as it remains exiled.
    """.trimIndent(), "3/3")
    private val raider = Cards.invent("Marsh Raider M20sw", "{1}{B}", "Creature — Human", "", "2/2")
    private val gift = Cards.invent("Small Gift M20sw", "{G}", "Sorcery", "You gain 2 life.")

    /** Bob sacrificed a creature, so Alice creates the token. */
    // CR 608.2c, 701.21a
    @Test
    fun ifTheyDoAfterADefendersSacrificeCreatesTheToken() = scenario {
        alice.battlefield(shovel, raider)
        bob.battlefield(bobBear)
        attach(shovel, raider)
        hits(raider, picks = listOf(bobBear))
        expect {
            bob.graveyard has bobBear
            alice.battlefield.names.count { it == "Zombie Token" } shouldBe 1
        }
    }

    /** Bob has no creature to sacrifice, so no token. */
    // CR 608.2c
    @Test
    fun ifTheyDoWithNothingSacrificedCreatesNoToken() = scenario {
        alice.battlefield(shovel, raider)
        attach(shovel, raider)
        hits(raider)
        expect { alice.battlefield.names.count { it == "Zombie Token" } shouldBe 0 }
    }

    /** The card Bob exiled is the one Alice may play. */
    // CR 608.2c, 400.7
    @Test
    fun theCardTheDamagedPlayerExiledIsPlayableByYou() = scenario {
        alice.battlefield(fiend, "Forest")
        bob.hand(gift)
        hits(fiend, picks = listOf(gift))
        expect { bob.exile has gift }
        advanceTo(arcanum.api.TurnStep.PostcombatMain)
        alice.casts(gift)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }
}
