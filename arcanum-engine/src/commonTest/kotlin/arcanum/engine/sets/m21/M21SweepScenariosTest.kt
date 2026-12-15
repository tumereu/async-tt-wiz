package arcanum.engine.sets.m21

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The M21 sweep: siblings of the engine and parser fixes M21's chunks made (protection judged as its granting ability sees it, indirect
 * phasing, a colour before an "or" list of card types, restricted card-name choices). */
class M21SweepScenariosTest {
    private val rebuff = Cards.invent("Prismatic Rebuff", "{W}", "Instant",
        "Choose a color. Creatures you control gain protection from the chosen color until end of turn.")
    private val shackle = Cards.invent("Cinder Shackle", "{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't block.
    """)
    private val blade = Cards.invent("Driftward Blade", "{R}", "Artifact — Equipment", """
        Equipped creature gets +1/+0.
        Equip {1}
    """)
    private val yearling = Cards.invent("Thicket Yearling", "{1}{G}", "Creature — Elk", "", "2/2")
    private val sigil = Cards.invent("Warded Name Sigil", "{W}{W}", "Enchantment", """
        As this enchantment enters, choose a card name.
        You have protection from the chosen card name.
    """)
    private val curse = Cards.invent("Curse of Dull Murmurs", "{1}{B}", "Enchantment — Aura Curse", """
        Enchant player
        At the beginning of enchanted player's upkeep, that player loses 1 life.
    """)
    private val drake = Cards.invent("Flickerhide Drake", "{1}{U}", "Creature — Drake", """
        Flying
        Phasing
    """, "2/2")
    private val weft = Cards.invent("Gloomweft Shackles", "{1}{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets -1/-0.
    """)
    private val retreat = Cards.invent("Veilstep Retreat", "{1}{U}", "Instant", "Target creature phases out.")
    private val namecaller = Cards.invent("Hollow Namecaller", "{1}{B}{B}", "Sorcery",
        "Choose a card name other than a basic land card name. Search target opponent's graveyard, hand, and library for any number of cards with that name and exile them. That player shuffles, then creates a 2/2 black Zombie creature token for each card exiled from their hand this way.")
    private val unnaming = Cards.invent("Whispered Unnaming", "{B}", "Sorcery",
        "Choose a nonland card name. Target player reveals their hand and discards all cards with that name.")
    private val rune = Cards.invent("Mindsealing Rune", "{1}", "Artifact", """
        As this artifact enters, choose a nonland card name.
        Activated abilities of sources with the chosen name can't be activated.
    """)
    private val landEdict = Cards.invent("Nameless Edict", "{2}{B}", "Sorcery",
        "Choose a land card name. Search target opponent's graveyard, hand, and library for any number of cards with that name and exile them. Then that player shuffles.")
    private val workshop = Cards.invent("Verdant Workshop", "{1}{G}", "Enchantment", "Green creature or artifact spells you cast cost {1} less to cast.")
    private val lockbox = Cards.invent("Rustlatch Coffer", "{2}", "Artifact", "")
    private val ripple = Cards.invent("Searing Ripple", "{1}{R}", "Sorcery", "Searing Ripple deals 1 damage to each creature.")
    private val tinker = Cards.invent("Mossback Tinker", "{G}", "Creature — Elf", "{1}: This creature gets +1/+1 until end of turn.", "1/1")

    // CR 702.16c, 704.5m: protection from the colour chosen as the spell resolved (CR 607.2d) puts an Aura of that colour on the creature into
    // its owner's graveyard, as its damage and targeting are judged
    @Test
    fun protectionFromAChosenColorRemovesAnAuraOfThatColor() = scenario(players = 3) {
        alice.battlefield(yearling)
        alice.hand(rebuff)
        bob.battlefield(shackle)
        attach(shackle, yearling)
        alice.castsWithoutCosts(rebuff)
        allPass()
        answer(Answer.ColorChoice(Color.Red))
        expect {
            shackle.zone shouldBe Zone.Graveyard
            yearling.zone shouldBe Zone.Battlefield
        }
    }

