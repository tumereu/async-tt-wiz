package arcanum.engine.sets.ori

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Value
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** ORI sweep: siblings of the faults the set's cards showed, played with invented cards before a card shows them. */
class OriSweepScenariosTest {
    private val nix = Cards.invent("Ori Sweep Nix", "{0}", "Instant", "Counter target spell.")
    private val bear = Cards.invent("Ori Sweep Bear", "{0}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Ori Sweep Ox", "{0}", "Creature — Ox", "", "3/3")

    // ---- A spell copied once it has left the Stack is copied as it last was there (CR 608.2h, 707.10)

    private val mirrorHall = Cards.invent("Ori Sweep Mirror Hall", "{2}{U}", "Enchantment",
        "Whenever you cast an instant or sorcery spell, copy that spell. You may choose new targets for the copy.")
    private val kiln = Cards.invent("Ori Sweep Kiln", "{2}{U}", "Enchantment",
        "Whenever you cast a creature spell, copy that spell. (The copy becomes a token.)")
    private val weave = Cards.invent("Ori Sweep Weave", "{2}{U}", "Enchantment",
        "Whenever you cast an enchantment spell, copy it. You may choose new targets for the copy. (A copy of a permanent spell becomes a token.)")

    /** Alice casts [spell] and Bob counters it in response to the trigger copying it. */
    private fun Scenario.countered(spell: String, vararg picks: String, may: Boolean = true) {
        alice.passes()
        bob.casts(nix, target = spell)
        playOut(*picks, may = may)
        expect { alice.graveyard has spell }
    }

