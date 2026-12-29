package arcanum.engine.sets.bfz

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/*
 * BFZ chunk 06: Equipment that watches combat, Eldrazi that take from exile, a defending player's exiles, and restrictions with a condition.
 */
class BfzChunk06EldraziAndEquipmentScenariosTest {
    private val edge = Cards.invent("Hedron Edge", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+1.
        Whenever equipped creature becomes blocked by one or more colorless creatures, it gains deathtouch until end of turn.
        Equip {2}
    """)
    private val maul = Cards.invent("Quarry Maul", "{2}", "Artifact — Equipment", """
        Whenever equipped creature attacks, you may return a land you control to its owner's hand. If you do, the creature gets +2/+2 until end of turn.
        Equip {2}
    """)
    private val arrows = Cards.invent("Gloomthread Arrows", "{1}", "Artifact — Equipment", """
        Equipped creature has "{2}, {T}: This creature deals 1 damage to target creature. If a colorless creature is dealt damage this way, tap it."
        Equip {2}
    """)
    private val tangle = Cards.invent("Verdant Tangle", null, "Land", """
        This land enters tapped.
        When this land enters, you may look at the top five cards of your library. If you do, reveal up to one basic land card from among them, then put that card on top of your library and the rest on the bottom in any order.
        {T}: Add {G}.
    """)
    private val bearing = Cards.invent("Regent's Bearing", "{3}", "Instant", """
        As an additional cost to cast this spell, reveal a colorless creature card from your hand.
        Exile target creature if its power is less than or equal to the revealed card's power.
    """)
    private val vanguard = Cards.invent("Brash Vanguard", "{1}{R}", "Creature — Human Warrior Ally",
        "This creature attacks each combat if able unless you control another Ally.", "2/2")
    private val harvester = Cards.invent("Null Harvester", "{9}", "Creature — Eldrazi", """
        Your opponents can't cast spells with even mana values. (Zero is even.)
        Your opponents can't block with creatures with even mana values.
    """, "11/9")
    private val kezzik = Cards.invent("Kezzik, Hedron Miner", "{3}{R}", "Legendary Creature — Goblin Ally",
        "Whenever you cast an instant or sorcery spell that targets only Kezzik, copy that spell for each other creature you control that the spell could target. Each copy targets a different one of those creatures.",
        "3/3")
    private val plunderer = Cards.invent("Umbral Plunderer", "{6}", "Creature — Eldrazi Processor",
        "As this creature enters, you may put two cards your opponents own from exile into their owners' graveyards. If you do, this creature enters with four +1/+1 counters on it.",
        "5/5")
    private val scourge = Cards.invent("Scourge of Ondara", "{7}", "Creature — Eldrazi",
        "Whenever this creature attacks, defending player exiles two permanents they control.", "7/5")
    private val ulzharac = Cards.invent("Ulzharac, the Endless Maw", "{10}", "Legendary Creature — Eldrazi", """
        When you cast this spell, exile two target permanents.
        Indestructible
        Whenever Ulzharac attacks, defending player exiles the top twenty cards of their library.
    """, "10/10")
    private val orvik = Cards.invent("Orvik Unbound", "{3}{B}{B}", "Legendary Planeswalker — Nixilis", """
        [+1]: You draw a card and you lose 1 life.
        [−3]: Destroy target creature.
        [−8]: Target opponent gets an emblem with "Whenever a player draws a card, you lose 2 life."
    """, loyalty = "5")
    private val focus = Cards.invent("Shapecrafter's Focus", "{W}", "Instant",
        "Target creature gets +2/+2 until end of turn. Prevent all damage that would be dealt to that creature this turn by colorless sources.")
    private val sower = Cards.invent("Barren Sower", "{6}", "Creature — Eldrazi",
        "When you cast this spell, target opponent exiles the top four cards of their library, then you may put any number of land cards that player owns from exile onto the battlefield under your control.",
        "5/8")
    private val wavecaller = Cards.invent("Halimar Wavecaller", "{2}{U}", "Creature — Human Wizard Ally", """
        When this creature enters, you may return target card with awaken from your graveyard to your hand.
        Land creatures you control have flying.
    """, "2/3")

    private val soldier = Cards.invent("Bfz06 Road Soldier", "{2}{W}", "Creature — Human Soldier", "", "3/3")
    private val elf = Cards.invent("Bfz06 Elf", "{1}{G}", "Creature — Elf", "", "2/2")
    private val golem = Cards.invent("Bfz06 Golem", "{4}", "Artifact Creature — Golem", "", "2/6")
    private val drone = Cards.invent("Bfz06 Drone", "{3}", "Creature — Eldrazi Drone", "", "3/3")
    private val ally = Cards.invent("Bfz06 Scout", "{W}", "Creature — Human Scout Ally", "", "1/1")
    private val wisp = Cards.invent("Bfz06 Wisp", "{0}", "Creature — Spirit", "", "1/1")
    private val veiled = Cards.invent("Bfz06 Veiled Goblin", "{1}{R}", "Creature — Goblin", "Shroud", "1/4")
    private val swapper = Cards.invent("Bfz06 Swapper", "{2}{U}", "Creature — Illusion",
        "Whenever this creature blocks a creature, you may return this creature to its owner's hand. If you do, you may put a creature card from your hand onto the battlefield blocking that creature.",
        "1/1")
    private val jolt = Cards.invent("Bfz06 Jolt", "{R}", "Instant", "Bfz06 Jolt deals 2 damage to target creature.")
    private val beam = Cards.invent("Bfz06 Beam", "{1}", "Instant", "Bfz06 Beam deals 2 damage to target creature.")
    private val study = Cards.invent("Bfz06 Study", "{U}", "Instant", "Draw a card.")
    private val rally = Cards.invent("Bfz06 Awakening", "{1}{G}", "Sorcery",
        "You gain 2 life.\nAwaken 2—{4}{G} (If you cast this spell for {4}{G}, also put two +1/+1 counters on target land you control and it becomes a 0/0 Elemental creature with haste. It's still a land.)")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })
    private fun Scenario.damageOn(name: String) = state.obj(card(name))?.damage

    /** Alice attacks Bob with [name]. */
    private fun Scenario.attackWith(name: String, defender: String = "bob") {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(name, defender = defender)
    }

    // ---- Equipment

    // CR 509.3e: one trigger for two colorless blockers; "it" is the equipped creature
    @Test
    fun twoColorlessBlockersTriggerTheEdgeOnce() = scenario {
        alice.battlefield(soldier, edge)
        attach(edge, soldier)
        bob.battlefield(golem, drone, elf)
        attackWith(soldier)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(golem to soldier, drone to soldier, elf to soldier)
        assertEquals(1, state.stack.size)
        resolveAll()
        expect {
            soldier hasKeyword Keyword.Deathtouch.kind
            soldier.power shouldBe 4
            golem lacksKeyword Keyword.Deathtouch.kind
        }
    }

    @Test
    fun aColoredBlockerDoesNotTriggerTheEdge() = scenario {
        alice.battlefield(soldier, edge)
        attach(edge, soldier)
        bob.battlefield(golem, elf)
        attackWith(soldier)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(elf to soldier)
        assertEquals(0, state.stack.size)
        expect { soldier lacksKeyword Keyword.Deathtouch.kind }
    }

    // CR 509.3e, 509.4: an effect that adds the first colorless blocker triggers it too, though a colored creature had blocked before
    @Test
    fun aColorlessCreatureEnteringBlockingTriggersTheEdge() = scenario {
        alice.battlefield(soldier, edge)
        attach(edge, soldier)
        bob.battlefield(swapper)
        bob.hand(golem)
        attackWith(soldier)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(swapper to soldier)
        playOut(golem)
        expect {
            bob.battlefield has golem
            soldier hasKeyword Keyword.Deathtouch.kind
        }
    }

    // CR 509.3e: a second colorless creature blocking the same attacker isn't a new "blocked by one or more"
    @Test
    fun aSecondColorlessBlockerDoesNotTriggerTheEdgeAgain() = scenario {
        alice.battlefield(soldier, edge)
        attach(edge, soldier)
        bob.battlefield(swapper, drone)
        bob.hand(golem)
        attackWith(soldier)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(swapper to soldier, drone to soldier)
        assertEquals(2, state.stack.size)
        resolve()
        while (pending != null) if (pending is Decision.ChooseObjects) bob.chooses(golem) else answer(Answer.YesNo(true))
        expect { bob.battlefield has golem }
        assertEquals(1, state.stack.size)
    }

    // CR 118.12: the land goes back and the attacker, not the Equipment, grows; declined, neither happens
    @Test
    fun returningALandStrengthensTheAttacker() = listOf(true, false).forEach { yes ->
        scenario {
            alice.battlefield(soldier, maul, "Plains")
            attach(maul, soldier)
            attackWith(soldier)
            playOut("Plains", may = yes)
            expect {
                soldier.power shouldBe (if (yes) 5 else 3)
                soldier.toughness shouldBe (if (yes) 5 else 3)
                alice.hand.names shouldBe (if (yes) listOf("Plains") else emptyList())
            }
        }
    }

    // CR 113.10, 105.2c: the damaged creature is tapped only when it is colorless
    @Test
    fun theArrowsTapOnlyAColorlessCreature() = listOf(golem to true, soldier to false).forEach { (hit, taps) ->
        scenario {
            alice.battlefield(elf, arrows, "Forest", "Forest")
            attach(arrows, elf)
            bob.battlefield(golem, soldier)
            alice.activates(elf, target = hit)
            playOut()
            assertEquals(1, damageOn(hit))
            expect { hit.tapped shouldBe taps }
        }
    }

    // ---- Library and hand

    // CR 401.4: at most one basic land card stays on top; the others go to the bottom in the order chosen
    @Test
    fun theTangleKeepsOneBasicLandOnTop() {
        fun Scenario.look() {
            alice.library(elf, "Forest", soldier, "Island", golem, "Swamp")
            alice.hand(tangle)
            alice.plays(tangle)
            resolveAll()
            answer(Answer.YesNo(true))
        }
        scenario {
            look()
            val choice = decision<Decision.ChooseObjects>()
            assertEquals(0 to 1, choice.min to choice.max)
            assertFails { alice.chooses(elf) }
            alice.chooses("Island")
            val rest = decision<Decision.ChooseObjects>()
            assertEquals(4, rest.options.size)
            answer(Answer.Objects(rest.options.reversed()))
            resolveAll()
            expect { alice.library.names shouldBe listOf("Island", "Swamp") + listOf(elf, "Forest", soldier, golem).reversed() }
        }
        scenario {
            look()
            alice.chooses()
            answer(Answer.Objects(decision<Decision.ChooseObjects>().options))
            resolveAll()
            expect { alice.library.names shouldBe listOf("Swamp", elf, "Forest", soldier, "Island", golem) }
        }
    }

    // CR 601.2b, 608.2h: the revealed colorless card's power limits what is exiled; a greater power stays
    @Test
    fun theRevealedCardsPowerDecides() = listOf(true, false).forEach { small ->
        scenario {
            alice.lands("Plains", 3)
            alice.hand(bearing, drone, elf)
            bob.battlefield(soldier, scourge)
            alice.casts(bearing, target = if (small) soldier else scourge)
            playOut(drone)
            expect {
                stack.isEmpty()
                alice.graveyard has bearing
                alice.hand has drone
                bob.exile.names shouldBe (if (small) listOf(soldier) else emptyList())
            }
        }
    }

    // CR 118.3, 601.2h: a colored creature card can't be revealed for it
    @Test
    fun withoutAColorlessCreatureCardItCantBeCast() {
        fun castable(card: String): Boolean {
            var found = false
            scenario {
                alice.lands("Plains", 3)
                alice.hand(bearing, card)
                bob.battlefield(soldier)
                found = Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(bearing) }
            }
            return found
        }
        assertEquals(true to false, castable(drone) to castable(elf))
    }

    // CR 702.113a: only a card with awaken is a legal target
    @Test
    fun theWavecallerReturnsACardWithAwaken() = scenario {
        alice.lands("Island", 3)
        alice.hand(wavecaller)
        alice.graveyard(study, rally, elf)
        alice.casts(wavecaller)
        playOut(rally)
        expect {
            alice.hand.names shouldBe listOf(rally)
            alice.graveyard.names.toSet() shouldBe setOf(study, elf)
        }
    }

    // ---- Requirements and restrictions

    // CR 508.1d: the Vanguard must attack only without another Ally on its side
    @Test
    fun theVanguardStaysHomeOnlyBesideAnotherAlly() {
        scenario {
            alice.battlefield(vanguard, elf)
            bob.battlefield(ally)
            advanceTo(TurnStep.DeclareAttackers)
            assertFails { perform(Input.DeclareAttackers(alice.id, emptyList())) }
            alice.attacks(vanguard)
        }
        scenario {
            alice.battlefield(vanguard, ally)
            advanceTo(TurnStep.DeclareAttackers)
            perform(Input.DeclareAttackers(alice.id, emptyList()))
            expect { vanguard.tapped shouldBe false }
        }
    }

    // CR 202.3, 509.1b: no opponent of its controller blocks with a creature of even mana value, zero included, nor casts such a spell
    @Test
    fun theHarvesterStopsEvenBlockersAndSpells() {
        listOf(elf, wisp, golem).forEach { even ->
            scenario(players = 3) {
                alice.battlefield(harvester)
                carol.battlefield(even, soldier)
                attackWith(harvester, defender = "carol")
                advanceTo(TurnStep.DeclareBlockers)
                assertFails { carol.blocks(even to harvester) }
            }
        }
        scenario(players = 3) {
            alice.battlefield(harvester)
            carol.battlefield(soldier)
            carol.lands("Island", 2)
            carol.hand(study, wisp)
            attackWith(harvester, defender = "carol")
            advanceTo(TurnStep.DeclareBlockers)
            carol.blocks(soldier to harvester)
            while (state.priority.holder != carol.id) passPriority()
            assertEquals(listOf(card(study)), Engine.options(state, carol.id).filterIsInstance<Input.Cast>().map { it.card }.distinct())
        }
    }

    // its controller isn't restricted, whoever attacks
    @Test
    fun theHarvestersControllerBlocksWithAnything() = scenario {
        alice.battlefield(harvester, elf)
        bob.battlefield(soldier)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(soldier)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(elf to soldier)
    }

    // ---- Copies

    // CR 707.10d: a copy for each other creature you control the spell could target, not for one with shroud nor for another player's
    @Test
    fun kezzikSharesTheSpellWithYourOtherCreatures() = scenario(players = 3) {
        alice.battlefield(kezzik, soldier, golem, veiled, "Mountain")
        alice.hand(jolt)
        bob.battlefield(drone)
        alice.casts(jolt, target = kezzik)
        resolveAll()
        val order = decision<Decision.ChooseObjects>()
        assertEquals(alice.id to setOf(card(soldier), card(golem)), order.player to order.options.toSet())
        alice.chooses(soldier, golem)
        resolveAll()
        assertEquals(listOf(2, 2, 2, 0, 0), listOf(kezzik, soldier, golem, veiled, drone).map { damageOn(it) })
    }

    // CR 603.2: another player's spell doesn't trigger it, nor does one that targets another creature
    @Test
    fun kezzikIgnoresOtherSpells() = scenario {
        alice.battlefield(kezzik, soldier, "Mountain")
        alice.hand(jolt)
        alice.casts(jolt, target = soldier)
        assertEquals(1, state.stack.size)
        resolveAll()
        assertEquals(listOf(0, 2), listOf(kezzik, soldier).map { damageOn(it) })
    }

    // ---- Exile

    // CR 614.1c, 118.3: two cards, each from any opponent; with one card the cost can't be paid
    @Test
    fun thePlundererProcessesTwoCardsAsItEnters() = listOf(true, false).forEach { both ->
        scenario(players = 3) {
            alice.lands("Island", 6)
            alice.hand(plunderer)
            alice.exile(elf)
            bob.exile(soldier)
            if (both) carol.exile(golem)
            alice.casts(plunderer)
            playOut(soldier, golem)
            expect {
                plunderer.zone shouldBe Zone.Battlefield
                plunderer.counters(p1p1) shouldBe (if (both) 4 else 0)
                plunderer.power shouldBe (if (both) 9 else 5)
                bob.graveyard.names shouldBe (if (both) listOf(soldier) else emptyList())
                carol.graveyard.names shouldBe (if (both) listOf(golem) else emptyList())
                alice.exile.names shouldBe listOf(elf)
            }
        }
    }

    // CR 508.5, 608.2d: the player attacked chooses among their own permanents
    @Test
    fun theDefendingPlayerChoosesWhatTheScourgeExiles() = scenario(players = 3) {
        alice.battlefield(scourge)
        bob.battlefield(elf, "Plains")
        carol.battlefield(soldier, golem, "Island")
        attackWith(scourge, defender = "carol")
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, choice.player)
        assertEquals(setOf(card(soldier), card(golem), card("Island")), choice.options.toSet())
        assertEquals(2 to 2, choice.min to choice.max)
        carol.chooses(golem, "Island")
        resolveAll()
        expect {
            carol.exile.names.toSet() shouldBe setOf(golem, "Island")
            carol.battlefield.names shouldBe listOf(soldier)
            bob.battlefield.size shouldBe 2
        }
    }

    // CR 609.3: with only one permanent, that one
    @Test
    fun aLonePermanentIsExiled() = scenario {
        alice.battlefield(scourge)
        bob.battlefield(elf)
        attackWith(scourge)
        playOut(elf)
        expect { bob.exile.names shouldBe listOf(elf) }
    }

    // CR 508.5, 121.4 (no loss until a draw): twenty cards of the player attacked, or as many as there are
    @Test
    fun ulzharacExilesTheDefendersLibrary() = scenario(players = 3) {
        alice.battlefield(ulzharac)
        bob.library(*Array(22) { "Forest" })
        carol.library(*Array(22) { "Island" })
        attackWith(ulzharac, defender = "carol")
        resolveAll()
        expect {
            carol.library.size shouldBe 2
            carol.exile.size shouldBe 20
            bob.library.size shouldBe 22
        }
    }

    // CR 601.2i: exactly two targets as it is cast, exiled before it resolves
    @Test
    fun castingUlzharacExilesTwoPermanents() = scenario {
        alice.lands("Plains", 10)
        alice.hand(ulzharac)
        bob.battlefield(elf, golem, soldier)
        alice.casts(ulzharac)
        val targets = decision<Decision.Targets>()
        assertEquals(2 to 2, targets.min to targets.max)
        answer(Answer.Targets(listOf(TargetRef.Object(card(elf)), TargetRef.Object(card(golem)))))
        resolve()
        expect {
            stack.names shouldBe listOf(ulzharac)
            bob.exile.names.toSet() shouldBe setOf(elf, golem)
        }
    }

    // CR 114.2: the emblem is the target opponent's, who loses 2 life whoever draws
    @Test
    fun orviksEmblemPunishesItsOwner() = scenario(players = 3) {
        alice.battlefield(orvik, counters = listOf(CounterKind.Loyalty to 8))
        alice.lands("Island", 1)
        alice.hand(study)
        alice.library(elf, elf)
        carol.library(elf, elf)
        carol.lands("Island", 1)
        carol.hand(study)
        alice.activates(orvik, ability = 2, target = "bob")
        playOut()
        alice.casts(study)
        playOut()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 18, 20) }
        alice.passes()
        bob.passes()
        carol.casts(study)
        playOut()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 16, 20) }
    }

    // CR 615.1a, 105.2c: only colorless sources' damage is prevented, and only to that creature
    @Test
    fun theFocusStopsColorlessDamage() = scenario {
        alice.lands("Plains", 1)
        alice.lands("Mountain", 4)
        alice.hand(focus, beam, beam, jolt)
        alice.battlefield(soldier, golem)
        alice.casts(focus, target = soldier, paying = listOf("Plains"))
        playOut()
        expect { soldier.toughness shouldBe 5 }
        alice.casts(beam, target = soldier)
        playOut()
        assertEquals(0, damageOn(soldier))
        alice.casts(jolt, target = soldier)
        playOut()
        assertEquals(2, damageOn(soldier))
        alice.casts(beam, target = golem)
        playOut()
        assertEquals(2, damageOn(golem))
    }

    // CR 608.2c, 406.3a, 110.2a: that opponent's land cards exiled earlier count too, a face-down card doesn't; they enter under your control
    @Test
    fun theSowerTakesAnyOfThatPlayersExiledLands() = scenario(players = 3) {
        alice.lands("Plains", 6)
        alice.hand(sower)
        bob.library(elf, "Island", golem, "Swamp", "Forest", "Forest")
        bob.exile("Mountain")
        put(bob, listOf(tangle), Zone.Exile, faceDown = true)
        carol.exile("Forest")
        alice.casts(sower)
        answer(Answer.Targets(listOf(TargetRef.Player(bob.id))))
        resolve()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(alice.id to 0, choice.player to choice.min)
        assertEquals(listOf("Island", "Mountain", "Swamp"), choice.options.map { nameOf(state.objOrThrow(it))!! }.sorted())
        answer(Answer.Objects(choice.options.filter { nameOf(state.objOrThrow(it)) != "Island" }))
        expect {
            stack.names shouldBe listOf(sower)
            "Swamp".controller shouldBe alice.id
            "Mountain".controller shouldBe alice.id
            "Swamp".tapped shouldBe false
            bob.exile.names.filterNotNull().toSet() shouldBe setOf(elf, golem, "Island", tangle)
            bob.library.size shouldBe 2
        }
    }

    // ---- Cards exiled face down (CR 406.3a)

    private val raid = Cards.invent("Barrens Raid", "{U}", "Sorcery",
        "Exile the top two cards of target opponent's library face down. You may look at and play those cards for as long as they remain exiled.")
    private val warden = Cards.invent("Exile Warden of Kroog", "{1}{W}", "Enchantment", "Each player can't play land cards from exile.")

    // CR 406.3, 406.3a: a card exiled face down has no characteristics, so it's no land card, also for the player who may look at it; it is turned
    // face up only as she plays it
    @Test
    fun theSowerLeavesALandExiledFaceDownThatItsPlayerMayLookAt() = scenario(players = 3) {
        alice.lands("Plains", 6)
        alice.lands("Island", 1)
        alice.hand(raid, sower)
        bob.library("Swamp", elf, "Mountain", golem, drone, ally, "Forest")
        alice.casts(raid, target = "bob")
        resolveAll()
        assertEquals(true, state.objOrThrow(card("Swamp")).faceDown)
        assertEquals(true, card("Swamp") in Engine.view(state).let { arcanum.engine.action.Knowledge.visible(state, it, alice.id) })
        alice.casts(sower)
        answer(Answer.Targets(listOf(TargetRef.Player(bob.id))))
        resolve()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(listOf(card("Mountain")), choice.options)
        assertEquals(false, card("Swamp") in choice.others)
        answer(Answer.Objects(choice.options))
        resolveAll()
        expect {
            "Mountain".controller shouldBe alice.id
            "Swamp".zone shouldBe Zone.Exile
        }
        alice.plays("Swamp")
        expect { "Swamp".controller shouldBe alice.id }
    }

    // CR 406.3a, 101.2: the card is turned face up just before it's played, so it is a land card played from exile, which the Warden forbids
    @Test
    fun aLandExiledFaceDownObeysCantPlayLandCardsFromExile() = listOf(true, false).forEach { forbidden ->
        scenario(players = 3) {
            alice.lands("Island", 1)
            alice.hand(raid)
            bob.library("Swamp", elf, "Forest")
            if (forbidden) carol.battlefield(warden)
            alice.casts(raid, target = "bob")
            resolveAll()
            if (forbidden) assertFails { alice.plays("Swamp") } else alice.plays("Swamp")
            expect { "Swamp".zone shouldBe if (forbidden) Zone.Exile else Zone.Battlefield }
        }
    }
}
