package arcanum.engine.sets.eld

import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.spm.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** ELD chunk 05b: equip abilities granted with a quality, five target cards from one opponent's graveyard, losing defender and becoming a Human,
 * base power and toughness of other creatures, and a second counter when the creature that entered is the stronger. */
class EldChunk05bEffectsScenariosTest {
    private val gwyn = Cards.invent("Syr Brannoc, Hero of Ashgrove", "{3}{R}{W}{B}", "Legendary Creature — Human Knight", """
        Vigilance, menace
        Whenever an equipped creature you control attacks, you draw a card and you lose 1 life.
        Equipment you control have equip Knight {0}.
    """, "5/5")
    private val serpent = Cards.invent("Brackmoor Serpent", "{4}{U}{B}", "Creature — Serpent", """
        Flash
        {U}, Sacrifice an Island: This creature can't be blocked this turn.
        {B}, Sacrifice a Swamp: You gain 1 life and draw a card.
        {U}{B}: Exile five target cards from an opponent's graveyard. Return this card from your graveyard to your hand. Activate only as a sorcery.
    """, "7/7")
    private val merrow = Cards.invent("Hopeful Merrow", "{1}{U}", "Creature — Merfolk", """
        Defender
        {1}{U}: This creature loses defender and becomes a Human until end of turn.
    """, "3/2")
    private val archon = Cards.invent("Concordant Archon", "{4}{W}{W}", "Creature — Archon", """
        Flying
        Non-Archon creatures have base power and toughness 3/3.
        When this creature enters, create two 1/1 white Human creature tokens.
    """, "4/5")
    private val yorvan = Cards.invent("Yorvan, Lord of Garrowmere", "{G}{G}{G}", "Legendary Creature — Giant Noble", """
        Yorvan enters with four +1/+1 counters on it.
        Whenever another green creature you control enters, put a +1/+1 counter on Yorvan. Then if that creature's power is greater than Yorvan's power, put another +1/+1 counter on Yorvan.
    """, "0/0")
    private val blade = Cards.invent("Eld5b Ashgrove Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {3}")
    private val squire = Cards.invent("Eld5b Ashgrove Squire", "{1}{W}", "Creature — Human Knight", "", "2/2")

    // CR 702.6c: the granted "equip Knight {0}" attaches the Equipment to a Knight for nothing; 702.6d: its own equip {3} stays; 508.1m: the equipped
    // Knight attacking draws a card and costs 1 life
    @Test
    fun brannocEquipsAKnightForFreeAndDrawsWhenItAttacks() = scenario {
        alice.battlefield(gwyn, blade, squire)
        alice.library(Plain.bear)
        alice.activates(blade, ability = 1, target = squire)
        resolveAll()
        expect { squire.power shouldBe 3 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(squire)
        playOut()
        expect {
            alice.hand has Plain.bear
            alice.life shouldBe 19
        }
    }

    // CR 702.6c: equip Knight can't target a creature that isn't a Knight
    @Test
    fun brannocsEquipKnightCantTargetABear() = scenario {
        alice.battlefield(gwyn, blade, Plain.bear)
        assertFailsWith<IllegalArgumentException> { alice.activates(blade, ability = 1, target = Plain.bear) }
    }

    // CR 113.6m: activated from Alice's graveyard as a sorcery, it exiles five cards of Bob's and returns itself to her hand
    @Test
    fun serpentExilesFiveCardsOfOneOpponentAndReturnsToHand() = scenario(players = 3) {
        alice.battlefield("Island", "Swamp")
        alice.graveyard(serpent)
        bob.graveyard(Plain.bear, Plain.ogre, Plain.giant, Plain.elf, Plain.flyer)
        carol.graveyard(Plain.turtle)
        alice.activates(serpent, ability = 2, targets = listOf(Plain.bear, Plain.ogre, Plain.giant, Plain.elf, Plain.flyer))
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 0
            bob.exile.size shouldBe 5
            carol.graveyard has Plain.turtle
            alice.hand has serpent
        }
    }

