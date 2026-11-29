package arcanum.engine.sets.afr

import arcanum.api.CardDefinition
import arcanum.api.Color
import arcanum.api.Layout
import arcanum.api.PredefinedTokens
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * AFR chunk 07: rolling with advantage (one more die, the lowest ignored, CR 706.6), a dying creature that may come back or give its
 * place to the top card, a Class that lets you cast an exiled card once you've cast another spell, a creature that is a 4/2 Bear only on
 * your turn, damage or exile decided by the target's colour, the spell's own Treasure mana, a cost reduction for a blue target you don't
 * control and a cast from the graveyard after another creature died. Invented cards with the real cards' oracle text.
 */
class AfrChunk07ScryAndConditionsScenariosTest {
    private val guide = Cards.invent("Sprite Guide", "{1}{U}", "Creature — Faerie", """
        Flying
        Grant an Advantage — If you would roll one or more dice, instead roll that many dice plus one and ignore the lowest roll.
    """.trimIndent(), "1/3")
    private val berserker = Cards.invent("Berserker Class", "{R}", "Enchantment — Class", """
        (Gain the next level as a sorcery to add its ability.)
        If you would roll one or more dice, instead roll that many dice plus one and ignore the lowest roll.
        {1}{R}: Level 2
        Whenever you roll one or more dice, target creature you control gets +2/+0 and gains menace until end of turn.
        {2}{R}: Level 3
        Creatures you control have haste.
    """.trimIndent())
    private val toss = Cards.invent("Afr07 Fortune Toss", "{W}", "Instant", """
        Roll a d20.
        1—9 | You gain 1 life.
        10—19 | You gain 3 life.
        20 | You gain 10 life.
    """.trimIndent())
    private val skull = Cards.invent("Ashen Skull", "{1}{R}{R}", "Creature — Skeleton", """
        Flying
        This creature can't block.
        Rejuvenation — When this creature dies, exile it. If you do, exile the top card of your library. Until the end of your next turn, you may play one of those cards. (If you cast Ashen Skull this way, you can't play the other card, and vice versa.)
    """.trimIndent(), "3/1")
    private val monk = Cards.invent("Fistmonk Class", "{W}{U}", "Enchantment — Class", """
        (Gain the next level as a sorcery to add its ability.)
        The second spell you cast each turn costs {1} less to cast.
        {W}{U}: Level 2
        When this Class becomes level 2, return up to one target nonland permanent to its owner's hand.
        {1}{W}{U}: Level 3
        At the beginning of your upkeep, exile the top card of your library. For as long as it remains exiled, it has "You may cast this card from exile as long as you've cast another spell this turn."
    """.trimIndent())
    private val druid = Cards.invent("Moonbear Druid", "{2}{G}", "Creature — Human Elf Druid",
        "Bear Form — During your turn, this creature is a Bear with base power and toughness 4/2. (It loses all other creature types.)", "2/4")
    private val palms = Cards.invent("Searing Palms", "{1}{R}", "Instant",
        "Searing Palms deals 2 damage to target creature or planeswalker. If that permanent is green, Searing Palms deals 6 damage instead.")
    private val smite = Cards.invent("Holy Smite", "{1}{W}", "Instant",
        "Target creature or planeswalker an opponent controls phases out. If that permanent is black, exile it instead. (If it phases out, treat it and anything attached to it as though they don't exist until its controller's next turn.)")
    private val gorge = Cards.invent("Gorge the Mind", "{B}", "Sorcery",
        "Target opponent discards a card. If mana from a Treasure was spent to cast this spell, instead that player reveals their hand, you choose a nonland card from it, then that player discards that card.")
    private val brand = Cards.invent("Hunter's Brand", "{3}{G}", "Instant", """
        This spell costs {3} less to cast if it targets a blue permanent you don't control.
        This spell can't be countered.
        Target creature you control gets +1/+1 until end of turn. Then it deals damage equal to its power to target creature or planeswalker you don't control.
    """.trimIndent())
    private val ashdeath = Cards.invent("Ashdeath, Dracolich", "{2}{B}{B}", "Legendary Creature — Zombie Dragon", """
        Flash
        Flying
        Ashdeath enters tapped.
        You may cast this card from your graveyard if a creature not named Ashdeath, Dracolich died this turn.
    """.trimIndent(), "5/2")
    private val glint = Cards.invent("Afr07 Glint of Insight", "{U}", "Instant", "Draw a card.")
    private val mend = Cards.invent("Afr07 Quick Mend", "{W}", "Instant", "You gain 2 life.")
    private val jolt = Cards.invent("Afr07 Searing Jolt", "{R}", "Instant", "Afr07 Searing Jolt deals 3 damage to any target.")
    private val ox = Cards.invent("Afr07 Green Ox", "{3}{G}", "Creature — Ox", "", "5/5")
    private val ogre = Cards.invent("Afr07 Red Ogre", "{3}{R}", "Creature — Ogre", "", "5/5")
    private val shade = Cards.invent("Afr07 Black Shade", "{1}{B}", "Creature — Shade", "", "2/2")
    private val knight = Cards.invent("Afr07 White Knight", "{1}{W}", "Creature — Knight", "", "2/2")
    private val sprite = Cards.invent("Afr07 Blue Sprite", "{1}{U}", "Creature — Faerie", "", "1/1")
    private val bear = Cards.invent("Afr07 Hill Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val treasure = Cards.define("Afr07 Treasure Proxy", CardDefinition(Layout.Normal, listOf(PredefinedTokens.face("Treasure")!!.copy(name = "Afr07 Treasure Proxy"))))

    private fun castable(s: arcanum.engine.scenario.Scenario, name: String): Boolean =
        Engine.options(s.state, s.alice.id).filterIsInstance<Input.Cast>().any { it.card == s.card(name) }

    // CR 614.1a, 706.6: with advantage two dice are rolled and the lower (5) is ignored: the 20 gains 10 life
    @Test
    fun advantageRollsTwoAndIgnoresTheLower() = scenario {
        alice.battlefield(guide, "Plains")
        alice.hand(toss)
        random(Answer.DieRolls(listOf(5, 20)))
        alice.casts(toss)
        resolveAll()
        expect { alice.life shouldBe 30 }
    }

    // CR 614.5, 616.1, 706.6: each advantage applies once: three dice, the two lowest ignored, so the 15 counts (3 life)
    @Test
    fun twoAdvantagesRollThreeAndIgnoreTheTwoLowest() = scenario {
        alice.battlefield(guide, berserker, "Plains")
        alice.hand(toss)
        random(Answer.DieRolls(listOf(3, 15, 9)))
        alice.casts(toss)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // CR 614.1a: "If you would roll": another player's roll is a single die
    @Test
    fun advantageIsOnlyForItsController() = scenario(players = 3) {
        alice.battlefield(guide)
        bob.battlefield("Plains")
        bob.hand(toss)
        turn(number = 2, active = bob)
        random(Answer.DieRolls(listOf(12)))
        bob.casts(toss)
        resolveAll()
        expect { bob.life shouldBe 23 }
    }

    // CR 400.7, 611.2a: the dead Skull and the top card are exiled; casting the top card uses the permission, so the Skull can't be cast too
    @Test
    fun ashenSkullLetsYouPlayOnlyOneOfTheTwo() = scenario {
        alice.battlefield(skull, "Mountain", "Mountain", "Mountain", "Mountain", "Island")
        alice.hand(jolt)
        alice.library(glint, "Island", "Island")
        alice.casts(jolt, target = skull)
        resolveAll()
        expect { skull.zone shouldBe Zone.Exile; glint.zone shouldBe Zone.Exile }
        assertTrue(castable(this, skull) && castable(this, glint), "both may be played")
        alice.casts(glint)
        resolveAll()
        assertFalse(castable(this, skull), "one of those cards only")
        expect { skull.zone shouldBe Zone.Exile }
    }

    // CR 109.5, 611.2b: the card exiled in the upkeep can be cast only once Alice has cast another spell this turn
    @Test
    fun fistmonkClassCastsTheExiledCardAfterAnotherSpell() = scenario {
        alice.battlefield(monk, "Plains", "Plains", "Island", "Island", "Island")
        alice.library(glint, "Island", "Island", "Island")
        alice.hand(mend)
        bob.library("Forest", "Forest")
        alice.activates(monk, ability = 0)
        resolveAll()
        if (pending is Decision.Targets) answer(Answer.Targets(emptyList()))
        resolveAll()
        alice.activates(monk, ability = 1)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { glint.zone shouldBe Zone.Exile }
        assertFalse(castable(this, glint), "no other spell cast yet")
        alice.casts(mend)
        resolveAll()
        assertTrue(castable(this, glint), "after another spell")
        alice.casts(glint)
        resolveAll()
        expect { alice.graveyard has glint }
    }

    // CR 205.1b, 613.4b: a 4/2 Bear (not an Elf) on its controller's turn; a 2/4 Human Elf Druid on the opponent's
    @Test
    fun moonbearDruidIsABearOnlyOnYourTurn() = scenario {
        alice.battlefield(druid)
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest")
        expect {
            druid.power shouldBe 4
            druid.toughness shouldBe 2
            assertTrue(druid.view.characteristics!!.hasSubtype(Subtype("Bear")))
            assertFalse(druid.view.characteristics!!.hasSubtype(Subtype("Elf")))
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            druid.power shouldBe 2
            druid.toughness shouldBe 4
            assertTrue(druid.view.characteristics!!.hasSubtype(Subtype("Elf")))
            assertFalse(druid.view.characteristics!!.hasSubtype(Subtype("Bear")))
        }
    }

    // CR 608.2h: a green target takes 6
    @Test
    fun searingPalmsDealsSixToAGreenCreature() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(palms)
        bob.battlefield(ox)
        alice.casts(palms, target = ox)
        resolveAll()
        expect { bob.graveyard has ox }
    }

    // CR 608.2h: a non-green target takes 2
    @Test
    fun searingPalmsDealsTwoToAnotherCreature() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(palms)
        bob.battlefield(ogre)
        alice.casts(palms, target = ogre)
        resolveAll()
        expect { ogre.view.obj?.damage shouldBe 2 }
    }

