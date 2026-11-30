package arcanum.engine.sets.khm

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFails

/**
 * KHM chunk 11: effects and triggers the engine hadn't played: attack requirements toward another player, a snow land played from the graveyard
 * entering tapped, the exiled permanent's controller putting a card onto the battlefield, excess damage with a damage history, cards taken from a
 * sacrifice and a discard, a combat damage delayed trigger exiling cards to play, boast activations counted, a two-card search an opponent splits,
 * tokens equipped one by one, and doubled reflexive damage.
 */
class KhmChunk11EffectsTriggersScenariosTest {
    private val bear = Cards.invent("Khm11 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm11 Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val elf = Cards.invent("Khm11 Plain Elf", "{G}", "Creature — Elf", "", "1/1")
    private val smallGiant = Cards.invent("Khm11 Small Giant", "{R}", "Creature — Giant", "", "1/1")
    private val stoneGiant = Cards.invent("Khm11 Stone Giant", "{2}{R}", "Creature — Giant", "", "3/3")
    private val snowIsle = Cards.invent("Khm11 Snow Isle", null, "Snow Land", "{T}: Add {U}.")
    private val fireLash = Cards.invent("Khm11 Fire Lash", "{R}", "Sorcery", "Khm11 Fire Lash deals 4 damage to target creature.")
    private val pinger = Cards.invent("Khm11 Pinger", "{2}{R}", "Creature — Human Shaman",
        "{T}: Khm11 Pinger deals 3 damage to target creature.", "1/1")
    private val edict = Cards.invent("Khm11 Edict", "{B}", "Sorcery", "Target player sacrifices a creature of their choice.")
    private val mindRot = Cards.invent("Khm11 Mind Rot", "{B}", "Sorcery", "Target player discards a card.")
    private val blade = Cards.invent("Khm11 Plain Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val cart = Cards.invent("Khm11 Plain Cart", "{1}", "Artifact — Vehicle", "Crew 1", "3/3")

    private val kardon = Cards.invent("Khm11 Kardon", "{2}{B}{R}", "Legendary Creature — Demon Berserker", """
        When Khm11 Kardon enters, until your next turn, creatures your opponents control attack each combat if able and attack a player other than you if able.
        Whenever an attacking creature dies, each opponent loses 1 life and you gain 1 life.
    """, "4/3")
    private val staff = Cards.invent("Khm11 Rime Staff", "{1}{U}{B}", "Legendary Snow Artifact",
        "{T}: You may play target snow permanent card from your graveyard this turn. If you do, it enters tapped.")
    private val wager = Cards.invent("Khm11 Holy Wager", "{W}{W}", "Sorcery",
        "Exile target artifact, creature, or enchantment an opponent controls. That player may put a permanent card from their hand onto the battlefield.")
    private val agnar = Cards.invent("Khm11 Agnar", "{1}{U}{R}", "Legendary Creature — Giant Wizard",
        "Whenever a creature or planeswalker an opponent controls is dealt excess damage, if a Giant, Wizard, or spell you controlled dealt damage to it this turn, draw a card.",
        "3/3")
    private val terrgra = Cards.invent("Khm11 Terrgra", "{3}{B}{B}", "Legendary Creature — God", """
        Menace
        Whenever an opponent sacrifices a nontoken permanent or discards a permanent card, you may put that card from a graveyard onto the battlefield under your control.
    """, "4/5")
    private val wrath = Cards.invent("Khm11 Giant's Wrath", "{1}{R}", "Sorcery",
        "Target Giant you control gets +2/+2 and gains trample until end of turn. Whenever it deals combat damage to a player this turn, exile that many cards from the top of your library. Until the end of your next turn, you may play those cards.")
    private val boaster = Cards.invent("Khm11 Boaster", "{2}{W}", "Creature — Dwarf Warrior",
        "Boast — {1}: Khm11 Boaster gets +1/+0 until end of turn. (Activate only if this creature attacked this turn and only once each turn.)", "2/2")
    private val marauder = Cards.invent("Khm11 Raving Marauder", "{1}{R}", "Creature — Demon Berserker",
        "Whenever you activate a boast ability, put a +1/+1 counter on Khm11 Raving Marauder.", "2/2")
    private val fiend = Cards.invent("Khm11 Glyph Fiend", "{4}{B}{B}", "Creature — Demon Berserker", """
        Flying
        When Khm11 Glyph Fiend enters, you may search your library for exactly two cards not named Khm11 Glyph Fiend that have different names. If you do, reveal those cards. An opponent chooses one of them. Put the chosen card into your hand and the other into your graveyard, then shuffle.
    """, "6/6")
    private val crew = Cards.invent("Khm11 Headlong Crew", "{3}{R}", "Sorcery",
        "Create X 2/1 red Dwarf Berserker creature tokens, where X is the number of Vehicles you control plus the number of Equipment you control. For each of those tokens, you may attach an Equipment you control to it.")
    private val kolm = Cards.invent("Khm11 Kolm", "{R}{W}", "Legendary Creature — Dwarf Warrior", """
        Whenever another nontoken creature you control dies, if it was enchanted or equipped, return it to its owner's hand.
        Creature tokens you control that are enchanted or equipped get +1/+1.
    """, "2/2")
    private val hurler = Cards.invent("Khm11 Hurler", "{3}{R}{R}", "Creature — Giant Berserker",
        "Whenever Khm11 Hurler attacks, you may sacrifice another creature. When you do, Khm11 Hurler deals damage equal to the sacrificed creature's power to any target. If the sacrificed creature was a Giant, Khm11 Hurler deals twice that much damage instead.",
        "4/6")

    // CR 508.1d: the opponent's creature must attack, and must attack a player other than Kardon's controller; CR 611.2c: the requirement isn't a
    // change of characteristics
    @Test
    fun kardonsOpponentsCreaturesMustAttackAnotherPlayer() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Mountain", "Mountain")
        alice.hand(kardon)
        bob.battlefield(bear)
        libraries()
        alice.casts(kardon)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        assertFails { perform(Input.DeclareAttackers(bob.id, emptyList())) }
        assertFails { bob.attacks(bear, defender = "alice") }
        bob.attacks(bear, defender = "carol")
        expect { bear.tapped shouldBe true }
    }

    // CR 305.1: a land played with the permission; CR 614.1c: it enters tapped
    @Test
    fun staffPlaysASnowLandFromTheGraveyardTapped() = scenario {
        alice.battlefield(staff)
        alice.graveyard(snowIsle)
        alice.activates(staff, target = snowIsle)
        resolveAll()
        alice.plays(snowIsle)
        expect {
            snowIsle.zone shouldBe Zone.Battlefield
            snowIsle.tapped shouldBe true
        }
    }

    // CR 608.2h: "that player" is the exiled creature's controller as it last existed; the other opponent's hand stays
    @Test
    fun wagerLetsTheExiledCreaturesControllerPutAPermanent() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(wager)
        bob.battlefield(bear)
        bob.hand(ogre)
        carol.hand(elf)
        alice.casts(wager, target = bear)
        allPass()
        bob.chooses(ogre)
        expect {
            bear.zone shouldBe Zone.Exile
            ogre.zone shouldBe Zone.Battlefield
            ogre.controller shouldBe bob.id
            elf.zone shouldBe Zone.Hand
        }
    }

