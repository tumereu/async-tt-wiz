package arcanum.engine.sets.m14

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.setup.GameResult
import arcanum.engine.setup.result
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Magic 2014 chunk 02 in play: the invented names carry the oracle text of Merfolk Spy, Colossal Whale, Jace's Mindseeker, Jace, Memory Adept,
 * Ajani's Chosen, Goblin Diplomats, Fiendslayer Paladin, Grim Return, Wild Ricochet and Elite Arcanist. The chunk's Equipment and mill cards play
 * as wordings other sets already play.
 */
class M14Chunk02EquipIslandwalkMillAndUnreadScenariosTest {
    private val eavesdropper = Cards.invent("Cove Eavesdropper", "{U}", "Creature — Merfolk Rogue", """
        Islandwalk
        Whenever this creature deals combat damage to a player, that player reveals a card at random from their hand.
    """, "1/1")
    private val reefmaw = Cards.invent("Gaping Reefmaw", "{5}{U}{U}", "Creature — Whale", """
        Islandwalk
        Whenever this creature attacks, you may exile target creature defending player controls until this creature leaves the battlefield.
    """, "5/5")
    private val shoal = Cards.invent("Thoughtfin Shoal", "{4}{U}{U}", "Creature — Fish Illusion", """
        Flying
        When this creature enters, target opponent mills five cards. You may cast an instant or sorcery spell from among them without paying its mana cost.
    """, "4/4")
    private val veshan = Cards.invent("Veshan, Mind Tutor", "{3}{U}{U}", "Legendary Planeswalker — Jace", """
        [+1]: Draw a card. Target player mills a card.
        [0]: Target player mills ten cards.
        [−7]: Any number of target players each draw twenty cards.
    """, loyalty = "4")
    private val strays = Cards.invent("Warden of Kindled Strays", "{2}{W}{W}", "Creature — Cat Soldier",
        "Whenever an enchantment you control enters, create a 2/2 white Cat creature token. If that enchantment is an Aura, you may attach it to the token.", "3/3")
    private val envoys = Cards.invent("Quarrelsome Envoys", "{1}{R}", "Creature — Goblin", "{T}: Each creature attacks this turn if able.", "2/1")
    private val squire = Cards.invent("Duskbane Squire", "{1}{W}{W}", "Creature — Human Knight", """
        First strike
        Lifelink
        This creature can't be the target of black or red spells your opponents control.
    """, "2/2")
    private val callBack = Cards.invent("Call Back the Fallen", "{2}{B}", "Instant",
        "Choose target creature card in a graveyard that was put there from the battlefield this turn. Put that card onto the battlefield under your control.")
    private val skewedEcho = Cards.invent("Skewed Echo", "{2}{R}{R}", "Instant",
        "You may choose new targets for target instant or sorcery spell. Then copy that spell. You may choose new targets for the copy.")
    private val savant = Cards.invent("Stormscroll Savant", "{3}{U}", "Creature — Human Wizard", """
        When this creature enters, you may exile an instant card from your hand.
        {X}, {T}: Copy the exiled card. You may cast the copy without paying its mana cost. X is the mana value of the exiled card.
    """, "1/1")

    private val grazer = Cards.invent("Plain Grazer", "{1}{G}", "Creature — Elk", "", "2/2")
    private val thornling = Cards.invent("Rustling Thornling", "{1}{G}", "Creature — Plant", "", "2/2")
    private val whelp = Cards.invent("Hasty Whelp", "{R}", "Creature — Dragon", "Haste", "1/1")
    private val lout = Cards.invent("Ironproof Lout", "{W}", "Creature — Giant", "Protection from artifacts", "2/2")
    private val sniper = Cards.invent("Ashen Sniper", "{B}", "Creature — Human Archer", "{T}: This creature deals 1 damage to target creature.", "1/1")
    private val fanatic = Cards.invent("Ledger Fanatic", "{2}{U}", "Creature — Human Wizard",
        "If you would draw a card while your library has no cards in it, you win the game instead.", "2/2")