    // CR 608.2h: a black target is exiled instead of phasing out
    @Test
    fun holySmiteExilesABlackCreature() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(smite)
        bob.battlefield(shade)
        alice.casts(smite, target = shade)
        resolveAll()
        expect { shade.zone shouldBe Zone.Exile }
    }

    // CR 702.26a: another creature phases out
    @Test
    fun holySmitePhasesOutAnotherCreature() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(smite)
        bob.battlefield(knight)
        alice.casts(smite, target = knight)
        resolveAll()
        expect { assertTrue(card(knight).view.obj?.phasedOut == true, "phased out") }
    }

    // CR 601.2h, 106.3: Treasure mana spent on this spell: Bob reveals and Alice picks the nonland card he discards
    @Test
    fun gorgeTheMindWithTreasureManaLetsYouChoose() = scenario {
        alice.battlefield(treasure)
        alice.hand(gorge)
        bob.hand(ox, "Forest")
        alice.activates(treasure, color = Color.Black)
        alice.casts(gorge, target = "bob")
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses(ox)
        resolveAll()
        expect { bob.graveyard has ox; bob.hand has "Forest" }
    }

    // CR 701.9b: without Treasure mana Bob discards a card of his choice (his only card: the land)
    @Test
    fun gorgeTheMindWithoutTreasureManaIsAPlainDiscard() = scenario {
        alice.battlefield("Swamp")
        alice.hand(gorge)
        bob.hand("Forest")
        alice.casts(gorge, target = "bob")
        resolveAll()
        expect { bob.graveyard has "Forest" }
    }

    // CR 601.2f: targeting a blue creature an opponent controls, {3}{G} costs {G}; the 3/3 pumped bear deals 3
    @Test
    fun huntersBrandCostsLessForABlueTarget() = scenario {
        alice.battlefield(bear, "Forest")
        alice.hand(brand)
        bob.battlefield(sprite)
        alice.casts(brand, targets = listOf(bear, sprite))
        resolveAll()
        expect { bob.graveyard has sprite; bear.power shouldBe 3 }
    }

    // CR 601.2f: a non-blue target pays the full cost: one Forest can't pay it
    @Test
    fun huntersBrandCostsFullForAnotherTarget() = scenario {
        alice.battlefield(bear, "Forest")
        alice.hand(brand)
        bob.battlefield(ogre)
        alice.casts(brand, targets = listOf(bear, ogre))
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "{3}{G} with one Forest")
    }

    // CR 700.4, 201.2: once another creature died this turn, Ashdeath may be cast from the graveyard
    @Test
    fun ashdeathCastsFromTheGraveyardAfterAnotherCreatureDied() = scenario {
        alice.battlefield("Mountain", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(ashdeath)
        alice.hand(jolt)
        bob.battlefield(knight)
        assertFalse(castable(this, ashdeath), "no creature died yet")
        alice.casts(jolt, target = knight)
        resolveAll()
        assertTrue(castable(this, ashdeath), "a creature not named Ashdeath died")
        alice.casts(ashdeath)
        resolveAll()
        expect { ashdeath.zone shouldBe Zone.Battlefield; assertTrue(ashdeath.view.obj?.tapped == true, "enters tapped") }
    }
}
