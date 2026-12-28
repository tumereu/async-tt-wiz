package arcanum.engine.sets.ori

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Magic Origins chunk 02: the Auras whose rules or combinations no earlier scenario plays, with three players where it matters. */
class OriChunk02EnchantScenariosTest {
    private val gait = Cards.invent("Cloudstep Gait", "{1}{U}", "Enchantment — Aura",
        "Enchant creature\nWhen this Aura enters, draw a card.\nEnchanted creature has flying.\nEnchanted creature can block only creatures with flying.")
    private val fervor = Cards.invent("Moonmad Fervor", "{1}{R}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature gets +3/+2 and has trample.\n" +
            "At the beginning of each upkeep, if a player cast two or more spells last turn, sacrifice this Aura.")
    private val sanctity = Cards.invent("Bloodbound Sanctity", "{2}{B}{B}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature gets +2/+2 and has flying and \"Sacrifice two other creatures: Regenerate this creature.\"")
    private val clutch = Cards.invent("Hierarch's Clutch", "{1}{W}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature gets +1/+1 and has \"Whenever this creature attacks, tap target creature defending player controls.\"")
    private val bloodfever = Cards.invent("Rampant Bloodfever", "{1}{R}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature gets +2/+1, has haste, and attacks each combat if able.\n" +
            "When enchanted creature dies, you may search your library for a card named Rampant Bloodfever, reveal it, put it into your hand, then shuffle.")
    private val fetters = Cards.invent("Fetters of Silence", "{3}{W}", "Enchantment — Aura",
        "Enchant nonland permanent\nEnchanted permanent can't attack or block, and its activated abilities can't be activated.")
    private val exhumation = Cards.invent("Verdant Exhumation", "{2}{B}{B}", "Sorcery",
        "Return target creature card from your graveyard to the battlefield. " +
            "If {G} was spent to cast this spell, that creature enters with an additional +1/+1 counter on it.")
    private val trek = Cards.invent("Wayfarer's Trek", "{3}{G}", "Sorcery",
        "Search your library for up to two basic land cards, reveal those cards, and put one onto the battlefield tapped and the other into your hand. Shuffle, then scry 1.")

    private val boar = Cards.invent("Bramble Boar O2", "{1}{G}", "Creature — Boar", "", "2/2")
    private val heron = Cards.invent("Lake Heron O2", "{1}{U}", "Creature — Bird", "Flying", "1/1")
    private val giant = Cards.invent("Hill Giant O2", "{3}{R}", "Creature — Giant", "", "3/3")
    private val imp = Cards.invent("Attic Imp O2", "{B}", "Creature — Imp", "", "1/1")
    private val whim = Cards.invent("Passing Whim O2", "{U}", "Instant", "You gain 1 life.")
    private val smite = Cards.invent("Swift Smite O2", "{B}", "Instant", "Destroy target creature.")
    private val lantern = Cards.invent("Dim Lantern O2", "{2}", "Artifact", "{T}: Add {C}.")