    // CR 702.16d, 704.5n: an Equipment of the chosen colour becomes unattached and stays on the battlefield
    @Test
    fun protectionFromAChosenColorUnattachesAnEquipmentOfThatColor() = scenario {
        alice.battlefield(yearling, blade)
        alice.hand(rebuff)
        attach(blade, yearling)
        alice.castsWithoutCosts(rebuff)
        allPass()
        answer(Answer.ColorChoice(Color.Red))
        expect {
            blade.zone shouldBe Zone.Battlefield
            yearling.power shouldBe 2
        }
        assertEquals(null, state.obj(card(blade))!!.attachedTo)
    }

    // CR 702.16e: damage from a source of the chosen colour is prevented, also when it doesn't target (three players)
    @Test
    fun protectionFromAChosenColorPreventsItsDamage() = scenario(players = 3) {
        alice.battlefield(yearling)
        alice.hand(rebuff)
        bob.hand(ripple)
        carol.battlefield(Plain.bear)
        alice.castsWithoutCosts(rebuff)
        allPass()
        answer(Answer.ColorChoice(Color.Red))
        bob.castsWithoutCosts(ripple)
        allPass()
        expect {
            card(yearling).view.obj?.damage shouldBe 0
            card(Plain.bear).view.obj?.damage shouldBe 1
        }
    }

    // CR 702.16c (a player with protection can't be enchanted by an Aura with the quality), 704.5m: a player's protection from a chosen
    // name, kept on the permanent that grants it (CR 607.2d), puts a Curse with that name into its owner's graveyard (three players)
    @Test
    fun aPlayersProtectionFromAChosenNameRemovesACurse() = scenario(players = 3) {
        alice.hand(sigil)
        bob.battlefield(curse)
        attach(curse, "alice")
        alice.castsWithoutCosts(sigil)
        allPass()
        answer(Answer.CardName(curse))
        expect { curse.zone shouldBe Zone.Graveyard }
    }

    // CR 702.26a, g: an Aura on a creature with phasing phases out with it indirectly, stays out in its own controller's untap step, and
    // phases in with the creature, still attached (three players)
    @Test
    fun anOpponentsAuraPhasesWithACreatureWithPhasing() = scenario(players = 3) {
        bob.battlefield(drake)
        carol.battlefield(weft)
        attach(weft, drake)
        libraries()
        carol.library("Island", "Island", "Island")
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertTrue(state.obj(card(drake))!!.phasedOut)
        assertTrue(state.obj(card(weft))!!.phasedOut)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { weft.zone shouldBe Zone.Battlefield }
        assertTrue(state.obj(card(weft))!!.phasedOut)
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        assertFalse(state.obj(card(drake))!!.phasedOut)
        assertFalse(state.obj(card(weft))!!.phasedOut)
        assertEquals(TargetRef.Object(card(drake)), state.obj(card(weft))!!.attachedTo)
        expect { drake.power shouldBe 1 }
    }

    // CR 702.26g: an effect that phases a creature out takes another player's Aura with it; that player's untap step doesn't phase the Aura
    // in, the creature's controller's does, both together (three players)
    @Test
    fun anAuraPhasedOutByAnEffectComesBackWithItsCreature() = scenario(players = 3) {
        alice.hand(retreat)
        carol.battlefield(yearling)
        bob.battlefield(weft)
        attach(weft, yearling)
        libraries()
        carol.library("Island", "Island", "Island")
        alice.castsWithoutCosts(retreat, target = yearling)
        allPass()
        assertTrue(state.obj(card(yearling))!!.phasedOut)
        assertTrue(state.obj(card(weft))!!.phasedOut)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertTrue(state.obj(card(weft))!!.phasedOut)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { weft.zone shouldBe Zone.Battlefield }
        assertEquals(TargetRef.Object(card(yearling)), state.obj(card(weft))!!.attachedTo)
        assertFalse(state.obj(card(yearling))!!.phasedOut)
        assertFalse(state.obj(card(weft))!!.phasedOut)
        expect { yearling.power shouldBe 1 }
    }