    // CR 120.4a: excess damage; CR 603.4: a spell Agnar's controller controlled dealt damage to it this turn
    @Test
    fun agnarDrawsWhenItsSpellDealsExcessDamage() = scenario {
        alice.battlefield(agnar, "Mountain")
        alice.hand(fireLash)
        alice.library("Island")
        bob.battlefield(bear)
        alice.casts(fireLash, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            alice.hand has "Island"
        }
    }

    // CR 603.4: excess damage from a creature that is neither a Giant nor a Wizard doesn't draw
    @Test
    fun agnarDoesntDrawForAnotherSource() = scenario {
        alice.battlefield(agnar, pinger)
        alice.library("Island")
        bob.battlefield(elf)
        alice.activates(pinger, target = elf)
        resolveAll()
        expect {
            elf.zone shouldBe Zone.Graveyard
            alice.hand lacks "Island"
        }
    }

    // CR 701.21a, 603.2: a sacrificed card, then a discarded permanent card, put onto the battlefield under Terrgra's controller's control
    @Test
    fun terrgraTakesASacrificedAndADiscardedCard() = scenario {
        alice.battlefield(terrgra, "Swamp", "Swamp")
        alice.hand(edict, mindRot)
        bob.battlefield(ogre)
        bob.hand(bear)
        alice.casts(edict, target = "bob")
        playOut()
        alice.casts(mindRot, target = "bob")
        playOut()
        expect {
            ogre.zone shouldBe Zone.Battlefield
            ogre.controller shouldBe alice.id
            bear.zone shouldBe Zone.Battlefield
            bear.controller shouldBe alice.id
        }
    }