    // CR 707.10, 107.3: X is copied
    @Test
    fun theCopyOfACounteredSpellHasItsX() = scenario(players = 3) {
        val blaze = Cards.invent("Ori Sweep Blaze", "{X}{R}", "Sorcery", "Ori Sweep Blaze deals X damage to target player.")
        alice.battlefield(mirrorHall, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(blaze)
        bob.hand(nix)
        alice.casts(blaze, target = "bob", x = 3)
        countered(blaze, "carol")
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 17) }
    }

    // CR 707.10, 702.33: and so is the kicker paid
    @Test
    fun theCopyOfACounteredKickedSpellIsKicked() = scenario {
        val spark = Cards.invent("Ori Sweep Spark", "{R}", "Instant",
            "Kicker {1}\nOri Sweep Spark deals 2 damage to target player. If this spell was kicked, it deals 4 damage instead.")
        alice.battlefield(mirrorHall, "Mountain", "Mountain")
        alice.hand(spark)
        bob.hand(nix)
        alice.casts(spark, target = "bob", kicked = 1)
        countered(spark, may = false)
        expect { bob.life shouldBe 16 }
    }

    // CR 707.10, 700.2g: and the modes chosen
    @Test
    fun theCopyOfACounteredModalSpellHasItsMode() = scenario {
        val charm = Cards.invent("Ori Sweep Charm", "{0}", "Instant", "Choose one —\n• You gain 1 life.\n• You gain 7 life.")
        alice.battlefield(mirrorHall)
        alice.hand(charm)
        bob.hand(nix)
        alice.casts(charm, modes = listOf(1))
        countered(charm)
        expect { alice.life shouldBe 27 }
    }

    // CR 707.10f, 111.13, 107.3m: a copy of a creature spell, the token entering with the counters its X gives
    @Test
    fun theCopyOfACounteredCreatureSpellHasItsX() = scenario {
        val hydra = Cards.invent("Ori Sweep Hydra", "{X}{G}", "Creature — Hydra", "This creature enters with X +1/+1 counters on it.", "0/1")
        alice.battlefield(kiln, "Forest", "Forest", "Forest")
        alice.hand(hydra)
        bob.hand(nix)
        alice.casts(hydra, x = 2)
        countered(hydra)
        expect {
            alice.battlefield has hydra
            hydra.power shouldBe 2
            hydra.toughness shouldBe 3
        }
    }

    // CR 303.4a, 707.10c, f: an Aura spell's target may be another for the copy, the spell countered or not
    @Test
    fun theCopyOfACounteredAuraSpellMayGetANewTarget() = scenario {
        val mantle = Cards.invent("Ori Sweep Mantle", "{0}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
        alice.battlefield(weave, bear, ox)
        alice.hand(mantle)
        bob.hand(nix)
        alice.casts(mantle, target = bear)
        countered(mantle, ox)
        expect {
            alice.battlefield has mantle
            bear.power shouldBe 2
            ox.power shouldBe 4
        }
    }

    // CR 101.2, 608.2h, 707.10: "can't be copied" given by another permanent holds for the spell as it last was on the Stack too
    @Test
    fun aSpellAnotherPermanentKeepsFromBeingCopiedIsNotCopiedOnceCountered() = scenario {
        val seal = Cards.define("Ori Sweep Seal", CardDefinition(Layout.Normal, listOf(FaceDefinition("Ori Sweep Seal", ManaCost.parse("{2}"),
            types = listOf(CardType.Artifact), abilities = listOf(Ability.Static(listOf(Mechanic.CantBeCopied),
                affects = Affected.Objects(Objects.Each(ObjectFilter.Category(arcanum.api.ObjectCategory.Spell)))))))))
        val balm = Cards.invent("Ori Sweep Balm", "{0}", "Instant", "You gain 3 life.")
        alice.battlefield(mirrorHall, seal)
        alice.hand(balm, balm)
        bob.hand(nix)
        alice.casts(balm)
        resolveAll()
        expect { alice.life shouldBe 23 }
        alice.casts(balm)
        countered(balm)
        expect { alice.life shouldBe 23 }
    }

    // ---- What keeps a card from entering or sends it elsewhere does so whatever puts it onto the battlefield (CR 614.6, 614.12, 614.17d, 701.7b)

    private val veil = Cards.invent("Ori Sweep Veil", "{0}", "Instant", "Until end of turn, if a creature would enter and it wasn't cast, exile it instead.")

    private fun Scenario.veiled() {
        alice.hand(veil)
        alice.casts(veil)
        resolveAll()
    }

    // CR 701.47a, 111.1: no Army to put the counters on
    @Test
    fun amassWithoutATokenDoesNothing() = scenario {
        val muster = Cards.invent("Ori Sweep Muster", "{0}", "Sorcery", "Amass Zombies 2.\nYou gain 1 life.")
        alice.hand(muster)
        veiled()
        alice.casts(muster)
        playOut()
        expect {
            alice.battlefield.size shouldBe 0
            alice.life shouldBe 21
        }
    }

    // CR 702.92a, 608.2c: the Germ never enters; the Equipment stays unattached
    @Test
    fun livingWeaponWithoutItsGermStaysUnattached() = scenario {
        val flail = Cards.invent("Ori Sweep Flail", "{0}", "Artifact — Equipment", "Living weapon\nEquipped creature gets +1/+1.\nEquip {3}")
        alice.battlefield(bear)
        alice.hand(flail)
        veiled()
        alice.casts(flail)
        playOut()
        expect {
            alice.battlefield.names.toSet() shouldBe setOf(bear, flail)
            bear.power shouldBe 2
        }
    }

    // CR 608.2c, 603.7: what follows about the tokens finds none, for each player, and nothing is left to sacrifice
    @Test
    fun whatFollowsAboutTokensThatNeverEnteredFindsNone() = scenario(players = 3) {
        val fair = Cards.invent("Ori Sweep Fair", "{0}", "Sorcery",
            "Create a 2/2 red Goblin creature token. It gains haste until end of turn. Sacrifice it at the beginning of the next end step.")
        val gathering = Cards.invent("Ori Sweep Gathering", "{0}", "Sorcery", "Each player creates a 1/1 white Soldier creature token.")
        alice.battlefield(bear)
        alice.hand(fair, gathering)
        veiled()
        alice.casts(fair)
        playOut()
        alice.casts(gathering)
        playOut()
        advanceTo(arcanum.api.TurnStep.End)
        playOut()
        expect {
            alice.battlefield.names shouldBe listOf(bear)
            bob.battlefield.size shouldBe 0
            carol.battlefield.size shouldBe 0
        }
    }

    // CR 701.40a, 614.12: a manifested land card would enter as a creature that wasn't cast
    @Test
    fun aManifestedCardIsExiled() = scenario {
        val shroud = Cards.invent("Ori Sweep Shroud", "{0}", "Sorcery", "Manifest the top card of your library.")
        alice.library("Forest", "Island")
        alice.hand(shroud)
        veiled()
        alice.casts(shroud)
        playOut()
        expect {
            alice.exile has "Forest"
            alice.battlefield.size shouldBe 0
        }
    }

    // CR 614.12, 305.1: a land played wasn't cast; it would enter as a creature
    @Test
    fun aLandThatWouldEnterAsACreatureIsExiled() = scenario {
        val awakening = Cards.define("Ori Sweep Awakening", CardDefinition(Layout.Normal, listOf(FaceDefinition("Ori Sweep Awakening", ManaCost.parse("{2}"),
            types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.SetTypes(add = listOf(CardType.Creature)),
                Mechanic.SetPowerToughness(Value.Fixed(1), Value.Fixed(1))), affects = Affected.Objects(Objects.Each(ObjectFilter.Type(CardType.Land)))))))))
        alice.battlefield(awakening)
        alice.hand("Forest")
        veiled()
        alice.plays("Forest")
        expect { alice.exile has "Forest" }
    }

    // CR 616.1c, f, 707.5: an artifact put onto the battlefield as a copy of a creature would enter as a creature; it's exiled only then
    @Test
    fun anArtifactEnteringAsACopyOfACreatureIsExiled() = scenario {
        val doll = Cards.invent("Ori Sweep Doll", "{4}", "Artifact", "You may have this artifact enter as a copy of any creature on the battlefield.")
        val rebuild = Cards.invent("Ori Sweep Rebuild", "{0}", "Sorcery", "Return target artifact card from your graveyard to the battlefield.")
        alice.battlefield(bear)
        alice.graveyard(doll)
        alice.hand(rebuild)
        veiled()
        alice.casts(rebuild, target = doll)
        playOut(bear)
        expect {
            alice.exile has doll
            alice.battlefield.names shouldBe listOf(bear)
        }
    }

    // CR 614.1c, 614.6, 616.1f: what it would have entered the battlefield with, it isn't given in exile, whichever effect is applied first
    @Test
    fun aCreatureExiledInsteadOfEnteringHasNoCounters() = scenario {
        val sapling = Cards.invent("Ori Sweep Sapling", "{0}", "Creature — Plant", "This creature enters tapped with two +1/+1 counters on it.", "0/1")
        val regrow = Cards.invent("Ori Sweep Regrow", "{0}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
        alice.graveyard(sapling)
        alice.hand(regrow)
        veiled()
        alice.casts(regrow, target = sapling)
        // its own effect first, then the exile
        while (state.stack.isNotEmpty()) when (val d = pending) {
            is Decision.ChooseReplacement -> answer(Answer.Replacement((d.options.firstOrNull { it.text?.startsWith("This creature enters") == true } ?: d.options.first()).index))
            else -> allPass()
        }
        expect {
            alice.exile has sapling
            sapling.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
        }
    }

    // CR 614.17d, 111.1, 111.13: what can't enter the battlefield is a token too, created or a copy of a spell
    @Test
    fun whatCantEnterIsNotCreatedEither() = scenario(players = 3) {
        fun barring(name: String, type: CardType) = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name, ManaCost.parse("{2}"),
            types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.CantEnterBattlefield),
                affects = Affected.Objects(Objects.Each(ObjectFilter.Type(type)))))))))
        val worms = barring("Ori Sweep Worms", CardType.Land)
        val mirage = Cards.invent("Ori Sweep Mirage", "{0}", "Sorcery", "Create a token that's a copy of target land.")
        val twin = Cards.invent("Ori Sweep Twin", "{0}", "Sorcery", "Create a token that's a copy of target creature.")
        alice.battlefield("Forest", bear)
        carol.battlefield(worms)
        alice.hand(mirage, twin)
        alice.casts(mirage, target = "Forest")
        playOut()
        alice.casts(twin, target = bear)
        playOut()
        assertEquals(listOf("Forest", bear, bear), alice.battlefield.names.filterNotNull().sorted())
    }

    @Test
    fun theCopyOfACreatureSpellCantEnterWhenCreaturesCant() = scenario {
        val gate = Cards.define("Ori Sweep Gate", CardDefinition(Layout.Normal, listOf(FaceDefinition("Ori Sweep Gate", ManaCost.parse("{2}"),
            types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.CantEnterBattlefield),
                affects = Affected.Objects(Objects.Each(ObjectFilter.Type(CardType.Creature)))))))))
        alice.battlefield(kiln)
        bob.battlefield(gate)
        alice.hand(bear)
        alice.casts(bear)
        playOut()
        expect {
            stack.isEmpty()
            alice.battlefield.names shouldBe listOf(kiln)
            alice.graveyard has bear
        }
    }
}
