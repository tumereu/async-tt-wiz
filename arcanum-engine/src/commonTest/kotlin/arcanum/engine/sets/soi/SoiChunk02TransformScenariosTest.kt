package arcanum.engine.sets.soi

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.payYes
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.soi.Soi.dirge
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.sets.soi.Soi.renna
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Shadows over Innistrad chunk 02 in play: transforming double-faced cards (CR 701.27): an attacker that isn't blocked, hands counted for power
 * and toughness, a restriction and a loyalty activation that outlast the transformation, and what "you control" leaves out.
 */
class SoiChunk02TransformScenariosTest {
    private val penitent = Cards.inventFaces("Transform",
        face("Elusive Penitent", "{2}{B}{B}", "Creature — Vampire Wizard", "{1}, Discard a card: Transform this creature.", "4/4", null, null),
        face("Shrouding Vapor", null, "Creature — Elemental", """
            Hexproof, indestructible
            This creature can't block and can't be blocked.
            Whenever this creature attacks and isn't blocked, you may pay {2}{B}. If you do, transform it.
        """, "0/1", null, "U"))
    private val sage = Cards.inventFaces("Transform",
        face("Hearthside Sage", "{4}{G}", "Creature — Human Shaman Werewolf", """
            Hearthside Sage's power and toughness are each equal to the number of cards in your hand.
            When this creature enters, draw a card.
            At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
        """, "*/*", null, null),
        face("Hunger of the Elder Moon", null, "Creature — Werewolf", """
            Vigilance, trample
            Hunger of the Elder Moon's power and toughness are each equal to the total number of cards in all players' hands.
            At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
        """, "*/*", null, "G"))
    private val kethra = Cards.inventFaces("Transform",
        face("Kethra of the Wild Moon", "{2}{R}{G}", "Legendary Planeswalker — Arlinn", """
            [+1]: Until end of turn, up to one target creature gets +2/+2 and gains vigilance and haste.
            [0]: Create a 2/2 green Wolf creature token. Transform Kethra of the Wild Moon.
        """, null, "3", null),
        face("Kethra, Moon-Sworn", null, "Legendary Planeswalker — Arlinn", """
            [+1]: Creatures you control get +1/+1 and gain trample until end of turn.
            [−1]: Kethra deals 3 damage to any target. Transform Kethra.
            [−6]: You get an emblem with "Creatures you control have haste and '{T}: This creature deals damage equal to its power to any target.'"
        """, null, null, "RG"))
    private val pilgrims = Cards.inventFaces("Transform",
        face("Pilgrims of the Silver Path", "{3}{W}", "Creature — Human Cleric",
            "At the beginning of your end step, if this creature is equipped, transform it.", "3/3", null, null),
        face("Inquisitors of the Silver Path", null, "Creature — Human Cleric",
            "When this creature transforms into Inquisitors of the Silver Path, you may exile another target creature until this creature leaves the battlefield.",
            "4/4", null, "W"))
    private val butcher = Cards.inventFaces("Transform",
        face("Hollow Lane Butcher", "{2}{R}", "Creature — Human Werewolf",
            "At the beginning of each upkeep, if no spells were cast last turn, transform this creature.", "2/2", null, null),
        face("Howler of Hollow Lane", null, "Creature — Werewolf",
            "At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.", "4/4", null, "R"))
    private val highwayman = Cards.inventFaces("Transform",
        face("Highwayman of Harrow Hill", "{2}{R}", "Creature — Human Rogue Werewolf", """
            Haste
            At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
        """, "3/2", null, null),
        face("Harrow Hill Alpha", null, "Creature — Werewolf", """
            Whenever a Werewolf you control enters, you may transform it.
            At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
        """, "4/3", null, "R"))
    private val captain = Cards.inventFaces("Transform",
        face("Captain of the Eastgate Watch", "{1}{W}", "Creature — Human Soldier",
            "At the beginning of your upkeep, if you control four or more creatures, transform this creature.", "2/2", null, null),
        face("Voice of the Eastgate Cult", null, "Creature — Human Cleric", """
            Voice of the Eastgate Cult's power and toughness are each equal to the number of creatures you control.
            At the beginning of your end step, create a 1/1 white and black Human Cleric creature token.
        """, "*/*", null, "W"))
    private val scion = Cards.inventFaces("Transform",
        face("Scion of the Old Estate", "{1}{B}", "Creature — Vampire", "Discard a card: Transform this creature. Activate only once each turn.", "2/1", null, null),
        face("Scion Unveiled", null, "Creature — Vampire Berserker", "Flying", "3/2", null, "B"))
    private val hermit = Cards.inventFaces("Transform",
        face("Hermit of the Alder Grove", "{2}{G}", "Creature — Human Werewolf", """
            Whenever an opponent casts a spell during your turn, draw a card.
            At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
        """, "2/3", null, null),
        face("Lone Howler of the Alder Grove", null, "Creature — Werewolf", """
            Whenever an opponent casts a spell during your turn, draw two cards.
            At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
        """, "3/5", null, "G"))
    private val gentleSoul = Cards.inventFaces("Transform",
        face("Gentle Soul of Harrowby", "{1}{G}", "Creature — Human Shaman Werewolf", """
            This creature can't attack unless you control a creature with power 4 or greater.
            At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
        """, "3/3", null, null),
        face("Butcher of Harrowby", null, "Creature — Werewolf",
            "At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.", "4/4", null, "G"))
    private val preacher = Cards.inventFaces("Transform",
        face("Harrowby Preacher", "{2}{W}", "Creature — Human Cleric", """
            Whenever this creature or another creature you control enters, you gain 1 life.
            {2}, {T}, Sacrifice another permanent: Transform this creature.
        """, "2/2", null, null),
        face("Forsaken Acolyte", null, "Creature — Human Cleric",
            "Whenever this creature or another creature you control dies, target opponent loses 1 life and you gain 1 life.", "2/4", null, "B"))
    private val shape = Cards.inventFaces("Transform",
        face("Shape Under the Frost", "{1}{U}", "Creature — Horror", """
            Defender
            This creature enters with four ice counters on it.
            Whenever you cast an instant or sorcery spell, remove an ice counter from this creature. Then if it has no ice counters on it, transform it.
        """, "0/4", null, null),
        face("Horror Unfrozen", null, "Creature — Kraken Horror",
            "When this creature transforms into Horror Unfrozen, return all non-Horror creatures to their owners' hands.", "7/8", null, "U"))
    private val gossip = Cards.inventFaces("Transform",
        face("Harrowby Gossip", "{W}", "Creature — Human", "{T}, Tap an untapped creature you control: Transform this creature.", "1/1", null, null),
        face("Harrowby Rabble", null, "Creature — Human", """
            This creature attacks each combat if able.
            {2}: This creature gets +1/+0 until end of turn.
        """, "2/3", null, "R"))

