package arcanum.engine.sets.ori

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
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
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Magic Origins chunk 03: the planeswalkers that begin as creatures, mill repeated, life gained turned to a loss, enchantments become creatures and
 * storage counters, with three players where opponents matter. */
class OriChunk03TransformAndConditionsScenariosTest {
    private val teskar = Cards.inventFaces("Transform",
        face("Teskar, Prodigy of Vael", "{1}{U}", "Legendary Creature — Human Wizard", """
            {T}: Draw a card, then discard a card. If there are five or more cards in your graveyard, exile Teskar, then return him to the battlefield transformed under his owner's control.
        """, "0/2", null, null),
        face("Teskar, Mind Adept", null, "Legendary Planeswalker — Jace", """
            [+1]: Up to one target creature gets -2/-0 until your next turn.
            [−3]: You may cast target instant or sorcery card from your graveyard this turn. If that spell would be put into your graveyard, exile it instead.
            [−9]: You get an emblem with "Whenever you cast a spell, target opponent mills five cards."
        """, null, "5", "U"))
    private val sarrel = Cards.inventFaces("Transform",
        face("Sarrel, Fire of Ashenvale", "{1}{R}{R}", "Legendary Creature — Human Shaman", """
            Whenever you cast a red spell, untap Sarrel.
            {T}: Sarrel deals 1 damage to target player or planeswalker. If Sarrel has dealt 3 or more damage this turn, exile her, then return her to the battlefield transformed under her owner's control.
        """, "2/2", null, null),
        face("Sarrel, Roaring Blaze", null, "Legendary Planeswalker — Chandra", """
            [+1]: Sarrel deals 2 damage to target player or planeswalker.
            [−2]: Sarrel deals 2 damage to target creature.
            [−7]: Sarrel deals 6 damage to each opponent. Each player dealt damage this way gets an emblem with "At the beginning of your upkeep, this emblem deals 3 damage to you."
        """, null, "4", "R"))
    private val theron = Cards.inventFaces("Transform",
        face("Theron, Hero of Kestos", "{W}", "Legendary Creature — Human Soldier", """
            At end of combat, if Theron and at least two other creatures attacked this combat, exile Theron, then return him to the battlefield transformed under his owner's control.
            {2}{W}: Theron gains indestructible until end of turn.
        """, "2/1", null, null),
        face("Theron, War-Tempered", null, "Legendary Planeswalker — Gideon", """
            [+2]: Up to one target creature an opponent controls attacks Theron during its controller's next turn if able.
            [+1]: Until your next turn, target creature gains indestructible. Untap that creature.
            [0]: Until end of turn, Theron becomes a 4/4 Human Soldier creature with indestructible that's still a planeswalker. Prevent all damage that would be dealt to him this turn.
        """, null, "3", "W"))
    private val morwen = Cards.inventFaces("Transform",
        face("Morwen, Lapsed Healer", "{1}{B}{B}", "Legendary Creature — Human Cleric", """
            Lifelink
            Whenever another nontoken creature you control dies, exile Morwen, Lapsed Healer, then return her to the battlefield transformed under her owner's control. If you do, create a 2/2 black Zombie creature token.
        """, "2/3", null, null),
        face("Morwen, Defiant Gravecaller", null, "Legendary Planeswalker — Liliana", """
            [+2]: Each player discards a card.
            [−X]: Return target nonlegendary creature card with mana value X from your graveyard to the battlefield.
            [−8]: You get an emblem with "Whenever a creature dies, return it to the battlefield under your control at the beginning of the next end step."
        """, null, "3", "B"))
    private val ilsa = Cards.inventFaces("Transform",
        face("Ilsa, Rootwood Seer", "{2}{G}", "Legendary Creature — Elf Scout", """
            When Ilsa enters, you may search your library for a basic Forest card, reveal it, put it into your hand, then shuffle.
            Whenever a land you control enters, if you control seven or more lands, exile Ilsa, then return her to the battlefield transformed under her owner's control.
        """, "2/2", null, null),
        face("Ilsa, Sage of Stones", null, "Legendary Planeswalker — Nissa", """
            [+1]: Reveal the top card of your library. If it's a land card, put it onto the battlefield. Otherwise, put it into your hand.
            [−2]: Create Ashara, the Woken Wild, a legendary 4/4 green Elemental creature token.
            [−7]: Untap up to six target lands. They become 6/6 Elemental creatures. They're still lands.
        """, null, "3", "G"))
    private val lessons = Cards.invent("Riddler's Lessons", "{2}{U}", "Enchantment",
        "Whenever you draw a card, target opponent mills two cards. If two nonland cards that share a color were milled this way, repeat this process.\n" +
            "{5}{U}: Draw a card, then discard a card.")
    private val curdled = Cards.invent("Curdled Remedy", "{2}{B}", "Enchantment", "If an opponent would gain life, that player loses that much life instead.")
    private val firmament = Cards.invent("Firmament of Sena", "{4}{W}", "Enchantment",
        "At the beginning of your upkeep, you may return target enchantment card from your graveyard to the battlefield.\n" +
            "As long as you control five or more enchantments, each other non-Aura enchantment you control is a creature in addition to its other types " +
            "and has base power and base toughness each equal to its mana value.")
    private val station = Cards.invent("Arcane Relay Station", null, "Land",
        "{T}: Add {C}.\n{1}, {T}: Put a storage counter on this land.\n" +
            "{T}, Remove any number of storage counters from this land: Add {C} for each storage counter removed this way.")
    private val wrath = Cards.invent("Thornmother's Wrath", "{5}{G}{G}", "Creature — Elemental",
        "This spell can't be countered.\nHaste\nThis creature can't be the target of nongreen spells or abilities from nongreen sources.", "8/5")
    private val temper = Cards.invent("Sarrel's Temper", "{4}{R}", "Instant",
        "Sarrel's Temper deals 4 damage to target player or planeswalker and 1 damage to each creature that player or that planeswalker's controller controls.")
    private val kindling = Cards.invent("Sarrel's Kindling", "{3}{R}{R}", "Sorcery",
        "Target creature you control deals damage equal to its power to each other creature and each opponent.")
    private val crush = Cards.invent("Crush to Splinters", "{1}{R}", "Instant",
        "Destroy target artifact. Crush to Splinters deals 3 damage to that artifact's controller.")
    private val culler = Cards.invent("Boughblade Culler", "{3}{B}{B}", "Creature — Elf Warrior",
        "Menace\nWhen this creature enters, you may destroy target non-Elf creature whose power and toughness aren't equal.", "4/3")

