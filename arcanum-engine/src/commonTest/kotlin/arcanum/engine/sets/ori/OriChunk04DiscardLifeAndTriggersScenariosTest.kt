package arcanum.engine.sets.ori

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Magic Origins chunk 04: discards and life lost by a number, choices made for every player, a name chosen from revealed hands, everything
 * shuffled away, and triggers on other players' cards and permanents, with three players. */
class OriChunk04DiscardLifeAndTriggersScenariosTest {
    private val musings = Cards.invent("Anguished Musings", "{2}{B}", "Sorcery",
        "As an additional cost to cast this spell, sacrifice a creature.\nTarget player discards a number of cards equal to the sacrificed creature's power.")
    private val raider = Cards.invent("Cairnblade Raider", "{2}{B}", "Creature — Human Warrior",
        "Deathtouch\nWhenever this creature deals combat damage to a player, that player loses life equal to the number of creature cards in your graveyard.", "1/4")
    private val stalker = Cards.invent("Briarbow Stalker", "{B}", "Creature — Elf Archer",
        "Whenever this creature attacks, each opponent who doesn't control an Elf loses 1 life.", "1/2")
    private val hubris = Cards.invent("Ruinous Hubris", "{3}{W}{W}", "Sorcery",
        "For each player, you choose from among the permanents that player controls an artifact, a creature, an enchantment, and a planeswalker. " +
            "Then each player sacrifices all other nonland permanents they control.")
    private val vathessar = Cards.invent("Vathessar, Grand Arbiter", "{5}{U}{U}", "Legendary Creature — Sphinx",
        "Flying\nAs Vathessar enters, each opponent reveals their hand. You choose the name of a nonland card revealed this way.\n" +
            "Your opponents can't cast spells with the chosen name (as long as this creature is on the battlefield).", "5/5")
    private val daybreak = Cards.invent("The Last Daybreak", "{6}{G}{G}{G}", "Sorcery",
        "Each player shuffles all cards from their hand and all permanents they own into their library, then draws that many cards. " +
            "Each player may put any number of land cards from their hand onto the battlefield. Exile The Last Daybreak.")
    private val warden = Cards.invent("Warden of the Endless Vigil", "{5}{W}", "Creature — Giant Soldier",
        "Vigilance\nAt the beginning of combat on each opponent's turn, tap target creature that player controls.", "4/6")
    private val kiss = Cards.invent("Kiss of Nightbane", "{B}", "Instant",
        "Target creature you control gets +1/+0 and gains deathtouch until end of turn. Whenever a creature dealt damage by that creature dies this turn, " +
            "its controller loses 2 life.")
    private val colossus = Cards.invent("Orsa's Colossus", "{1}{B}{B}{B}", "Creature — Giant",
        "As long as your opponents control no creatures, this creature has indestructible.\n" +
            "Whenever a creature card leaves an opponent's graveyard, you may discard a card. If you do, return this card from your graveyard to your hand.", "5/5")
    private val ghorvane = Cards.invent("Ghorvane, Soul Miser", "{4}{B}{B}", "Legendary Creature — Demon",
        "Flying\nWhenever a permanent owned by another player is put into a graveyard from the battlefield, you draw a card and you lose 1 life.", "6/6")

    private val boar = Cards.invent("Bramble Boar O4", "{1}{G}", "Creature — Boar", "", "2/2")
    private val giant = Cards.invent("Hill Giant O4", "{3}{R}", "Creature — Giant", "", "3/3")
    private val ox = Cards.invent("Stone Ox O4", "{4}", "Creature — Ox", "", "3/6")
    private val elf = Cards.invent("Glade Elf O4", "{G}", "Creature — Elf", "", "1/1")
    private val lantern = Cards.invent("Dim Lantern O4", "{2}", "Artifact", "{T}: Add {C}.")
    private val golem = Cards.invent("Tin Golem O4", "{3}", "Artifact Creature — Golem", "", "2/2")
    private val causeway = Cards.invent("Iron Causeway O4", null, "Artifact Land", "{T}: Add {C}.")
    private val shrine = Cards.invent("Quiet Shrine O4", "{1}{W}", "Enchantment", "Whenever you gain life, draw a card.")
    private val smite = Cards.invent("Swift Smite O4", "{B}", "Instant", "Destroy target creature.")
    private val whim = Cards.invent("Passing Whim O4", "{U}", "Instant", "You gain 1 life.")
    private val spark = Cards.invent("Tame Spark O4", "{R}", "Instant", "You gain 2 life.")
    private val raise = Cards.invent("Call Back O4", "{B}", "Instant", "Return target creature card from a graveyard to its owner's hand.")
    private val muster = Cards.invent("Small Muster O4", "{W}", "Instant", "Create a 1/1 white Soldier creature token.")
    private val poke = Cards.invent("Quick Sting O4", "{B}", "Instant", "Target creature you control deals damage equal to its power to target creature you don't control.")
    private val halves = Cards.inventFaces("Split",
        face("Ember O4", "{R}", "Instant", "You gain 3 life.", null, null, null),
        face("Ashes O4", "{B}", "Instant", "You gain 4 life.", null, null, null))

