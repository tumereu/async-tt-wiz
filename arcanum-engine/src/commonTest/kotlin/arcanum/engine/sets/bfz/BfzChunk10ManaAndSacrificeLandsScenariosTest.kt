package arcanum.engine.sets.bfz

import arcanum.api.Color
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.OgwPlain
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/*
 * BFZ chunk 10: mana that only some spells may be cast with, and permanents that tap for colorless mana and are sacrificed for something else.
 */
class BfzChunk10ManaAndSacrificeLandsScenariosTest {
    private val camp = Cards.invent("Kinhaven Camp", null, "Land", """
        {T}: Add {C}.
        {T}: Add one mana of any color. Spend this mana only to cast an Ally spell.
        {1}, {T}, Sacrifice this land: Return target Ally you control to its owner's hand.
    """)
    private val adept = Cards.invent("Wildcaller Adept", "{1}{G}", "Creature — Elf Shaman Ally", """
        Haste
        {T}: Add one mana of any color. Spend this mana only to cast a creature spell.
    """, "1/1")
    private val falls = Cards.invent("Withered Falls", null, "Land", """
        {T}: Add {C}.
        {5}{U}, {T}, Sacrifice this land: Draw two cards.
    """)
    private val mire = Cards.invent("Withered Mire", null, "Land", """
        {T}: Add {C}.
        {4}{B}, {T}, Sacrifice this land: Target opponent sacrifices a creature of their choice.
    """)
    private val chasm = Cards.invent("Withered Chasm", null, "Land", """
        {T}: Add {C}.
        {4}{R}, {T}, Sacrifice this land: It deals 2 damage to any target.
    """)
    private val prairie = Cards.invent("Withered Prairie", null, "Land", """
        {T}: Add {C}.
        {3}{W}, {T}, Sacrifice this land: You gain 2 life for each creature you control.
    """)
    private val grove = Cards.invent("Withered Grove", null, "Land", """
        {T}: Add {C}.
        {3}{G}, {T}, Sacrifice this land: Search your library for up to two basic land cards, put them onto the battlefield tapped, then shuffle.
    """)
    private val repository = Cards.invent("Lithic Repository", "{4}", "Artifact", """
        {T}: Add {C}{C}.
        {2}, {T}, Sacrifice this artifact: Draw two cards.
    """)
    private val refuge = Cards.invent("Refuge of the Hollow Dragon", null, "Land", """
        {T}: Add {C}.
        Whenever you cast a colorless spell with mana value 7 or greater, you may sacrifice this land. If you do, search your library for a colorless creature card, reveal it, put it into your hand, then shuffle.
    """)
    private val altar = Cards.invent("Altar of the Lost Titans", null, "Land", """
        {T}: Add {C}.
        {T}: Add {C}{C}. Spend this mana only to cast colorless spells. Activate only if you control seven or more lands.
    """)
    private val pool = Cards.invent("Hatchery Pool", null, "Land", """
        {T}: Add {C}.
        {6}, {T}, Sacrifice this land: Create three 1/1 colorless Eldrazi Scion creature tokens. They have "Sacrifice this token: Add {C}."
    """)

    private val scout = Cards.invent("Bfz Tenth Scout", "{W}", "Creature — Human Scout Ally", "", "1/1")
    private val diver = Cards.invent("Bfz Tenth Diver", "{U}", "Creature — Merfolk Ally", "", "1/1")
    private val warded = Cards.invent("Bfz Tenth Warded Cat", "{1}{W}", "Creature — Cat", "Protection from red", "2/2")
    private val colossus = Cards.invent("Bfz Tenth Colossus", "{7}", "Creature — Eldrazi", "", "7/7")
    private val lesser = Cards.invent("Bfz Tenth Lesser Colossus", "{6}", "Creature — Eldrazi", "", "6/6")
    private val leviathan = Cards.invent("Bfz Tenth Leviathan", "{6}{U}", "Creature — Leviathan", "", "7/7")
    private val husk = Cards.invent("Bfz Tenth Husk", "{6}{U}", "Creature — Eldrazi Drone", "Devoid (This card has no color.)", "6/6")
    private val swarm = Cards.invent("Bfz Tenth Swarm", "{X}", "Creature — Eldrazi", "This creature enters with X +1/+1 counters on it.", "0/0")
    private val drone = Cards.invent("Bfz Tenth Drone", "{2}{U}", "Creature — Eldrazi Drone", "Devoid (This card has no color.)", "2/3")
    private val squid = Cards.invent("Bfz Tenth Squid", "{2}{U}", "Creature — Squid", "", "2/3")
    private val prism = Cards.invent("Bfz Tenth Prism", "{1}", "Artifact", "{2}: You gain 1 life.")