    private fun Scenario.libraries(cards: Int = 8) = players.forEach { it.library(*Array(cards) { "Swamp" }) }
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // CR 509.1b, 702.9b: the enchanted creature of an opponent flies and may block only a creature with flying
    @Test
    fun gaitLetsItBlockOnlyFliers() = scenario {
        alice.battlefield("Island", "Island", giant, heron)
        alice.hand(gait)
        alice.library("Swamp")
        bob.battlefield(boar)
        alice.casts(gait, target = boar)
        resolveAll()
        expect {
            alice.hand has "Swamp"
            boar hasKeyword Keyword.Flying.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant, heron)
        allPass()
        assertFails { bob.blocks(boar to giant) }
        bob.blocks(boar to heron)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.graveyard has heron
            bob.life shouldBe 17
        }
    }

    // CR 603.4: checked at each player's upkeep; two spells of one player, whoever it is, make its controller sacrifice the Aura
    @Test
    fun fervorIsSacrificedAfterAnyPlayersTwoSpells() = scenario(players = 3) {
        libraries()
        alice.battlefield(fervor, boar)
        attach(fervor, boar)
        carol.battlefield("Island", "Island")
        carol.hand(whim, whim)
        expect {
            boar.power shouldBe 5
            boar.toughness shouldBe 4
            boar hasKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.passes()
        carol.casts(whim)
        resolveAll()
        bob.passes()
        carol.casts(whim)
        resolveAll()
        expect { fervor.zone shouldBe Zone.Battlefield }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            alice.graveyard has fervor
            boar.power shouldBe 2
        }
    }

    // CR 603.4: one spell each by two players isn't "a player cast two or more"
    @Test
    fun fervorStaysAfterOneSpellEach() = scenario(players = 3) {
        libraries()
        alice.battlefield(fervor, boar, "Island")
        attach(fervor, boar)
        alice.hand(whim)
        bob.battlefield("Island")
        bob.hand(whim)
        alice.casts(whim)
        resolveAll()
        alice.passes()
        bob.casts(whim)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect { fervor.zone shouldBe Zone.Battlefield }
    }

    // CR 613.1f, 602.2, 701.19a: the creature's controller pays, with two creatures other than the enchanted one
    @Test
    fun sanctityRegeneratesForTwoOtherCreatures() = scenario {
        alice.battlefield(sanctity, "Swamp")
        bob.battlefield(giant, imp, boar)
        attach(sanctity, giant)
        alice.hand(smite)
        alice.casts(smite, target = giant)
        alice.passes()
        assertFalse(canActivate(alice, giant), "The Aura's controller doesn't control the ability")
        bob.activates(giant, choosing = listOf(imp, boar))
        resolveAll()
        expect {
            giant.zone shouldBe Zone.Battlefield
            giant.tapped shouldBe true
            giant.power shouldBe 5
            sanctity.zone shouldBe Zone.Battlefield
            bob.graveyard has imp
            bob.graveyard has boar
        }
    }

    // CR 602.2b, 118.3: the enchanted creature itself isn't one of the two
    @Test
    fun sanctityNeedsTwoOthers() = scenario {
        alice.battlefield(sanctity, giant, imp)
        attach(sanctity, giant)
        assertFalse(canActivate(alice, giant), "Only one other creature")
    }

    // CR 508.5, 603.3d: with three players only the attacked player's creatures can be targets
    @Test
    fun clutchTapsACreatureOfTheAttackedPlayer() = scenario(players = 3) {
        alice.battlefield(clutch, giant)
        attach(clutch, giant)
        bob.battlefield(boar)
        carol.battlefield(heron, imp)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant, defender = "carol")
        assertEquals(setOf<TargetRef>(TargetRef.Object(card(heron)), TargetRef.Object(card(imp))), decision<Decision.Targets>().options.toSet())
        targets(imp)
        resolveAll()
        expect {
            giant.power shouldBe 4
            imp.tapped shouldBe true
            heron.tapped shouldBe false
        }
    }

    // CR 702.10b, 508.1d: a creature that came under its controller's control this turn has haste and must attack
    @Test
    fun bloodfeverMakesANewCreatureAttack() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.battlefield(boar, sick = true)
        alice.hand(bloodfever)
        alice.casts(bloodfever, target = boar)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks() }
        alice.attacks(boar)
        expect {
            boar.power shouldBe 4
            boar.toughness shouldBe 3
            boar.tapped shouldBe true
        }
    }

    // CR 603.10a, 109.5: "you" is the Aura's controller, though an opponent controlled the creature
    @Test
    fun bloodfeverFindsAnotherForItsController() = scenario {
        alice.battlefield(bloodfever, "Swamp")
        bob.battlefield(boar)
        attach(bloodfever, boar)
        alice.hand(smite)
        alice.library("Swamp", bloodfever, "Swamp")
        bob.library(bloodfever)
        alice.casts(smite, target = boar)
        resolveAll()
        may(true)
        playOut(bloodfever)
        expect {
            alice.graveyard has bloodfever
            alice.hand has bloodfever
            bob.library.size shouldBe 1
        }
    }

    // CR 702.5a, 602.5, 605.1a: any nonland permanent; a mana ability is an activated ability too
    @Test
    fun fettersSilenceAnArtifactsManaAbility() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(fetters)
        bob.battlefield(lantern, "Island")
        alice.casts(fetters)
        val options = decision<Decision.Targets>().options
        assertTrue(TargetRef.Object(card(lantern)) in options, "The artifact is offered: $options")
        assertFalse(TargetRef.Object(card("Island")) in options, "A land isn't: $options")
        targets(lantern)
        playOut()
        resolveAll()
        alice.passes()
        assertFalse(canActivate(bob, lantern), "Its mana ability can't be activated")
        assertTrue(canActivate(bob, "Island"), "Other permanents' can")
    }

    // CR 614.1c, 106.3: the counter only when green mana was spent
    @Test
    fun exhumationCountsGreenMana() {
        for (green in listOf(true, false)) scenario {
            alice.battlefield("Swamp", "Swamp", "Swamp", if (green) "Forest" else "Swamp")
            alice.graveyard(boar)
            alice.hand(exhumation)
            alice.casts(exhumation, target = boar)
            resolveAll()
            expect {
                boar.zone shouldBe Zone.Battlefield
                boar.counters(CounterKind.PowerToughness(1, 1)) shouldBe if (green) 1 else 0
            }
        }
    }

    // CR 608.2c, 101.3: with only one land found, it goes onto the battlefield
    @Test
    fun trekPutsASingleLandOntoTheBattlefield() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(trek)
        alice.library(boar, "Island", boar)
        alice.casts(trek)
        playOut("Island", "Island")
        resolveAll()
        expect {
            "Island".zone shouldBe Zone.Battlefield
            "Island".tapped shouldBe true
            alice.hand.size shouldBe 0
        }
    }
}
