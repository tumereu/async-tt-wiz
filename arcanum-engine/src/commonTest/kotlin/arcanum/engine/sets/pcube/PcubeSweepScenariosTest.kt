package arcanum.engine.sets.pcube

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** PCUBE sweep: siblings of the chunks' fixes and widened rules: what "that creature" names at a step, who pays and who draws, and types as last known. */
class PcubeSweepScenariosTest {
    private val call = Cards.invent("Call of the Cornered", "{4}{R}{G}", "Enchantment",
        "At the beginning of your upkeep, reveal the top card of your library. If it's a creature card, put it onto the battlefield. That creature gains haste until end of turn. Sacrifice it at the beginning of the next end step.")
    private val harness = Cards.invent("Harness of Long Watches", "{2}", "Artifact — Equipment", """
        At the beginning of your upkeep, untap equipped creature. That creature gains vigilance until end of turn.
        At the beginning of your end step, untap equipped creature. You gain life equal to that creature's power.
        {2}: Untap equipped creature. That creature gains first strike until end of turn.
        Equip {1}
    """)
    private val fetter = Cards.invent("Nettlecrown Fetter", "{2}{U}", "Enchantment — Aura", """
        Enchant permanent
        At the beginning of the draw step of enchanted permanent's controller, tap that permanent.
    """)
    private val recordkeeper = Cards.invent("Den Recordkeeper", "{2}{G}", "Creature — Human Scout", """
        Whenever another creature you control dies, you may reveal cards from the top of your library until you reveal a creature card that shares a creature type with it. Put that card into your hand and the rest on the bottom of your library in a random order.
        Whenever another creature you control enters, you may reveal cards from the top of your library until you reveal a creature card that shares a creature type with it. Put that card into your hand and the rest on the bottom of your library in a random order.
    """, "2/2")
    private val coin = Cards.invent("Coin for the Night Bell", "{2}", "Artifact",
        "At the beginning of each player's upkeep, that player may pay {1}. If the player does, they draw a card.")

    private val wrap = Cards.invent("Mirewood Wrap", "{1}{G}", "Enchantment — Aura", """
        Enchant permanent
        When this Aura enters, untap enchanted permanent. It gains haste until end of turn.
        At the beginning of your end step, untap enchanted permanent. When you do, it gains vigilance until end of turn.
    """)
    private val grazer = Cards.invent("Quarrelwood Grazer", "{5}{G}", "Creature — Beast",
        "When a spell or ability an opponent controls causes you to discard this card, return it to your hand.", "4/5")
    private val torment = Cards.invent("Pcubesweep Torment", "{B}", "Sorcery", "Target player discards two cards.")
    private val silence = Cards.invent("Pcubesweep Silence", "{1}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")

