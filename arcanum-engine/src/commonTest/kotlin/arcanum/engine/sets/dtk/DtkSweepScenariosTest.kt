package arcanum.engine.sets.dtk

import arcanum.api.Ability
import arcanum.api.AbilityKind
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CostChange
import arcanum.api.CounterKind
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DTK sweep: the siblings of the set's fixes: abilities of a keyword its face-down source doesn't show, abilities of spells, the creature an earlier step put there,
 * choices of the impossible, Equipment that can be attached only to some creatures, blocking as though with reach, and lower costs of a keyword. */
class DtkSweepScenariosTest {
    private val bear = Cards.invent("DtkSweep Bear", "{0}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("DtkSweep Ox", "{0}", "Creature — Ox", "", "2/5")
    private val slay = Cards.invent("DtkSweep Slaying", "{0}", "Instant", "Destroy target creature.")
    private val hush = Cards.invent("DtkSweep Hush", "{0}", "Instant", "Target creature loses all abilities until end of turn.")

    private fun Scenario.stock() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island") }
    private fun enchantment(name: String, vararg mechanics: Mechanic): String = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name,
        ManaCost.parse("{0}"), types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(mechanics.toList(), affects = Affected.Objects(Objects.Self)))))))

    // ---- a. An ability of a keyword whose source doesn't show it

    private val fledgling = Cards.invent("DtkSweep Fledgling", "{G}", "Creature — Lizard", "Evolve", "1/1")
    private val naturalist = Cards.invent("DtkSweep Naturalist", "{G}", "Creature — Elf", "Whenever a creature you control evolves, you gain 1 life.", "1/1")

    // CR 702.100b: its evolve ability put the counter on it
    @Test
    fun aCreatureEvolves() = scenario {
        alice.battlefield(fledgling, naturalist)
        alice.hand(bear)
        alice.casts(bear)
        playOut()
        expect { alice.life shouldBe 21 }
    }

    private val lurker = Cards.invent("DtkSweep Lurker", "{4}{U}", "Creature — Snake", "Morph {1}{U}", "3/3")
    private val prowler = Cards.invent("DtkSweep Prowler", "{4}{U}", "Creature — Rogue", "Disguise {1}{U}", "3/3")
    private val unmasking = enchantment("DtkSweep Unmasking", Mechanic.CostChange(ObjectFilter.And(listOf(
        ObjectFilter.AbilityOf(kind = AbilityKind.TurnFaceUp, keyword = Keyword.Morph.Kind), ObjectFilter.ControlledBy(PlayerFilter.You))),
        CostChange.Less(ManaCost.parse("{1}")!!, Value.Fixed(1))))

    private fun Scenario.turnsUp(name: String): Boolean =
        Engine.options(state, alice.id).filterIsInstance<Input.Activate>().any { it.source == card(name) }

    // CR 702.37e, 708.8, 601.2f: a morph cost costs less though the face-down creature shows no morph; a disguise cost doesn't
    @Test
    fun morphCostsLessOfAFaceDownCreature() = scenario {
        alice.battlefield("Island", unmasking)
        alice.battlefield(lurker, prowler, faceDown = true)
        assertTrue(turnsUp(lurker))
        assertFalse(turnsUp(prowler))
    }

    // ---- b. An ability of a spell isn't a spell

    private val binder = Cards.invent("DtkSweep Tide Binder", "{0}", "Creature — Merfolk", "Flash\nWhen you cast this spell, tap target creature.", "1/1")
    private val chant = Cards.invent("DtkSweep Lulling Chant", "{0}", "Instant", "When you cast this spell, tap target creature.\nYou gain 3 life.")
    private val phantom = Cards.invent("DtkSweep Phantom", "{U}", "Creature — Illusion", "When this creature becomes the target of a spell, sacrifice it.", "4/4")
    private val scholar = Cards.invent("DtkSweep Scholar", "{U}", "Creature — Wizard",
        "Whenever this creature becomes the target of an instant or sorcery spell, you gain 1 life.", "1/1")
    private val warded = Cards.invent("DtkSweep Warded Elk", "{G}", "Creature — Elk", "Ward {2}", "3/3")
    private val sisay = Cards.invent("DtkSweep Deckhand", "{G}", "Creature — Human", "This creature can't be the target of abilities your opponents control.", "2/2")

    // CR 113.7, 115.1: targeted by the ability of a spell, not by the spell
    @Test
    fun aCastTriggerIsNoSpellThatTargets() = scenario {
        alice.battlefield(phantom, scholar)
        bob.hand(binder, chant)
        turn(active = alice, priority = bob)
        bob.casts(binder)
        playOut(phantom)
        alice.passes()
        bob.casts(chant)
        playOut(scholar)
        expect {
            phantom.zone shouldBe Zone.Battlefield
            phantom.tapped shouldBe true
            scholar.tapped shouldBe true
            alice.life shouldBe 20
        }
    }

    // CR 702.21a: ward counters the ability that targets it, not the spell whose ability it is
    @Test
    fun wardCountersTheCastTriggerNotTheSpell() = scenario(players = 3) {
        alice.battlefield(warded)
        carol.hand(binder)
        turn(active = alice, priority = carol)
        carol.casts(binder)
        playOut(warded, may = false)
        expect {
            warded.tapped shouldBe false
            binder.zone shouldBe Zone.Battlefield
        }
    }

    // CR 113.7, 115.4: "abilities" are those of a spell too, and a spell isn't one
    @Test
    fun abilitiesOfOpponentsSpellsCantTargetIt() = scenario {
        alice.battlefield(sisay)
        bob.hand(binder, slay)
        turn(active = alice, priority = bob)
        bob.casts(binder)
        playOut(sisay)
        expect { sisay.tapped shouldBe false }
        alice.passes()
        bob.casts(slay, target = sisay)
        playOut()
        expect { sisay.zone shouldBe Zone.Graveyard }
    }

    // ---- c. The creature an earlier step put there

    private val mourner = Cards.invent("DtkSweep Mourner", "{B}", "Creature — Human",
        "Whenever another creature you control dies, manifest the top card of your library. Put a +1/+1 counter on that creature.", "1/1")
    private val usher = Cards.invent("DtkSweep Usher", "{W}", "Creature — Human",
        "Whenever another creature you control enters, exile up to one target land you control. You may put a creature card from your hand onto the battlefield. " +
            "That creature gains flying until end of turn.", "1/1")

    // CR 608.2c, 701.40a: the manifested creature gets the counter, not the one that died
    @Test
    fun theManifestedCreatureGetsTheCounter() = scenario {
        stock()
        alice.battlefield(mourner, bear)
        alice.hand(slay)
        alice.casts(slay, target = bear)
        playOut()
        val made = state.battlefield.single { state.objOrThrow(it).faceDown }
        assertEquals(3, view()[made]?.characteristics?.power)
    }

    // CR 608.2c: the creature put there after the target gains flying, not the one that entered
    @Test
    fun theCreaturePutThereGainsFlying() = scenario {
        alice.battlefield(usher)
        alice.hand(bear, ox)
        alice.casts(bear)
        playOut(ox)
        expect {
            ox hasKeyword Keyword.Flying.kind
            bear lacksKeyword Keyword.Flying.kind
        }
    }

    private val bargain = Cards.invent("DtkSweep Bargain", "{0}", "Sorcery", "Discard a card. When you do, each opponent loses 3 life.")

    // CR 603.12, 609.3: nothing discarded, no trigger; a card discarded, one
    @Test
    fun whenYouDoNeedsACardDiscarded() = scenario(players = 3) {
        alice.hand(bargain)
        alice.casts(bargain)
        playOut()
        expect { bob.life shouldBe 20 }
    }

    @Test
    fun whenYouDoAfterADiscardTriggers() = scenario(players = 3) {
        alice.hand(bargain, bear)
        alice.casts(bargain)
        playOut(bear)
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    // ---- e. Choosing the impossible

    private val miller = Cards.invent("DtkSweep Miller", "{0}", "Creature — Human",
        "When this creature enters, you may mill three cards. If you do, you gain 3 life.", "1/1")
    private val phoenix = Cards.invent("DtkSweep Ember Bird", "{0}", "Creature — Phoenix",
        "When this creature dies, you may return it to its owner's hand.", "1/1")
    private val purge = Cards.invent("DtkSweep Purge", "{0}", "Instant", "Exile target card from a graveyard.")
    private val brawler = Cards.invent("DtkSweep Brawler", "{0}", "Creature — Ogre",
        "When this creature enters, you may have it fight target creature you don't control.", "3/3")
    private val bruiser = Cards.invent("DtkSweep Bruiser", "{0}", "Creature — Ogre",
        "When this creature enters, you may have it fight target creature you don't control.", "3/3")

    // CR 608.2d, 701.17b: nobody can choose to mill more cards than there are; "if you do" doesn't change that
    @Test
    fun millingMoreThanTheLibraryCantBeChosen() = scenario {
        alice.library("Island", "Island")
        alice.hand(miller)
        alice.casts(miller)
        resolve()
        resolve()
        assertFalse(pending is Decision.May)
        expect {
            alice.life shouldBe 20
            alice.library.size shouldBe 2
        }
    }

    // CR 608.2d, 400.7: nothing to return, nothing asked
    @Test
    fun aCardThatLeftIsntAskedAbout() = scenario {
        alice.battlefield(phoenix)
        alice.hand(slay)
        bob.hand(purge)
        alice.casts(slay, target = phoenix)
        resolve()
        alice.passes()
        bob.casts(purge, target = phoenix)
        resolve()
        resolve()
        assertFalse(pending is Decision.May)
        expect { phoenix.zone shouldBe Zone.Exile }
    }

    // CR 608.2d, 701.14b: no fight without both creatures; there: asked
    @Test
    fun aFightWithoutBothIsntAskedAbout() = scenario {
        alice.hand(brawler, bruiser)
        bob.battlefield(ox)
        bob.hand(slay)
        alice.casts(brawler)
        playOut(ox, may = true)
        expect { ox.view.obj?.damage shouldBe 3 }
        alice.casts(bruiser)
        resolve()
        assertEquals(1, state.stack.size)
        alice.passes()
        bob.casts(slay, target = bruiser)
        resolve()
        resolve()
        assertFalse(pending is Decision.May)
    }

    private val stinger = Cards.invent("DtkSweep Stinger", "{0}", "Creature — Scorpion",
        "Whenever a permanent an opponent controls enters, you may have this creature deal 1 damage to it. If you do, you gain 1 life.", "1/1")
    private val idol = Cards.invent("DtkSweep Idol", "{0}", "Artifact", "")
    private val fade = Cards.invent("DtkSweep Fading", "{0}", "Instant", "Target creature phases out.")

    // CR 608.2d, 120.1a: an artifact that is no creature can't be dealt damage; a creature: asked
    @Test
    fun damageToWhatCantBeDealtAnyIsntAskedAbout() = scenario {
        alice.battlefield(stinger)
        bob.hand(idol, ox)
        turn(2, active = bob)
        bob.casts(idol)
        resolve()
        assertEquals(1, state.stack.size)
        resolve()
        assertFalse(pending is Decision.May)
        expect { alice.life shouldBe 20 }
        bob.casts(ox)
        playOut(may = true)
        expect {
            ox.view.obj?.damage shouldBe 1
            alice.life shouldBe 21
        }
    }

    // CR 608.2d, 702.26b: a phased-out creature is treated as though it didn't exist
    @Test
    fun damageToAPhasedOutCreatureIsntAskedAbout() = scenario {
        alice.battlefield(stinger)
        bob.hand(ox, fade)
        turn(2, active = bob)
        bob.casts(ox)
        resolve()
        assertEquals(1, state.stack.size)
        bob.casts(fade, target = ox)
        resolve()
        resolve()
        assertFalse(pending is Decision.May)
        expect { alice.life shouldBe 20 }
    }

    // ---- f. Attached only to some creatures

    private val ram = Cards.invent("DtkSweep Ram", "{3}", "Artifact — Equipment", """
        This Equipment can be attached only to a creature with toughness 4 or greater.
        Equipped creature gets +3/+0 and has trample.
        Equip {3}
    """.trimIndent())
    private val fitting = Cards.invent("DtkSweep Fitting", "{0}", "Sorcery", "Attach target Equipment you control to target creature you control.")
    private val armorer = Cards.invent("DtkSweep Armorer", "{0}", "Creature — Dwarf",
        "When DtkSweep Armorer enters, you may put an Aura or Equipment card from your hand or graveyard onto the battlefield attached to DtkSweep Armorer.", "2/2")
    private val rust = Cards.invent("DtkSweep Rust", "{0}", "Instant", "Target artifact loses all abilities until end of turn.")

    private fun Scenario.host(name: String) = state.objOrThrow(card(name)).attachedTo

    // CR 701.3b, 301.5c: an effect that isn't equip doesn't move it to a creature it can't be attached to either
    @Test
    fun anEffectDoesntAttachItToASmallCreature() = scenario {
        alice.battlefield(ram, ox, bear)
        attach(ram, ox)
        alice.hand(fitting)
        alice.casts(fitting, targets = listOf(ram, bear))
        playOut()
        assertEquals(target(ox), host(ram))
    }

    // CR 301.5e: put onto the battlefield attached to what it can't equip, it enters unattached
    @Test
    fun itEntersUnattachedToASmallCreature() = scenario {
        alice.hand(armorer, ram)
        alice.casts(armorer)
        playOut(ram)
        expect { ram.zone shouldBe Zone.Battlefield }
        assertEquals(null, host(ram))
    }

    // CR 301.5c, 704.5n, 514.2: without the ability it may stay on a small creature, and falls off once it has it again
    @Test
    fun itFallsOffWhenItsRestrictionComesBack() = scenario {
        stock()
        alice.battlefield(ram, bear)
        alice.hand(rust, fitting)
        alice.casts(rust, target = ram)
        playOut()
        alice.casts(fitting, targets = listOf(ram, bear))
        playOut()
        assertEquals(target(bear), host(ram))
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(null, host(ram))
    }

    // ---- f. Fights

    private val duel = Cards.invent("DtkSweep Duel", "{0}", "Instant", "Target creature you control fights target creature you don't control.")
    private val veil = Cards.invent("DtkSweep Veil", "{0}", "Instant", "Target creature gains hexproof until end of turn.")
    private val bookmaker = Cards.invent("DtkSweep Bookmaker", "{R}", "Creature — Goblin", "Whenever a creature fights, you gain 1 life.", "1/1")

    // CR 701.14b: one of them an illegal target: neither fights, though both are still there
    @Test
    fun nobodyFightsAnIllegalTarget() = scenario {
        alice.battlefield(bookmaker, ox)
        alice.hand(duel)
        bob.battlefield(bear)
        bob.hand(veil)
        alice.casts(duel, targets = listOf(ox, bear))
        alice.passes()
        bob.casts(veil, target = bear)
        playOut()
        expect {
            alice.life shouldBe 20
            ox.view.obj?.damage shouldBe 0
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 701.14a, 603.2c: each creature that fights, whoever controls it
    @Test
    fun aFightIsOneForEachOfBoth() = scenario(players = 3) {
        carol.battlefield(bookmaker)
        alice.battlefield(ox)
        alice.hand(duel)
        bob.battlefield(bear)
        alice.casts(duel, targets = listOf(ox, bear))
        playOut()
        expect {
            carol.life shouldBe 22
            bear.zone shouldBe Zone.Graveyard
        }
    }

    // ---- f. Blocking as though with reach

    private val stalker = Cards.invent("DtkSweep Wyrm Stalker", "{G}", "Creature — Elf Archer", "This creature can block Dragons as though it had reach.", "1/4")
    private val sentinel = Cards.invent("DtkSweep Sentinel", "{G}", "Creature — Elf Archer",
        "This creature can block Dragons as though it had reach.", "1/4")
    private val drake = Cards.invent("DtkSweep Dragon", "{R}", "Creature — Dragon", "Flying", "4/4")
    private val lofty = Cards.invent("DtkSweep Lofty Dragon", "{R}", "Creature — Dragon", "Flying\nThis creature can't be blocked by creatures without reach.", "4/4")
    private val whelp = Cards.invent("DtkSweep Whelp", "{R}", "Creature — Dragon", "", "2/2")
    private val kondo = Cards.invent("DtkSweep Tactician", "{W}", "Creature — Human",
        "Creatures your opponents control without flying or reach can't block creatures with power 2 or less.", "2/5")
    private val sly = dragon("DtkSweep Sly Dragon", Keyword.Flying)
    private val grounded = dragon("DtkSweep Grounded Dragon")

    /** A 4/4 Dragon that can't be blocked by creatures with reach. */
    private fun dragon(name: String, vararg keywords: Keyword): String = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name,
        ManaCost.parse("{R}"), types = listOf(CardType.Creature), subtypes = listOf(arcanum.api.Subtype("Dragon")), power = arcanum.api.PrintedNumber.Fixed(4), toughness = arcanum.api.PrintedNumber.Fixed(4),
        abilities = keywords.toList() + Ability.Static(listOf(Mechanic.CantBeBlockedBy(ObjectFilter.HasKeyword(Keyword.Reach))), affects = Affected.Objects(Objects.Self))))))

    private fun Scenario.attacked(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers)
        advanceTo(TurnStep.DeclareBlockers)
    }

    // CR 609.4, 509.1b: it is exactly as if it had reach: "creatures without reach" isn't it either
    @Test
    fun asThoughItHadReachItIsntWithoutReach() = scenario {
        alice.battlefield(lofty)
        bob.battlefield(stalker, ox)
        attacked(lofty)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ox to lofty) }
        bob.blocks(stalker to lofty)
    }

    // CR 609.4: nor does a restriction on creatures without reach keep it from blocking a Dragon; it does with another creature
    @Test
    fun aRestrictionOnCreaturesWithoutReachDoesntKeepIt() = scenario {
        alice.battlefield(kondo, whelp, bear)
        bob.battlefield(stalker, ox)
        attacked(whelp, bear)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ox to whelp) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(stalker to bear) }
        bob.blocks(stalker to whelp)
    }

    // CR 609.4: it can block as it is where reach would forbid it, but not take only the good half of having reach
    @Test
    fun reachIsntHalfTaken() = scenario {
        alice.battlefield(sly, grounded)
        bob.battlefield(stalker)
        attacked(sly, grounded)
        assertFailsWith<IllegalArgumentException> { bob.blocks(stalker to sly) }
        bob.blocks(stalker to grounded)
    }

    // CR 509.1c: able to block the Dragon, it must
    @Test
    fun ableToBlockADragonItMust() = scenario {
        alice.battlefield(drake)
        bob.battlefield(sentinel)
        effect(bob, Mechanic.MustBlock(ObjectFilter.Any), on = listOf(sentinel))
        attacked(drake)
        assertFailsWith<IllegalArgumentException> { bob.blocks() }
        bob.blocks(sentinel to drake)
    }

    // ---- g. What a keyword's spells cost

    private val pebble = Cards.invent("DtkSweep Memory Pebble", "{2}", "Artifact", "Flashback costs you pay cost {2} less.")
    private val archive = Cards.invent("DtkSweep Archive", "{2}", "Enchantment",
        "Each instant and sorcery card in your graveyard has flashback. The flashback cost is equal to that card's mana cost.")
    private val balm = Cards.invent("DtkSweep Balm", "{2}{G}", "Sorcery", "You gain 4 life.")
    private val spark = Cards.invent("DtkSweep Spark", "{X}{R}", "Sorcery", "DtkSweep Spark deals X damage to target player.\nFlashback {X}{R}")

    private fun Scenario.flashbacks(name: String): List<CastWay> =
        Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }.distinct()

    // CR 118.9d, 702.34a, 601.2f: a flashback cost another ability gives costs less too
    @Test
    fun aGrantedFlashbackCostIsLower() = scenario {
        alice.battlefield(pebble, archive, "Forest")
        alice.graveyard(balm)
        alice.casts(balm, way = flashbacks(balm).single())
        playOut()
        expect {
            alice.life shouldBe 24
            balm.zone shouldBe Zone.Exile
        }
    }

    // CR 601.2f, 118.7: the X of a flashback cost is generic mana the reduction takes from
    @Test
    fun theXOfAFlashbackCostIsLower() = scenario {
        alice.battlefield(pebble, "Mountain")
        alice.graveyard(spark)
        alice.casts(spark, target = "bob", x = 2, way = flashbacks(spark).single())
        playOut()
        expect { bob.life shouldBe 18 }
    }
}
