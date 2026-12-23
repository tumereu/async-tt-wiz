package arcanum.engine.sets.m19

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.api.TurnStep
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Core Set 2019 chunk 09 in play: a creature spell's sacrifice additional cost (the choice of creature, no cast without one), damage
 * equal to the sacrificed creature's last known power to another opponent (CR 608.2h), a discard additional cost, a defender
 * attacking only while equipped or enchanted, attackers that white creatures can't block, a -1/-1 to every opponent's creatures,
 * life gained on entering and on an opponent's targeting only, an "if you do" loot after damage to an opponent, and a reduction for
 * creature spells with power 4 or greater beside an attack trigger for creatures with power 4 or greater. The cards are invented,
 * with the real cards' exact oracle text.
 */
class M19Chunk09CostsAndEvasionScenariosTest {
    private val fiend = Cards.invent("Fiend of Ruinfall", "{2}{B}{B}", "Creature — Demon", """
        As an additional cost to cast this spell, sacrifice a creature.
        Flying, trample
    """, "6/6")
    private val bulk = Cards.invent("Hurled Bulk", "{R}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice a creature.
        Hurled Bulk deals damage equal to the sacrificed creature's power to any target.
    """)
    private val whisper = Cards.invent("Restless Whisper", "{1}{R}", "Sorcery", """
        As an additional cost to cast this spell, discard a card.
        Draw two cards.
    """)
    private val squire = Cards.invent("Untested Squire", "{W}", "Creature — Human Knight", """
        Defender (This creature can't attack.)
        As long as this creature is enchanted or equipped, it can attack as though it didn't have defender.
    """, "2/3")
    private val blight = Cards.invent("Blight Steed", "{1}{B}{B}", "Creature — Nightmare Horse", """
        This creature can't be blocked by white creatures.
        When this creature enters, creatures your opponents control get -1/-1 until end of turn.
    """, "2/2")
    private val aegis = Cards.invent("Aegis Steed", "{1}{W}{W}", "Creature — Horse", """
        This creature can't be blocked by red creatures.
        When this creature enters or becomes the target of a spell or ability an opponent controls, you gain 3 life.
    """, "2/3")
    private val tidecrest = Cards.invent("Tidecrest Steed", "{U}{U}", "Creature — Horse Fish", """
        This creature can't be blocked by green creatures.
        Whenever this creature deals damage to an opponent, you may draw a card. If you do, discard a card.
        {1}{U}: This creature gets +2/-2 until end of turn.
    """, "0/5")
    private val gorehide = Cards.invent("Gorehide, Terror of Kesk Valley", "{3}{G}", "Legendary Creature — Bear", """
        Creature spells you cast with power 4 or greater cost {2} less to cast.
        Whenever Gorehide attacks, each creature you control with power 4 or greater gets +1/+1 and gains trample until end of turn.
    """, "4/3")

    private val mule = Cards.invent("Placid Mule", "{1}{G}", "Creature — Ox", "", "2/2")
    private val yak = Cards.invent("Sturdy Yak", "{1}{W}", "Creature — Ox", "", "2/3")
    private val grazer = Cards.invent("Burly Grazer", "{2}{G}", "Creature — Ox", "", "3/3")
    private val trooper = Cards.invent("Lumbering Trooper", "{1}{W}", "Creature — Soldier", "", "2/2")
    private val flick = Cards.invent("Stinging Flick", "{R}", "Instant", "Stinging Flick deals 1 damage to target creature.")
    private val boar = Cards.invent("Hulking Boar M19c9", "{4}{G}", "Creature — Boar", "", "4/4")
    private val buckler = Cards.invent("Plain Buckler M19c9", "{1}", "Artifact — Equipment", "Equip {1}")
    private val blessing = Cards.invent("Gentle Blessing M19c9", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
    """)

    // CR 601.2b, 601.2h, 118.8: the creature to sacrifice is chosen as the spell is cast and sacrificed as its cost is paid
    @Test
    fun fiendSacrificesTheChosenCreatureAsItIsCast() = scenario {
        alice.battlefield(mule, grazer, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(fiend)
        alice.casts(fiend, choosing = listOf(mule))
        expect {
            mule.zone shouldBe Zone.Graveyard
            grazer.zone shouldBe Zone.Battlefield
        }
        resolveAll()
        expect { fiend.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2h, 118.3: with no creature to sacrifice the additional cost can't be paid, so the spell can't be cast
    @Test
    fun fiendCantBeCastWithoutACreatureToSacrifice() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(fiend)
        assertFailsWith<IllegalArgumentException> { alice.casts(fiend) }
    }

    // CR 608.2h, 118.8: the damage is the sacrificed creature's power as it last existed (3/3 with a +1/+1 counter: 4), here to the
    // second opponent
    @Test
    fun hurledBulkDealsTheSacrificedCreaturesLastPower() = scenario(players = 3) {
        alice.battlefield(grazer, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.battlefield(mule, "Mountain")
        alice.hand(bulk)
        alice.casts(bulk, target = "carol", choosing = listOf(grazer))
        resolveAll()
        expect {
            grazer.zone shouldBe Zone.Graveyard
            mule.zone shouldBe Zone.Battlefield
            carol.life shouldBe 16
            bob.life shouldBe 20
        }
    }

    // CR 118.8, 701.9a: the chosen card is discarded as the cost is paid, then two cards are drawn
    @Test
    fun restlessWhisperDiscardsTheChosenCardThenDrawsTwo() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(whisper, "Forest", "Island")
        alice.library("Plains", "Swamp")
        alice.casts(whisper, choosing = listOf("Forest"))
        resolveAll()
        expect {
            alice.graveyard has "Forest"
            alice.hand has "Island"
            alice.hand has "Plains"
            alice.hand has "Swamp"
            alice.hand.size shouldBe 3
        }
    }

    // CR 702.3b: alone, the defender can't attack
    @Test
    fun squireCantAttackAlone() = scenario {
        alice.battlefield(squire)
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(squire) }
    }

    // CR 301.5a, 702.3b: while an Equipment is attached it attacks as though it didn't have defender
    @Test
    fun equippedSquireAttacks() = scenario {
        alice.battlefield(squire, buckler)
        attach(buckler, squire)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(squire)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 303.4b, 702.3b: so it does while an Aura is attached (a 3/4 with the Aura's +1/+1)
    @Test
    fun enchantedSquireAttacks() = scenario {
        alice.battlefield(squire, blessing)
        attach(blessing, squire)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(squire)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 509.1b: a white creature can't block it, a green one can
    @Test
    fun blightSteedCantBeBlockedByAWhiteCreature() = scenario {
        alice.battlefield(blight)
        bob.battlefield(yak, mule)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(blight)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(yak to blight) }
        bob.blocks(mule to blight)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 20
            mule.zone shouldBe Zone.Graveyard
        }
    }

    // CR 611.2c, 613.4c: every opponent's creatures get -1/-1 until end of turn, the controller's own don't
    @Test
    fun blightSteedShrinksEveryOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(trooper, "Swamp", "Swamp", "Swamp")
        alice.hand(blight)
        bob.battlefield(yak)
        carol.battlefield(mule)
        alice.casts(blight)
        resolveAll()
        expect {
            yak.power shouldBe 1
            yak.toughness shouldBe 2
            mule.power shouldBe 1
            mule.toughness shouldBe 1
            trooper.power shouldBe 2
            blight.power shouldBe 2
        }
    }

    // CR 603.2: entering triggers it, and so does becoming the target of a spell an opponent controls (CR 115.1)
    @Test
    fun aegisSteedGainsOnEnteringAndOnAnOpponentsTarget() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(aegis)
        carol.battlefield("Mountain")
        carol.hand(flick)
        alice.casts(aegis)
        resolveAll()
        expect { alice.life shouldBe 23 }
        alice.passes()
        bob.passes()
        carol.casts(flick, target = aegis)
        resolveAll()
        expect {
            alice.life shouldBe 26
            aegis.view.obj?.damage shouldBe 1
        }
    }

    // CR 603.2: its controller's own spell targeting it gains nothing
    @Test
    fun aegisSteedGainsNothingFromItsControllersOwnTarget() = scenario(players = 3) {
        alice.battlefield(aegis, "Mountain")
        alice.hand(flick)
        alice.casts(flick, target = aegis)
        resolveAll()
        expect {
            alice.life shouldBe 20
            aegis.view.obj?.damage shouldBe 1
        }
    }

    // CR 120.3, 608.2c: pumped to 2/3 it deals 2 damage to the second opponent; drawing is optional, and having drawn it discards
    @Test
    fun tidecrestSteedLootsAfterDamagingAnOpponent() = scenario(players = 3) {
        alice.battlefield(tidecrest, "Island", "Island")
        alice.hand("Forest")
        alice.library("Plains", "Plains")
        alice.activates(tidecrest)
        resolveAll()
        expect { tidecrest.power shouldBe 2 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tidecrest, defender = "carol")
        while (pending !is Decision.May) allPass()
        answer(Answer.YesNo(true))
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses("Forest")
        resolveAll()
        expect {
            carol.life shouldBe 18
            alice.graveyard has "Forest"
            alice.hand has "Plains"
            alice.hand.size shouldBe 1
        }
    }

    // CR 601.2f: a creature spell with power 4 costs {2} less ({4}{G} paid with three lands)
    @Test
    fun gorehideMakesAPowerFourCreatureSpellCheaper() = scenario {
        alice.battlefield(gorehide, "Forest", "Forest", "Forest")
        alice.hand(boar)
        alice.casts(boar)
        resolveAll()
        expect { boar.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2f: a power 3 creature spell costs full price, so two lands can't pay {2}{G}
    @Test
    fun gorehideDoesntReduceAPowerThreeCreatureSpell() = scenario {
        alice.battlefield(gorehide, "Forest", "Forest")
        alice.hand(grazer)
        alice.casts(grazer)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 603.2, 611.2c: as it attacks, each creature with power 4 or greater (itself and the 4/4, not the 3/3) gets +1/+1 and trample
    @Test
    fun gorehideAttackPumpsPowerFourCreatures() = scenario {
        alice.battlefield(gorehide, boar, grazer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(gorehide)
        resolveAll()
        expect {
            gorehide.power shouldBe 5
            gorehide.toughness shouldBe 4
            gorehide hasKeyword Keyword.Trample.kind
            boar.power shouldBe 5
            boar hasKeyword Keyword.Trample.kind
            grazer.power shouldBe 3
            grazer lacksKeyword Keyword.Trample.kind
        }
    }
}