    private val boar = Cards.invent("Bramble Boar O3", "{1}{G}", "Creature — Boar", "", "2/2")
    private val giant = Cards.invent("Hill Giant O3", "{3}{R}", "Creature — Giant", "", "3/3")
    private val imp = Cards.invent("Attic Imp O3", "{B}", "Creature — Imp", "", "1/2")
    private val archer = Cards.invent("Glade Archer O3", "{G}", "Creature — Elf Archer", "", "1/2")
    private val wall = Cards.invent("Old Wall O3", "{2}", "Artifact Creature — Wall", "Defender", "0/6")
    private val whim = Cards.invent("Passing Whim O3", "{U}", "Instant", "You gain 1 life.")
    private val spark = Cards.invent("Tame Spark O3", "{R}", "Instant", "You gain 1 life.")
    private val smite = Cards.invent("Swift Smite O3", "{B}", "Instant", "Destroy target creature.")
    private val sprout = Cards.invent("Kind Sprout O3", "{G}", "Instant", "Target creature gets +1/+1 until end of turn.")
    private val lantern = Cards.invent("Dim Lantern O3", "{2}", "Artifact", "{T}: Add {C}.")
    private val banner = Cards.invent("Quiet Banner O3", "{1}{W}", "Enchantment", "")
    private val bigBanner = Cards.invent("Grand Banner O3", "{3}{W}{W}", "Enchantment", "")
    private val gift = Cards.invent("Old Gift O3", "{W}", "Enchantment — Aura", "Enchant creature")
    private val shelter = Cards.invent("Calm Shelter O3", "{1}{W}", "Enchantment", "Prevent all damage that would be dealt to you.")

    private fun Scenario.libraries(cards: Int = 12) = players.forEach { it.library(*Array(cards) { "Swamp" }) }
    private fun Scenario.faceName(name: String): String? = view()[card(name, zone = Zone.Battlefield)]?.characteristics?.name
    private fun Scenario.activatable(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }
    /** Attacks with each named creature, each at its own player or planeswalker. */
    private fun Scenario.declares(player: ScenarioPlayer, vararg attacks: Pair<String, TargetRef>) =
        perform(Input.DeclareAttackers(player.id, attacks.map { (name, at) -> Attack(card(name), at) }))