    // "When you do" after an action that may do nothing
    private val lull = Cards.invent("Pcubesweep Lull", "{U}", "Instant", "Tap target creature. When you do, you gain 2 life.")
    private val rouse = Cards.invent("Pcubesweep Rouse", "{G}", "Instant", "Untap all creatures you control. When you do, you gain 2 life.")
    private val sunder = Cards.invent("Pcubesweep Sunder", "{B}", "Instant", "Destroy target creature. When you do, you gain 2 life.")
    private val scour = Cards.invent("Pcubesweep Scour", "{G}", "Instant", "Remove a counter from target creature. When you do, you gain 2 life.")
    private val rig = Cards.invent("Pcubesweep Rig", "{2}", "Artifact — Equipment", "{0}: Attach this Equipment to target creature you control. When you do, you gain 2 life.\nEquip {3}")
    private val bulwark = Cards.invent("Pcubesweep Bulwark", "{3}", "Artifact Creature — Wall", "Defender, indestructible", "0/4")
    private val duelist = Cards.invent("Pcubesweep Duelist", "{0}", "Creature — Human Assassin",
        "When this creature enters, you may have it deal 2 damage to you. When you do, it deals 4 damage to target creature.", "3/2")
    private val ember = Cards.invent("Pcubesweep Ember", "{0}", "Instant", "Pcubesweep Ember deals 3 damage to any target. When you do, you gain 2 life.")
    private val scrapper = Cards.invent("Pcubesweep Scrapper", "{0}", "Creature — Human Warrior",
        "When this creature enters, you may have it fight target creature you don't control. When you do, you gain 2 life.", "4/4")
    private val scuffle = Cards.invent("Pcubesweep Scuffle", "{0}", "Artifact Creature — Golem", "{0}: This creature fights target creature you don't control. When you do, you gain 2 life.", "3/3")
    private val rally = Cards.invent("Pcubesweep Rally", "{0}", "Instant", "You may untap target creature. When you do, you gain 2 life.")
    private val coax = Cards.invent("Pcubesweep Coax", "{0}", "Instant", "You may untap a tapped creature you control. When you do, you gain 2 life.")
    private val hearten = Cards.invent("Pcubesweep Hearten", "{0}", "Instant", "You may untap a tapped creature you control. If you do, you gain 2 life.")
    private val stir = Cards.invent("Pcubesweep Stir", "{0}", "Instant", "Untap up to two creatures. When you do, you gain 2 life.")
    private val aegis = Cards.invent("Pcubesweep Aegis", "{2}{W}", "Enchantment", "Prevent all damage that would be dealt to you.")
    private val scapegoat = Cards.invent("Pcubesweep Scapegoat", "{2}{W}", "Enchantment — Aura", "Enchant creature\nAll damage that would be dealt to you is dealt to enchanted creature instead.")
    private val warded = Cards.invent("Pcubesweep Warded Ox", "{2}{W}", "Creature — Ox", "Prevent all damage that would be dealt to this creature.", "1/1")

