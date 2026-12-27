package arcanum.engine.sets.soi

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Shadows over Innistrad chunk 05 in play: spells that cost less for what they target (CR 601.2f), a creature that dies and comes back as a Curse on
 * an opponent, Auras whose creature or that themselves leave before an ability resolves (CR 608.2h), an Aura cast for its madness cost, and a granted
 * trigger whose token its controller sends at any opponent (CR 508.4).
 */
class SoiChunk05EnchantScenariosTest {
    private val hagwife = Cards.inventFaces("Transform",
        face("Blighted Hagwife", "{3}{B}", "Creature — Human Shaman", """
            Spells your opponents cast that target this creature cost {1} less to cast.
            When this creature dies, return it to the battlefield transformed under your control attached to target opponent.
        """, "4/2", null, null),
        face("Creeping Misfortune", null, "Enchantment — Aura Curse", """
            Enchant player
            Spells you cast that target enchanted player cost {1} less to cast.
            At the beginning of enchanted player's upkeep, that player loses 1 life and you gain 1 life.
        """, null, null, "B"))
    private val shackles = Cards.invent("Shackled in Moonlight", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't attack, block, or transform.
        Sacrifice another permanent: Attach this Aura to target creature. Activate only as a sorcery and only once each turn.
    """)
    private val pinions = Cards.invent("Phantom Pinions", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1 and has flying.
        Discard a card: Return enchanted creature to its owner's hand.
    """)
    private val grace = Cards.invent("Gryff-Rider's Grace", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+0 and has flying.
        {3}{W}: Return this card from your graveyard to the battlefield attached to target creature. Activate only as a sorcery.
    """)
    private val litany = Cards.invent("Litany of Saint Voren", "{1}{W}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has "Whenever this creature attacks, create a 4/4 white Angel creature token with flying that's tapped and attacking. Exile that token at end of combat."
    """)
    private val fury = Cards.invent("Witless Fury", "{1}{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2.
        Madness {1}{R} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)
    """)
    private val itch = Cards.inventFaces("Transform",
        face("Itch Beneath the Skin", "{R}", "Enchantment — Aura", """
            Enchant creature
            Enchanted creature attacks each combat if able.
            When enchanted creature dies, return this card to the battlefield transformed under your control.
        """, null, null, null),
        face("Shed-Skin Horror", null, "Creature — Insect Horror", "", "3/4", null, "R"))
    private val grove = Cards.invent("Strangeroot Grove", "{2}{G}", "Enchantment — Aura", """
        Enchant land
        When this Aura enters, investigate. (Create a Clue token. It's an artifact with "{2}, Sacrifice this token: Draw a card.")
        Enchanted land has "{T}: Add two mana of any one color."
    """)

    private val heavySteps = Cards.invent("Curse of Heavy Steps", "{1}{B}", "Enchantment — Aura Curse", """
        Enchant player
        Creatures enchanted player controls enter tapped.
    """)
    private val countedIlls = Cards.invent("Curse of Counted Ills", "{4}{U}", "Enchantment — Aura Curse", """
        Enchant player
        At the beginning of enchanted player's upkeep, any number of target players other than that player each draw cards equal to the number of Curses attached to that player.
    """)
    private val lastVerdict = Cards.invent("Curse of the Last Verdict", "{4}{W}", "Enchantment — Aura Curse", """
        Enchant player
        At the beginning of your upkeep, put a judgment counter on this Aura. Then if there are three or more judgment counters on it, enchanted player loses the game.
    """)

    private val scorn = Cards.invent("Parish Scorn", "{1}{R}", "Instant", "Parish Scorn deals 2 damage to target creature.")
    private val lash = Cards.invent("Thornfield Lash", "{1}{R}", "Instant", "Thornfield Lash deals 2 damage to target player.")
    private val rebuke = Cards.invent("Double Rebuke", "{2}{U}", "Instant", "Tap up to two target creatures.")
    private val unweaving = Cards.invent("Harrowby Unweaving", "{W}", "Instant", "Destroy target enchantment.")
    private val purge = Cards.invent("Harrowby Purge", "{2}{W}{W}", "Sorcery", "Destroy all creatures and enchantments.")
    private val reliquary = Cards.invent("Emptied Reliquary", "{2}", "Artifact", "Discard a card: You gain 1 life.")

    private fun Scenario.castable(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Cast && it.card == card(name, owner = player) }
    private fun Scenario.activatable(name: String): Boolean = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(name) }
    /** How many lands [player] has tapped, each for one mana. */
    private fun Scenario.landsTapped(player: ScenarioPlayer): Int = state.battlefield.map { state.objOrThrow(it) }
        .count { o -> o.controller == player.id && o.tapped && nameOf(o) in listOf("Plains", "Island", "Swamp", "Mountain", "Forest") }
    /** Plain cards to draw for everyone. */
    private fun Scenario.libraries() = players.forEach { it.library("Plains", "Plains", "Plains", "Plains") }

    // ---- Spells that cost less for what they target

    // CR 601.2c, 601.2f, 115.9b: its target is chosen before its cost is worked out, so {1}{R} can be cast with the one Mountain
    @Test
    fun anOpponentsSpellCostsLessAtTheHagwife() = scenario(players = 3) {
        alice.battlefield(hagwife, drudge)
        bob.battlefield("Mountain")
        bob.hand(scorn)
        turn(number = 2, active = bob)
        assertTrue(castable(bob, scorn), "{R} at the Hagwife")
        bob.casts(scorn, target = hagwife)
        assertEquals(1, landsTapped(bob))
        expect { stack.names shouldBe listOf(scorn) }
    }

    // CR 115.9b: only for the creature that says so
    @Test
    fun theSameSpellAtAnotherCreatureCostsItsFullPrice() = scenario(players = 3) {
        alice.battlefield(hagwife, drudge)
        bob.battlefield("Mountain")
        bob.hand(scorn)
        turn(number = 2, active = bob)
        bob.casts(scorn, target = drudge)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "{1}{R} with one Mountain")
    }

    // CR 109.5, 102.2: "your opponents" are its controller's; their own spells cost the same
    @Test
    fun itsControllersOwnSpellsCostNoLess() = scenario(players = 3) {
        alice.battlefield(hagwife, "Mountain")
        alice.hand(scorn)
        assertFalse(castable(alice, scorn), "{1}{R} with one Mountain")
    }

    // CR 601.2f: the spell costs {1} less, not each of its targets
    @Test
    fun aSpellWithAnotherTargetTooCostsLessOnce() = scenario(players = 3) {
        alice.battlefield(hagwife, drudge)
        bob.battlefield("Island", "Island", "Island")
        bob.hand(rebuke)
        turn(number = 2, active = bob)
        bob.casts(rebuke, targets = listOf(hagwife, drudge))
        assertEquals(2, landsTapped(bob))
    }

    // CR 115.1b: an Aura spell targets what it will enchant, so it is one of those spells
    @Test
    fun anAuraSpellCostsLessToo() = scenario(players = 3) {
        alice.battlefield(hagwife)
        carol.battlefield("Plains", "Plains")
        carol.hand(shackles)
        turn(number = 3, active = carol)
        carol.casts(shackles, target = hagwife)
        assertEquals(2, landsTapped(carol))
        resolveAll()
        expect { hagwife hasMechanic { it is Mechanic.CantAttack } }
    }

    // CR 115.1b, 303.4b: the Curse's controller's spells at the enchanted player, another Curse among them
    @Test
    fun yourSpellsAtTheEnchantedPlayerCostLess() = scenario(players = 3) {
        alice.battlefield(hagwife, "Swamp", "Mountain")
        backFaceUp(hagwife)
        attach(hagwife, "carol")
        alice.hand(heavySteps, lash)
        alice.casts(heavySteps, target = "carol")
        assertEquals(1, landsTapped(alice))
        resolveAll()
        assertEquals(TargetRef.Player(carol.id), state.objOrThrow(card(heavySteps)).attachedTo)
        assertTrue(castable(alice, lash), "{R} at Carol")
        alice.casts(lash, target = "carol")
        assertEquals(2, landsTapped(alice))
        resolveAll()
        expect { carol.life shouldBe 18 }
    }

    // CR 115.9b: at another player they cost the same
    @Test
    fun yourSpellsAtAnotherPlayerCostNoLess() = scenario(players = 3) {
        alice.battlefield(hagwife, "Mountain")
        backFaceUp(hagwife)
        attach(hagwife, "carol")
        alice.hand(lash)
        alice.casts(lash, target = "bob")
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "{1}{R} with one Mountain")
    }

    // CR 109.5: "you" is the Curse's controller; another player's spells at the enchanted player cost the same
    @Test
    fun anotherPlayersSpellsAtTheEnchantedPlayerCostNoLess() = scenario(players = 3) {
        alice.battlefield(hagwife)
        backFaceUp(hagwife)
        attach(hagwife, "carol")
        bob.battlefield("Mountain")
        bob.hand(lash)
        turn(number = 2, active = bob)
        assertFalse(castable(bob, lash), "{1}{R} with one Mountain")
    }

    // ---- The creature that comes back as a Curse

    // CR 603.3d (the target is chosen as the trigger goes on the stack), 712.11a, 303.4b: back face up on that opponent; CR 603.2, 119.3: at that
    // player's upkeep only, they lose 1 life and the Curse's controller gains 1
    @Test
    fun theHagwifeComesBackAsACurseOnTheTargetedOpponent() = scenario(players = 3) {
        alice.battlefield(hagwife)
        bob.battlefield("Mountain")
        bob.hand(scorn)
        libraries()
        turn(number = 2, active = bob)
        bob.casts(scorn, target = hagwife)
        resolveAll()
        val asked = decision<Decision.Targets>()
        assertEquals(alice.id, asked.player)
        assertEquals(setOf<TargetRef>(TargetRef.Player(bob.id), TargetRef.Player(carol.id)), asked.options.toSet())
        targets("carol")
        resolveAll()
        val curse = state.objOrThrow(card(hagwife))
        assertEquals(Zone.Battlefield, curse.zone)
        assertEquals(1, curse.face)
        assertEquals(alice.id, curse.controller)
        assertEquals(TargetRef.Player(carol.id), curse.attachedTo)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            carol.life shouldBe 19
            alice.life shouldBe 21
        }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect {
            bob.life shouldBe 20
            carol.life shouldBe 19
            alice.life shouldBe 21
        }
    }

    // CR 603.3a, 603.10a, 109.5: "you" is the player who controlled it as it died, not its owner (whose spell cost less, an opponent's now)
    @Test
    fun aStolenHagwifeCursesAnOpponentOfWhoeverControlledIt() = scenario(players = 3) {
        alice.battlefield(hagwife, "Mountain")
        alice.hand(scorn)
        libraries()
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(hagwife), duration = Duration.Indefinitely)
        alice.casts(scorn, target = hagwife)
        resolveAll()
        val asked = decision<Decision.Targets>()
        assertEquals(bob.id, asked.player)
        assertEquals(setOf<TargetRef>(TargetRef.Player(alice.id), TargetRef.Player(carol.id)), asked.options.toSet())
        targets("alice")
        resolveAll()
        val curse = state.objOrThrow(card(hagwife))
        assertEquals(bob.id, curse.controller)
        assertEquals(TargetRef.Player(alice.id), curse.attachedTo)
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            alice.life shouldBe 19
            bob.life shouldBe 21
        }
    }

    // ---- What was attached, once one of them has left

    // CR 601.2h, 602.2b (sacrificed as the ability is activated), 704.5m: the Aura is in the graveyard before the ability resolves, which then
    // attaches nothing (CR 400.7)
    @Test
    fun sacrificingTheEnchantedCreatureLosesTheAura() = scenario {
        alice.battlefield(shackles, drudge)
        attach(shackles, drudge)
        bob.battlefield(hauler)
        alice.activates(shackles, target = hauler, choosing = listOf(drudge))
        expect {
            alice.graveyard has shackles
            stack.size shouldBe 1
        }
        resolveAll()
        expect {
            alice.graveyard has drudge
            alice.graveyard has shackles
            hauler lacksMechanic { it is Mechanic.CantAttack }
        }
    }

    // CR 400.3 (its owner's hand), 704.5m (then the Aura enchants nothing)
    @Test
    fun thePinionsReturnTheCreatureToItsOwner() = scenario {
        alice.battlefield(pinions)
        alice.hand("Island")
        bob.battlefield(hauler)
        attach(pinions, hauler)
        expect {
            hauler.power shouldBe 3
            hauler hasKeyword Keyword.Flying.kind
        }
        alice.activates(pinions, choosing = listOf("Island"))
        resolveAll()
        expect {
            bob.hand has hauler
            alice.graveyard has pinions
            alice.graveyard has "Island"
        }
    }

    // CR 113.7a, 608.2h: the Aura destroyed in response, "enchanted creature" is the one it was last on
    @Test
    fun theCreatureReturnsThoughThePinionsAreDestroyedInResponse() = scenario {
        alice.battlefield(pinions)
        alice.hand("Island")
        bob.battlefield(hauler, "Plains")
        bob.hand(unweaving)
        attach(pinions, hauler)
        alice.activates(pinions, choosing = listOf("Island"))
        alice.passes()
        bob.casts(unweaving, target = pinions)
        resolveAll()
        expect {
            alice.graveyard has pinions
            bob.hand has hauler
        }
    }

    // CR 113.7a, 608.2h: destroyed in response, the Curse still names the player it enchanted, who has one other Curse left
    @Test
    fun aCurseDestroyedInResponseStillNamesTheEnchantedPlayer() = scenario(players = 3) {
        alice.battlefield(countedIlls, heavySteps)
        attach(countedIlls, "bob")
        attach(heavySteps, "bob")
        bob.battlefield("Plains")
        bob.hand(unweaving)
        libraries()
        advanceTo(TurnStep.Upkeep, turn = 2)
        targets("alice", "carol")
        bob.casts(unweaving, target = countedIlls)
        resolveAll()
        expect {
            alice.graveyard has countedIlls
            alice.hand.size shouldBe 1
            carol.hand.size shouldBe 1
            bob.hand.size shouldBe 0
        }
    }

    // CR 608.2h: its counters too are those it left with, three, so the player it enchanted loses the game (CR 104.3e)
    @Test
    fun aVerdictDestroyedInResponseWithThreeCountersStillFalls() = scenario(players = 3) {
        alice.battlefield(lastVerdict, counters = listOf(CounterKind.Named("judgment") to 3))
        attach(lastVerdict, "bob")
        bob.battlefield("Plains")
        bob.hand(unweaving)
        turn(number = 3, active = carol)
        advanceTo(TurnStep.Upkeep, turn = 4)
        alice.passes()
        bob.casts(unweaving, target = lastVerdict)
        resolveAll()
        assertTrue(state.player(bob.id).lost, "Bob was the enchanted player")
        assertFalse(state.player(alice.id).lost || state.player(carol.id).lost)
    }

    // ---- From the graveyard and from exile

    // CR 113.6m: the ability moves the card out of the graveyard, so it can be activated only there
    @Test
    fun theGraceComesBackOnlyFromTheGraveyard() = scenario {
        alice.battlefield(grace, hauler, "Plains", "Plains", "Plains", "Plains")
        attach(grace, hauler)
        assertFalse(activatable(grace), "on the battlefield")
        move(grace, Zone.Graveyard)
        assertTrue(activatable(grace), "in the graveyard")
        alice.activates(grace, target = hauler)
        resolveAll()
        assertEquals(TargetRef.Object(card(hauler)), state.objOrThrow(card(grace)).attachedTo)
        expect {
            hauler.power shouldBe 3
            hauler hasKeyword Keyword.Flying.kind
        }
    }

    // CR 602.5d, 307.1: not in another player's turn
    @Test
    fun theGraceWaitsForYourMainPhase() = scenario {
        alice.battlefield(hauler, "Plains", "Plains", "Plains", "Plains")
        alice.graveyard(grace)
        turn(number = 2, active = bob, priority = alice)
        assertFalse(activatable(grace))
    }

    // CR 702.35a: discarded to pay for the Pinions' ability, it is cast from exile before that ability resolves
    @Test
    fun theDiscardedFuryIsCastForItsMadnessCost() = scenario {
        alice.battlefield(pinions, hauler, drudge, "Mountain", "Mountain")
        attach(pinions, hauler)
        alice.hand(fury)
        alice.activates(pinions, choosing = listOf(fury))
        expect { alice.exile has fury }
        playOut(drudge)
        assertEquals(TargetRef.Object(card(drudge)), state.objOrThrow(card(fury)).attachedTo)
        expect {
            drudge.power shouldBe 4
            drudge.toughness shouldBe 4
            alice.hand has hauler
            alice.graveyard has pinions
        }
    }

    // CR 702.35a, 601.2c: with no creature to target it can't be cast, so its owner puts it into the graveyard
    @Test
    fun withNothingToEnchantTheFuryGoesToTheGraveyard() = scenario {
        alice.battlefield(reliquary, "Mountain", "Mountain")
        alice.hand(fury)
        alice.activates(reliquary, choosing = listOf(fury))
        expect { alice.exile has fury }
        playOut()
        expect {
            stack.isEmpty()
            alice.graveyard has fury
            alice.life shouldBe 21
        }
    }

    // ---- Attacking, dying, and a land

    // CR 303.4e (the enchanted creature's controller controls the granted ability), 508.4 (and chooses which defending player the Angel attacks),
    // 511.2 (exiled as the end of combat step begins)
    @Test
    fun theAngelIsTheAttackersAndAttacksWhomTheyChoose() = scenario(players = 3) {
        alice.battlefield(litany)
        bob.battlefield(hauler)
        attach(litany, hauler)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(hauler, defender = "alice")
        resolveAll()
        val asked = decision<Decision.Targets>()
        assertEquals(bob.id, asked.player)
        assertEquals(setOf<TargetRef>(TargetRef.Player(alice.id), TargetRef.Player(carol.id)), asked.options.toSet())
        targets("carol")
        resolveAll()
        val angel = state.objOrThrow(tokens("Angel Token").single())
        assertEquals(bob.id, angel.controller)
        assertTrue(angel.tapped)
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        assertEquals(emptyList(), tokens("Angel Token"))
        expect {
            alice.life shouldBe 18
            carol.life shouldBe 16
        }
    }

    // CR 508.1d: the enchanted creature must attack (whom, its controller chooses); CR 603.2, 712.11a: it dies, and the Aura comes back as the creature
    // on its other face, under its controller's control
    @Test
    fun theItchingCreatureMustAttackAndLeavesAHorror() = scenario(players = 3) {
        alice.battlefield(itch, hauler)
        bob.battlefield(drudge)
        attach(itch, drudge)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        val offered = Engine.options(state, bob.id).filterIsInstance<Input.DeclareAttackers>()
        assertTrue(offered.isNotEmpty() && offered.all { it.attacks.isNotEmpty() }, "it attacks if able: $offered")
        bob.attacks(drudge, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(hauler to drudge)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.graveyard has drudge
            alice.battlefield has itch
            itch.power shouldBe 3
            itch.toughness shouldBe 4
            itch.colors shouldBe listOf(Color.Red)
        }
        assertEquals(1, state.objOrThrow(card(itch)).face)
    }

    // CR 603.10a: a trigger on dying looks back, so it sees the creature the Aura was on though both are destroyed at once
    @Test
    fun theHorrorComesThoughBothAreDestroyedAtOnce() = scenario {
        alice.battlefield(itch, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(drudge)
        attach(itch, drudge)
        alice.hand(purge)
        alice.casts(purge)
        resolveAll()
        expect {
            bob.graveyard has drudge
            alice.battlefield has itch
            itch.power shouldBe 3
        }
    }

    // CR 701.16a; CR 106.1b, 605.1a: the land's granted ability makes two mana of the one color chosen
    @Test
    fun theGrovesLandMakesTwoManaOfOneColor() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Mountain")
        alice.hand(grove)
        alice.casts(grove, target = "Mountain", paying = listOf("Forest", "Forest", "Forest"))
        resolveAll()
        assertEquals(1, tokens("Clue Token").size)
        alice.activates("Mountain", ability = 1, color = Color.Blue)
        expect { alice.pool.map { it.color } shouldBe listOf<Color?>(Color.Blue, Color.Blue) }
    }
}