    // CR 608.2c, 712.11, 400.7: the card discarded by the same ability is the fifth in the graveyard; he returns as a planeswalker with five loyalty
    @Test
    fun teskarReturnsTransformedWithTheFifthCardInTheGraveyard() = scenario {
        alice.battlefield(teskar)
        alice.graveyard("Island", "Island", "Island", "Island")
        alice.hand(whim)
        alice.library("Swamp", "Swamp")
        alice.activates(teskar)
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses(whim)
        resolveAll()
        assertEquals("Teskar, Mind Adept", faceName(teskar))
        expect {
            alice.graveyard.size shouldBe 5
            teskar.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 611.2a, 614.1a: the permission lasts this turn, and the spell cast with it is exiled as it would go to the graveyard
    @Test
    fun teskarsPermissionExilesTheSpell() = scenario {
        alice.battlefield("Island")
        alice.battlefield(teskar, counters = listOf(CounterKind.Loyalty to 5))
        backFaceUp(teskar)
        alice.graveyard(whim)
        alice.activates(teskar, ability = 1, target = whim)
        resolveAll()
        alice.casts(whim)
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.exile has whim
            teskar.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    // CR 114.4, 601.2i: the emblem's trigger, one opponent of two chosen
    @Test
    fun teskarsEmblemMillsAnOpponent() = scenario(players = 3) {
        alice.battlefield("Island")
        alice.battlefield(teskar, counters = listOf(CounterKind.Loyalty to 9))
        backFaceUp(teskar)
        libraries()
        alice.hand(whim)
        alice.activates(teskar, ability = 2)
        resolveAll()
        alice.casts(whim)
        playOut("carol")
        expect {
            carol.graveyard.size shouldBe 5
            bob.graveyard.size shouldBe 0
        }
    }

    // CR 120.1, 603.2: all the damage dealt by her this turn, to several players, added up
    @Test
    fun sarrelReturnsAfterHerThirdDamage() = scenario(players = 3) {
        alice.battlefield(sarrel, "Mountain", "Mountain", "Island")
        alice.hand(spark, spark, whim)
        alice.activates(sarrel, target = "bob")
        resolveAll()
        alice.casts(whim)
        resolveAll()
        assertFalse(activatable(alice, sarrel), "a blue spell doesn't untap her")
        alice.casts(spark)
        resolveAll()
        alice.activates(sarrel, target = "carol")
        resolveAll()
        assertEquals("Sarrel, Fire of Ashenvale", faceName(sarrel))
        alice.casts(spark)
        resolveAll()
        alice.activates(sarrel, target = "bob")
        resolveAll()
        assertEquals("Sarrel, Roaring Blaze", faceName(sarrel))
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 19
            sarrel.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    // CR 615.1a, 114.2: prevented damage wasn't dealt, so that player gets no emblem; the other's emblem deals the damage in their own upkeep
    @Test
    fun sarrelsEmblemGoesToPlayersActuallyDealtDamage() = scenario(players = 3) {
        libraries()
        alice.battlefield(sarrel, counters = listOf(CounterKind.Loyalty to 7))
        backFaceUp(sarrel)
        carol.battlefield(shelter)
        alice.activates(sarrel, ability = 2)
        resolveAll()
        expect {
            bob.life shouldBe 14
            carol.life shouldBe 20
        }
        assertEquals(listOf(bob.id), state.emblemOwners())
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect { bob.life shouldBe 11 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            alice.life shouldBe 20
            carol.life shouldBe 20
            bob.life shouldBe 11
        }
    }

    private fun arcanum.engine.state.GameState.emblemOwners() =
        _objects.values.filter { it.zone == Zone.Command }.map { it.owner }

    /** Theron and [others] attack Bob; [during] acts after attackers are declared, then combat goes on to its end. */
    private fun Scenario.theronAttacksWith(vararg others: String, during: Scenario.() -> Unit = {}) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(theron, *others)
        during()
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
    }

    // CR 603.4, 508.1k: two others attacked, though one died before the end of combat
    @Test
    fun theronCountsAnAttackerThatDied() = scenario {
        alice.battlefield(theron, boar, imp, "Swamp")
        alice.hand(smite)
        theronAttacksWith(boar, imp) {
            alice.casts(smite, target = boar)
            resolveAll()
        }
        assertEquals("Theron, War-Tempered", faceName(theron))
        expect {
            alice.graveyard has boar
            theron.counters(CounterKind.Loyalty) shouldBe 3
        }
    }

    // CR 603.4: with one other attacker, or without Theron himself among three, nothing triggers
    @Test
    fun theronNeedsTwoOthers() = scenario {
        alice.battlefield(theron, boar, imp)
        theronAttacksWith(boar)
        assertEquals("Theron, Hero of Kestos", faceName(theron))
    }

    @Test
    fun theronMustHaveAttackedHimself() = scenario {
        alice.battlefield(theron, boar, imp, giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar, imp, giant)
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        assertEquals("Theron, Hero of Kestos", faceName(theron))
    }

    // CR 508.1d, 611.2a: Carol's creature must attack Theron in her next turn (not in Bob's before it), and is free the turn after
    @Test
    fun theronIsAttackedDuringTheControllersNextTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(theron, counters = listOf(CounterKind.Loyalty to 3))
        backFaceUp(theron)
        carol.battlefield(boar, giant)
        bob.battlefield(imp)
        alice.activates(theron, ability = 0, target = boar)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks()
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        assertFails("no attack at all") { carol.attacks() }
        assertFails("another player") { declares(carol, boar to TargetRef.Player(bob.id)) }
        declares(carol, boar to TargetRef.Object(card(theron)))
        advanceTo(TurnStep.EndOfCombat)
        expect { theron.counters(CounterKind.Loyalty) shouldBe 3 }
        advanceTo(TurnStep.DeclareAttackers, turn = 6)
        carol.attacks()
    }

    // CR 115.6, 508.1d: no target chosen, and nothing has to attack
    @Test
    fun theronsRequirementWithoutATarget() = scenario {
        libraries()
        alice.battlefield(theron, counters = listOf(CounterKind.Loyalty to 3))
        backFaceUp(theron)
        bob.battlefield(boar)
        alice.activates(theron, ability = 0)
        if (pending is Decision.Targets) answer(Answer.Targets(emptyList()))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks()
        expect { theron.counters(CounterKind.Loyalty) shouldBe 5 }
    }

    // CR 205.1b, 615.1, 306.8: a 4/4 creature that keeps its loyalty: the prevented damage removes none
    @Test
    fun theronFightsAsACreature() = scenario {
        alice.battlefield(theron, counters = listOf(CounterKind.Loyalty to 3))
        backFaceUp(theron)
        bob.battlefield(giant)
        alice.activates(theron, ability = 2)
        resolveAll()
        expect {
            theron.power shouldBe 4
            theron.types.toSet() shouldBe setOf(CardType.Planeswalker, CardType.Creature)
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(theron)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(giant to theron)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            theron.counters(CounterKind.Loyalty) shouldBe 3
            bob.graveyard has giant
        }
    }

    // CR 603.10a, 608.2c: she returns transformed and the token follows
    @Test
    fun morwenReturnsAndCreatesAZombie() = scenario {
        alice.battlefield(morwen, boar, "Swamp")
        alice.hand(smite)
        alice.casts(smite, target = boar)
        resolveAll()
        assertEquals("Morwen, Defiant Gravecaller", faceName(morwen))
        expect { alice.battlefield has "Zombie Token" }
    }

    // CR 608.2c: destroyed in response, she isn't exiled and returned, so there is no token either
    @Test
    fun morwenKilledInResponseCreatesNothing() = scenario {
        alice.battlefield(morwen, boar, "Swamp", "Swamp")
        alice.hand(smite, smite)
        alice.casts(smite, target = boar)
        resolve()
        alice.casts(smite, target = morwen)
        resolveAll()
        expect {
            alice.graveyard has morwen
            alice.battlefield lacks "Zombie Token"
        }
    }

    // CR 107.3a, 601.2c, 606.4: X is the loyalty paid and the mana value of the nonlegendary creature card returned
    @Test
    fun morwensMinusXReturnsThatManaValue() = scenario {
        alice.battlefield(morwen, counters = listOf(CounterKind.Loyalty to 3))
        backFaceUp(morwen)
        alice.graveyard(boar, imp, giant)
        alice.activates(morwen, ability = 1, x = 2, target = boar)
        resolveAll()
        expect {
            alice.battlefield has boar
            alice.graveyard has imp
            morwen.counters(CounterKind.Loyalty) shouldBe 1
        }
    }

    // CR 603.7c, 110.2a: another player's creature returns under your control at the next end step
    @Test
    fun morwensEmblemTakesEveryDeadCreature() = scenario(players = 3) {
        libraries()
        alice.battlefield("Swamp")
        alice.battlefield(morwen, counters = listOf(CounterKind.Loyalty to 8))
        backFaceUp(morwen)
        carol.battlefield(giant)
        alice.hand(smite)
        alice.activates(morwen, ability = 2)
        resolveAll()
        alice.casts(smite, target = giant)
        resolveAll()
        expect { carol.graveyard has giant }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            carol.graveyard lacks giant
            giant.controller shouldBe alice.id
        }
    }

    // CR 603.4: the seventh land; its +1 puts a land onto the battlefield and a nonland card into hand
    @Test
    fun ilsaTransformsWithTheSeventhLand() = scenario {
        alice.battlefield(ilsa, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand("Mountain")
        alice.library("Island", boar)
        alice.plays("Mountain")
        resolveAll()
        assertEquals("Ilsa, Sage of Stones", faceName(ilsa))
        alice.activates(ilsa, ability = 0)
        resolveAll()
        expect {
            alice.battlefield has "Island"
            ilsa.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    // CR 611.2a, 205.1b: the lands stay 6/6 Elemental creatures on later turns, still lands
    @Test
    fun ilsasLandsStayCreatures() = scenario {
        libraries()
        alice.battlefield(ilsa, counters = listOf(CounterKind.Loyalty to 7))
        backFaceUp(ilsa)
        alice.battlefield("Forest", "Mountain", tapped = true)
        alice.activates(ilsa, ability = 2, targets = listOf("Forest", "Mountain"))
        resolveAll()
        expect { "Forest".tapped shouldBe false }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect {
            "Mountain".power shouldBe 6
            "Mountain".types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
        }
    }

    // CR 701.17c, 105.2: a land and a colorless card stop it, two green nonland cards don't; one opponent of two mills
    @Test
    fun lessonsRepeatWhileTwoNonlandCardsShareAColor() = scenario(players = 3) {
        alice.battlefield(lessons, "Island", "Island", "Island", "Island", "Island", "Island")
        alice.library("Swamp", "Swamp")
        alice.hand("Forest")
        carol.library(boar, archer, sprout, wrath, boar, giant, imp, "Swamp")
        bob.library("Swamp", "Swamp")
        alice.activates(lessons)
        playOut("Forest", "carol")
        expect {
            carol.graveyard.size shouldBe 6
            carol.library.size shouldBe 2
            bob.graveyard.size shouldBe 0
        }
    }

    // CR 105.2c: two lands have no color, and wouldn't count anyway
    @Test
    fun lessonsStopAtLands() = scenario {
        alice.battlefield(lessons, "Island", "Island", "Island", "Island", "Island", "Island")
        alice.library("Swamp", "Swamp")
        alice.hand("Forest")
        bob.library(boar, "Forest", sprout, sprout)
        alice.activates(lessons)
        playOut("Forest", "bob")
        expect { bob.graveyard.size shouldBe 2 }
    }

    // CR 614.1a, 614.6: each opponent's gain is a loss; your own gain isn't touched
    @Test
    fun curdledRemedyTurnsAnOpponentsGainIntoALoss() = scenario(players = 3) {
        alice.battlefield(curdled, "Island")
        alice.hand(whim)
        carol.battlefield("Island")
        carol.hand(whim)
        alice.casts(whim)
        resolveAll()
        alice.passes()
        bob.passes()
        carol.casts(whim)
        resolveAll()
        expect {
            alice.life shouldBe 21
            carol.life shouldBe 19
            bob.life shouldBe 20
        }
    }

    // CR 613.1d, 613.4b, 604.2: with five enchantments the others that aren't Auras are creatures of their own mana value; an opponent's never
    @Test
    fun firmamentMakesOtherEnchantmentsCreatures() = scenario {
        alice.battlefield(firmament, banner, bigBanner, shelter, boar, gift, lantern)
        attach(gift, boar)
        bob.battlefield(curdled)
        expect {
            banner.power shouldBe 2
            banner.toughness shouldBe 2
            bigBanner.power shouldBe 5
            bigBanner.types.toSet() shouldBe setOf(CardType.Enchantment, CardType.Creature)
            firmament.types shouldBe listOf(CardType.Enchantment)
            gift.types shouldBe listOf(CardType.Enchantment)
            curdled.types shouldBe listOf(CardType.Enchantment)
            lantern.types shouldBe listOf(CardType.Artifact)
        }
        move(gift, Zone.Graveyard)
        expect { banner.types shouldBe listOf(CardType.Enchantment) }
    }

    // CR 601.2f, 602.2b, 605.3a: two of three counters give two mana, spent at once; the third stays
    @Test
    fun relayStationGivesAsMuchAsRemoved() = scenario {
        alice.battlefield(station, counters = listOf(CounterKind.Named("storage") to 3))
        alice.hand(lantern)
        alice.activates(station, ability = 2, x = 2)
        expect {
            station.counters(CounterKind.Named("storage")) shouldBe 1
            alice.pool.size shouldBe 2
            station.tapped shouldBe true
        }
        alice.casts(lantern)
        resolveAll()
        expect { alice.battlefield has lantern }
    }

    // CR 115.4, 113.7: nongreen spells can't target it, its controller's neither; a green one can
    @Test
    fun wrathIsTargetedOnlyByGreen() = scenario {
        alice.battlefield(wrath, "Swamp", "Forest", boar)
        alice.hand(smite, sprout)
        alice.casts(sprout, target = wrath)
        resolveAll()
        expect { wrath.power shouldBe 9 }
        perform(Input.Cast(alice.id, card(smite)))
        assertFalse(TargetRef.Object(card(wrath)) in decisionTargets())
    }

    private fun Scenario.decisionTargets() = (pending as? Decision.Targets)?.options.orEmpty()

    // CR 115.1, 120.2: aimed at a planeswalker, its controller's creatures are dealt the 1, no other player's
    @Test
    fun temperAtAPlaneswalkerHitsItsControllersCreatures() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", boar)
        alice.hand(temper)
        carol.battlefield(teskar, counters = listOf(CounterKind.Loyalty to 5))
        backFaceUp(teskar)
        carol.battlefield(imp, giant)
        bob.battlefield(archer)
        alice.casts(temper, target = teskar)
        resolveAll()
        expect {
            teskar.counters(CounterKind.Loyalty) shouldBe 1
            carol.life shouldBe 20
            imp.view.obj?.damage shouldBe 1
            giant.view.obj?.damage shouldBe 1
            archer.view.obj?.damage shouldBe 0
            boar.view.obj?.damage shouldBe 0
        }
    }

    // CR 120.1, 608.2f: every other creature and both opponents, not itself and not you
    @Test
    fun kindlingBurnsEverythingElse() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", giant, boar)
        alice.hand(kindling)
        bob.battlefield(archer)
        carol.battlefield(wall)
        alice.casts(kindling, target = giant)
        resolveAll()
        expect {
            alice.battlefield has giant
            alice.graveyard has boar
            bob.graveyard has archer
            wall.view.obj?.damage shouldBe 3
            alice.life shouldBe 20
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    // CR 608.2h: the controller of the destroyed artifact
    @Test
    fun crushDamagesTheArtifactsController() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(crush)
        carol.battlefield(lantern)
        alice.casts(crush, target = lantern)
        resolveAll()
        expect {
            carol.graveyard has lantern
            carol.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // CR 208.1, 115.1: a 2/2 and an Elf aren't legal targets, a 1/2 is; 608.2b: made equal in response, it is no longer one
    @Test
    fun cullerTargetsUnequalPowerAndToughness() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(culler)
        bob.battlefield(boar, archer, imp, wall)
        alice.casts(culler)
        resolveAll()
        assertEquals(setOf(target(imp), target(wall)), decisionTargets().toSet())
        playOut(imp)
        expect {
            bob.graveyard has imp
            bob.battlefield has boar
        }
        assertTrue(state.stack.isEmpty())
    }
}