    private fun Scenario.declares(player: ScenarioPlayer, vararg attacks: Pair<String, ScenarioPlayer>) =
        perform(Input.DeclareAttackers(player.id, attacks.map { (a, d) -> Attack(card(a), TargetRef.Player(d.id)) }))
    private fun Scenario.stolenBy(player: ScenarioPlayer, name: String) =
        effect(player, Mechanic.ControlledBy(Players.You), on = listOf(name), duration = Duration.Indefinitely)
    private fun Scenario.castableNames(player: ScenarioPlayer): Set<String?> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().map { nameOf(state.objOrThrow(it.card)) }.toSet()

    // CR 601.2h, 608.2h: the power the sacrificed creature had, the bonus it had there included; the target player chooses the cards (CR 701.9b)
    @Test
    fun musingsDiscardByTheSacrificedCreaturesPower() = scenario(players = 3) {
        alice.battlefield(boar, "Swamp", "Swamp", "Swamp")
        effect(alice, Mechanic.ModifyPowerToughness(arcanum.api.Value.Fixed(1), arcanum.api.Value.Fixed(0)), on = listOf(boar))
        alice.hand(musings)
        carol.hand(giant, elf, whim, spark)
        bob.hand(golem)
        alice.casts(musings, target = "carol", choosing = listOf(boar))
        resolveAll()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(giant, elf, whim)
        resolveAll()
        expect {
            alice.graveyard has boar
            carol.hand.names shouldBe listOf<String?>(spark)
            bob.hand.size shouldBe 1
        }
    }

    // CR 119.3, 608.2h: 1 combat damage and then 2 life for the two creature cards in Alice's graveyard; only the player dealt damage
    @Test
    fun raiderDrainsTheDamagedPlayerByYourGraveyard() = scenario(players = 3) {
        alice.battlefield(raider)
        alice.graveyard(boar, golem, whim)
        carol.graveyard(giant, elf)
        advanceTo(TurnStep.DeclareAttackers)
        declares(alice, raider to carol)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            carol.life shouldBe 17
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 102.3, 608.2h: whoever is attacked, each opponent without an Elf; the attacker's own controller never
    @Test
    fun stalkerSparesOpponentsWithAnElf() = scenario(players = 3) {
        alice.battlefield(stalker)
        bob.battlefield(elf)
        carol.battlefield(boar)
        advanceTo(TurnStep.DeclareAttackers)
        declares(alice, stalker to bob)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 20
            carol.life shouldBe 19
        }
    }

    // CR 101.4, 608.2d: you choose for every player, in turn order for each type; one permanent may be both the artifact and the creature, a land may be the artifact,
    // and lands stay whether chosen or not (CR 701.21a)
    @Test
    fun hubrisKeepsWhatYouChooseForEachPlayer() = scenario(players = 3) {
        alice.battlefield(boar, giant, shrine)
        bob.battlefield(golem, lantern, elf, "Forest")
        carol.battlefield(causeway, lantern, "Swamp")
        alice.hand(hubris)
        alice.castsWithoutCosts(hubris)
        allPass()
        val they = mutableListOf<Any?>()
        while (pending is Decision.ChooseObjects) {
            val d = decision<Decision.ChooseObjects>()
            assertEquals(alice.id, d.player, "you choose for every player")
            they += d.they.singleOrNull()
            val names = d.options.map { nameOf(state.objOrThrow(it)) }
            answer(Answer.Objects(listOf(d.options[listOf(giant, golem, causeway).map { names.indexOf(it) }.first { it >= 0 }])))
        }
        resolveAll()
        // the artifacts of Bob (two) and Carol (two), then the creatures of Alice (two) and Bob (two); a lone enchantment asks nothing
        assertEquals(listOf<Any?>(bob.id, carol.id, alice.id, bob.id), they, "each type in turn order")
        expect {
            alice.battlefield.names.toSet() shouldBe setOf<String?>(giant, shrine)
            bob.battlefield.names.toSet() shouldBe setOf<String?>(golem, "Forest")
            carol.battlefield.names.toSet() shouldBe setOf<String?>(causeway, "Swamp")
        }
    }

