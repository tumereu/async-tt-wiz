package arcanum.engine.sets.ths

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.spm.loreChapter
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** THS sweep: siblings of the bugs the set's chunks found, before a card meets them. */
class ThsSweepScenariosTest {
    private val levy = Cards.invent("Levy on the Forges", "{1}{R}", "Sorcery",
        "Exile all artifacts. For each artifact exiled this way, that artifact's controller creates a Treasure token.")
    private val seizing = Cards.invent("Wrongful Seizing", "{3}{U}{U}", "Sorcery", "Gain control of target permanent.")
    private val sentry = Cards.invent("Rustjoint Sentry", "{2}", "Artifact", "")
    private val censer = Cards.invent("Smoke-Worn Censer", "{1}", "Artifact", "")
    private val stratagem = Cards.invent("Tidewall Stratagem", "{U}", "Instant", "Up to two target creatures each get +0/+3 until end of turn. Untap those creatures. " +
        "At this turn's next end of combat, tap each creature that was blocked by one of those creatures this turn and it doesn't untap during its controller's next untap step.")
    private val onslaught = Cards.invent("Second Onslaught of Akros", "{2}{R}{R}", "Sorcery",
        "Untap all creatures you control. After this main phase, there is an additional combat phase followed by an additional main phase.")
    private val torpor = Cards.invent("Stonebound Torpor", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, tap enchanted creature. It doesn't untap during its controller's next untap step.
    """.trimIndent())
    private val loom = Cards.invent("Loom of the Three Fates", "{1}", "Artifact",
        "{1}{U}: Attach target Aura attached to a permanent to another permanent with the same controller.")
    private val breaking = Cards.invent("Breaking of the Vow", "{W}", "Instant", "Destroy target enchantment.")
    private val weariness = Cards.invent("Weariness of the March", "{1}{U}", "Sorcery",
        "Tap each creature that attacked this turn. It doesn't untap during its controller's next untap step.")
    private val saga = Cards.invent("The Trials of Setessa", "{2}{U}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after II.)
        I — Draw a card.
        II — Whenever you cast a spell this turn, draw a card.
    """.trimIndent())
    private val twoPaths = Cards.invent("Two Paths of Nyx", "{1}{W}", "Instant", """
        Choose one —
        • Exile target artifact you control. Return it to the battlefield under its owner's control at the beginning of the next end step.
        • Exile target creature you control. Return it to the battlefield tapped under its owner's control at the beginning of the next end step.
    """.trimIndent())
    private val twiceTold = Cards.invent("Twice-Told Omen", "{1}{U}", "Sorcery",
        "Draw a card at the beginning of the next turn's upkeep. You gain 2 life at the beginning of the next end step.")
    private val omen = Cards.invent("Omen of the Fallen", "{1}{B}", "Instant",
        "Target creature gets +1/+0 until end of turn. When that creature dies this turn, draw a card. Target opponent loses 1 life.")
    private val shattering = Cards.invent("Shattering Blast", "{1}{R}", "Sorcery",
        "Destroy target Equipment. Shattering Blast deals 2 damage to that Equipment's controller.")
    private val receding = Cards.invent("Receding Blast", "{1}{R}", "Sorcery",
        "Return target Mountain to its owner's hand. Receding Blast deals 2 damage to that land's controller.")
    private val blade = Cards.invent("Adamant Kopis", "{2}", "Artifact — Equipment", "Indestructible\nEquip {2}")
    private val wall = Cards.invent("Tidewall Guard", "{W}", "Creature — Wall", "Defender", "0/4")
    private val hoplite = Cards.invent("Sleepless Hoplite", "{1}{W}", "Creature — Human Soldier", "Vigilance", "2/2")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(12) { "Forest" }) }
    private fun Scenario.permanents(name: String) =
        state.battlefield.filter { view()[it]?.characteristics?.name == name }.groupingBy { view()[it]!!.controller }.eachCount()

    // ---- For each object, that object's controller

    // CR 108.4a, 608.2h: Bob controlled the Sentry Alice owns
    @Test
    fun aStolenArtifactsLastControllerGetsTheTreasure() = scenario(players = 3) {
        libraries()
        alice.battlefield(sentry)
        carol.battlefield(censer)
        bob.hand(seizing)
        alice.hand(levy)
        bob.castsWithoutCosts(seizing, target = sentry)
        playOut()
        alice.castsWithoutCosts(levy)
        playOut()
        expect { sentry.zone shouldBe Zone.Exile }
        assertEquals(mapOf<PlayerId?, Int>(bob.id to 1, carol.id to 1), permanents("Treasure Token"))
    }

    // ---- "doesn't untap during its controller's next untap step"

    // CR 608.2c, 608.2h, 502.3: nothing was blocked by the first end of combat: what the Wall blocks in the turn's second combat isn't held
    @Test
    fun aHoldOnNothingHoldsNothingLater() = scenario {
        libraries()
        alice.battlefield(wall)
        alice.hand(stratagem)
        bob.battlefield(ogre)
        bob.hand(onslaught)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        alice.castsWithoutCosts(stratagem, targets = listOf(wall))
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        assertEquals(0, state.delayedTriggers.size)
        advanceTo(TurnStep.PostcombatMain)
        bob.castsWithoutCosts(onslaught)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, defender = "alice")
        while (state.priority.holder != null) passPriority()
        alice.blocks(wall to ogre)
        advanceTo(TurnStep.End)
        expect { ogre.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertEquals(bob.id, state.turn.active)
        expect { ogre.tapped shouldBe false }
    }

    // CR 608.2h, 502.3: the creature enchanted as the ability resolved, after the Aura has gone, through its controller's next untap step only
    @Test
    fun theOnceEnchantedCreatureStaysTapped() = scenario(players = 3) {
        libraries()
        alice.hand(torpor)
        bob.battlefield(ogre, calf)
        bob.hand(breaking)
        alice.castsWithoutCosts(torpor, target = ogre)
        playOut()
        expect { ogre.tapped shouldBe true }
        bob.castsWithoutCosts(breaking, target = torpor)
        playOut()
        expect { alice.graveyard has torpor }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(bob.id, state.turn.active)
        expect { ogre.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        assertEquals(bob.id, state.turn.active)
        expect { ogre.tapped shouldBe false }
    }

    // CR 608.2c, 502.3: "it" is each creature the spell tapped (the vigilant Hoplite too), not one that stayed home
    @Test
    fun eachAttackerIsTappedAndHeld() = scenario(players = 3) {
        libraries()
        alice.battlefield(hoplite, ogre, calf)
        alice.hand(weariness)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hoplite, ogre, defender = "bob")
        advanceTo(TurnStep.PostcombatMain)
        expect { hoplite.tapped shouldBe false }
        alice.castsWithoutCosts(weariness)
        resolveAll()
        expect {
            hoplite.tapped shouldBe true
            calf.tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertEquals(alice.id, state.turn.active)
        expect {
            hoplite.tapped shouldBe true
            ogre.tapped shouldBe true
            calf.tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 7)
        expect {
            hoplite.tapped shouldBe false
            ogre.tapped shouldBe false
        }
    }

    // CR 608.2h, 701.3a: not the creature the Aura is moved to afterwards
    @Test
    fun aMovedAuraDoesntTakeItsHoldAlong() = scenario {
        libraries()
        alice.battlefield(loom)
        alice.hand(torpor)
        bob.battlefield(ogre)
        bob.battlefield(calf, tapped = true)
        alice.castsWithoutCosts(torpor, target = ogre)
        playOut()
        alice.activatesWithoutCosts(loom, target = torpor)
        playOut(calf)
        assertEquals<Any?>(card(calf), (state.objOrThrow(card(torpor)).attachedTo as? TargetRef.Object)?.id)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            ogre.tapped shouldBe true
            calf.tapped shouldBe false
        }
    }

    // ---- a delayed trigger's words

    private fun Scenario.delayedWords(): List<String?> = state.delayedTriggers.values.map { it.text }

    // CR 603.7a, 715.2b: a chapter's symbol isn't its effect's trigger condition
    @Test
    fun aChaptersDelayedTriggerSaysWhenItTriggers() = scenario {
        loreChapter(saga, 2, "Plains", "Plains", "Plains")
        resolveAll()
        assertEquals(listOf<String?>("Whenever you cast a spell this turn, draw a card."), delayedWords())
    }

    // CR 603.7a, 700.2: the chosen mode's words
    @Test
    fun aModesDelayedTriggerSaysThatModesWords() = scenario {
        libraries()
        alice.battlefield(sentry, calf)
        alice.hand(twoPaths)
        alice.castsWithoutCosts(twoPaths, target = calf, modes = listOf(1))
        resolveAll()
        assertEquals(listOf<String?>("Return it to the battlefield tapped under its owner's control at the beginning of the next end step."), delayedWords())
    }

    // CR 603.7a: each of two says its own step
    @Test
    fun twoDelayedTriggersEachSayTheirOwnStep() = scenario {
        libraries()
        alice.hand(twiceTold)
        alice.castsWithoutCosts(twiceTold)
        resolveAll()
        assertEquals(listOf<String?>("Draw a card at the beginning of the next turn's upkeep.", "You gain 2 life at the beginning of the next end step."), delayedWords())
    }

    // ---- a target after a delayed trigger's sentence

    // CR 601.2c, 603.7a: chosen as the spell is cast; that opponent loses the life as it resolves, and only the card waits for the death
    @Test
    fun theOpponentLosesLifeBeforeTheCreatureDies() = scenario(players = 3) {
        libraries()
        bob.battlefield(calf)
        alice.hand(omen, unmaking)
        alice.castsWithoutCosts(omen, targets = listOf(calf, "carol"))
        resolveAll()
        expect {
            carol.life shouldBe 19
            bob.life shouldBe 20
        }
        alice.castsWithoutCosts(unmaking, target = calf)
        playOut()
        assertEquals(1, state.player(alice.id).hand.size)
        expect { carol.life shouldBe 19 }
    }

    // ---- that object's controller, of a target named by its subtype

    // CR 608.2c, 702.12b: indestructible, and controlled by another player than its owner
    @Test
    fun anUndestroyedEquipmentsControllerIsBurned() = scenario(players = 3) {
        libraries()
        carol.battlefield(blade)
        bob.hand(seizing)
        alice.hand(shattering)
        bob.castsWithoutCosts(seizing, target = blade)
        playOut()
        alice.castsWithoutCosts(shattering, target = blade)
        playOut()
        expect {
            blade.zone shouldBe Zone.Battlefield
            bob.life shouldBe 18
            carol.life shouldBe 20
        }
    }

    // CR 608.2h: returned to its owner's hand, its last controller is dealt the damage
    @Test
    fun aReturnedMountainsLastControllerIsBurned() = scenario(players = 3) {
        libraries()
        carol.battlefield("Mountain")
        bob.hand(seizing)
        alice.hand(receding)
        bob.castsWithoutCosts(seizing, target = "Mountain")
        playOut()
        alice.castsWithoutCosts(receding, target = "Mountain")
        playOut()
        expect {
            carol.hand has "Mountain"
            bob.life shouldBe 18
            carol.life shouldBe 20
        }
    }
}