    private fun islands(count: Int): Array<String> = Array(count) { "Island" }

    /** The names of the cards an open choice of objects offers. */
    private fun Scenario.offered(): Set<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet()

    // ---- Mana for some spells only

    // CR 106.1b, 106.6: any of the five colours
    @Test
    fun theRestrictedManaIsOfAnyColor() {
        for (color in listOf(Color.White, Color.Blue, Color.Black, Color.Red, Color.Green)) {
            scenario {
                alice.battlefield(camp)
                alice.activates(camp, ability = 1, color = color)
                expect { alice.pool.map { it.color } shouldBe listOf<Color?>(color) }
            }
            scenario {
                alice.battlefield(adept)
                alice.activates(adept, color = color)
                expect { alice.pool.map { it.color } shouldBe listOf<Color?>(color) }
            }
        }
    }

    // CR 106.6, 205.3m: Ally spells of any colour, no other creature or spell
    @Test
    fun theCampsColoredManaCastsOnlyAllies() = scenario {
        alice.battlefield(camp)
        alice.hand(scout, diver, Plain.elf, Plain.heal, Plain.study)
        assertEquals(setOf<String?>(scout, diver), castable().toSet())
        alice.casts(diver)
        resolveAll()
        expect {
            diver.zone shouldBe Zone.Battlefield
            camp.tapped shouldBe true
        }
    }