    // CR 614.12, 607.2d, 101.2: a nonland card of either opponent's hand; no opponent casts a spell of that name, also one never revealed, while you may
    @Test
    fun vathessarForbidsANameFromTheRevealedHands() = scenario(players = 3) {
        alice.hand(vathessar, whim)
        alice.battlefield("Island")
        bob.hand(whim, spark, "Forest")
        bob.battlefield("Island", "Mountain")
        carol.hand(boar)
        carol.library(whim)
        carol.battlefield("Island")
        alice.castsWithoutCosts(vathessar)
        allPass()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, d.player)
        assertEquals(setOf<String?>(whim, spark, boar), d.options.map { nameOf(state.objOrThrow(it)) }.toSet(), "the nonland cards of both hands")
        answer(Answer.Objects(listOf(card(whim, owner = bob))))
        assertNull(pending)
        expect { vathessar.controller shouldBe alice.id }
        assertTrue(whim in castableNames(alice))
        alice.passes()
        assertEquals(setOf<String?>(spark), castableNames(bob))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { carol.hand has whim }
        assertFalse(whim in castableNames(carol), "a card drawn later too")
    }

    // CR 609.3: with only lands revealed there is no name to choose, and nothing is forbidden
    @Test
    fun vathessarFindsNoNameAmongLands() = scenario(players = 3) {
        alice.hand(vathessar)
        bob.hand("Forest")
        bob.library(whim)
        bob.battlefield("Island")
        alice.castsWithoutCosts(vathessar)
        allPass()
        assertNull(pending)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertTrue(whim in castableNames(bob))
    }

    // CR 201.4b, 709.4a: of a split card the name of one half, so its other half can still be cast
    @Test
    fun vathessarNamesOneHalfOfASplitCard() = scenario {
        alice.hand(vathessar)
        bob.hand(halves)
        bob.battlefield("Mountain", "Swamp")
        alice.castsWithoutCosts(vathessar)
        allPass()
        assertEquals(listOf("Ember O4", "Ashes O4"), decision<Decision.ChooseOption>().options)
        answer(Answer.Option("Ember O4"))
        alice.passes()
        assertEquals(setOf(1), Engine.options(state, bob.id).filterIsInstance<Input.Cast>().map { it.way.face }.toSet())
    }

    // CR 108.3, 608.2c, 608.2e, 701.24a: permanents go to their owners' libraries whoever controls them, a token counts (register, EMN), and each
    // player draws as many as they shuffled in; then lands are put onto the battlefield (CR 101.4)
    @Test
    fun daybreakShufflesHandsAndPermanentsByOwner() = scenario(players = 3) {
        alice.battlefield("Plains", boar)
        alice.hand(daybreak, muster, giant)
        alice.library(*Array(6) { "Forest" })
        bob.battlefield(golem, "Swamp")
        bob.hand(elf)
        bob.library(*Array(6) { "Swamp" })
        carol.library("Island", "Island")
        stolenBy(carol, golem)
        alice.casts(muster)
        resolveAll()
        alice.castsWithoutCosts(daybreak)
        allPass()
        // Alice: Plains, the Boar, the Soldier token, the Giant (the Muster is in her graveyard); Bob: the Golem, the Swamp, the Elf; Carol: nothing
        expect {
            alice.hand.size shouldBe 4
            bob.hand.size shouldBe 3
            carol.hand.size shouldBe 0
            alice.battlefield.size shouldBe 0
            carol.battlefield.size shouldBe 0
        }
        var asked = emptyList<Any>()
        while (pending is Decision.ChooseObjects) {
            val d = decision<Decision.ChooseObjects>()
            asked = asked + d.player
            answer(Answer.Objects(d.options))
        }
        resolveAll()
        assertEquals(asked.distinct(), asked, "each player at most once")
        expect {
            alice.exile has daybreak
            bob.graveyard.size shouldBe 0
            // 7 library cards and 4 (3 real ones) or 3 more, less what was drawn
            alice.library.size shouldBe 5
            bob.library.size shouldBe 6
            alice.hand.names.none { it == "Forest" || it == "Plains" } shouldBe true
            bob.hand.names.none { it == "Swamp" } shouldBe true
        }
    }

    // CR 507.1, 603.3d: on each opponent's turn, a creature of the player whose turn it is; not on your own turn
    @Test
    fun wardenTapsOnEachOpponentsTurn() = scenario(players = 3) {
        for (p in listOf(alice, bob, carol)) p.library("Forest", "Forest", "Forest")
        alice.battlefield(warden, boar)
        bob.battlefield(giant, golem)
        carol.battlefield(elf)
        advanceTo(TurnStep.BeginningOfCombat)
        assertTrue(state.stack.isEmpty() && pending == null, "not on Alice's own turn")
        advanceTo(TurnStep.BeginningOfCombat, turn = 2)
        assertEquals(setOf(target(giant), target(golem)), decision<Decision.Targets>().options.toSet())
        playOut(giant)
        expect {
            giant.tapped shouldBe true
            golem.tapped shouldBe false
        }
        advanceTo(TurnStep.BeginningOfCombat, turn = 3)
        resolveAll()
        expect { elf.tapped shouldBe true }
    }

    // CR 603.7b, 603.10a: each creature that creature dealt damage to this turn, before the spell too, whoever controlled it as it died, also after
    // the creature itself is gone; a creature it dealt no damage to isn't one
    @Test
    fun kissPunishesEveryCreatureItDamaged() = scenario(players = 3) {
        alice.battlefield(elf, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(poke, kiss, smite, smite, smite)
        bob.battlefield(giant, boar)
        carol.battlefield(ox, golem)
        alice.casts(poke, targets = listOf(elf, giant))
        resolveAll()
        alice.casts(kiss, target = elf)
        resolveAll()
        expect {
            elf.power shouldBe 2
            bob.life shouldBe 20
        }
        advanceTo(TurnStep.DeclareAttackers)
        declares(alice, elf to carol)
        advanceTo(TurnStep.DeclareBlockers)
        carol.blocks(ox to elf)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            carol.graveyard has ox
            alice.graveyard has elf
            carol.life shouldBe 18
        }
        alice.casts(smite, target = giant)
        resolveAll()
        alice.casts(smite, target = boar)
        resolveAll()
        alice.casts(smite, target = golem)
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 20
        }
    }

    // CR 113.6m: only from the graveyard; an opponent's creature card, not your own nor another card (CR 109.2a); the discard is what is paid (CR 118.12)
    @Test
    fun colossusReturnsWhenAnOpponentsCreatureCardLeaves() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.graveyard(colossus, boar)
        alice.hand(raise, raise, whim, spark)
        carol.graveyard(giant)
        alice.casts(raise, target = boar)
        resolveAll()
        assertNull(pending, "your own graveyard")
        alice.casts(raise, target = giant)
        resolveAll()
        assertEquals(alice.id, assertNotNull(pending).player)
        playOut(whim)
        expect {
            alice.hand has colossus
            alice.graveyard has whim
            carol.hand has giant
        }
    }

    // CR 113.6m: on the battlefield it doesn't trigger; its first ability holds while no opponent has a creature
    @Test
    fun colossusOnTheBattlefieldIsIndestructibleWithoutOpposingCreatures() = scenario(players = 3) {
        alice.battlefield(colossus, "Swamp", "Swamp", "Swamp")
        alice.hand(raise, smite, whim)
        carol.graveyard(giant)
        alice.casts(raise, target = giant)
        resolveAll()
        assertNull(pending)
        alice.casts(smite, target = colossus)
        resolveAll()
        expect { alice.battlefield has colossus }
    }

    // CR 108.3, 603.10a: by owner, not controller: Bob's creature Alice controlled counts, her own that Bob controlled doesn't; a token another
    // player made does (CR 111.2)
    @Test
    fun ghorvaneCountsPermanentsOtherPlayersOwn() = scenario(players = 3) {
        alice.battlefield(ghorvane, boar, "Swamp", "Swamp", "Swamp")
        alice.library("Forest", "Forest", "Forest")
        alice.hand(smite, smite, smite)
        bob.battlefield(giant)
        carol.battlefield("Plains")
        carol.hand(muster)
        stolenBy(alice, giant)
        stolenBy(bob, boar)
        alice.passes()
        bob.passes()
        carol.casts(muster)
        resolveAll()
        alice.casts(smite, target = boar)
        resolveAll()
        expect {
            alice.graveyard has boar
            alice.life shouldBe 20
        }
        alice.casts(smite, target = giant)
        resolveAll()
        expect {
            bob.graveyard has giant
            alice.life shouldBe 19
            alice.hand has "Forest"
        }
        alice.casts(smite, target = "Soldier Token")
        resolveAll()
        expect { alice.life shouldBe 18 }
    }
}