    private val lash = Cards.invent("Ember Lash M14", "{R}", "Instant", "Ember Lash M14 deals 2 damage to any target.")
    private val rebuke = Cards.invent("Swift Rebuke Bolt", "{1}{R}", "Instant", "Swift Rebuke Bolt deals 3 damage to any target.")
    private val quip = Cards.invent("Scorching Quip", "{4}{R}", "Instant", "Scorching Quip deals 5 damage to any target.")
    private val burst = Cards.invent("Fizzling Burst", "{X}{R}", "Instant", "Fizzling Burst deals X damage to any target.")
    private val paleSkewer = Cards.invent("Pale Skewer", "{B}", "Instant", "Destroy target creature.")
    private val whiteSkewer = Cards.invent("White Skewer", "{W}", "Instant", "Destroy target creature.")
    private val twoTone = Cards.invent("Two-Tone Bolt", "{W}{B}", "Instant", "Two-Tone Bolt deals 1 damage to target creature.")
    private val damp = Cards.invent("Ruinous Damp", "{B}", "Sorcery", "All creatures get -1/-1 until end of turn.")
    private val musings = Cards.invent("Shared Musings", "{U}", "Instant", "Draw two cards.")
    private val unravel = Cards.invent("Unraveled Scroll", "{W}", "Instant", "Destroy target enchantment.")

