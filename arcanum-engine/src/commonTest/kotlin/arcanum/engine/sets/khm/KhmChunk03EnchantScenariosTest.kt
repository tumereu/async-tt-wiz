package arcanum.engine.sets.khm

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/**
 * KHM chunk 03: Auras. The ones that give the engine something its tests haven't played: an Aura's "it deals damage" naming the enchanted
 * creature, the Rune cycle's second paragraph (granting an Equipment the bonus), a granted upkeep trigger with an "unless you sacrifice"
 * choice, control for as long as the Aura stays, a leaves trigger of the enchanted creature, an Aura returned from the graveyard, a type
 * added by an Aura, and an extra mana trigger.
 */
class KhmChunk03EnchantScenariosTest {
    private val pen = Cards.invent("Khm03 Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val bear = Cards.invent("Khm03 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val giant = Cards.invent("Khm03 Plain Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val blade = Cards.invent("Khm03 Plain Blade", "{1}", "Artifact — Equipment", "Equip {1}")
    private val bolt = Cards.invent("Khm03 Plain Jolt", "{0}", "Instant", "Khm03 Plain Jolt deals 9 damage to target creature.")
    private val bell = Cards.invent("Khm03 Plain Bell", "{1}", "Artifact", "")

    private val bind = Cards.invent("Bind the Beast", "{U}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, tap enchanted creature. It deals damage to you equal to its power.
        Enchanted creature doesn't untap during its controller's untap step.
    """)
    private val rune = Cards.invent("Rune of Claws", "{1}{G}", "Enchantment — Aura Rune", """
        Enchant permanent
        When this Aura enters, draw a card.
        As long as enchanted permanent is a creature, it gets +1/+1 and has trample.
        As long as enchanted permanent is an Equipment, it has "Equipped creature gets +1/+1 and has trample."
    """)
    private val witherbrand = Cards.invent("Witherbrand", "{1}{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has base power 0 and has "At the beginning of your upkeep, you lose 1 life unless you sacrifice this creature."
    """)
    private val grasp = Cards.invent("Ogre's Grasp", "{2}{U}{U}", "Enchantment — Aura", """
        Enchant Giant you control
        When this Aura enters, gain control of target nonland permanent for as long as this Aura remains on the battlefield.
    """)
    private val valor = Cards.invent("Valor of the Brave", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
        When enchanted creature leaves the battlefield, create a 1/1 white Spirit creature token with flying.
    """)
    private val steel = Cards.invent("Spectral Silver", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2.
        {1}{W}, Exile this card from your graveyard: Return another target Aura or Equipment card from your graveyard to your hand.
    """)
    private val mantle = Cards.invent("Spinner's Mantle", "{1}{G}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2, has reach, and is every creature type.
    """)
    private val soil = Cards.invent("Frostbitten Soil", "{2}{G}", "Snow Enchantment — Aura", """
        Enchant land
        Enchanted land is snow.
        Whenever enchanted land is tapped for mana, its controller adds an additional one mana of any color.
    """)

    // CR 608.2c, 120.3: the enchanted creature (bob's 3/3) is tapped and deals 3 damage to its caster; the damage isn't Alice's own creature's
    @Test
    fun bindTheBeastTapsAndTheCreatureHurtsTheCaster() = scenario {
        alice.battlefield("Island")
        bob.battlefield(pen)
        alice.hand(bind)
        alice.casts(bind, target = pen)
        playOut()
        expect {
            pen.tapped shouldBe true
            alice.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // CR 302.6, 502.3: it stays tapped through its controller's untap step
    @Test
    fun bindTheBeastKeepsItTapped() = scenario {
        alice.battlefield("Island")
        bob.battlefield(pen)
        alice.hand(bind)
        players.forEach { it.library("Island", "Island", "Island") }
        alice.casts(bind, target = pen)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { pen.tapped shouldBe true }
    }

    // CR 613.4c, 613.1f: the Rune's first paragraph on a creature, and its cantrip
    @Test
    fun runeGivesACreatureTheBonusAndDraws() = scenario {
        alice.battlefield("Forest", "Forest", bear)
        alice.hand(rune)
        alice.library("Island")
        alice.casts(rune, target = bear)
        playOut()
        expect {
            bear.power shouldBe 3
            bear hasKeyword Keyword.Trample.kind
            alice.hand has "Island"
        }
    }

    // CR 613.1f, 301.5: on an Equipment the Rune gives the Equipment "Equipped creature gets +1/+1 and has trample": the creature it equips
    @Test
    fun runeOnAnEquipmentGivesTheEquippedCreatureTheBonus() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", bear, blade)
        alice.hand(rune)
        alice.library("Island")
        alice.casts(rune, target = blade)
        playOut()
        expect { bear.power shouldBe 2 }
        alice.activates(blade, target = bear)
        playOut()
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 3
            bear hasKeyword Keyword.Trample.kind
        }
    }

    // CR 613.4b: base power 0 (toughness stays); CR 113.10, 503.1a: the granted trigger is the creature's, at its controller's upkeep
    @Test
    fun withercrownLosesLifeUnlessItsControllerSacrificesTheCreature() = scenario {
        alice.battlefield(witherbrand)
        bob.battlefield(pen)
        attach(witherbrand, pen)
        players.forEach { it.library("Island", "Island") }
        expect {
            pen.power shouldBe 0
            pen.toughness shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        while (state.stack.isNotEmpty() && pending == null) allPass()
        answer(Answer.YesNo(false))
        playOut(may = false)
        expect {
            bob.life shouldBe 19
            alice.life shouldBe 20
            pen.zone shouldBe Zone.Battlefield
        }
    }

    // CR 118.12, 701.17a: sacrificing the creature instead pays; no life is lost
    @Test
    fun withercrownSacrificeAvoidsTheLifeLoss() = scenario {
        alice.battlefield(witherbrand)
        bob.battlefield(pen)
        attach(witherbrand, pen)
        players.forEach { it.library("Island", "Island") }
        advanceTo(TurnStep.Upkeep, turn = 2)
        playOut(may = true)
        expect {
            bob.life shouldBe 20
            pen.zone shouldBe Zone.Graveyard
            witherbrand.zone shouldBe Zone.Graveyard
        }
    }

    // CR 611.2b, 613.1b: control of Bob's artifact lasts while the Aura is on the battlefield; with three players Carol's stays hers
    @Test
    fun ogresGraspTakesControlWhileTheAuraStays() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", giant)
        bob.battlefield(bell)
        carol.battlefield(bear)
        alice.hand(grasp)
        alice.casts(grasp, target = giant)
        playOut(bell)
        expect {
            bell.controller shouldBe alice.id
            bear.controller shouldBe carol.id
        }
    }

    // CR 611.2b, 303.4: the Aura leaves (its Giant dies): control returns to Bob
    @Test
    fun ogresGraspControlEndsWhenTheGiantDies() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", giant)
        bob.battlefield(bell)
        alice.hand(grasp, bolt)
        alice.casts(grasp, target = giant)
        playOut(bell)
        expect { bell.controller shouldBe alice.id }
        alice.casts(bolt, target = giant)
        playOut()
        expect {
            giant.zone shouldBe Zone.Graveyard
            grasp.zone shouldBe Zone.Graveyard
            bell.controller shouldBe bob.id
        }
    }

    // CR 603.6c, 603.10a: the creature dies: its enchanting Aura's controller (Alice) gets the Spirit, and the bonus is gone
    @Test
    fun valorOfTheBraveMakesASpiritWhenTheCreatureLeaves() = scenario {
        alice.battlefield("Plains", valor, bear)
        bob.hand(bolt)
        attach(valor, bear)
        expect { bear.power shouldBe 3 }
        turn(priority = bob)
        bob.casts(bolt, target = bear)
        playOut()
        expect {
            bear.zone shouldBe Zone.Graveyard
            valor.zone shouldBe Zone.Graveyard
            "Spirit Token".controller shouldBe alice.id
        }
    }

    // CR 602.2, 113.6m: from the graveyard it returns another Aura (not itself) to its owner's hand
    @Test
    fun spectralSilverReturnsAnAuraFromTheGraveyard() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.graveyard(steel, valor)
        alice.activates(steel, target = valor)
        playOut()
        expect {
            alice.hand has valor
            steel.zone shouldBe Zone.Exile
        }
    }

    // CR 205.3, 702.73a, 613.1d: every creature type is added to the Bear's own
    @Test
    fun spinnersMantleMakesItEveryCreatureTypeWithReach() = scenario {
        alice.battlefield("Forest", "Forest", bear)
        alice.hand(mantle)
        alice.casts(mantle, target = bear)
        playOut()
        expect {
            bear.power shouldBe 4
            bear hasKeyword Keyword.Reach.kind
            check(bear.view.characteristics!!.hasSubtype(Subtype("Elf")) && bear.view.characteristics!!.hasSubtype(Subtype("Bear"))) { "not every type" }
        }
    }

    // CR 205.4a, 106.12, 605.1b: the snow land makes one more mana of any color for its controller; the trigger is a mana ability
    @Test
    fun frostbittenSoilMakesTheLandSnowAndAddsMana() = scenario {
        alice.battlefield("Forest", soil)
        attach(soil, "Forest")
        expect { check(arcanum.api.Supertype.Snow in "Forest".view.characteristics!!.supertypes) { "not snow" } }
        alice.activates("Forest")
        answer(Answer.ColorChoice(arcanum.api.Color.Blue))
        expect { alice.pool.map { it.color } shouldBe listOf(arcanum.api.Color.Green, arcanum.api.Color.Blue) }
    }
}
