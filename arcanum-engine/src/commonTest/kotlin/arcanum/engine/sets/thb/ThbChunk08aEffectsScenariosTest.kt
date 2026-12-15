package arcanum.engine.sets.thb

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Chunk 8a of THB: damage to up to three creatures that then can't block, an artifact that raises its controller's devotion, a lure whose
 * blockers' controllers draw, an opponent exiling one of your revealed cards and casting it free, an exile until a target enchantment
 * leaves, a blocker exiled until the attacker leaves, and a creature that returns as an Aura when it dies. */
class ThbChunk08aEffectsScenariosTest {
    private val cinders = Cards.invent("Thb Shroud of Cinders", "{3}{R}", "Sorcery",
        "Thb Shroud of Cinders deals 1 damage to each of up to three target creatures. Those creatures can't block this turn.")
    private val shrine = Cards.invent("Thb Shrine of the Pantheon", "{3}", "Artifact", """
        Your devotion to each color and each combination of colors is increased by one.
        {T}: Add one mana of any color. If you control a God, a Demigod, or a legendary enchantment, you gain 1 life.
    """.trimIndent())
    private val sentinel = Cards.invent("Thb Shrine Dawn God", "{3}{W}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to white is less than four, Thb Shrine Dawn God isn't a creature.
    """.trimIndent(), "5/5")
    private val tusker = Cards.invent("Thb Nessian Tusker", "{3}{G}{G}", "Creature — Boar", """
        All creatures able to block this creature do so.
        Whenever this creature becomes blocked by a creature, that creature's controller draws a card.
    """.trimIndent(), "10/6")
    private val lure = Cards.invent("Thb Lure of the Unseen", "{3}{B}{R}", "Sorcery",
        "Reveal the top six cards of your library. An opponent exiles a nonland card from among them, then you put the rest into your hand. That opponent may cast the exiled card without paying its mana cost.")
    private val kalix = Cards.invent("Thb Kalix, Weaver of Fate", "{2}{G}{W}", "Legendary Planeswalker — Calix", """
        [+1]: Look at the top four cards of your library. You may reveal an enchantment card from among them and put that card into your hand. Put the rest on the bottom of your library in a random order.
        [−3]: Exile target creature or enchantment you don't control until target enchantment you control leaves the battlefield.
        [−7]: Return all enchantment cards from your graveyard to the battlefield.
    """.trimIndent(), loyalty = "4")
    private val titan = Cards.invent("Thb Grasping Titan", "{5}{W}", "Creature — Giant", """
        Vigilance
        Whenever this creature becomes blocked by a creature, exile that creature until this creature leaves the battlefield.
    """.trimIndent(), "5/7")
    private val lion = Cards.invent("Thb Bronzeward Lion", "{G}{W}", "Creature — Cat", """
        {G}{W}: This creature gains indestructible until end of turn.
        When this creature dies, return it to the battlefield. It's an Aura enchantment with enchant creature you control and "{G}{W}: Enchanted creature gains indestructible until end of turn," and it loses all other abilities.
    """.trimIndent(), "3/3")

    private val bear = Cards.invent("Thb Chunk08a Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Thb Chunk08a Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val elf = Cards.invent("Thb Chunk08a Elf", "{G}", "Creature — Elf", "", "1/1")
    private val knight = Cards.invent("Thb Chunk08a White Knight", "{W}{W}", "Creature — Human Knight", "", "2/2")
    private val ward = Cards.invent("Thb Chunk08a Ward", "{1}{W}", "Enchantment", "")
    private val relic = Cards.invent("Thb Chunk08a Relic", "{2}{W}", "Legendary Enchantment", "")
    private val bolt = Cards.invent("Thb Chunk08a Bolt", "{R}", "Instant", "Thb Chunk08a Bolt deals 3 damage to target creature.")
    private val doom = Cards.invent("Thb Chunk08a Doom", "{1}{B}", "Instant", "Destroy target creature.")
    private val shatter = Cards.invent("Thb Chunk08a Unmaking", "{1}{W}", "Instant", "Destroy target enchantment.")
    private val sprite = Cards.invent("Thb Chunk08a Sprite", "{1}{U}", "Creature — Faerie", "", "1/1")

    // CR 120.3: 1 damage to each of the targets (the 1/1 dies, CR 704.5g); 509.1b: the survivors can't block this turn
    @Test
    fun cindersDamagesUpToThreeCreaturesThatThenCantBlock() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", ogre)
        alice.hand(cinders)
        bob.battlefield(bear, elf, sprite)
        alice.casts(cinders, targets = listOf(bear, elf))
        playOut()
        expect {
            bob.graveyard has elf
            bob.battlefield has bear
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to ogre) }
        bob.blocks(sprite to ogre)
    }

    // CR 700.5a: the artifact adds one to its controller's devotion, so three white symbols become four and the God is a creature (layer 4,
    // CR 613.1d); another player's artifact adds nothing to hers (CR 700.5)
    @Test
    fun shrineRaisesOnlyItsControllersDevotion() = scenario(players = 3) {
        alice.battlefield(sentinel, knight)
        bob.battlefield(shrine)
        expect { (CardType.Creature in sentinel.types) shouldBe false }
    }

    // CR 700.5a: with her own artifact the God is a creature; once it leaves, it isn't
    @Test
    fun shrineMakesTheGodACreature() = scenario(players = 3) {
        alice.battlefield(sentinel, knight, shrine)
        expect {
            (CardType.Creature in sentinel.types) shouldBe true
            sentinel.power shouldBe 5
        }
        move(shrine, Zone.Graveyard)
        expect { (CardType.Creature in sentinel.types) shouldBe false }
    }

    // CR 605.1a, 605.3a: the mana ability's life gain needs a God, a Demigod, or a legendary enchantment (here a legendary enchantment)
    @Test
    fun shrineGainsLifeOnlyWithALegendaryEnchantment() = scenario {
        alice.battlefield(shrine, ward)
        alice.activates(shrine, color = Color.Green)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Green))
        expect {
            alice.life shouldBe 20
            alice.pool.size shouldBe 1
        }
    }

    // CR 605.1a: with a legendary enchantment the same ability gains 1 life
    @Test
    fun shrineGainsLifeWithALegendaryEnchantment() = scenario {
        alice.battlefield(shrine, relic)
        alice.activates(shrine, color = Color.Green)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Green))
        expect {
            alice.life shouldBe 21
            alice.pool.size shouldBe 1
        }
    }

    // CR 509.1c: every creature able to block it must; 509.3c: the trigger fires once for each blocker, and each blocker's controller draws
    @Test
    fun tuskerMakesEachBlockersControllerDraw() = scenario(players = 3) {
        alice.battlefield(tusker)
        bob.battlefield(bear, ogre)
        bob.library("Forest", "Forest", "Forest")
        carol.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tusker, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to tusker) }
        bob.blocks(bear to tusker, ogre to tusker)
        playOut()
        expect {
            bob.hand.size shouldBe 2
            carol.hand.size shouldBe 0
            alice.hand.size shouldBe 0
        }
    }

    // CR 608.2c: you choose the opponent, that opponent chooses the nonland card; 608.2g, 601.2: they may cast it free as this resolves and
    // control the resulting permanent; the rest go to your hand
    @Test
    fun lureLetsTheChosenOpponentCastTheExiledCard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Mountain", "Mountain")
        alice.hand(lure)
        alice.library(ogre, bear, "Forest", "Island", "Plains", elf, sprite)
        alice.casts(lure)
        allPass()
        alice.answers(Answer.Player(carol.id))
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        assertTrue(card("Forest") !in decision<Decision.ChooseObjects>().options)
        carol.chooses(ogre)
        carol.answers(Answer.YesNo(true))
        playOut()
        expect {
            carol.battlefield has ogre
            ogre.controller shouldBe carol.id
            alice.hand has bear
            alice.hand has "Forest"
            alice.hand has elf
            alice.hand.size shouldBe 5
            alice.library.size shouldBe 1
        }
    }

    // CR 610.3: exiled until the target enchantment leaves; when it does, the card returns under its owner's control (CR 610.3c)
    @Test
    fun kalixExilesUntilTheTargetEnchantmentLeaves() = scenario(players = 3) {
        alice.battlefield(kalix, ward, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Plains", "Plains")
        alice.hand(shatter)
        bob.battlefield(ogre)
        alice.activates(kalix, ability = 1, targets = listOf(ogre, ward))
        playOut()
        expect {
            bob.exile has ogre
            kalix.loyalty shouldBe 1
        }
        alice.casts(shatter, target = ward)
        playOut()
        expect {
            bob.battlefield has ogre
            ogre.controller shouldBe bob.id
        }
    }

    // CR 610.3a: if the target enchantment has left before the ability resolves, the creature isn't exiled
    @Test
    fun kalixExilesNothingWhenTheEnchantmentLeftFirst() = scenario {
        alice.battlefield(kalix, ward, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Plains", "Plains")
        alice.hand(shatter)
        bob.battlefield(ogre)
        alice.activates(kalix, ability = 1, targets = listOf(ogre, ward))
        alice.casts(shatter, target = ward)
        playOut()
        expect {
            alice.graveyard has ward
            bob.battlefield has ogre
        }
    }

    // CR 509.3c, 610.3: the blocker is exiled until the attacker leaves (removed from combat, CR 506.4); the attacker stays blocked and deals
    // no damage (CR 509.1h); when it leaves the battlefield, the blocker returns under its owner's control
    @Test
    fun titanExilesItsBlockerUntilItLeaves() = scenario(players = 3) {
        alice.battlefield(titan)
        bob.battlefield(bear, "Swamp", "Swamp")
        bob.hand(doom)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(titan, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to titan)
        playOut()
        expect { bob.exile has bear }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 20 }
        alice.passes()
        bob.casts(doom, target = titan)
        playOut()
        expect {
            alice.graveyard has titan
            bob.battlefield has bear
        }
    }

    // CR 400.7, 303.4f: it returns as an Aura attached to a creature its controller controls; 613.1f: it has only the abilities it gains
    // (its own dies trigger is gone), so the creature it enchants can gain indestructible
    @Test
    fun lionReturnsAsAnAura() = scenario(players = 3) {
        alice.battlefield(lion, bear, "Mountain", "Forest", "Plains")
        alice.hand(bolt)
        bob.battlefield(ogre)
        alice.casts(bolt, target = lion, paying = listOf("Mountain"))
        playOut()
        expect {
            alice.battlefield has lion
            (CardType.Creature in lion.types) shouldBe false
            lion.types shouldBe listOf(CardType.Enchantment)
        }
        assertEquals(arcanum.engine.state.TargetRef.Object(card(bear)), state.obj(card(lion))?.attachedTo)
        alice.activates(lion, paying = listOf("Forest", "Plains"))
        playOut()
        expect { bear hasKeyword arcanum.api.Keyword.Indestructible }
    }
}
