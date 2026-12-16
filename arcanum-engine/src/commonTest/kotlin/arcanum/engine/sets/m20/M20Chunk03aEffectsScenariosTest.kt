package arcanum.engine.sets.m20

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test

/** M20 chunk 03a, played: counters for each different mana cost, damage to the player or planeswalker an attacker attacks, damage to a target
 * player and that player's creatures, "exile this and each ...", exiling from a hand and a graveyard, indestructible for a batch of attackers, and
 * an emblem each opponent gets. */
class M20Chunk03aEffectsScenariosTest {
    private val vessel = Cards.invent("Vessel of Many Torments", "{1}{B}{B}", "Creature — Demon", """
        Flying, deathtouch
        This creature enters with a +1/+1 counter on it for each different mana cost among nonland cards in your graveyard. (For example, {2}{B} and {1}{B}{B} are different mana costs.)
    """, "0/0")
    private val imp = Cards.invent("Gravefiller Imp", "{2}{B}", "Creature — Imp", "", "2/1")
    private val shade = Cards.invent("Gravefiller Shade", "{1}{B}{B}", "Creature — Shade", "", "2/2")
    private val rat = Cards.invent("Gravefiller Rat", "{2}{B}", "Creature — Rat", "", "1/3")
    private val trinket = Cards.invent("Gravefiller Trinket", "{0}", "Artifact", "")
    private val newt = Cards.invent("Cinder Spitter Newt", "{R}", "Creature — Elemental Lizard",
        "Whenever this creature attacks, it deals 1 damage to the player or planeswalker it's attacking.", "1/1")
    private val warden = Cards.invent("Lorvan, Patient Warden", "{2}{W}", "Legendary Planeswalker — Teferi", "[+1]: You gain 1 life.", loyalty = "4")
    private val wrath = Cards.invent("Kessa, Flame's Wrath", "{4}{R}{R}", "Legendary Planeswalker — Chandra", """
        [+1]: Kessa deals 2 damage to any target.
        [−2]: Kessa deals 4 damage to target creature and 2 damage to that creature's controller.
        [−8]: Kessa deals 10 damage to target player and each creature that player controls.
    """, loyalty = "4")
    private val surge = Cards.invent("Kessa's Flame Surge", "{3}{R}{R}", "Sorcery",
        "Kessa's Flame Surge deals 2 damage to target player and each creature that player controls. Search your library and/or graveyard for a card " +
            "named Kessa, Flame's Wrath, reveal it, and put it into your hand. If you search your library this way, shuffle.")
    private val orsk = Cards.invent("Orsk, Might of the Pride", "{2}{W}{W}", "Legendary Planeswalker — Ajani", """
        [+1]: You gain life equal to the number of creatures you control plus the number of planeswalkers you control.
        [−2]: Create a 2/2 white Cat Soldier creature token named Orsk's Pridemate with "Whenever you gain life, put a +1/+1 counter on this token."
        [0]: If you have at least 15 life more than your starting life total, exile Orsk and each artifact and creature your opponents control.
    """, loyalty = "5")
    private val unravelling = Cards.invent("Mind Unravelling", "{4}{B}{B}", "Sorcery", """
        This spell can't be countered.
        Target opponent reveals their hand. Exile all noncreature, nonland cards from that player's hand and graveyard.
    """)
    private val sentinel = Cards.invent("Sentinel of Dawnwings", "{4}{W}{W}", "Creature — Angel", """
        Flying (This creature can't be blocked except by creatures with flying or reach.)
        Whenever one or more creatures you control attack, they gain indestructible until end of turn. (Damage and effects that say "destroy" don't destroy them.)
    """, "5/5")
    private val blaze = Cards.invent("Kessa, Waking Blaze", "{4}{R}{R}", "Legendary Planeswalker — Chandra", """
        This spell can't be countered.
        [+2]: Each opponent gets an emblem with "At the beginning of your upkeep, this emblem deals 1 damage to you."
        [−3]: Kessa deals 3 damage to each non-Elemental creature.
        [−X]: Kessa deals X damage to target creature or planeswalker. If a permanent dealt damage this way would die this turn, exile it instead.
    """, loyalty = "6")
    private val bloodfire = Cards.invent("Kessa's Bloodfire", "{R}", "Instant", "Kessa's Bloodfire deals 1 damage to any target.")
    private val brute = Cards.invent("Embered Brute", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val footsoldier = Cards.invent("Ashen Footsoldier", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val totem = Cards.invent("Rusted Totem", "{2}", "Artifact", "")
    private val boar = Cards.invent("Cinderhide Boar", "{1}{G}", "Creature — Boar", "", "2/2")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** {2}{B} twice, {1}{B}{B} and {0} are three different mana costs; the land has none and isn't counted anyway. */
    // CR 202.1, 202.1b, 614.1c
    @Test
    fun vesselEntersWithACounterForEachDifferentManaCost() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(vessel)
        alice.graveyard(imp, shade, rat, trinket, "Swamp")
        alice.casts(vessel)
        resolveAll()
        expect {
            vessel.zone shouldBe Zone.Battlefield
            vessel.counters(p1p1) shouldBe 3
        }
    }

    /** Attacking a planeswalker, the newt damages that planeswalker, not its controller or anyone else. */
    // CR 506.3, 508.1b, 120.3c
    @Test
    fun newtDamagesThePlaneswalkerItAttacks() = scenario(players = 3) {
        alice.battlefield(newt)
        carol.battlefield(warden, counters = listOf(CounterKind.Loyalty to 4))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(newt, defender = warden)
        resolveAll()
        expect {
            warden.counters(CounterKind.Loyalty) shouldBe 3
            carol.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    /** Attacking a player, the newt damages that player. */
    // CR 506.3, 120.3a
    @Test
    fun newtDamagesThePlayerItAttacks() = scenario(players = 3) {
        alice.battlefield(newt)
        carol.battlefield(warden, counters = listOf(CounterKind.Loyalty to 4))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(newt, defender = "carol")
        resolveAll()
        expect {
            carol.life shouldBe 19
            warden.counters(CounterKind.Loyalty) shouldBe 4
            bob.life shouldBe 20
        }
    }

    /** The target player and their creature are dealt 2 damage, another opponent's creature isn't; the planeswalker is found in the graveyard. */
    // CR 115.1, 120.3, 701.23
    @Test
    fun flameSurgeDamagesTargetPlayerAndOnlyTheirCreatures() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(surge)
        alice.graveyard(wrath)
        bob.battlefield(boar)
        carol.battlefield(brute)
        alice.casts(surge, target = "bob")
        playOut(wrath, options = listOf("graveyard"))
        expect {
            bob.life shouldBe 18
            boar.zone shouldBe Zone.Graveyard
            carol.life shouldBe 20
            brute.zone shouldBe Zone.Battlefield
            wrath.zone shouldBe Zone.Hand
        }
    }

    /** At 35 life (15 above the starting 20), the 0 exiles the planeswalker and each opponent's artifacts and creatures, not their lands or
     * your creature. */
    // CR 119.1, 103.4, 406.2, 609.3
    @Test
    fun orskExilesItselfAndOpponentsArtifactsAndCreatures() = scenario(players = 3) {
        alice.battlefield(orsk, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield(footsoldier)
        alice.life = 35
        bob.battlefield(totem, boar, "Forest")
        carol.battlefield(brute)
        alice.activates(orsk, ability = 2)
        resolveAll()
        expect {
            orsk.zone shouldBe Zone.Exile
            totem.zone shouldBe Zone.Exile
            boar.zone shouldBe Zone.Exile
            brute.zone shouldBe Zone.Exile
            footsoldier.zone shouldBe Zone.Battlefield
            "Forest".zone shouldBe Zone.Battlefield
        }
    }

    /** At 34 life the condition fails: nothing is exiled. */
    // CR 608.2c
    @Test
    fun orskDoesNothingBelowFifteenAboveStartingLife() = scenario {
        alice.battlefield(orsk, counters = listOf(CounterKind.Loyalty to 5))
        alice.life = 34
        bob.battlefield(boar)
        alice.activates(orsk, ability = 2)
        resolveAll()
        expect {
            orsk.zone shouldBe Zone.Battlefield
            boar.zone shouldBe Zone.Battlefield
        }
    }

    /** Noncreature, nonland cards leave the opponent's hand and graveyard; creature and land cards stay. */
    // CR 701.20a, 406.1
    @Test
    fun unravellingExilesNoncreatureNonlandCardsFromHandAndGraveyard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(unravelling)
        bob.hand(bloodfire, boar, "Mountain")
        bob.graveyard(totem, brute)
        alice.casts(unravelling, target = "bob")
        resolveAll()
        expect {
            bloodfire.zone shouldBe Zone.Exile
            totem.zone shouldBe Zone.Exile
            boar.zone shouldBe Zone.Hand
            "Mountain".zone shouldBe Zone.Hand
            brute.zone shouldBe Zone.Graveyard
        }
    }

    /** The creatures that attacked gain indestructible; one that stayed home doesn't. */
    // CR 508.3a, 603.2c, 611.2c, 702.12b
    @Test
    fun sentinelGivesTheAttackersIndestructible() = scenario {
        alice.battlefield(sentinel, footsoldier, boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sentinel, footsoldier)
        resolveAll()
        expect {
            sentinel hasKeyword Keyword.Indestructible.kind
            footsoldier hasKeyword Keyword.Indestructible.kind
            boar lacksKeyword Keyword.Indestructible.kind
        }
    }

    /** Each opponent gets an emblem; each one's own upkeep, it deals 1 damage to that player only. */
    // CR 114.2, 114.4, 603.2
    @Test
    fun blazeGivesEachOpponentAnEmblemThatBurnsThemInTheirUpkeep() = scenario(players = 3) {
        alice.battlefield(blaze, counters = listOf(CounterKind.Loyalty to 6))
        alice.library("Mountain", "Mountain")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        alice.activates(blaze, ability = 0)
        resolveAll()
        expect { blaze.counters(CounterKind.Loyalty) shouldBe 8 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        playOut()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 20
            alice.life shouldBe 20
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect {
            carol.life shouldBe 19
            bob.life shouldBe 19
            alice.life shouldBe 20
        }
    }
}