    private val veil = Cards.invent("Pacifying Veil", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val acres = Cards.invent("Greener Acres Charm", "{W}", "Enchantment — Aura", "Enchant land\nEnchanted land has \"{T}: You gain 1 life.\"")
    private val wards = Cards.invent("Hearthlight Wards", "{W}", "Enchantment", "Creatures you control have lifelink.")
    private val litters = Cards.invent("Doubled Litters", "{4}{G}", "Enchantment",
        "If one or more tokens would be created under your control, twice that many of those tokens are created instead.")
    private val gauntlet = Cards.invent("Clasping Gauntlet", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+1.
        Whenever a creature you control enters, you may attach this Equipment to it.
        Equip {2}
    """)

    private fun Scenario.revealed() = applied.filterIsInstance<Change.Happened>().map { it.event }.filterIsInstance<GameEvent.Revealed>()
    private fun Scenario.attachedTo(name: String): TargetRef? = state.objOrThrow(card(name)).attachedTo
    private fun Scenario.priorityTo(player: ScenarioPlayer) { while (state.priority.holder != player.id) passPriority() }

    // ---- Cove Eavesdropper (Merfolk Spy)

    // CR 701.20a, b: the player dealt the damage reveals one card, which stays in their hand; an empty hand reveals nothing
    @Test
    fun theDamagedPlayerRevealsOneCard() {
        for (hand in listOf(listOf("Island", "Forest"), emptyList())) scenario(players = 3) {
            alice.battlefield(eavesdropper)
            alice.hand("Mountain")
            bob.hand("Plains")
            carol.hand(*hand.toTypedArray())
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(eavesdropper, defender = "carol")
            advanceTo(TurnStep.CombatDamage)
            playOut()
            assertEquals(if (hand.isEmpty()) emptyList() else listOf(carol.id to 1), revealed().map { it.player to it.ids.size })
            expect {
                carol.life shouldBe 19
                carol.hand.size shouldBe hand.size
            }
        }
    }

    // CR 702.14c: only the defending player's Islands count, not another player's
    @Test
    fun islandwalkLooksAtTheDefendingPlayer() {
        for (island in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(eavesdropper)
            bob.battlefield(if (island) "Forest" else "Island")
            carol.battlefield(grazer, if (island) "Island" else "Forest")
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(eavesdropper, defender = "carol")
            if (island) {
                advanceTo(TurnStep.CombatDamage)
                expect { carol.life shouldBe 19 }
            } else {
                allPass()
                carol.blocks(grazer to eavesdropper)
                advanceTo(TurnStep.CombatDamage)
                expect { carol.life shouldBe 20 }
            }
        }
    }

    // ---- Gaping Reefmaw (Colossal Whale)

    // CR 508.5, 610.3: only the attacked player's creatures; the exiled one comes back to its owner as the Whale leaves
    @Test
    fun reefmawSwallowsTheDefendersCreature() = scenario(players = 3) {
        alice.battlefield(reefmaw)
        alice.hand(paleSkewer)
        bob.battlefield(grazer)
        carol.battlefield(whelp, thornling)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(reefmaw, defender = "carol")
        assertEquals(setOf(target(whelp), target(thornling)), decision<Decision.Targets>().options.toSet())
        targets(whelp)
        resolveAll()
        may(true)
        expect { carol.exile has whelp }
        alice.castsWithoutCosts(paleSkewer, target = reefmaw)
        playOut()
        expect {
            alice.graveyard has reefmaw
            whelp.zone shouldBe Zone.Battlefield
            whelp.controller shouldBe carol.id
        }
    }

    // ---- Thoughtfin Shoal (Jace's Mindseeker)

    // CR 701.17c, 608.2g, 608.2n: of the five milled cards only, an instant or sorcery, by you, into its owner's graveyard
    @Test
    fun shoalCastsOneOfTheMilledCards() {
        for (cast in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(*Array(6) { "Island" })
            alice.hand(shoal)
            bob.library("Forest", "Forest")
            carol.library(lash, musings, grazer, "Swamp", "Forest", quip)
            carol.graveyard(whiteSkewer)
            alice.casts(shoal)
            resolveAll()
            targets("carol")
            resolveAll()
            val asked = decision<Decision.ChooseObjects>()
            assertEquals(alice.id, asked.player)
            assertEquals(setOf(card(lash), card(musings)), asked.options.toSet())
            assertEquals(1, asked.max)
            if (cast) alice.chooses(lash) else alice.chooses()
            playOut("bob")
            expect {
                bob.life shouldBe if (cast) 18 else 20
                carol.graveyard has lash
                carol.graveyard.size shouldBe 6
                carol.library.names shouldBe listOf(quip)
            }
        }
    }

    // ---- Veshan, Mind Tutor (Jace, Memory Adept)

    // CR 121.2c: the active player draws first, however the targets were named: Alice wins before Bob draws
    @Test
    fun targetedPlayersDrawInTurnOrder() = scenario(players = 3) {
        alice.battlefield(veshan, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield(fanatic)
        bob.battlefield(fanatic)
        alice.activates(veshan, ability = 2, targets = listOf("bob", "alice"))
        playOut()
        assertEquals(GameResult.Won(alice.id), state.result)
    }

    // CR 115.6: any of the players, you too; none is legal
    @Test
    fun veshanTeachesAnyNumberOfPlayers() {
        scenario(players = 3) {
            alice.battlefield(veshan, counters = listOf(CounterKind.Loyalty to 8))
            players.forEach { it.library(*Array(21) { "Island" }) }
            alice.activates(veshan, ability = 2, targets = listOf("carol", "alice"))
            playOut()
            expect {
                alice.hand.size shouldBe 20
                bob.hand.size shouldBe 0
                carol.hand.size shouldBe 20
            }
        }
        scenario(players = 3) {
            alice.battlefield(veshan, counters = listOf(CounterKind.Loyalty to 8))
            alice.activates(veshan, ability = 2)
            if (pending is Decision.Targets) targets()
            playOut()
            expect {
                stack.isEmpty()
                veshan.counters(CounterKind.Loyalty) shouldBe 1
            }
        }
    }

    // ---- Warden of Kindled Strays (Ajani's Chosen)

    private fun auraOnBobsGrazer(block: Scenario.() -> Unit) = scenario {
        alice.battlefield(strays, "Plains")
        alice.hand(veil, unravel)
        bob.battlefield(grazer)
        alice.casts(veil, target = grazer)
        block()
    }

    // CR 701.3a, 608.2d: the Aura enters on what it was cast on, and may move to the token made
    @Test
    fun straysTakeTheAura() {
        auraOnBobsGrazer {
            resolveAll()
            expect { grazer.power shouldBe 3 }
            val cat = tokens("Cat Token").single()
            assertEquals(listOf(cat), decision<Decision.ChooseObjects>().options)
            answer(Answer.Objects(listOf(cat)))
            assertEquals(TargetRef.Object(cat), attachedTo(veil))
            expect { grazer.power shouldBe 2; stack.isEmpty() }
        }
        auraOnBobsGrazer {
            resolveAll()
            alice.chooses()
            assertEquals(target(grazer), attachedTo(veil))
            assertEquals(1, tokens("Cat Token").size)
        }
    }

    // CR 608.2c: the Aura is gone before the ability resolves: the token, and nothing to attach
    @Test
    fun straysWithoutTheAura() = auraOnBobsGrazer {
        resolve()
        alice.castsWithoutCosts(unravel, target = veil)
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard has veil }
        assertEquals(1, tokens("Cat Token").size)
    }

    // CR 608.2d, 303.4j: an Aura that can't enchant the token, or no Aura: nothing is asked
    @Test
    fun straysAskOnlyForAnAuraThatCanMove() {
        for (enchantment in listOf(acres, wards)) scenario {
            alice.battlefield(strays, "Plains")
            alice.hand(enchantment)
            alice.casts(enchantment, target = "Plains".takeIf { enchantment == acres })
            resolveAll()
            assertNull(pending)
            assertEquals(1, tokens("Cat Token").size)
            assertEquals(if (enchantment == acres) target("Plains") else null, attachedTo(enchantment))
        }
    }

    // CR 608.2d: with two tokens made instead of one, you choose which gets the Aura
    @Test
    fun straysChooseAmongTwoTokens() = scenario {
        alice.battlefield(strays, litters, "Plains")
        alice.hand(veil)
        alice.casts(veil, target = strays)
        resolveAll()
        val cats = tokens("Cat Token")
        assertEquals(cats.toSet(), decision<Decision.ChooseObjects>().options.toSet())
        assertEquals(2, cats.size)
        answer(Answer.Objects(listOf(cats.last())))
        assertEquals(TargetRef.Object(cats.last()), attachedTo(veil))
    }

    // CR 608.2d, 701.3b, 702.16d: "you may attach" isn't asked where the Equipment can't be attached
    @Test
    fun anImpossibleAttachmentIsNotAsked() {
        for ((creature, possible) in listOf(lout to false, thornling to true)) scenario {
            alice.battlefield(gauntlet, "Plains", "Forest")
            alice.hand(creature)
            alice.casts(creature)
            resolveAll()
            assertEquals(possible, pending is Decision.May)
            if (possible) may(true)
            assertEquals(target(creature).takeIf { possible }, attachedTo(gauntlet))
            expect { stack.isEmpty() }
        }
    }

    // ---- Quarrelsome Envoys (Goblin Diplomats)

    // CR 508.1d, 611.2c: whoever controls them, creatures that come later too; each may attack any player
    @Test
    fun envoysSendEveryoneToAttack() = scenario(players = 3) {
        turn(number = 2, active = bob, step = TurnStep.Upkeep, priority = alice)
        libraries()
        carol.library("Island", "Island")
        alice.battlefield(envoys)
        bob.battlefield(grazer, "Mountain")
        bob.hand(whelp)
        alice.activates(envoys)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain)
        bob.casts(whelp)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { bob.attacks(grazer, defender = "alice") }
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(grazer), TargetRef.Player(alice.id)), Attack(card(whelp), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.CombatDamage)
        expect { alice.life shouldBe 18; carol.life shouldBe 19 }
    }

    // CR 508.1a, 302.6: only those able to; and only this turn
    @Test
    fun envoysLeaveTheUnableAtHome() = scenario(players = 3) {
        turn(number = 2, active = bob, step = TurnStep.Upkeep, priority = alice)
        libraries()
        carol.library("Island", "Island")
        alice.battlefield(envoys)
        bob.battlefield(grazer, tapped = true)
        bob.battlefield(lout, sick = true)
        bob.battlefield(whelp)
        carol.battlefield(thornling)
        alice.activates(envoys)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { declareNone() }
        bob.attacks(whelp, defender = "alice")
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        declareNone()
        advanceTo(TurnStep.End, turn = 3)
        expect { alice.life shouldBe 19; bob.life shouldBe 20 }
    }

    // ---- Duskbane Squire (Fiendslayer Paladin)

    // CR 115.1, 105.2: a black or red spell of an opponent, whatever else it is; white ones and your own may
    @Test
    fun squireIsNoTargetForBlackOrRedSpellsOfOpponents() {
        val cases = listOf<Triple<Int, String, Boolean>>(Triple(1, paleSkewer, false), Triple(2, lash, false), Triple(2, twoTone, false),
            Triple(1, whiteSkewer, true), Triple(0, lash, true))
        for ((who, spell, allowed) in cases) scenario(players = 3) {
            val player = players[who]
            alice.battlefield(squire)
            carol.battlefield(grazer, sniper)
            player.battlefield("Plains", "Swamp", "Mountain")
            player.hand(spell)
            priorityTo(player)
            player.casts(spell)
            val options = decision<Decision.Targets>().options
            assertTrue(target(grazer) in options)
            assertEquals(allowed, target(squire) in options, "$spell of player $who")
        }
    }

    // CR 113.7a: an ability of a black creature isn't a spell; nor does a black spell that doesn't target ask
    @Test
    fun squireIsHurtByAbilitiesAndSweepers() {
        scenario {
            turn(number = 2, active = bob)
            alice.battlefield(squire)
            bob.battlefield(sniper)
            bob.activates(sniper, target = squire)
            playOut()
            expect { squire.view.obj?.damage shouldBe 1 }
        }
        scenario {
            turn(number = 2, active = bob)
            alice.battlefield(squire)
            bob.battlefield("Swamp")
            bob.hand(damp)
            bob.casts(damp)
            playOut()
            expect { squire.power shouldBe 1 }
        }
    }

    // ---- Call Back the Fallen (Grim Return)

    // CR 400.7, 110.2a, 108.3: what died this turn, in any graveyard, not older cards nor a discarded one; yours to control, not to own
    @Test
    fun callBackTakesWhatDiedThisTurn() = scenario(players = 3) {
        alice.battlefield(lout, "Swamp", "Swamp", "Swamp")
        alice.hand(callBack, paleSkewer, whiteSkewer)
        bob.battlefield(grazer)
        bob.graveyard(thornling)
        carol.hand(whelp)
        alice.castsWithoutCosts(paleSkewer, target = grazer)
        alice.castsWithoutCosts(whiteSkewer, target = lout)
        resolveAll()
        move(whelp, Zone.Graveyard)
        alice.casts(callBack)
        assertEquals(setOf(target(grazer), target(lout)), decision<Decision.Targets>().options.toSet())
        targets(grazer)
        playOut()
        expect {
            grazer.zone shouldBe Zone.Battlefield
            grazer.controller shouldBe alice.id
            alice.graveyard has lout
        }
        assertEquals(bob.id, state.objOrThrow(card(grazer)).owner)
    }

    // CR 601.2c: a turn later it has no target
    @Test
    fun callBackIsTooLateNextTurn() = scenario {
        libraries()
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(callBack, paleSkewer)
        bob.battlefield(grazer)
        alice.castsWithoutCosts(paleSkewer, target = grazer)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        priorityTo(alice)
        assertFailsWith<IllegalArgumentException> { alice.casts(callBack) }
    }

    // ---- Skewed Echo (Wild Ricochet)

    /** Bob's [spell], answered by Alice's Skewed Echo; [picks] are the new targets for the spell and the copy, null keeping what it has. */
    private fun echoOf(spell: String, at: String?, vararg picks: String?, then: Scenario.() -> Unit) = scenario(players = 3) {
        libraries()
        alice.hand(skewedEcho)
        bob.battlefield("Mountain", "Island")
        bob.hand(spell)
        priorityTo(bob)
        bob.casts(spell, target = at)
        priorityTo(alice)
        alice.castsWithoutCosts(skewedEcho, target = spell)
        val queue = ArrayDeque(picks.toList())
        while (state.stack.isNotEmpty()) when (pending) {
            null -> allPass()
            is Decision.May -> { answer(Answer.YesNo(queue.first() != null)); if (queue.first() == null) queue.removeFirst() }
            is Decision.Targets -> targets(queue.removeFirst()!!)
            else -> error("unexpected $pending")
        }
        assertTrue(queue.isEmpty())
        then()
    }

    // CR 115.7d, 707.10, 707.10c: the copy starts from the targets as changed
    @Test
    fun echoTurnsTheSpellAndItsCopy() {
        echoOf(lash, "alice", "bob", "carol") { assertEquals(listOf(20, 18, 18), players.map { it.life }) }
        echoOf(lash, "alice", "carol", null) { assertEquals(listOf(20, 20, 16), players.map { it.life }) }
        echoOf(lash, "alice", null, null) { assertEquals(listOf(16, 20, 20), players.map { it.life }) }
    }

    // CR 608.2d: a spell without targets has none to change; it is copied all the same
    @Test
    fun echoCopiesASpellWithoutTargets() = echoOf(musings, null) {
        expect { alice.hand.size shouldBe 2; bob.hand.size shouldBe 2; carol.hand.size shouldBe 0 }
    }

    // ---- Stormscroll Savant (Elite Arcanist)

    /** Alice's Savant entered on turn 1 with [exiled] exiled from her hand (null: she exiles nothing); it is her next turn, four Islands untapped. */
    private fun savantOn(exiled: String?, block: Scenario.() -> Unit) = scenario {
        libraries(8)
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(savant, exiled ?: rebuke, paleSkewer)
        alice.casts(savant)
        resolveAll()
        if (exiled != null) alice.chooses(exiled) else alice.chooses()
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        block()
    }
    private fun Scenario.tappedIslands() = (0..3).count { state.objOrThrow(card("Island", it, owner = alice, zone = Zone.Battlefield)).tapped }
    private fun Scenario.canActivate() = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(savant) }

    // CR 107.3c, 602.2b, 707.12: {X} is the exiled card's mana value, never asked; the copy is cast free, the card stays for the next time
    @Test
    fun savantCastsACopyEachTurn() = savantOn(rebuke) {
        assertTrue(canActivate())
        alice.activates(savant)
        assertEquals(2, tappedIslands())
        playOut("bob")
        expect { bob.life shouldBe 17; alice.exile has rebuke }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        alice.activates(savant)
        playOut("bob")
        expect { bob.life shouldBe 14; alice.exile has rebuke }
    }

    // CR 707.12a, 704.5e: the copy isn't cast; it ceases to exist
    @Test
    fun savantNeedNotCastTheCopy() = savantOn(rebuke) {
        alice.activates(savant)
        playOut("bob", may = false)
        expect { bob.life shouldBe 20; alice.exile.names shouldBe listOf(rebuke) }
    }

    // CR 602.2b, 601.2f: five mana for a card of mana value 5
    @Test
    fun savantCantAffordTheDearCard() = savantOn(quip) { assertTrue(!canActivate()) }

    // CR 607.2a: nothing was exiled, or the card has left exile: X is 0 and nothing is copied
    @Test
    fun savantWithoutAnExiledCard() {
        for (exiled in listOf(null, rebuke)) savantOn(exiled) {
            if (exiled != null) move(exiled, Zone.Graveyard)
            alice.activates(savant)
            assertEquals(0, tappedIslands())
            resolveAll()
            assertNull(pending)
            expect { bob.life shouldBe 20; stack.isEmpty() }
        }
    }

    // CR 202.3e, 107.3b: in exile the {X} of {X}{R} counts as 0, and it is 0 for the copy cast free
    @Test
    fun savantCopiesASpellWithX() = savantOn(burst) {
        alice.activates(savant)
        assertEquals(1, tappedIslands())
        playOut("bob")
        assertNull(pending)
        expect { bob.life shouldBe 20; stack.isEmpty(); alice.exile.names shouldBe listOf(burst) }
    }

    // CR 113.7a: the Savant dies in response; its ability still copies the card
    @Test
    fun savantDiesInResponse() = savantOn(rebuke) {
        alice.activates(savant)
        alice.castsWithoutCosts(paleSkewer, target = savant)
        playOut("bob")
        expect { alice.graveyard has savant; bob.life shouldBe 17 }
    }
}