    // CR 201.4a, 205.4c: "a card name other than a basic land card name" can't be a basic land's name, snow-covered or Wastes; another
    // land's name can be chosen
    @Test
    fun aBasicLandNameIsRefusedWhenTheChoiceExcludesIt() = scenario {
        alice.hand(namecaller)
        bob.library("Forest", "Forest")
        alice.castsWithoutCosts(namecaller, target = "bob")
        allPass()
        decision<Decision.ChooseCardName>()
        assertFailsWith<IllegalArgumentException> { answer(Answer.CardName("Forest")) }
        assertFailsWith<IllegalArgumentException> { answer(Answer.CardName("Snow-Covered Island")) }
        assertFailsWith<IllegalArgumentException> { answer(Answer.CardName("Wastes")) }
        answer(Answer.CardName("Mistgate Reservoir"))
    }

    // CR 201.4a: "a nonland card name" can't be a basic land's name, in a spell's choice and as a permanent enters (CR 614.12)
    @Test
    fun aNonlandNameChoiceRefusesABasicLandName() = scenario {
        alice.hand(unnaming)
        bob.hand(yearling)
        alice.castsWithoutCosts(unnaming, target = "bob")
        allPass()
        assertFailsWith<IllegalArgumentException> { answer(Answer.CardName("Plains")) }
        answer(Answer.CardName(yearling))
        expect { bob.graveyard has yearling }
    }

    @Test
    fun aNonlandNameChosenAsAPermanentEntersRefusesABasicLandName() = scenario {
        alice.hand(rune)
        alice.castsWithoutCosts(rune)
        allPass()
        assertFailsWith<IllegalArgumentException> { answer(Answer.CardName("Snow-Covered Swamp")) }
        answer(Answer.CardName(Plain.pinger))
        expect { rune.zone shouldBe Zone.Battlefield }
    }

    // CR 201.4a: a land card name may be a basic land's
    @Test
    fun aLandNameChoiceTakesABasicLandName() = scenario {
        alice.hand(landEdict)
        bob.library("Forest", "Island")
        alice.castsWithoutCosts(landEdict, target = "bob")
        allPass()
        answer(Answer.CardName("Forest"))
        playOut("Forest")
        expect { bob.exile.names shouldBe listOf("Forest") }
    }

    // CR 601.2f, 105.2: "green creature or artifact spells you cast" are green creature spells and green artifact spells you cast: a colourless
    // artifact costs its full {2}, which one Forest can't pay
    @Test
    fun aColorlessArtifactIsNotReducedByAGreenReduction() = scenario {
        alice.battlefield(workshop, "Forest")
        alice.hand(lockbox)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(lockbox)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 601.2f: an opponent's green creature spell costs what it says
    @Test
    fun anOpponentsGreenCreatureIsNotReduced() = scenario {
        alice.battlefield(workshop)
        bob.battlefield("Forest")
        bob.hand(yearling)
        turn(active = bob)
        bob.casts(yearling)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 601.2f: your green creature spell costs {1} less: {1}{G} with one Forest
    @Test
    fun yourGreenCreatureIsReduced() = scenario {
        alice.battlefield(workshop, "Forest")
        alice.hand(yearling)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(yearling)
        resolveAll()
        expect { yearling.zone shouldBe Zone.Battlefield }
    }

    // CR 602.2b, 113.3: a green creature's activated ability isn't a spell: it costs its full {1}, which no land can pay
    @Test
    fun aGreenCreaturesAbilityIsNotReduced() = scenario {
        alice.battlefield(workshop, tinker)
        advanceTo(TurnStep.PrecombatMain)
        alice.activates(tinker)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }
}