    // CR 115.1: "from an opponent's graveyard": the five targets can't be split between Bob's and Carol's graveyards
    @Test
    fun serpentCantTargetTwoOpponentsGraveyards() = scenario(players = 3) {
        alice.battlefield("Island", "Swamp")
        alice.graveyard(serpent)
        bob.graveyard(Plain.bear, Plain.ogre, Plain.giant, Plain.elf)
        carol.graveyard(Plain.turtle)
        assertFailsWith<IllegalArgumentException> {
            alice.activates(serpent, ability = 2, targets = listOf(Plain.bear, Plain.ogre, Plain.giant, Plain.elf, Plain.turtle))
        }
    }

    // CR 613.1f, 205.1b: until end of turn it has no defender and is a Human, no longer a Merfolk, so it can attack
    @Test
    fun merrowLosesDefenderAndBecomesAHuman() = scenario {
        alice.battlefield(merrow, "Island", "Island")
        alice.activates(merrow)
        resolveAll()
        expect {
            merrow.subtypes shouldBe listOf(Subtype("Human"))
            merrow lacksKeyword Keyword.Defender.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(merrow)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 613.4b, 613.4c: every non-Archon creature, its tokens and Bob's too, is 3/3 before counters; the Archon keeps its own 4/5
    @Test
    fun archonMakesOtherCreaturesThreeThree() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(archon)
        bob.battlefield(Plain.giant)
        bob.battlefield(Plain.elf, counters = listOf(Plain.p1p1 to 1))
        alice.casts(archon)
        resolveAll()
        expect {
            archon.power shouldBe 4
            archon.toughness shouldBe 5
            card("Human Token", 0).power shouldBe 3
            card("Human Token", 1).toughness shouldBe 3
            Plain.giant.power shouldBe 3
            Plain.elf.power shouldBe 4
            Plain.elf.toughness shouldBe 4
        }
    }

    // CR 608.2c: the 5/5 Giant is compared with Yorvan after its first counter (3/3): greater, so a second counter
    @Test
    fun yorvanGetsTwoCountersForAStrongerGreenCreature() = scenario {
        alice.battlefield(yorvan, counters = listOf(Plain.p1p1 to 2))
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(Plain.giant)
        alice.casts(Plain.giant)
        resolveAll()
        expect { yorvan.counters(Plain.p1p1) shouldBe 4 }
    }

    // CR 608.2c: with four counters, the first makes Yorvan 5/5, and the 5/5 Giant isn't greater: one counter only
    @Test
    fun yorvanGetsOneCounterForAnEqualCreature() = scenario {
        alice.battlefield(yorvan, counters = listOf(Plain.p1p1 to 4))
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(Plain.giant)
        alice.casts(Plain.giant)
        resolveAll()
        expect { yorvan.counters(Plain.p1p1) shouldBe 5 }
    }

    // CR 603.2: a red creature entering doesn't trigger it
    @Test
    fun yorvanIgnoresANongreenCreature() = scenario {
        alice.battlefield(yorvan, counters = listOf(Plain.p1p1 to 2))
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(Plain.ogre)
        alice.casts(Plain.ogre)
        resolveAll()
        expect { yorvan.counters(Plain.p1p1) shouldBe 2 }
    }

    // CR 608.2h: the Giant destroyed in response is compared as it last existed on the battlefield (5/5 against 3/3): a second counter
    @Test
    fun yorvanComparesACreatureThatLeftAsItLastExisted() = scenario {
        alice.battlefield(yorvan, counters = listOf(Plain.p1p1 to 2))
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Swamp")
        alice.hand(Plain.giant, Plain.doom)
        alice.casts(Plain.giant)
        allPass()
        alice.casts(Plain.doom, target = Plain.giant)
        resolveAll()
        expect {
            alice.graveyard has Plain.giant
            yorvan.counters(Plain.p1p1) shouldBe 4
        }
    }
}
