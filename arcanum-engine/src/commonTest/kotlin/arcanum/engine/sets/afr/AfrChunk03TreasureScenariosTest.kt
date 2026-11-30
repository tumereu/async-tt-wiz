package arcanum.engine.sets.afr

import arcanum.api.CardDefinition
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Layout
import arcanum.api.PredefinedTokens
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.hits
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * AFR chunk 03: counters for the Treasure mana spent on a creature spell, a Treasure-token replacement, a search for a mana value counted
 * on this artifact, a results table that searches and an ability whose sacrificed source deals the damage. Invented cards with the real
 * cards' oracle text.
 */
class AfrChunk03TreasureScenariosTest {
    private fun proxy(name: String) = Cards.define(name, CardDefinition(Layout.Normal, listOf(PredefinedTokens.face("Treasure")!!.copy(name = name))))
    private val treasureA = proxy("Afr03 Treasure Proxy")
    private val treasureB = proxy("Afr03 Second Treasure Proxy")
    private val bear = Cards.invent("Afr03 Thicket Bear", "{2}{G}", "Creature — Bear", "", "2/2")
    private val hound = Cards.invent("Afr03 Bramble Hound", "{1}{G}", "Creature — Dog", "", "2/2")
    private val brute = Cards.invent("Afr03 Ridge Brute", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val hero = Cards.invent("Afr03 Wandering Hero", "{1}{G}", "Legendary Creature — Human Ranger", "", "2/2")
    private val idol = Cards.invent("Afr03 Brass Idol", "{2}", "Artifact", "")
    private val hoard = Cards.invent("Afr03 Sudden Hoard", "{R}", "Sorcery", "Create two Treasure tokens.")
    private val clues = Cards.invent("Afr03 Dig for Clues", "{R}", "Sorcery", "Create a Clue token.")

    private val vessra = Cards.invent("Vessra, Gilded Muralist", "{B}{R}", "Legendary Creature — Human Elf Bard", """
        When Vessra enters, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        Other creatures you control enter with an additional +1/+1 counter on them for each mana from a Treasure spent to cast them.
    """.trimIndent(), "1/2")
    private val gnawer = Cards.invent("Hoard-Gnawing Elemental", "{2}{R}", "Creature — Elemental",
        "If you would create one or more Treasure tokens, instead create those tokens plus an additional Treasure token.", "3/2")
    private val lute = Cards.invent("Lute of the Wandering Choir", "{G}", "Legendary Artifact", """
        At the beginning of your upkeep, you may put a harmony counter on Lute of the Wandering Choir.
        {3}{G}, {T}: Search your library for a creature card with mana value equal to the number of harmony counters on Lute of the Wandering Choir, reveal it, and put it into your hand. If that card is legendary, create a Treasure token. Then shuffle.
    """.trimIndent())
    private val strongbox = Cards.invent("Gilded Strongbox", "{3}", "Artifact", """
        {4}, Sacrifice this artifact: Roll a d20.
        1 | Trapped! — You lose 3 life.
        2—9 | Create five Treasure tokens.
        10—19 | You gain 3 life and draw three cards.
        20 | Search your library for a card. If it's an artifact card, you may put it onto the battlefield. Otherwise, put that card into your hand. Then shuffle.
    """.trimIndent())
    private val snare = Cards.invent("Barbed Pit Snare", "{1}", "Artifact", """
        Flash
        {5}, {T}, Sacrifice this artifact: Choose target creature, then roll a d20.
        1—9 | This artifact deals 5 damage to that creature.
        10—20 | This artifact deals 5 damage to that creature. Create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
    """.trimIndent())
    private val bonecruncher = Cards.invent("Elder Bonecruncher", "{5}{G}{G}", "Legendary Creature — Dragon", """
        Flying
        Whenever a creature you control deals combat damage to a player, create that many Treasure tokens.
    """.trimIndent(), "7/7")

    private val scavengers = Cards.invent("Burrow Scavengers", "{3}{B}", "Creature — Goblin Rogue",
        "When this creature enters, return target creature card from your graveyard to your hand. If that card is a Goblin card, this creature gains haste until end of turn.",
        "3/3")
    private val goblin = Cards.invent("Afr03 Gutter Goblin", "{R}", "Creature — Goblin", "", "1/1")
    private val lurker = Cards.invent("Afr03 Marsh Lurker", "{B}", "Creature — Horror", "", "1/1")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun scavengersReturn(card: String, haste: Boolean) = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(scavengers)
        alice.graveyard(goblin, lurker)
        alice.casts(scavengers)
        resolveAll()
        answer(Answer.Targets(listOf(target(card))))
        resolveAll()
        expect {
            alice.hand has card
            if (haste) scavengers hasKeyword arcanum.api.Keyword.Haste.kind else scavengers lacksKeyword arcanum.api.Keyword.Haste.kind
        }
    }

    // CR 608.2c: "that card" is the card returned, checked as the ability resolves
    @Test
    fun scavengersGainHasteForAGoblinCard() = scavengersReturn(goblin, haste = true)

    @Test
    fun scavengersStayWithoutHasteForAnotherCard() = scavengersReturn(lurker, haste = false)