    private val reversal = Cards.invent("Moonlit Reversal", "{G}", "Instant", "Transform target creature.")
    private val verdict = Cards.invent("Harrowby Verdict", "{B}", "Instant", "Destroy target creature.")
    private val eviction = Cards.invent("Harrowby Eviction", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val missive = Cards.invent("Harrowby Missive", "{U}", "Instant", "You gain 1 life.")
    private val reckoning = Cards.invent("Harrowby Reckoning", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val buckler = Cards.invent("Silverpath Buckler", "{1}", "Artifact — Equipment", """
        Equipped creature gets +0/+1.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val ogre = Cards.invent("Marl Pit Ogre", "{3}{R}", "Creature — Ogre", pt = "4/2")
    private val moorWerewolf = Cards.invent("Lone Moor Werewolf", "{R}", "Creature — Werewolf", pt = "2/1")
    private val ice = CounterKind.Named("ice")

    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face
    private fun Scenario.libraries() = players.forEach { it.library("Forest", "Forest", "Forest", "Forest") }

    /** Alice attacks [defender] (a player or a permanent) with [attacker] alone; no blockers are declared. */
    private fun Scenario.attacksUnblocked(attacker: String, defender: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(attacker, defender = defender)
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null && pending == null) declareNone()
        resolveAll()
    }

    // CR 509.1h, 509.3g, 118.12, 701.27c: once unblocked it may be paid for; the same attacking creature then deals its front face's damage
    @Test
    fun theVaporStrikesAsThePenitent() = scenario(players = 3) {
        alice.battlefield(penitent, "Swamp", "Swamp", "Swamp")
        backFaceUp(penitent)
        carol.battlefield(hauler)
        attacksUnblocked(penitent, "carol")
        payYes()
        assertEquals(0, face(penitent))
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 16)
            penitent.power shouldBe 4
            penitent.colors shouldBe listOf(Color.Black)
        }
    }

    // CR 509.3g: no creature was declared as a blocker for it, whatever it attacks: a planeswalker too
    @Test
    fun theVaporStrikesAPlaneswalkerToo() = scenario(players = 3) {
        alice.battlefield(penitent, "Swamp", "Swamp", "Swamp")
        backFaceUp(penitent)
        carol.battlefield(renna, counters = listOf(CounterKind.Loyalty to 5))
        attacksUnblocked(penitent, renna)
        payYes()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            renna.counters(CounterKind.Loyalty) shouldBe 1
            carol.life shouldBe 20
        }
    }

    @Test
    fun theVaporStaysIfYouDeclineToPay() = scenario {
        alice.battlefield(penitent, "Swamp", "Swamp", "Swamp")
        backFaceUp(penitent)
        attacksUnblocked(penitent, "bob")
        may(false)
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        assertEquals(1, face(penitent))
        expect {
            bob.life shouldBe 20
            "Swamp".tapped shouldBe false
        }
    }

    // CR 702.11b, 608.2b: transformed in response, it has hexproof: the spell's only target is illegal and nothing is returned
    @Test
    fun thePenitentSlipsAwayInResponse() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(penitent, "Swamp")
        alice.hand(lantern)
        bob.battlefield("Island")
        bob.hand(eviction)
        bob.casts(eviction, target = penitent)
        bob.passes()
        alice.activates(penitent, choosing = listOf(lantern))
        resolveAll()
        assertEquals(1, face(penitent))
        expect {
            penitent.zone shouldBe Zone.Battlefield
            alice.graveyard.names shouldBe listOf(lantern)
            alice.hand.size shouldBe 0
            bob.graveyard.names shouldBe listOf(eviction)
        }
    }

    // CR 604.3, 402.1: your hand on the front face, every player's on the back, counted anew as cards come and go
    @Test
    fun theSageCountsYourHandAndTheHungerEveryHand() = scenario(players = 3) {
        alice.battlefield(sage, "Forest")
        alice.hand(lantern, "Swamp", reversal)
        bob.hand(drudge, "Island", "Island")
        carol.hand("Plains")
        expect {
            sage.power shouldBe 3
            sage.toughness shouldBe 3
        }
        alice.casts(reversal, target = sage)
        resolveAll()
        assertEquals(1, face(sage))
        expect {
            sage.power shouldBe 6
            sage.toughness shouldBe 6
        }
        move(drudge, Zone.Graveyard)
        expect {
            sage.power shouldBe 5
            sage.toughness shouldBe 5
        }
    }

    // CR 704.5f, 603.6a: your last card in hand: it dies as a 0/0 before its ability resolves, which draws a card all the same
    @Test
    fun theSageCastAsYourLastCardDiesAndDraws() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(sage)
        alice.library("Swamp", "Swamp")
        alice.casts(sage)
        resolveAll()
        expect {
            alice.graveyard.names shouldBe listOf(sage)
            alice.hand.names shouldBe listOf("Swamp")
        }
    }

    // CR 701.27c, 606.3: the [0] ability transforms her into the other face of the same permanent: no other loyalty ability this turn
    @Test
    fun kethraTransformedHasUsedHerLoyaltyAbilityThisTurn() = scenario {
        libraries()
        alice.battlefield(kethra, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(kethra, ability = 1)
        resolveAll()
        assertEquals(1, face(kethra))
        expect {
            "Wolf Token".power shouldBe 2
            kethra.counters(CounterKind.Loyalty) shouldBe 3
            kethra.colors shouldBe listOf(Color.Red, Color.Green)
        }
        assertFailsWith<IllegalArgumentException> { alice.activates(kethra, ability = 0) }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(kethra, ability = 0)
        resolveAll()
        expect {
            "Wolf Token".power shouldBe 3
            kethra.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    // CR 114.4, 113.7a: her emblem outlasts her; each creature of yours gets haste and an ability of its own ("its power")
    @Test
    fun kethrasEmblemArmsYourCreatures() = scenario(players = 3) {
        alice.battlefield(kethra, counters = listOf(CounterKind.Loyalty to 6))
        backFaceUp(kethra)
        alice.battlefield(hauler, sick = true)
        bob.battlefield(drudge)
        alice.activates(kethra, ability = 2)
        resolveAll()
        expect {
            alice.graveyard has kethra
            hauler hasKeyword Keyword.Haste.kind
            drudge lacksKeyword Keyword.Haste.kind
        }
        alice.activates(hauler, target = "carol")
        resolveAll()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 18)
            hauler.tapped shouldBe true
        }
    }

    // CR 301.5, 701.27f, 610.3: equipped, they transform at your end step; the exiled creature returns once they leave the battlefield
    @Test
    fun theEquippedPilgrimsExileACreatureUntilTheyLeave() = scenario(players = 3) {
        alice.battlefield(pilgrims, buckler, "Swamp")
        alice.hand(verdict)
        bob.battlefield(drudge)
        carol.battlefield(hauler)
        attach(buckler, pilgrims)
        advanceTo(TurnStep.End)
        resolveAll()
        targets(hauler)
        resolveAll()
        may(true)
        resolveAll()
        assertEquals(1, face(pilgrims))
        expect {
            carol.exile.names shouldBe listOf(hauler)
            bob.battlefield has drudge
        }
        alice.casts(verdict, target = pilgrims)
        resolveAll()
        expect {
            alice.graveyard has pilgrims
            carol.battlefield has hauler
        }
    }

    // CR 603.4: no Equipment attached as the end step begins: it doesn't trigger
    @Test
    fun thePilgrimsWithoutTheirEquipmentDontTrigger() = scenario {
        alice.battlefield(pilgrims, buckler)
        bob.battlefield(drudge)
        advanceTo(TurnStep.End)
        assertEquals(0, face(pilgrims))
        expect { stack.isEmpty() }
    }

    // CR 701.27a: the Werewolf that entered transforms, not the one whose ability it is
    @Test
    fun theAlphaTransformsTheWerewolfThatEntered() = scenario {
        alice.battlefield(highwayman, "Mountain", "Mountain", "Mountain")
        backFaceUp(highwayman)
        alice.hand(butcher)
        alice.casts(butcher)
        resolveAll()
        may(true)
        resolveAll()
        assertEquals(1, face(butcher))
        assertEquals(1, face(highwayman))
        expect { butcher.power shouldBe 4 }
    }

    // CR 701.27d: a Werewolf that isn't double-faced can't transform
    @Test
    fun theAlphaCantTransformAWerewolfWithOneFace() = scenario {
        alice.battlefield(highwayman, "Mountain")
        backFaceUp(highwayman)
        alice.hand(moorWerewolf)
        alice.casts(moorWerewolf)
        playOut()
        assertEquals(0, face(moorWerewolf))
        expect { moorWerewolf.power shouldBe 2 }
    }

    // CR 603.4, 604.3: four creatures with itself; its back face counts itself and the token it makes
    @Test
    fun theCaptainTurnsWithFourCreatures() = scenario {
        turn(number = 2, active = bob)
        libraries()
        alice.battlefield(captain, drudge, hauler, fenHeron)
        bob.battlefield(ogre)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(1, face(captain))
        expect {
            captain.power shouldBe 4
            captain.toughness shouldBe 4
        }
        advanceTo(TurnStep.End, turn = 3)
        resolveAll()
        expect {
            captain.power shouldBe 5
            "Human Cleric Token".colors shouldBe listOf(Color.White, Color.Black)
        }
    }

    // CR 603.4: "if you control four or more creatures" is checked again as the ability resolves
    @Test
    fun theCaptainStaysIfOneOfTheFourDiesInResponse() = scenario {
        turn(number = 2, active = bob)
        libraries()
        alice.battlefield(captain, drudge, hauler, fenHeron)
        bob.battlefield("Swamp")
        bob.hand(verdict)
        advanceTo(TurnStep.Upkeep, turn = 3)
        alice.passes()
        bob.casts(verdict, target = drudge)
        resolveAll()
        assertEquals(0, face(captain))
    }

    // CR 602.5b, 701.27c: turned back the same turn, it is the same permanent, whose ability has been activated this turn; next turn it may be again
    @Test
    fun theScionTransformsItselfOnceEachTurn() = scenario {
        libraries()
        alice.battlefield(scion, "Forest")
        alice.hand(lantern, dirge, reversal)
        alice.activates(scion, choosing = listOf(lantern))
        resolveAll()
        assertEquals(1, face(scion))
        alice.casts(reversal, target = scion)
        resolveAll()
        assertEquals(0, face(scion))
        assertFailsWith<IllegalArgumentException> { alice.activates(scion, choosing = listOf(dirge)) }
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        alice.activates(scion, choosing = listOf(dirge))
        resolveAll()
        assertEquals(1, face(scion))
        expect { alice.graveyard.names.toSet() shouldBe setOf<String?>(lantern, dirge, reversal) }
    }

    // CR 603.2: a spell of either opponent, while it is your turn; not one of theirs on their own turn
    @Test
    fun theHermitDrawsForEachOpponentsSpellOnYourTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(hermit)
        bob.battlefield("Island")
        bob.hand(missive, missive)
        carol.battlefield("Island")
        carol.hand(missive)
        alice.passes()
        bob.casts(missive)
        resolveAll()
        expect { alice.hand.size shouldBe 1 }
        alice.passes()
        bob.passes()
        carol.casts(missive)
        resolveAll()
        expect { alice.hand.size shouldBe 2 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(missive)
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            bob.life shouldBe 22
        }
    }

    // CR 508.1c: an opponent's creature with power 4 doesn't lift the restriction
    @Test
    fun theGentleSoulStaysHomeWithoutAFierceFriend() = scenario {
        alice.battlefield(gentleSoul, drudge)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(gentleSoul) }
        alice.attacks(drudge)
        expect {
            gentleSoul.tapped shouldBe false
            drudge.tapped shouldBe true
        }
    }

    // CR 508.1c: one of your own does, whether or not it attacks
    @Test
    fun theGentleSoulAttacksWithAFierceFriendAtHome() = scenario {
        alice.battlefield(gentleSoul, ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(gentleSoul)
        expect { gentleSoul.tapped shouldBe true }
    }

    // CR 601.2g–h: another permanent of any type, even the land just tapped for the cost's mana
    @Test
    fun thePreacherSacrificesALandThatPaidForIt() = scenario {
        alice.battlefield(preacher, "Plains", "Plains")
        alice.activates(preacher, choosing = listOf("Plains"))
        resolveAll()
        assertEquals(1, face(preacher))
        expect {
            alice.graveyard.names shouldBe listOf("Plains")
            preacher.tapped shouldBe true
        }
    }

    // CR 603.10a: it sees the creatures of yours that die with it, itself among them; each time a target opponent of its own
    @Test
    fun theAcolyteSeesItsOwnDeathAndTheOthers() = scenario(players = 3) {
        alice.battlefield(preacher, drudge, "Plains", "Plains", "Plains", "Plains")
        backFaceUp(preacher)
        alice.hand(reckoning)
        bob.battlefield(hauler)
        alice.casts(reckoning)
        resolveAll()
        targets("bob")
        targets("carol")
        resolveAll()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(22, 19, 19)
        }
    }

    // CR 608.2c, 701.27f, 400.3: the last ice counter gone, it transforms and returns every player's creatures but the Horrors
    @Test
    fun theLastIceCounterThawsTheHorror() = scenario(players = 3) {
        alice.battlefield(shape, counters = listOf(ice to 2))
        alice.battlefield(fenHeron, "Swamp", "Swamp")
        alice.hand(dirge, dirge)
        bob.battlefield(hauler, lantern)
        carol.battlefield(shape, counters = listOf(ice to 4))
        carol.battlefield(drudge)
        alice.casts(dirge)
        resolveAll()
        assertEquals(0, face(shape))
        expect { shape.counters(ice) shouldBe 1 }
        alice.casts(dirge)
        resolveAll()
        assertEquals(1, face(shape))
        expect {
            shape.power shouldBe 7
            alice.hand.names shouldBe listOf(fenHeron)
            bob.hand.names shouldBe listOf(hauler)
            bob.battlefield.names shouldBe listOf(lantern)
            carol.hand.names shouldBe listOf(drudge)
            carol.battlefield.names shouldBe listOf(shape)
        }
    }

    // CR 118.3, 602.2b: "an untapped creature you control": an opponent's can't be tapped for the cost
    @Test
    fun theGossipCantTapAnOpponentsCreature() = scenario {
        alice.battlefield(gossip)
        bob.battlefield(drudge)
        assertFailsWith<IllegalArgumentException> { alice.activates(gossip) }
        expect { drudge.tapped shouldBe false }
    }

    // CR 302.6: only its own {T} asks for a creature you have controlled since your turn began; the other one may be new
    @Test
    fun theGossipTapsACreatureThatJustArrived() = scenario {
        alice.battlefield(gossip)
        alice.battlefield(hauler, sick = true)
        bob.battlefield(drudge)
        alice.activates(gossip, choosing = listOf(hauler))
        resolveAll()
        assertEquals(1, face(gossip))
        expect {
            hauler.tapped shouldBe true
            drudge.tapped shouldBe false
        }
    }
}