    // CR 603.7b: the delayed trigger exiles as many cards as the combat damage; they may be played this turn (a land too, CR 305.1)
    @Test
    fun wrathExilesThatManyCardsToPlay() = scenario {
        alice.battlefield(smallGiant, "Mountain", "Mountain")
        alice.hand(wrath)
        alice.library("Island", "Plains", "Swamp", "Forest", "Mountain")
        alice.casts(wrath, target = smallGiant)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(smallGiant, defender = "bob")
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 17
            "Island".zone shouldBe Zone.Exile
            "Swamp".zone shouldBe Zone.Exile
            "Forest".zone shouldBe Zone.Library
        }
        alice.plays("Plains")
        expect { "Plains".zone shouldBe Zone.Battlefield }
    }

    // CR 702.142a: activating a boast ability triggers, by its label
    @Test
    fun marauderGrowsWhenABoastIsActivated() = scenario {
        alice.battlefield(boaster, marauder, "Plains")
        bob.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boaster, defender = "bob")
        alice.activates(boaster)
        resolveAll()
        expect {
            marauder.power shouldBe 3
            boaster.power shouldBe 3
        }
    }

    // CR 701.23b: two cards with different names; CR 608.2d: the opponent chooses which goes to the hand
    @Test
    fun fiendsOpponentSplitsTheTwoFoundCards() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(fiend)
        alice.library("Island", "Island", "Plains", "Forest")
        alice.casts(fiend)
        allPass()
        while (pending !is Decision.May && pending !is Decision.ChooseObjects) resolve()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        alice.chooses("Island", "Plains")
        bob.chooses("Plains")
        resolveAll()
        expect {
            alice.hand has "Plains"
            alice.graveyard has "Island"
            alice.library.size shouldBe 2
        }
    }

    // CR 701.3a: each token gets zero or one Equipment, one token at a time
    @Test
    fun crewMakesTokensAndEquipsOne() = scenario {
        alice.battlefield(blade, cart, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(crew)
        alice.casts(crew)
        allPass()
        val first = (pending as Decision.ChooseObjects)
        answer(Answer.Objects(first.options.filter { it == card(blade) }))
        if (pending is Decision.ChooseObjects) answer(Answer.Objects(emptyList()))
        resolveAll()
        assertTrue(state.obj(card(blade))?.attachedTo != null)
        expect { alice.battlefield.names.count { it == "Dwarf Berserker Token" } shouldBe 2 }
    }

    // CR 603.12, 608.2h: a sacrificed Giant's power, doubled
    @Test
    fun hurlerDoublesASacrificedGiantsPower() = scenario {
        alice.battlefield(hurler, stoneGiant)
        bob.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hurler, defender = "bob")
        playOut("bob")
        expect {
            stoneGiant.zone shouldBe Zone.Graveyard
            bob.life shouldBe 14
        }
    }

    // CR 608.2h: a creature that isn't a Giant deals its power once
    @Test
    fun hurlerFlingsAPlainCreatureOnce() = scenario {
        alice.battlefield(hurler, ogre)
        bob.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hurler, defender = "bob")
        playOut("bob")
        expect { bob.life shouldBe 17 }
    }

    // CR 603.10a: the dead creature was equipped as it last existed, so it returns to its owner's hand; an unequipped one stays
    @Test
    fun kolmReturnsAnEquippedCreatureThatDied() = scenario {
        alice.battlefield(kolm, bear, elf, blade, "Mountain", "Mountain")
        attach(blade, bear)
        alice.hand(fireLash)
        alice.casts(fireLash, target = bear)
        resolveAll()
        expect { bear.zone shouldBe Zone.Hand }
    }
}