    // CR 115.1c: Allies you control only, whoever owns them; CR 400.3: to its owner's hand
    @Test
    fun theCampReturnsAnAllyYouControlToItsOwner() = scenario(players = 3) {
        alice.battlefield(camp, "Plains", scout, Plain.bear)
        bob.battlefield(diver)
        carol.battlefield(adept)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(diver), duration = Duration.Indefinitely)
        alice.activates(camp, ability = 2)
        assertEquals(setOf(target(scout), target(diver)), decision<Decision.Targets>().options.toSet())
        targets(diver)
        payIfAsked()
        expect { alice.graveyard has camp }
        resolveAll()
        expect {
            bob.hand has diver
            alice.battlefield has scout
        }
    }

    // CR 702.10c: it taps for mana the turn it comes; CR 106.6: creature spells of any colour only
    @Test
    fun theAdeptCastsACreatureTheTurnItComes() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(adept, Plain.pinger, Plain.elf, Plain.shock, Plain.heal)
        alice.casts(adept)
        resolveAll()
        assertEquals(setOf<String?>(Plain.pinger, Plain.elf), castable().toSet())
        alice.casts(Plain.pinger)
        resolveAll()
        expect {
            Plain.pinger.zone shouldBe Zone.Battlefield
            adept.tapped shouldBe true
        }
    }

    // CR 602.5, 106.6: with seven lands, tapped ones and itself included, two mana for a colorless spell; a devoid one is colorless (CR 702.114a)
    @Test
    fun theAltarsTwoManaCastsColorlessSpells() = scenario {
        alice.battlefield(altar, "Island")
        alice.battlefield(*Array(5) { "Plains" }, tapped = true)
        alice.hand(squid, drone)
        assertEquals(listOf<String?>(drone), castable())
        alice.casts(drone)
        resolveAll()
        expect {
            drone.zone shouldBe Zone.Battlefield
            altar.tapped shouldBe true
            "Island".tapped shouldBe true
        }
    }

    // CR 106.6: an artifact's ability isn't a colorless spell, so only the first ability's one mana could pay
    @Test
    fun theAltarsTwoManaPaysNoAbility() = scenario {
        alice.battlefield(altar, prism)
        alice.battlefield(*islands(6), tapped = true)
        alice.activates(prism)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 602.5: seven lands its controller controls
    @Test
    fun theAltarNeedsSevenLands() {
        scenario {
            alice.battlefield(altar, *islands(6))
            alice.activates(altar, ability = 1)
            expect { alice.pool.map { it.color } shouldBe listOf<Color?>(null, null) }
        }
        scenario {
            alice.battlefield(altar, *islands(5))
            bob.battlefield(*islands(3))
            assertFails { alice.activates(altar, ability = 1) }
        }
    }

    // ---- Tapped for mana or sacrificed

    // CR 602.2b, 118.3: its own mana can't pay its other ability, which taps it too
    @Test
    fun aLandCantPayForItsOwnSacrifice() {
        scenario {
            alice.battlefield(falls, *islands(5))
            alice.activates(falls, ability = 1)
            assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
        }
        scenario {
            alice.battlefield(falls, *islands(6))
            alice.activates(falls)
            assertFails { alice.activates(falls, ability = 1) }
        }
    }

    // CR 602.2b: sacrificed as the ability is activated; the ability resolves without it (CR 113.7a)
    @Test
    fun theFallsDrawTwoCards() = scenario {
        alice.battlefield(falls, *islands(6))
        alice.library(Plain.bear, Plain.ogre, Plain.elf)
        alice.activates(falls, ability = 1)
        expect {
            alice.graveyard has falls
            alice.hand.isEmpty()
        }
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(Plain.bear, Plain.ogre)
            alice.library.names shouldBe listOf<String?>(Plain.elf)
        }
    }

    // CR 118.3: the Repository's two mana can't pay the {2} of its own sacrifice; one more land isn't enough, two are
    @Test
    fun theRepositoryGivesManaOrCards() {
        scenario {
            alice.battlefield(repository)
            alice.hand(Plain.idol, Plain.turtle)
            assertEquals(listOf<String?>(Plain.idol), castable())
            alice.casts(Plain.idol)
            resolveAll()
            assertFails { alice.activates(repository, ability = 1) }
        }
        scenario {
            alice.battlefield(repository, "Island")
            alice.activates(repository, ability = 1)
            assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
        }
        scenario {
            alice.battlefield(repository, *islands(2))
            alice.library(Plain.bear, Plain.ogre, Plain.elf)
            alice.activates(repository, ability = 1)
            resolveAll()
            expect {
                alice.graveyard has repository
                alice.hand.size shouldBe 2
            }
        }
    }

    // CR 115.1c, 701.21a: an opponent only, who chooses among their own creatures; the other opponent loses nothing
    @Test
    fun theMireMakesTheTargetedOpponentChoose() = scenario(players = 3) {
        alice.battlefield(mire, Plain.elf, *Array(5) { "Swamp" })
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.bear, Plain.giant, Plain.idol)
        alice.activates(mire, ability = 1)
        assertEquals(setOf(target("bob"), target("carol")), decision<Decision.Targets>().options.toSet())
        targets("carol")
        payIfAsked()
        resolveAll()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        assertEquals(setOf<String?>(Plain.bear, Plain.giant), offered())
        carol.chooses(Plain.bear)
        resolveAll()
        expect {
            alice.graveyard has mire
            carol.graveyard.names shouldBe listOf<String?>(Plain.bear)
            carol.battlefield has Plain.giant
            bob.battlefield has Plain.ogre
            alice.battlefield has Plain.elf
        }
    }

    // CR 115.4, 105.2c, 702.16b: the source is the land, which is colorless whatever its cost, so protection from red doesn't stop it
    @Test
    fun theChasmDealsColorlessDamage() {
        scenario {
            alice.battlefield(chasm, *Array(5) { "Mountain" })
            bob.battlefield(warded)
            alice.activates(chasm, ability = 1, target = warded)
            resolveAll()
            expect {
                alice.graveyard has chasm
                bob.graveyard has warded
            }
        }
        scenario {
            alice.battlefield(chasm, *Array(5) { "Mountain" })
            alice.activates(chasm, ability = 1, target = "bob")
            resolveAll()
            expect { bob.life shouldBe 18 }
        }
    }

    // CR 608.2h: your creatures are counted as the ability resolves, not as it is activated; opponents' don't count
    @Test
    fun thePrairieCountsYourCreaturesAsItResolves() = scenario(players = 3) {
        alice.battlefield(prairie, Plain.bear, Plain.giant, Plain.elf, *Array(4) { "Plains" })
        bob.battlefield(Plain.ogre, "Mountain")
        bob.hand(Plain.shock)
        carol.battlefield(Plain.golem)
        alice.activates(prairie, ability = 1)
        alice.passes()
        bob.casts(Plain.shock, target = Plain.elf)
        resolveAll()
        expect {
            alice.graveyard has Plain.elf
            alice.life shouldBe 24
        }
    }

    // CR 701.23a, 701.23b: basic land cards only, up to two; they enter tapped
    @Test
    fun theGroveFindsTwoTappedBasics() = scenario {
        alice.battlefield(grove, *Array(4) { "Forest" })
        alice.library(Plain.bear, "Island", falls, "Plains", "Swamp")
        alice.activates(grove, ability = 1)
        resolveAll()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(0, asked.min)
        assertEquals(2, asked.max)
        assertEquals(setOf<String?>("Island", "Plains", "Swamp"), offered())
        alice.chooses("Island", "Swamp")
        resolveAll()
        expect {
            "Island".zone shouldBe Zone.Battlefield
            "Island".tapped shouldBe true
            "Swamp".zone shouldBe Zone.Battlefield
            "Swamp".tapped shouldBe true
            alice.library.names.toSet() shouldBe setOf<String?>(Plain.bear, falls, "Plains")
            alice.graveyard has grove
        }
    }

    // CR 111.4, 302.6: the three Scions need no tapping, so each gives its mana at once
    @Test
    fun thePoolsScionsPayForASpell() = scenario {
        alice.battlefield(pool, *islands(6))
        alice.hand(Plain.golem, squid)
        alice.activates(pool, ability = 1)
        resolveAll()
        assertEquals(3, tokens(OgwPlain.SCION).size)
        expect {
            alice.graveyard has pool
            OgwPlain.SCION.power shouldBe 1
            OgwPlain.SCION.toughness shouldBe 1
            OgwPlain.SCION.colors shouldBe emptyList()
        }
        assertEquals(listOf<String?>(Plain.golem), castable())
        alice.casts(Plain.golem)
        resolveAll()
        assertEquals(0, tokens(OgwPlain.SCION).size)
        expect { Plain.golem.zone shouldBe Zone.Battlefield }
    }

    // ---- Whenever you cast a colorless spell with mana value 7 or greater

    // CR 601.2i, 603.3b: the trigger resolves before the spell; the land that paid for it can still be sacrificed (CR 118.12). CR 702.114a: a card
    // with devoid is colorless in the library too
    @Test
    fun theRefugeFindsAColorlessCreatureCard() = scenario {
        alice.battlefield(refuge, *islands(6))
        alice.hand(colossus)
        alice.library(Plain.bear, Plain.idol, Plain.golem, husk, "Plains")
        alice.casts(colossus)
        expect {
            refuge.tapped shouldBe true
            stack.size shouldBe 2
        }
        resolveAll()
        may(true)
        assertEquals(setOf<String?>(Plain.golem, husk), offered())
        alice.chooses(husk)
        expect {
            alice.graveyard has refuge
            alice.hand.names shouldBe listOf<String?>(husk)
            stack.names shouldBe listOf<String?>(colossus)
        }
        resolveAll()
        expect { colossus.zone shouldBe Zone.Battlefield }
    }

    // CR 118.12: not sacrificed, nothing is searched or shuffled
    @Test
    fun theRefugeMayBeKept() = scenario {
        alice.battlefield(refuge, *islands(6))
        alice.hand(colossus)
        alice.library(Plain.golem, "Plains", husk)
        alice.casts(colossus)
        playOut(may = false)
        expect {
            alice.battlefield has refuge
            alice.battlefield has colossus
            alice.library.names shouldBe listOf<String?>(Plain.golem, "Plains", husk)
        }
    }

    // CR 105.2c, 202.3: a blue spell with mana value 7 and a colorless one with 6 don't trigger it, a devoid one with 7 does
    @Test
    fun theRefugeSeesOnlyBigColorlessSpells() {
        for ((spell, triggers) in listOf(leviathan to false, lesser to false, husk to true)) scenario {
            alice.battlefield(refuge, *islands(7))
            alice.hand(spell)
            alice.casts(spell)
            assertEquals(if (triggers) 2 else 1, state.stack.size, spell)
        }
    }

    // CR 202.3e: X counts as the number chosen while the spell is on the Stack
    @Test
    fun theRefugeCountsX() {
        for ((x, triggers) in listOf(6 to false, 7 to true)) scenario {
            alice.battlefield(refuge, *islands(7))
            alice.hand(swarm)
            alice.casts(swarm, x = x)
            assertEquals(if (triggers) 2 else 1, state.stack.size, "X = $x")
        }
    }

    // CR 109.5: "you" is the land's controller
    @Test
    fun anOpponentsSpellDoesntTriggerTheRefuge() = scenario {
        alice.battlefield(refuge)
        bob.battlefield(*islands(7))
        bob.hand(colossus)
        turn(number = 2, active = bob)
        bob.casts(colossus)
        expect { stack.names shouldBe listOf<String?>(colossus) }
    }
}
