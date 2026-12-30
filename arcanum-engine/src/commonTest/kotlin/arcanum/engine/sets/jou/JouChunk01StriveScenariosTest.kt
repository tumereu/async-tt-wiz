package arcanum.engine.sets.jou

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** JOU chunk 01: what the strive spells do to any number of targets. */
class JouChunk01StriveScenariosTest {
    private val valor = Cards.invent("Towering Valor", "{2}{G}", "Instant", """
        Strive — This spell costs {1}{G} more to cast for each target beyond the first.
        Any number of target creatures each get +2/+2 until end of turn. Untap those creatures.
    """)
    private val brand = Cards.invent("Dazzling Brand", "{R}", "Sorcery", """
        Strive — This spell costs {R} more to cast for each target beyond the first.
        Any number of target creatures can't block this turn.
    """)
    private val yoked = Cards.invent("Yoked by Fury", "{1}{R}{R}", "Sorcery", """
        Strive — This spell costs {2}{R} more to cast for each target beyond the first.
        Gain control of any number of target creatures until end of turn. Untap those creatures. They gain haste until end of turn.
    """)
    private val triremes = Cards.invent("Beach the Triremes", "{W}", "Sorcery", """
        Strive — This spell costs {1} more to cast for each target beyond the first.
        Until end of turn, any number of target creatures each gain "Whenever this creature attacks, create a 1/1 white Soldier creature token that's tapped and attacking."
    """)
    private val armory = Cards.invent("Wilds' Armory", "{G}", "Instant", """
        Strive — This spell costs {2}{G} more to cast for each target beyond the first.
        Choose any number of target creatures. Put a +1/+1 counter on each of them.
    """)
    private val surge = Cards.invent("Shapeshifting Surge", "{2}{U}", "Instant", """
        Strive — This spell costs {1}{U} more to cast for each target beyond the first.
        Choose a creature on the battlefield. Any number of target creatures you control each become a copy of that creature until end of turn.
    """)
    private val hush = Cards.invent("Hush the Devout", "{2}{B}{B}", "Instant", """
        Strive — This spell costs {2}{B} more to cast for each target beyond the first.
        Exile any number of target creatures and all Auras attached to them.
    """)
    private val blaze = Cards.invent("Mirrored Blaze", "{1}{R}", "Sorcery", """
        Strive — This spell costs {2}{R} more to cast for each target beyond the first.
        Choose any number of target creatures you control. For each of them, create a token that's a copy of that creature, except it has haste. Exile those tokens at the beginning of the next end step.
    """)
    private val drill = Cards.invent("Bowmaidens' Drill", "{1}{G}", "Instant", """
        Strive — This spell costs {G} more to cast for each target beyond the first.
        Until end of turn, any number of target creatures each get +1/+1 and gain "{T}: This creature fights another target creature."
    """)
    private val veiled = Cards.invent("Jou1 Veiled Stag", "{2}{G}", "Creature — Elk", "Hexproof", "4/5")
    private val halo = Cards.invent("Jou1 Pale Halo", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +0/+1.")
    private val burden = Cards.invent("Jou1 Leaden Burden", "{B}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets -1/-0.")
    private val blade = Cards.invent("Jou1 Plain Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun Scenario.soldiers() = state.objects.values.filter { it.zone == Zone.Battlefield && nameOf(it) == "Soldier Token" }
    private fun Scenario.doomed(player: ScenarioPlayer, name: String) = player.castsWithoutCosts(Plain.doom, target = name)

    // CR 608.2b: one target became illegal: the others still get the bonus and untap (CR 701.26b), an opponent's creature too
    @Test
    fun theTargetsStillLegalAreAffected() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 7))
        alice.battlefield(Plain.elf, tapped = true)
        alice.hand(valor)
        bob.battlefield(Plain.bear, tapped = true)
        carol.battlefield(Plain.ogre, tapped = true)
        carol.hand(Plain.doom)
        alice.casts(valor, targets = listOf(Plain.elf, Plain.bear, Plain.ogre))
        doomed(carol, Plain.ogre)
        resolveAll()
        expect {
            Plain.elf.power shouldBe 3
            Plain.elf.tapped shouldBe false
            Plain.bear.toughness shouldBe 4
            Plain.bear.tapped shouldBe false
            card(Plain.ogre).zone shouldBe Zone.Graveyard
        }
    }

    // CR 509.1b: the two targeted creatures can't block, the third can
    @Test
    fun onlyTheTargetsCantBlock() = scenario {
        alice.battlefield(*lands("Mountain", 2), Plain.giant)
        alice.hand(brand)
        bob.battlefield(Plain.bear, Plain.ogre, Plain.turtle)
        alice.casts(brand, targets = listOf(Plain.bear, Plain.ogre))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.giant)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.bear to Plain.giant) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.ogre to Plain.giant) }
        bob.blocks(Plain.turtle to Plain.giant)
    }

    // CR 613.1b, 701.26b, 702.10b: two opponents' tapped creatures come over, untap and may attack at once, their owner too; they go back at
    // cleanup (CR 514.2)
    @Test
    fun creaturesOfTwoOpponentsAttackForATurn() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 6))
        alice.hand(yoked)
        alice.library("Mountain", "Mountain")
        bob.battlefield(Plain.bear, tapped = true)
        bob.library("Island", "Island")
        carol.battlefield(Plain.ogre, tapped = true)
        alice.casts(yoked, targets = listOf(Plain.bear, Plain.ogre))
        resolveAll()
        expect {
            Plain.bear.controller shouldBe alice.id
            Plain.ogre.controller shouldBe alice.id
            Plain.bear.tapped shouldBe false
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, Plain.ogre, defender = "bob")
        advanceTo(TurnStep.Upkeep, turn = state.turn.number + 1)
        expect {
            bob.life shouldBe 15
            Plain.bear.controller shouldBe bob.id
            Plain.ogre.controller shouldBe carol.id
        }
    }

    // CR 508.4, 603.2: each targeted creature that attacks brings a Soldier, tapped and attacking; the untargeted attacker and the targeted
    // creature that stays home bring none
    @Test
    fun eachTargetedAttackerBringsASoldier() = scenario {
        alice.battlefield(*lands("Plains", 3), Plain.bear, Plain.ogre, Plain.giant, Plain.elf)
        alice.hand(triremes)
        alice.casts(triremes, targets = listOf(Plain.bear, Plain.ogre, Plain.elf))
        resolveAll()
        assertEquals(3, state.battlefield.count { state.obj(it)?.tapped == true })
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, Plain.ogre, Plain.giant)
        resolveAll()
        assertEquals(2, soldiers().size)
        assertEquals(listOf(true, true), soldiers().map { it.tapped })
        assertEquals(5, state.combat!!.attackers.size)
        assertEquals(setOf<TargetRef>(TargetRef.Player(bob.id)), state.combat!!.attackers.map { it.target }.toSet())
    }

    // CR 122.1: a counter on each creature chosen, none on the third
    @Test
    fun aCounterOnEachTarget() = scenario {
        alice.battlefield(*lands("Forest", 4), Plain.bear, Plain.elf)
        alice.hand(armory)
        bob.battlefield(Plain.ogre)
        alice.casts(armory, targets = listOf(Plain.bear, Plain.ogre))
        resolveAll()
        expect {
            Plain.bear.counters(p1p1) shouldBe 1
            Plain.ogre.counters(p1p1) shouldBe 1
            Plain.elf.counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2d, 115.10a: the creature copied is chosen as the spell resolves, so an opponent's hexproof creature may be; CR 707.2b: the copies stay
    // what they are when it dies later that turn, and stop at cleanup (CR 514.2)
    @Test
    fun targetsBecomeCopiesOfTheChosenCreature() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 5), Plain.bear, Plain.elf)
        alice.hand(surge)
        alice.library("Island", "Island")
        bob.battlefield(veiled)
        bob.library("Island", "Island")
        carol.battlefield(Plain.ogre)
        bob.hand(Plain.doom)
        val bear = card(Plain.bear)
        val elf = card(Plain.elf)
        alice.casts(surge, targets = listOf(Plain.bear, Plain.elf))
        resolveAll()
        val original = card(veiled)
        alice.chooses(veiled)
        resolveAll()
        expect {
            CardRef(bear, "bear").power shouldBe 4
            CardRef(elf, "elf").toughness shouldBe 5
            CardRef(elf, "elf") hasKeyword Keyword.Hexproof.kind
            Plain.ogre.power shouldBe 3
        }
        assertEquals(bob.id, state.obj(original)!!.controller)
        bob.castsWithoutCosts(Plain.doom, target = veiled)
        resolveAll()
        assertEquals(Zone.Graveyard, card(veiled, owner = bob).let { state.obj(it)!!.zone })
        expect {
            CardRef(bear, "bear").power shouldBe 4
            CardRef(elf, "elf").power shouldBe 4
        }
        advanceTo(TurnStep.Upkeep, turn = state.turn.number + 1)
        expect { CardRef(elf, "elf").power shouldBe 1 }
    }

    // CR 608.2f, 704.5m: the creatures and every player's Auras on them are exiled together, none put into a graveyard; Equipment stays
    @Test
    fun theirAurasAreExiledWithThem() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 7), burden)
        alice.hand(hush)
        bob.battlefield(Plain.bear, blade)
        carol.battlefield(Plain.ogre, halo)
        attach(burden, to = Plain.bear)
        attach(blade, to = Plain.bear)
        attach(halo, to = Plain.ogre)
        alice.casts(hush, targets = listOf(Plain.bear, Plain.ogre))
        resolveAll()
        expect {
            alice.exile has burden
            bob.exile has Plain.bear
            carol.exile has Plain.ogre
            carol.exile has halo
            blade.zone shouldBe Zone.Battlefield
            carol.graveyard.isEmpty()
        }
    }

    // CR 707.9b, 603.7b: a hasty token copy of each target still there, exiled at the next end step; the originals stay
    @Test
    fun aHastyCopyOfEachTargetUntilTheEndStep() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 8), Plain.bear, Plain.ogre, Plain.elf)
        alice.hand(blaze)
        bob.hand(Plain.doom)
        alice.casts(blaze, targets = listOf(Plain.bear, Plain.ogre, Plain.elf))
        doomed(bob, Plain.elf)
        resolveAll()
        fun tokens() = state.battlefield.mapNotNull { state.obj(it) }.filter { it.controller == alice.id && it.isToken }
        assertEquals(setOf<String?>(Plain.bear, Plain.ogre), tokens().map { nameOf(it) }.toSet())
        assertEquals(2, tokens().size)
        expect { tokens().forEach { CardRef(it.id, "token") hasKeyword Keyword.Haste.kind } }
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(0, tokens().size)
        expect { Plain.bear.zone shouldBe Zone.Battlefield }
    }

    // CR 701.14a, 611.2c: the targeted creature has the ability and its bonus until end of turn: a 4/4 fights a 1/4
    @Test
    fun aTargetFightsWithTheAbilityItGained() = scenario {
        alice.battlefield(*lands("Forest", 3), Plain.ogre, Plain.elf)
        alice.hand(drill)
        bob.battlefield(Plain.turtle)
        alice.casts(drill, targets = listOf(Plain.ogre, Plain.elf))
        resolveAll()
        alice.activates(Plain.ogre, target = Plain.turtle)
        resolveAll()
        expect {
            card(Plain.turtle).zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Battlefield
            Plain.ogre.tapped shouldBe true
        }
    }
}
