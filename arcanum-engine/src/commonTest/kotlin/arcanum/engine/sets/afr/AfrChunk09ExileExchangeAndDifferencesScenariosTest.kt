package arcanum.engine.sets.afr

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * AFR chunk 09: Equipment counted per creature, "the difference" after an intervening if (a creature's power, a player's life lost), an
 * emblem's end-of-first-combat trigger and extra combat, a land made a creature with a granted P/T ability, a granted "can't lose", one
 * exile of several groups, exchanging hand and library, exiling up to a damage's worth of targets and a reveal as a creature enters.
 * Invented cards with the real cards' oracle text.
 */
class AfrChunk09ExileExchangeAndDifferencesScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val bear = Cards.invent("Afr09 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val graveBear = Cards.invent("Afr09 Grave Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Afr09 Plain Ogre", "{3}{G}{G}", "Creature — Ogre", "", "5/5")
    private val doom = Cards.invent("Afr09 Plain Doom", "{1}{B}", "Instant", "Destroy target creature.")
    private val glint = Cards.invent("Afr09 Glint", "{U}", "Instant", "Draw a card.")
    private val rod = Cards.invent("Afr09 Plain Rod", "{1}", "Artifact — Equipment", "Equip {1}")
    private val staff = Cards.invent("Afr09 Plain Staff", "{1}", "Artifact — Equipment", "Equip {1}")
    private val cub = Cards.invent("Afr09 Plain Cub", "{G}", "Creature — Bear", "", "1/1")
    private val ruin = Cards.invent("Afr09 Plain Ruin", "{1}{B}", "Instant", "Destroy target creature.")
    private val thardin = Cards.invent("Thardin Ironmantle", "{2}{R}{W}", "Legendary Creature — Dwarf Warrior", """
        Each creature you control gets +2/+0 for each Equipment attached to it.
        You may pay {0} rather than pay the equip cost of the first equip ability you activate each turn.
    """.trimIndent(), "5/3")
    private val tavrin = Cards.invent("Tavrin Duskblade", "{3}{G}{W}", "Legendary Creature — Elf Ranger", """
        Double strike
        When Tavrin enters, create Nightwhisker, a legendary 4/1 green Cat creature token with trample.
        Whenever a creature dies, if it had power greater than Tavrin's power, put a number of +1/+1 counters on Tavrin equal to the difference.
    """.trimIndent(), "3/3")
    private val vexra = Cards.invent("Vexra, Web Matron", "{3}{B}{B}", "Legendary Planeswalker — Lolth", """
        Whenever a creature you control dies, put a loyalty counter on Vexra.
        [0]: You draw a card and you lose 1 life.
        [−3]: Create two 2/1 black Spider creature tokens with reach and menace.
        [−8]: You get an emblem with "Whenever an opponent is dealt combat damage by one or more creatures you control, if that player lost less than 8 life this turn, they lose life equal to the difference."
    """.trimIndent())
    private val malgrath = Cards.invent("Malgrath, Lord of Pits", "{2}{R}{R}", "Legendary Planeswalker — Zariel", """
        [+1]: Creatures you control get +1/+0 and gain haste until end of turn.
        [0]: Create a 1/1 red Devil creature token with "When this token dies, it deals 1 damage to any target."
        [−6]: You get an emblem with "At the end of the first combat phase on your turn, untap target creature you control. After this phase, there is an additional combat phase."
    """.trimIndent())
    private val grovewarden = Cards.invent("Grovewarden Class", "{1}{G}", "Enchantment — Class", """
        (Gain the next level as a sorcery to add its ability.)
        Landfall — Whenever a land you control enters, you gain 1 life.
        {2}{G}: Level 2
        You may play an additional land on each of your turns.
        {4}{G}: Level 3
        When this Class becomes level 3, target land you control becomes a creature with haste and "This creature's power and toughness are each equal to the number of lands you control." It's still a land.
    """.trimIndent())
    private val glade = Cards.invent("Afr09 Mossback Glade", null, "Land Creature — Forest Dryad", "", "1/1")
    private val swell = Cards.invent("Afr09 Swell", "{G}", "Instant", "Target creature has base power and toughness 4/4 until end of turn.")
    private val tome = Cards.invent("The Tome of Radiant Deeds", "{W}{W}{W}", "Legendary Artifact — Book", """
        At the beginning of your end step, if you gained 3 or more life this turn, create a 3/3 white Angel creature token with flying.
        {W}{W}{W}, {T}, Exile The Tome of Radiant Deeds: Put an enlightened counter on target Angel. It gains "You can't lose the game and your opponents can't win the game." Activate only as a sorcery.
    """.trimIndent())
    private val angel = Cards.invent("Afr09 Plain Angel", "{1}{W}", "Creature — Angel", "", "2/2")
    private val bloodletting = Cards.invent("Afr09 Bloodletting", "{B}", "Instant", "You lose 3 life.")
    private val orb = Cards.invent("Orb of Unmaking", "{X}{B}", "Artifact", """
        This artifact enters with X void counters on it.
        At the beginning of your upkeep, exile this artifact, all creatures and planeswalkers with mana value less than or equal to the number of void counters on it, and all creature and planeswalker cards in graveyards with mana value less than or equal to the number of void counters on it.
    """.trimIndent())
    private val velkaris = Cards.invent("Archmage Velkaris", "{4}{U}{U}", "Legendary Planeswalker — Mordenkainen", """
        [+2]: Draw two cards, then put a card from your hand on the bottom of your library.
        [−2]: Create a blue Dog Illusion creature token with "This token's power and toughness are each equal to twice the number of cards in your hand."
        [−10]: Exchange your hand and library, then shuffle. You get an emblem with "You have no maximum hand size."
    """.trimIndent())
    private val bogmaw = Cards.invent("Bogmaw Devourer", "{3}{G}{G}", "Creature — Frog Horror", """
        Trample, haste
        Whenever this creature deals combat damage to a player, exile up to that many target cards from their graveyard. Put a +1/+1 counter on this creature for each creature card exiled this way. You gain 1 life for each noncreature card exiled this way.
    """.trimIndent(), "4/4")
    private val novice = Cards.invent("Wyrmsworn Novice", "{1}{W}", "Creature — Human Monk", """
        As this creature enters, you may reveal a Dragon card from your hand. If you do or if you control a Dragon, this creature enters with a +1/+1 counter on it.
        Dragons you control have ward {1}. (Whenever a Dragon you control becomes the target of a spell or ability an opponent controls, counter it unless that player pays {1}.)
    """.trimIndent(), "1/3")
    private val whelp = Cards.invent("Afr09 Plain Whelp", "{1}{R}", "Creature — Dragon", "", "2/2")

    // CR 613.4c: each creature counts the Equipment attached to it, not to another creature
    @Test
    fun thardinCountsEachCreaturesOwnEquipment() = scenario {
        alice.battlefield(thardin, bear, rod, staff)
        attach(rod, bear)
        attach(staff, bear)
        expect {
            bear.power shouldBe 6
            thardin.power shouldBe 5
        }
    }

    // CR 603.4, 603.10a: the dying creature's last power against Tavrin's; "the difference" on resolution
    @Test
    fun tavrinGrowsByTheDifferenceOnlyFromStrongerCreatures() = scenario {
        alice.battlefield(tavrin, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(doom, ruin)
        bob.battlefield(ogre, bear)
        alice.casts(doom, target = ogre)
        playOut()
        expect { tavrin.counters(p1p1) shouldBe 2 }
        alice.casts(ruin, target = bear)
        playOut()
        expect {
            tavrin.counters(p1p1) shouldBe 2
            tavrin.power shouldBe 5
        }
    }

    // CR 119.3, 120.3: the attacked opponent lost 2, so loses 6 more; CR 603.2c: once for the damage dealt at once; others untouched
    @Test
    fun vexraEmblemTopsUpTheLifeLostToEight() = scenario(players = 3) {
        alice.battlefield(vexra, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield(bear, cub)
        alice.activates(vexra, ability = 2)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, cub, defender = "bob")
        advanceTo(TurnStep.EndOfCombat)
        playOut()
        assertEquals(20 - 3 - 5, state.player(bob.id).life)
        assertEquals(20, state.player(carol.id).life)
    }

    // CR 511.2, 506.1: at the end of the first combat; CR 500.8: an additional combat phase follows
    @Test
    fun malgrathEmblemUntapsAndAddsACombat() = scenario {
        alice.battlefield(malgrath, bear, counters = listOf(CounterKind.Loyalty to 6))
        alice.activates(malgrath, ability = 2)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.EndOfCombat)
        playOut(bear)
        expect {
            bear.tapped shouldBe false
            state.turn.extraPhases shouldBe listOf(TurnStep.BeginningOfCombat)
        }
    }

    // CR 604.3a: the granted P/T ability isn't characteristic-defining, so it applies in layer 7b after the earlier base 4/4 (CR 613.7a)
    @Test
    fun grovewardenLevelThreeOutranksAnEarlierBasePowerSetting() = scenario {
        alice.battlefield(grovewarden, glade, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(swell)
        alice.casts(swell, target = glade)
        playOut()
        expect { glade.power shouldBe 4 }
        alice.activates(grovewarden, ability = 0)
        playOut()
        alice.activates(grovewarden, ability = 1)
        playOut(glade)
        expect {
            glade.power shouldBe 9
            glade.toughness shouldBe 9
            glade.types.contains(arcanum.api.CardType.Land) shouldBe true
        }
    }

    // CR 611.2a: the Angel keeps the ability; CR 104.3b, 800.4: its controller doesn't lose at 0 or less life
    @Test
    fun tomeGivesAnAngelCantLose() = scenario {
        alice.battlefield(tome, angel, "Plains", "Plains", "Plains", "Swamp")
        alice.hand(bloodletting)
        alice.life = 2
        alice.activates(tome, target = angel)
        playOut()
        alice.casts(bloodletting)
        playOut()
        expect { angel.counters(CounterKind.Named("enlightened")) shouldBe 1 }
        assertEquals(-1, state.player(alice.id).life)
        assertFalse(state.player(alice.id).lost)
    }

    // CR 608.2h: the counters as the ability resolves; CR 610.1: everything at or under it is exiled at once, graveyards included
    @Test
    fun orbExilesItselfAndEverythingCheapEnough() = scenario {
        alice.battlefield(orb, counters = listOf(CounterKind.Named("void") to 2))
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        bob.battlefield(bear, ogre)
        bob.graveyard(graveBear, glint)
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect {
            orb.zone shouldBe Zone.Exile
            bear.zone shouldBe Zone.Exile
            graveBear.zone shouldBe Zone.Exile
            ogre.zone shouldBe Zone.Battlefield
            glint.zone shouldBe Zone.Graveyard
        }
    }

    // CR 701.12d, f: the hand and the library change places, then the library is shuffled
    @Test
    fun velkarisExchangesHandAndLibrary() = scenario {
        alice.battlefield(velkaris, counters = listOf(CounterKind.Loyalty to 10))
        alice.hand("Island", "Swamp")
        alice.library("Forest", "Mountain", "Plains")
        alice.activates(velkaris, ability = 2)
        playOut()
        expect {
            alice.hand.names.sortedBy { it } shouldBe listOf("Forest", "Mountain", "Plains")
            alice.library.names.sortedBy { it } shouldBe listOf("Island", "Swamp")
        }
    }

    // CR 115.1: up to that many targets (4 damage); CR 400.7: one counter per creature card exiled, one life per other card
    @Test
    fun bogmawEatsTheDamagedPlayersGraveyard() = scenario {
        alice.battlefield(bogmaw)
        bob.graveyard(graveBear, glint, "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bogmaw)
        advanceTo(TurnStep.CombatDamage)
        while (pending == null && state.stack.isEmpty()) allPass()
        assertEquals(4, (pending as? Decision.Targets)?.max)
        playOut(graveBear, glint, "Island")
        expect {
            bogmaw.counters(p1p1) shouldBe 1
            bob.graveyard.isEmpty()
        }
        assertEquals(22, state.player(alice.id).life)
    }

    // CR 614.12, 614.1c: revealing a Dragon card as it enters gives the counter
    @Test
    fun noviceEntersWithACounterWhenItRevealsADragon() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(novice, whelp)
        alice.casts(novice)
        playOut(whelp)
        expect { novice.counters(p1p1) shouldBe 1 }
    }
}
