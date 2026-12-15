package arcanum.engine.sets.m21

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The M21 fix step: a keyword another permanent grants, naming that permanent's choice, reads the choice where it was made (CR 607.2d,
 * 607.1a): an Aura's "enchanted creature has protection from the chosen color" protects from that colour everywhere protection counts. */
class M21FixesScenariosTest {
    private val blessing = Cards.invent("Hueward Blessing", "{W}{W}", "Enchantment — Aura", """
        Flash
        Enchant creature
        As this Aura enters, choose a color.
        Enchanted creature has protection from the chosen color.
    """)
    private val sentinel = Cards.invent("Hueward Sentinel", "{2}{W}", "Creature — Human Cleric", """
        As this creature enters, choose a color.
        Other creatures you control have protection from the chosen color.
    """, "2/2")
    private val mimic = Cards.invent("Hueward Mimic", "{1}{U}", "Creature — Shapeshifter", """
        As this creature enters, choose a color.
        This creature has protection from the chosen color.
    """, "2/2")
    private val brand = Cards.invent("Hueward Brand", "{1}{R}", "Enchantment — Aura", """
        Enchant creature
        As this Aura enters, choose a color.
        Enchanted creature has "{T}: This creature deals 1 damage to target creature of the chosen color."
    """)
    private val font = Cards.invent("Hueward Font", "{G}", "Enchantment — Aura", """
        Enchant creature
        As this Aura enters, choose a color.
        Enchanted creature has "{T}: Add one mana of the chosen color."
    """)
    private val goad = Cards.invent("Hueward Goad", "{R}", "Enchantment — Aura", """
        Enchant creature
        As this Aura enters, choose a color.
        Enchanted creature has "Whenever this creature attacks, target creature of the chosen color can't block this turn."
    """)
    private val sprite = Cards.invent("Tidewisp Sprite", "{U}", "Creature — Faerie", "", "1/1")
    private val shackle = Cards.invent("Emberbind Shackle", "{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't block.
    """)
    private val adept = Cards.invent("Graftmover Adept", "{G/U}{G/U}", "Creature — Elf Wizard", """
        {1}{U}: Attach target Aura attached to a permanent to another permanent with the same controller.
    """, "2/2")
    private val jolt = Cards.invent("Emberjolt", "{R}", "Instant", "Emberjolt deals 2 damage to target creature.")
    private val wash = Cards.invent("Cinderwash", "{1}{R}", "Sorcery", "Cinderwash deals 1 damage to each creature.")
    private val elk = Cards.invent("Pinefold Elk", "{1}{G}", "Creature — Elk", "", "2/2")
    private val stag = Cards.invent("Pinefold Stag", "{2}{G}", "Creature — Elk", "", "3/3")
    private val brute = Cards.invent("Ashlit Brute", "{1}{R}", "Creature — Ogre", "", "3/3")

    /** Bob's Hueward Blessing on his Elk, red chosen as it enters (CR 614.12). */
    private fun Scenario.blessElk(color: Color = Color.Red) {
        bob.hand(blessing)
        bob.castsWithoutCosts(blessing, target = elk)
        allPass()
        answer(Answer.ColorChoice(color))
        expect { blessing.zone shouldBe Zone.Battlefield }
    }

    // CR 701.3b, 702.16c, 607.2d: the Aura can't be moved onto a creature with protection from its colour, the colour the Blessing chose
    // (three players: only Bob's other permanents are offered)
    @Test
    fun anAuraCantBeMovedOntoACreatureWithGrantedProtectionFromItsColor() = scenario(players = 3) {
        alice.battlefield(adept, "Island", "Island")
        alice.battlefield(shackle)
        bob.battlefield(elk, stag, brute, Plain.bear)
        carol.battlefield(Plain.bear)
        attach(shackle, brute)
        blessElk()
        alice.activates(adept, ability = 0, target = shackle)
        allPass()
        assertEquals(setOf(card(stag), card(Plain.bear)), decision<Decision.ChooseObjects>().options.toSet())
    }

    // CR 702.16b: a red spell can't target the creature
    @Test
    fun aRedSpellCantTargetACreatureWithGrantedProtectionFromRed() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(jolt)
        bob.battlefield(elk, stag)
        blessElk()
        alice.casts(jolt)
        val options = decision<Decision.Targets>().options
        assertTrue(TargetRef.Object(card(stag)) in options, "The other creature is offered: $options")
        assertTrue(TargetRef.Object(card(elk)) !in options, "The protected creature isn't: $options")
    }

    // CR 702.16e: damage from a red source is prevented, also when it doesn't target (three players); another creature is dealt its damage
    @Test
    fun damageFromARedSourceIsPreventedByGrantedProtection() = scenario(players = 3) {
        alice.hand(wash)
        bob.battlefield(elk, stag)
        carol.battlefield(Plain.bear)
        blessElk()
        alice.castsWithoutCosts(wash)
        allPass()
        expect {
            card(elk).view.obj?.damage shouldBe 0
            card(stag).view.obj?.damage shouldBe 1
            card(Plain.bear).view.obj?.damage shouldBe 1
        }
    }

    // CR 702.16c, 704.5m: a red Aura already on the creature goes to its owner's graveyard once the Blessing chooses red
    @Test
    fun grantedProtectionPutsAnAuraOfTheChosenColorIntoTheGraveyard() = scenario(players = 3) {
        alice.battlefield(shackle)
        bob.battlefield(elk)
        attach(shackle, elk)
        blessElk()
        expect {
            shackle.zone shouldBe Zone.Graveyard
            blessing.zone shouldBe Zone.Battlefield
        }
    }

    // CR 607.2d: another colour chosen, the red Aura stays
    @Test
    fun grantedProtectionFromAnotherColorKeepsTheAura() = scenario {
        alice.battlefield(shackle)
        bob.battlefield(elk)
        attach(shackle, elk)
        blessElk(Color.Blue)
        expect { shackle.zone shouldBe Zone.Battlefield }
    }

    // CR 702.16f, 509.1b: the creature can't be blocked by red creatures
    @Test
    fun aRedCreatureCantBlockACreatureWithGrantedProtectionFromRed() = scenario {
        bob.battlefield(elk)
        alice.battlefield(brute)
        bob.library("Forest", "Forest")
        blessElk()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(elk, defender = "alice")
        allPass()
        assertFailsWith<Throwable> { alice.blocks(brute to elk) }
    }

    // CR 607.2d, 607.1a, 702.16b: a creature's "other creatures you control have protection from the chosen color" reads its own choice (red),
    // not the choice the protected creature made for its own protection (blue) (three players)
    @Test
    fun aGrantingCreaturesChoiceIsReadOverTheGrantedCreaturesOwn() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(jolt)
        bob.hand(mimic, sentinel)
        bob.castsWithoutCosts(mimic)
        allPass()
        answer(Answer.ColorChoice(Color.Blue))
        bob.castsWithoutCosts(sentinel)
        allPass()
        answer(Answer.ColorChoice(Color.Red))
        expect {
            sentinel.zone shouldBe Zone.Battlefield
        }
        alice.casts(jolt)
        val options = decision<Decision.Targets>().options
        assertTrue(TargetRef.Object(card(mimic)) !in options, "The protected creature isn't offered: $options")
        assertTrue(TargetRef.Object(card(sentinel)) in options, "The granting creature itself is: $options")
    }

    /** Alice's [aura] on her Elk, [color] chosen as it enters. */
    private fun Scenario.enchantAlicesElk(aura: String, color: Color) {
        alice.hand(aura)
        alice.castsWithoutCosts(aura, target = elk)
        allPass()
        answer(Answer.ColorChoice(color))
        expect { aura.zone shouldBe Zone.Battlefield }
    }

    // CR 607.1a, 607.2d, 601.2c: a granted activated ability's "target creature of the chosen color" is the Aura's colour, as it is announced
    // and as it resolves (three players)
    @Test
    fun aGrantedActivatedAbilityTargetsByTheGrantersChoice() = scenario(players = 3) {
        alice.battlefield(elk)
        bob.battlefield(brute, stag)
        carol.battlefield(Plain.bear)
        enchantAlicesElk(brand, Color.Red)
        alice.activates(elk)
        assertEquals(listOf(TargetRef.Object(card(brute))), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(brute))))
        allPass()
        expect { card(brute).view.obj?.damage shouldBe 1 }
    }

    // CR 607.1a, 607.2d, 605.3a: a granted mana ability adds mana of the Aura's colour
    @Test
    fun aGrantedManaAbilityAddsTheGrantersChosenColor() = scenario {
        alice.battlefield(elk)
        enchantAlicesElk(font, Color.Blue)
        alice.activates(elk)
        expect { alice.pool.map { it.color } shouldBe listOf(Color.Blue) }
    }

    // CR 607.1a, 607.2d, 603.3d: a granted triggered ability's target is a creature of the Aura's colour (three players)
    @Test
    fun aGrantedTriggeredAbilityTargetsByTheGrantersChoice() = scenario(players = 3) {
        alice.battlefield(elk)
        bob.battlefield(brute, stag)
        carol.battlefield(brute, Plain.bear)
        enchantAlicesElk(goad, Color.Red)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(elk, defender = "bob")
        assertEquals(setOf(TargetRef.Object(card(brute, 0)), TargetRef.Object(card(brute, 1))), decision<Decision.Targets>().options.toSet())
    }

    // CR 607.2d, 601.2g-h: the granted mana ability pays a cost with the Aura's colour
    @Test
    fun aGrantedManaAbilityPaysASpellOfTheGrantersChosenColor() = scenario {
        alice.battlefield(elk)
        alice.hand(sprite)
        enchantAlicesElk(font, Color.Blue)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(sprite, paying = listOf("$elk:U"))
        resolveAll()
        expect { sprite.zone shouldBe Zone.Battlefield }
    }
}