    // "When you do" after an action whose object a replacement effect sends elsewhere
    /** An enchantment with "If a [type] card you own would be put into [zone], put it into [to] instead." */
    private fun diversion(name: String, type: CardType, zone: Zone, to: Zone) = Cards.define(name, CardDefinition(Layout.Normal, listOf(
        FaceDefinition(name, ManaCost.parse("{2}"), types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.Replacement(
            EventPattern.ZoneChange(ObjectFilter.And(listOf(ObjectFilter.Type(type), ObjectFilter.OwnedBy(PlayerFilter.You))), to = zone),
            modify = listOf(Modification.ChangeDestination(Destination(to))))), Affected.Objects(Objects.Self)))))))
    private val clutch = diversion("Pcubesweep Clutch", CardType.Creature, Zone.Exile, Zone.Hand)
    private val hollow = diversion("Pcubesweep Hollow", CardType.Land, Zone.Hand, Zone.Exile)
    private val gleaning = Cards.invent("Pcubesweep Gleaning", "{0}", "Instant", "You may exile a card from your graveyard. When you do, you gain 2 life.")
    private val remit = Cards.invent("Pcubesweep Remit", "{0}", "Instant", "You may exile a card from your graveyard. If you do, you gain 2 life.")
    private val exhume = Cards.invent("Pcubesweep Exhume", "{0}", "Instant", "Exile target card from a graveyard. When you do, you gain 2 life.")
    private val twofold = Cards.invent("Pcubesweep Twofold", "{0}", "Instant", "You may exile two cards from your graveyard. When you do, you gain 2 life.")
    private val bargain = Cards.invent("Pcubesweep Bargain", "{0}", "Instant", "You may exile a creature card from your graveyard or discard a card. When you do, you gain 2 life.")
    private val recant = Cards.invent("Pcubesweep Recant", "{0}", "Instant", "You may return a land you control to its owner's hand. When you do, you gain 2 life.")
    private val forfeit = Cards.invent("Pcubesweep Forfeit", "{0}", "Instant", "You may sacrifice a creature. When you do, you gain 2 life.")
    private val offering = Cards.invent("Pcubesweep Offering", "{0}", "Instant", "You may discard a card. When you do, you gain 2 life.")
    private val sift = Cards.invent("Pcubesweep Sift", "{0}", "Instant", "Mill a card. When you do, you gain 2 life.")
    private val rekindle = Cards.invent("Pcubesweep Rekindle", "{0}", "Sorcery", "Return target creature card from your graveyard to the battlefield. When you do, you gain 2 life.")
    private val brood = Cards.invent("Pcubesweep Brood", "{0}", "Sorcery", "Create a 2/2 green Bear creature token. When you do, you gain 2 life.")
    private val veil = Cards.invent("Pcubesweep Veil", "{0}", "Instant", "Until end of turn, if a creature would enter and it wasn't cast, exile it instead.")

    private val detour = Cards.invent("Pcubesweep Detour", "{0}", "Sorcery", "Exile target creature, then return it to the battlefield under its owner's control. When you do, put a +1/+1 counter on it.")
    private val salvage = Cards.invent("Pcubesweep Salvage", "{0}", "Sorcery", "Return up to one creature card from your graveyard to the battlefield. When you do, put a +1/+1 counter on it.")
    private val tandem = Cards.invent("Pcubesweep Tandem", "{0}", "Sorcery", "Exile two target creatures and/or lands you control, then return them to the battlefield under their owner's control. When you do, you gain 2 life.")
    private val turncoat = Cards.invent("Pcubesweep Turncoat", "{2}{B}", "Creature — Human Rogue",
        "{T}: Exile this creature, then return it to the battlefield under an opponent's control. When you do, put a +1/+1 counter on it.", "2/2")
    private val sojourner = Cards.inventFaces("Transform",
        face("Pcubesweep Sojourner", "{2}{G}", "Creature — Human Scout",
            "{T}: Exile this creature, then return it to the battlefield transformed under its owner's control. When you do, put a +1/+1 counter on it.", "2/2", null, null),
        face("Pcubesweep Packmate", null, "Creature — Wolf", "", "3/3", null, "G"))

    private val boar = Cards.invent("Pcubesweep Boar", "{2}{G}", "Creature — Boar", "", "4/4")
    private val whelp = Cards.invent("Pcubesweep Whelp", "{G}", "Creature — Bear", "", "1/1")
    private val litter = Cards.invent("Pcubesweep Litter", "{1}{G}", "Sorcery", "Create a 2/2 green Bear creature token.")
    private val cull = Cards.invent("Pcubesweep Cull", "{B}", "Instant", "Destroy target creature.")
    private val unweave = Cards.invent("Pcubesweep Unweave", "{G}", "Instant", "Destroy target enchantment.")

    private fun Scenario.stock(cards: Int = 6) = players.forEach { it.library(*Array(cards) { "Island" }) }

    // CR 400.7j, 302.6, 608.2c: the creature put onto the battlefield has haste and attacks; CR 603.7c: it is the one sacrificed
    @Test
    fun theRevealedCreatureGainsHasteAndIsSacrificed() = scenario {
        alice.battlefield(call)
        stock()
        alice.library(boar)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            boar.zone shouldBe Zone.Battlefield
            boar hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(boar)
        advanceTo(TurnStep.End, turn = 3)
        resolveAll()
        expect {
            bob.life shouldBe 16
            alice.graveyard has boar
        }
    }

    // CR 608.2c, 701.20b: a land revealed stays on top, and nothing gains haste or is sacrificed
    @Test
    fun aRevealedLandStaysOnTop() = scenario {
        alice.battlefield(call)
        stock()
        alice.library("Forest")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            alice.battlefield.names shouldBe listOf(call)
            alice.library.names.first() shouldBe "Forest"
        }
        advanceTo(TurnStep.End, turn = 3)
        resolveAll()
        expect { alice.hand has "Forest" }
    }

    // CR 608.2c, 608.2h: the equipped creature untaps, and its power is the life gained
    @Test
    fun theHarnessUntapsAndCountsTheEquippedCreature() = scenario {
        alice.battlefield(harness, boar)
        attach(harness, boar)
        stock()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        expect { boar.tapped shouldBe true }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            boar.tapped shouldBe false
            alice.life shouldBe 24
            bob.life shouldBe 16
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { boar hasKeyword Keyword.Vigilance.kind }
    }

    // CR 113.7a, 608.2h: the Aura gone in response, "that permanent" is still the one it last enchanted, and only in its controller's draw step
    @Test
    fun theFetterTapsWhatItLastEnchanted() = scenario(players = 3) {
        alice.battlefield(fetter)
        bob.battlefield(boar, "Forest")
        attach(fetter, boar)
        stock()
        bob.hand(unweave)
        advanceTo(TurnStep.Draw, turn = 2)
        bob.casts(unweave, target = fetter)
        resolveAll()
        expect {
            alice.graveyard has fetter
            boar.tapped shouldBe true
        }
    }

    // CR 608.2c, 603.12: the trigger of "When you do" gives the enchanted creature vigilance, not the Aura
    @Test
    fun whenYouDoTheEnchantedCreatureGainsVigilance() = scenario {
        alice.battlefield(wrap, boar)
        attach(wrap, boar)
        stock()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            boar.tapped shouldBe false
            boar hasKeyword Keyword.Vigilance.kind
            wrap lacksKeyword Keyword.Vigilance.kind
        }
    }

    // CR 603.12, 701.26b: only a tapped permanent can be untapped, so for one untapped already nothing was done and nothing triggers
    @Test
    fun whenYouDoNeedsThePermanentToHaveBeenTapped() = scenario {
        alice.battlefield(wrap, boar)
        attach(wrap, boar)
        stock()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            boar.tapped shouldBe false
            boar lacksKeyword Keyword.Vigilance.kind
        }
    }

    // CR 122.1d, 603.2g, 614.6: the stun counter is removed instead: it never untapped, so nothing triggers
    @Test
    fun aStunCounterRemovedInsteadIsNoUntapping() = scenario {
        alice.battlefield(wrap)
        alice.battlefield(boar, tapped = true, counters = listOf(CounterKind.Stun to 1))
        attach(wrap, boar)
        stock()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            boar.tapped shouldBe true
            boar.counters(CounterKind.Stun) shouldBe 0
            boar lacksKeyword Keyword.Vigilance.kind
        }
    }

    // CR 603.12, 701.26a: whoever controls the creature, tapping it triggers once; already tapped it can't be tapped
    @Test
    fun whenYouDoNeedsTheTargetToHaveBeenUntapped() = scenario(players = 3) {
        alice.hand(lull, lull)
        bob.battlefield(boar)
        carol.battlefield(whelp, tapped = true)
        alice.castsWithoutCosts(lull, target = whelp)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.castsWithoutCosts(lull, target = boar)
        resolveAll()
        expect {
            boar.tapped shouldBe true
            alice.life shouldBe 22
        }
    }

    // CR 118.12, 608.2f: an action on all of a group is carried out however many there were to do it to (as when it is optional, M14SweepScenariosTest)
    @Test
    fun untappingAllOfThemIsDoneWithNoneTapped() = scenario {
        alice.hand(rouse)
        alice.battlefield(boar)
        alice.castsWithoutCosts(rouse)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 603.12, 702.12b: an indestructible creature isn't destroyed
    @Test
    fun whenYouDoNeedsTheCreatureToHaveBeenDestroyed() = scenario(players = 3) {
        alice.hand(sunder, sunder)
        bob.battlefield(bulwark)
        carol.battlefield(boar)
        alice.castsWithoutCosts(sunder, target = bulwark)
        resolveAll()
        expect {
            bulwark.zone shouldBe Zone.Battlefield
            alice.life shouldBe 20
        }
        alice.castsWithoutCosts(sunder, target = boar)
        resolveAll()
        expect {
            carol.graveyard has boar
            alice.life shouldBe 22
        }
    }

    // CR 603.12, 609.3: a creature with no counters has none removed
    @Test
    fun whenYouDoNeedsACounterToHaveBeenRemoved() = scenario {
        alice.hand(scour, scour)
        bob.battlefield(boar)
        bob.battlefield(whelp, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.castsWithoutCosts(scour, target = boar)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.castsWithoutCosts(scour, target = whelp)
        resolveAll()
        expect {
            whelp.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
            alice.life shouldBe 22
        }
    }

    // CR 603.12, 701.3b: attaching it to the creature it is attached to already does nothing
    @Test
    fun whenYouDoNeedsTheEquipmentToHaveBeenAttached() = scenario {
        alice.battlefield(rig, boar, whelp)
        attach(rig, boar)
        alice.activates(rig, target = boar)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.activates(rig, target = whelp)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 603.12, 120.3a: the damage was dealt to you, so the trigger deals its own
    @Test
    fun theDuelistsDamageToYouTriggers() = scenario(players = 3) {
        alice.hand(duelist)
        carol.battlefield(boar)
        alice.casts(duelist)
        playOut(boar)
        expect {
            alice.life shouldBe 18
            carol.graveyard has boar
        }
    }

    // CR 603.12, 603.2g, 615.6: prevented damage never happens, so you didn't have it deal any, whatever you chose
    @Test
    fun whenYouDoNeedsTheDamageNotToBePrevented() = scenario(players = 3) {
        alice.hand(duelist)
        alice.battlefield(aegis)
        carol.battlefield(boar)
        alice.casts(duelist)
        playOut(boar)
        expect {
            alice.life shouldBe 20
            boar.zone shouldBe Zone.Battlefield
            boar.view.obj?.damage shouldBe 0
        }
    }

    // CR 603.12, 614.6, 614.9: dealt to the enchanted creature instead, it wasn't dealt to you
    @Test
    fun whenYouDoNeedsTheDamageDealtToWhatItNames() = scenario(players = 3) {
        alice.hand(duelist)
        alice.battlefield(scapegoat)
        bob.battlefield(bulwark)
        attach(scapegoat, bulwark)
        carol.battlefield(boar)
        alice.casts(duelist)
        playOut(boar)
        expect {
            alice.life shouldBe 20
            bulwark.view.obj?.damage shouldBe 2
            boar.view.obj?.damage shouldBe 0
        }
    }

    // CR 603.12, 615.6: the same for instructed damage, to a player or a creature
    @Test
    fun whenYouDoAfterInstructedDamage() {
        // what Ember is aimed at, and Alice's life after it
        listOf("bob" to 20, "carol" to 22, warded to 20, boar to 22).forEach { (aim, life) ->
            scenario(players = 3) {
                alice.hand(ember)
                bob.battlefield(aegis, warded)
                carol.battlefield(boar)
                alice.casts(ember, target = aim)
                playOut()
                assertEquals(life, alice.life, "at $aim")
            }
        }
    }

    // CR 603.12, 701.14a: they fought, also when the damage to one of them was prevented
    @Test
    fun aFightWithItsDamagePreventedWasFought() = scenario(players = 3) {
        alice.hand(scrapper)
        carol.battlefield(warded)
        alice.casts(scrapper)
        playOut(warded)
        expect {
            alice.life shouldBe 22
            warded.view.obj?.damage shouldBe 0
            scrapper.view.obj?.damage shouldBe 1
        }
    }

    // CR 603.12, 701.14b: with one of them gone neither fights, so nothing triggers
    @Test
    fun whenYouDoNeedsBothToFight() = scenario(players = 3) {
        alice.battlefield(scuffle)
        bob.hand(cull)
        carol.battlefield(boar)
        alice.activates(scuffle, target = boar)
        bob.castsWithoutCosts(cull, target = scuffle)
        resolveAll()
        expect {
            alice.graveyard has scuffle
            boar.view.obj?.damage shouldBe 0
            alice.life shouldBe 20
        }
    }

    // CR 608.2d, 701.14b: a fight that can't happen isn't asked about, with a trigger after it either
    @Test
    fun anImpossibleFightWithATriggerIsntAskedAbout() = scenario {
        alice.hand(scrapper)
        bob.battlefield(boar)
        bob.hand(cull)
        alice.casts(scrapper)
        resolve()
        (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(target(boar)))) }
        assertEquals(1, state.stack.size)
        bob.castsWithoutCosts(cull, target = scrapper)
        resolveAll()
        assertEquals(null, pending)
        expect { alice.life shouldBe 20 }
    }

    // CR 122.1d, 603.2g, 603.12, 614.6: a stun counter removed instead is no untapping, chosen or not: to a target, as a cost or one of up to two
    @Test
    fun whenYouDoNeedsWhatYouMayUntapToHaveUntapped() {
        listOf(rally, coax, stir).forEach { spell ->
            scenario(players = 3) {
                alice.hand(spell, spell)
                alice.battlefield(boar, tapped = true, counters = listOf(CounterKind.Stun to 1))
                val target = boar.takeIf { spell == rally }
                alice.castsWithoutCosts(spell, target = target)
                playOut(boar)
                assertEquals(0, state.objOrThrow(card(boar)).counters(CounterKind.Stun), spell)
                assertEquals(true, state.objOrThrow(card(boar)).tapped, spell)
                assertEquals(20, alice.life, spell)
                alice.castsWithoutCosts(spell, target = target)
                playOut(boar)
                assertEquals(false, state.objOrThrow(card(boar)).tapped, spell)
                assertEquals(22, alice.life, spell)
            }
        }
    }

    // CR 603.12, 701.26b: one chosen that was untapped already isn't untapped
    @Test
    fun whenYouDoNeedsOneOfUpToTwoToHaveBeenTapped() = scenario {
        alice.hand(stir)
        alice.battlefield(boar)
        alice.castsWithoutCosts(stir)
        playOut(boar)
        expect { alice.life shouldBe 20 }
    }

    // CR 118.11, 118.12: "If you do" asks whether it was paid, which a stun counter removed instead does too
    @Test
    fun ifYouDoAsksOnlyWhetherYouChoseToUntap() = scenario {
        alice.hand(hearten)
        alice.battlefield(boar, tapped = true, counters = listOf(CounterKind.Stun to 1))
        alice.castsWithoutCosts(hearten)
        playOut(boar)
        expect {
            boar.tapped shouldBe true
            alice.life shouldBe 22
        }
    }

    // CR 603.12, 603.2g, 614.6, 701.13a: a card put into the hand instead wasn't exiled, chosen or a target; "If you do" asks whether it was paid (CR 118.11, 118.12)
    @Test
    fun whenYouDoNeedsTheCardToHaveBeenExiled() {
        for ((spell, gained) in listOf(gleaning to 0, exhume to 0, remit to 2)) scenario(players = 3) {
            alice.battlefield(clutch)
            alice.graveyard(boar, "Forest")
            alice.hand(spell, spell)
            alice.castsWithoutCosts(spell, target = boar.takeIf { spell == exhume })
            playOut(boar)
            expect { alice.hand has boar }
            assertEquals(20 + gained, alice.life, spell)
            alice.castsWithoutCosts(spell, target = "Forest".takeIf { spell == exhume })
            playOut("Forest")
            expect { alice.exile has "Forest" }
            assertEquals(22 + gained, alice.life, spell)
        }
    }

    // CR 603.12: one of the two was exiled
    @Test
    fun whenYouDoNeedsOnlyOneOfThemToHaveBeenExiled() = scenario {
        alice.battlefield(clutch)
        alice.graveyard(boar, "Forest")
        alice.hand(twofold)
        alice.castsWithoutCosts(twofold)
        playOut(boar, "Forest")
        expect {
            alice.hand has boar
            alice.exile has "Forest"
            alice.life shouldBe 22
        }
    }

    // CR 603.12, 614.6, 701.9a: of two ways to do it, the one chosen must have been done
    @Test
    fun whenYouDoAsksAboutTheWayChosen() {
        for ((way, life) in listOf("exile" to 20, "discard" to 22)) scenario {
            alice.battlefield(clutch)
            alice.graveyard(boar)
            alice.hand(bargain, "Island")
            alice.castsWithoutCosts(bargain)
            playOut(boar, "Island", options = listOf(way, way.replaceFirstChar { it.uppercase() }))
            expect { if (way == "exile") alice.hand has boar else alice.graveyard has "Island" }
            assertEquals(life, alice.life, way)
        }
    }

    // CR 603.12, 614.6: a land exiled instead wasn't returned to the hand
    @Test
    fun whenYouDoNeedsTheLandToHaveBeenReturned() {
        for (diverted in listOf(true, false)) scenario {
            if (diverted) alice.battlefield(hollow)
            alice.battlefield("Forest")
            alice.hand(recant)
            alice.castsWithoutCosts(recant)
            playOut("Forest")
            expect { if (diverted) alice.exile has "Forest" else alice.hand has "Forest" }
            assertEquals(if (diverted) 20 else 22, alice.life)
        }
    }

    // CR 701.21a, 701.9c, 701.17c, 614.6: sacrificed, discarded or milled into exile, it was still sacrificed, discarded or milled
    @Test
    fun whatIsSacrificedDiscardedOrMilledIntoExileWasDone() {
        for (spell in listOf(forfeit, offering, sift)) scenario(players = 3) {
            bob.battlefield(silence)
            alice.battlefield(boar)
            alice.hand(spell, "Island")
            alice.library("Forest", "Forest")
            alice.castsWithoutCosts(spell)
            playOut(boar, "Island")
            expect { alice.exile has mapOf(forfeit to boar, offering to "Island", sift to "Forest").getValue(spell) }
            assertEquals(22, alice.life, spell)
        }
    }

    // CR 603.12, 614.6, 701.7a, 701.7b: a creature exiled instead of entering wasn't returned to the battlefield, nor was a token created
    @Test
    fun whenYouDoNeedsTheCreatureToHaveEntered() {
        for (spell in listOf(rekindle, brood)) for (veiled in listOf(true, false)) scenario(players = 3) {
            alice.graveyard(boar)
            alice.hand(spell)
            bob.hand(veil)
            if (veiled) {
                bob.castsWithoutCosts(veil)
                resolveAll()
            }
            alice.castsWithoutCosts(spell, target = boar.takeIf { spell == rekindle })
            playOut()
            expect { if (veiled) alice.battlefield.isEmpty() else alice.battlefield has (if (spell == rekindle) boar else "Bear Token") }
            assertEquals(if (veiled) 20 else 22, alice.life, "$spell, veiled: $veiled")
        }
    }

    private fun Scenario.counterOn(name: String) = state.objOrThrow(card(name)).counters(CounterKind.PowerToughness(1, 1))

    // CR 400.7, 400.7j, 603.12, 614.6: "it" is the permanent that a card exiled or chosen just before became, whoever controls it; none came: no trigger
    @Test
    fun whenYouDoIsAboutThePermanentTheCardBecame() {
        for (spell in listOf(detour, salvage)) for (veiled in listOf(false, true)) scenario(players = 3) {
            if (spell == detour) bob.battlefield(boar) else alice.graveyard(boar)
            alice.hand(spell)
            carol.hand(veil)
            if (veiled) {
                carol.castsWithoutCosts(veil)
                resolveAll()
            }
            alice.castsWithoutCosts(spell, target = boar.takeIf { spell == detour })
            playOut(boar)
            val owner = if (spell == detour) bob else alice
            expect { if (veiled) owner.exile has boar else owner.battlefield has boar }
            assertEquals(if (veiled) 0 else 1, counterOn(boar), "$spell, veiled: $veiled")
        }
    }

    // CR 400.7, 603.12: the same for this creature, returned under the control of an opponent its controller chooses
    @Test
    fun whenYouDoIsAboutThisCreatureReturnedUnderAnOpponentsControl() = scenario(players = 3) {
        alice.battlefield(turncoat)
        alice.activates(turncoat)
        playOut()
        answer(Answer.Player(carol.id))
        playOut()
        expect { carol.battlefield has turncoat }
        assertEquals(1, counterOn(turncoat))
    }

    // CR 400.7, 603.12, 712.11a: and returned transformed
    @Test
    fun whenYouDoIsAboutThisCreatureReturnedTransformed() = scenario {
        alice.battlefield(sojourner)
        alice.activates("Pcubesweep Sojourner")
        playOut()
        assertEquals(1, state.objOrThrow(card(sojourner, zone = Zone.Battlefield)).face)
        assertEquals(1, counterOn(sojourner))
        // the back face is 3/3
        expect { (sojourner.power to sojourner.toughness) shouldBe (4 to 4) }
    }

    // CR 603.12, 614.6: of two exiled, one that returned is enough; with none returned nothing triggers
    @Test
    fun whenYouDoNeedsOnlyOneOfThemToHaveReturned() {
        for ((second, life) in listOf("Forest" to 22, whelp to 20)) scenario(players = 3) {
            alice.battlefield(boar, second)
            alice.hand(tandem)
            bob.hand(veil)
            bob.castsWithoutCosts(veil)
            resolveAll()
            alice.castsWithoutCosts(tandem, targets = listOf(boar, second))
            playOut()
            expect {
                alice.exile has boar
                if (second == whelp) alice.exile has whelp else alice.battlefield has second
            }
            assertEquals(life, alice.life, second)
        }
    }

    // CR 400.7e, 701.9a: the card discarded to an opponent's spell returns from the graveyard; the other one stays there
    @Test
    fun theGrazerReturnsFromTheGraveyard() = scenario(players = 3) {
        alice.hand(grazer, "Island")
        carol.hand(torment)
        carol.castsWithoutCosts(torment, target = "alice")
        playOut(grazer, "Island")
        expect {
            alice.hand.names shouldBe listOf(grazer)
            alice.graveyard.names shouldBe listOf("Island")
        }
    }

    // CR 400.7e, 614.6: exiled instead it was still discarded, and exile is a public zone: it returns from there
    @Test
    fun theGrazerReturnsFromExileToo() = scenario(players = 3) {
        alice.hand(grazer, "Island")
        bob.battlefield(silence)
        carol.hand(torment)
        carol.castsWithoutCosts(torment, target = "alice")
        playOut(grazer, "Island")
        expect {
            alice.hand.names shouldBe listOf(grazer)
            alice.graveyard.isEmpty()
        }
    }

    // CR 603.10a, 608.2h, 704.5d: a token that died is gone, but shares the types it last had
    @Test
    fun aTokenThatDiedStillSharesItsType() = scenario {
        alice.battlefield(recordkeeper)
        alice.hand(litter, cull)
        alice.library(boar, "Forest", whelp, "Island")
        alice.castsWithoutCosts(litter)
        resolveAll()
        alice.answers(Answer.YesNo(false))
        resolveAll()
        alice.castsWithoutCosts(cull, target = "Bear Token")
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        alice.answers(Answer.YesNo(true))
        resolveAll()
        expect { alice.hand.names shouldBe listOf(whelp) }
    }

    // CR 118.12, 503.1a: with three players, the one whose upkeep it is pays and draws, asked with what paying does; who declines doesn't draw
    @Test
    fun whoeverPaysForTheBellDraws() = scenario(players = 3) {
        alice.battlefield(coin, "Island")
        bob.battlefield("Island")
        carol.battlefield("Island")
        stock()
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        assertEquals("That player may pay {1}. If the player does, they draw a card.", decision<Decision.May>().text)
        bob.answers(Answer.YesNo(true))
        paySuggested()
        resolveAll()
        expect {
            bob.hand.size shouldBe 1
            alice.hand.isEmpty()
            carol.hand.isEmpty()
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(carol.id, decision<Decision.May>().player)
        carol.answers(Answer.YesNo(false))
        resolveAll()
        expect { carol.hand.isEmpty() }
    }
}