    // CR 614.1c, 106.3: one +1/+1 counter for each mana from a Treasure spent to cast the creature, the Treasures judged as they made the
    // mana (both are gone by then)
    @Test
    fun aCreatureEntersWithACounterForEachTreasureManaSpent() = scenario {
        alice.battlefield(vessra, treasureA, treasureB, "Forest")
        alice.hand(bear)
        alice.activates(treasureA, color = Color.Green)
        alice.activates(treasureB, color = Color.Red)
        alice.casts(bear)
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 2
            bear.power shouldBe 4
        }
    }

    // CR 106.3: mana from lands adds nothing
    @Test
    fun aCreatureCastWithoutTreasureManaEntersWithoutCounters() = scenario {
        alice.battlefield(vessra, treasureA, "Forest", "Forest", "Forest")
        alice.hand(bear)
        alice.casts(bear, paying = listOf("Forest", "Forest#1", "Forest#2"))
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 0
            treasureA.zone shouldBe arcanum.api.Zone.Battlefield
        }
    }

    // CR 614.1a: two Treasures become three; a Clue isn't a Treasure
    @Test
    fun treasuresComeWithOneMore() = scenario {
        alice.battlefield(gnawer, "Mountain", "Mountain")
        alice.hand(hoard, clues)
        alice.casts(hoard, paying = listOf("Mountain"))
        resolveAll()
        assertEquals(3, tokens("Treasure Token").size)
        alice.casts(clues, paying = listOf("Mountain#1"))
        resolveAll()
        assertEquals(3, tokens("Treasure Token").size)
        assertEquals(1, tokens("Clue Token").size)
    }

    // CR 616.1: each replacement applies once to the event: with two, two Treasures become four
    @Test
    fun twoReplacementsAddOneEach() = scenario {
        alice.battlefield(gnawer, gnawer, "Mountain")
        alice.hand(hoard)
        alice.casts(hoard)
        resolveAll()
        // CR 616.1: the affected player chooses the order; the other one still applies
        answer(Answer.Replacement(decision<Decision.ChooseReplacement>().options.first().index))
        resolveAll()
        assertEquals(4, tokens("Treasure Token").size)
    }

    // CR 701.23a: only creature cards with mana value equal to the harmony counters; CR 400.7: the legendary card in the hand makes a Treasure
    @Test
    fun luteFindsACreatureOfThatManaValue() = scenario {
        alice.battlefield(lute, counters = listOf(CounterKind.Named("harmony") to 2))
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.library(hero, hound, brute, "Forest")
        alice.activates(lute)
        resolveAll()
        assertEquals(2, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(hero)
        resolveAll()
        expect { alice.hand has hero }
        assertEquals(1, tokens("Treasure Token").size)
    }

    // CR 608.2c: a card that isn't legendary makes no Treasure
    @Test
    fun luteMakesNoTreasureForANonlegendaryCard() = scenario {
        alice.battlefield(lute, counters = listOf(CounterKind.Named("harmony") to 2))
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.library(hero, hound, brute, "Forest")
        alice.activates(lute)
        resolveAll()
        alice.chooses(hound)
        resolveAll()
        expect { alice.hand has hound }
        assertEquals(0, tokens("Treasure Token").size)
    }

    private fun strongboxRolls20(block: arcanum.engine.scenario.Scenario.() -> Unit) = scenario {
        alice.battlefield(strongbox, "Island", "Island", "Island", "Island")
        alice.library(idol, "Plains", "Swamp")
        random(Answer.DieRolls(listOf(20)))
        alice.activates(strongbox)
        resolveAll()
        block()
    }

    // CR 706.3a (20): an artifact card found may be put onto the battlefield
    @Test
    fun strongboxPutsAFoundArtifactOntoTheBattlefield() = strongboxRolls20 {
        alice.chooses(idol)
        answer(Answer.YesNo(true))
        resolveAll()
        expect { alice.battlefield has idol; alice.graveyard has strongbox }
    }

    // "Otherwise": a card that isn't an artifact card goes to the hand
    @Test
    fun strongboxPutsAnyOtherCardIntoTheHand() = strongboxRolls20 {
        alice.chooses("Plains")
        resolveAll()
        expect { alice.hand has "Plains"; alice.library has idol }
    }

    // CR 608.2c: "Otherwise" follows "you may put it onto the battlefield" in the rules of English: an artifact card not put onto
    // the battlefield goes to the hand too (rulings register, afr fixes)
    @Test
    fun strongboxPutsADeclinedArtifactIntoTheHand() = strongboxRolls20 {
        alice.chooses(idol)
        answer(Answer.YesNo(false))
        resolveAll()
        expect { alice.hand has idol; alice.library lacks idol }
    }

    // CR 608.2h, 602.2b: the artifact sacrificed to activate the ability deals the damage, as it last existed; 10—20 also makes a Treasure
    @Test
    fun snareDamagesAfterItWasSacrificed() = scenario {
        alice.battlefield(snare, "Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(brute)
        random(Answer.DieRolls(listOf(15)))
        alice.activates(snare, target = brute)
        resolveAll()
        expect { bob.graveyard has brute; alice.graveyard has snare }
        assertEquals(1, tokens("Treasure Token").size)
    }

    // CR 603.2c, 510.2: each creature's damage to the player triggers once, for the damage it dealt
    @Test
    fun eachAttackerMakesTreasuresForItsDamage() = scenario {
        alice.battlefield(bonecruncher, hound, brute)
        hits(hound, brute)
        resolveAll()
        assertEquals(5, tokens("Treasure Token").size)
    }
}
