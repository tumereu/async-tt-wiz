package arcanum.engine.sets.pcube

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** PCUBE chunk 02: Auras, Equipment and other permanents, with three players where opponents matter. */
class PcubeChunk02AurasEquipmentScenariosTest {
    private val maul = Cards.invent("Woodcutter's Maul", "{1}", "Artifact — Equipment", """
        Equipped creature gets +2/+0.
        Equip {1}
    """)
    private val kingMaul = Cards.invent("Maul of the Herd King", "{3}", "Artifact — Equipment", """
        Equipped creature gets +3/+0 and has trample and lifelink.
        Equip {3}
    """)
    private val saber = Cards.invent("Lineage Saber", "{3}", "Artifact — Equipment", """
        Equipped creature gets +3/+1.
        Whenever equipped creature dies, you may reveal cards from the top of your library until you reveal a creature card that shares a creature type with it. Put that card into your hand and the rest on the bottom of your library in a random order.
        Equip {1}
    """)
    private val diadem = Cards.invent("Diadem of Recollection", "{2}", "Artifact — Equipment", """
        Whenever equipped creature deals combat damage to a player, you may draw two cards. If you do, discard a card.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val usurp = Cards.invent("Usurp the Will", "{2}{U}{U}", "Enchantment — Aura", """
        Enchant creature
        You control enchanted creature.
    """)
    private val waltz = Cards.invent("Waltz of the Buried", "{1}{B}", "Enchantment — Aura", """
        Enchant creature card in a graveyard
        When this Aura enters, if it's on the battlefield, it loses "enchant creature card in a graveyard" and gains "enchant creature put onto the battlefield with this Aura." Put enchanted creature card onto the battlefield tapped under your control and attach this Aura to it. When this Aura leaves the battlefield, that creature's controller sacrifices it.
        Enchanted creature gets +1/+1 and doesn't untap during its controller's untap step.
        At the beginning of the upkeep of enchanted creature's controller, that player may pay {1}{B}. If the player does, untap that creature.
    """)
    private val unrest = Cards.invent("Curse of Unrest", "{2}{B}", "Enchantment — Aura Curse", """
        Enchant player
        Whenever enchanted player is attacked, create a 2/2 black Zombie creature token. Each opponent attacking that player does the same.
    """)
    private val hunted = Cards.invent("Curse of the Hunted", "{2}{G}", "Enchantment — Aura Curse", """
        Enchant player
        Whenever a creature attacks enchanted player, put a +1/+1 counter on it.
    """)
    private val rite = Cards.invent("Rite of the Howling Gale", "{3}{R}{R}", "Enchantment", """
        Creatures named Gale Runner can't attack you or planeswalkers you control.
        At the beginning of each player's upkeep, that player creates a 5/1 red Elemental creature token named Gale Runner. It has trample, haste, and "At the beginning of the end step, sacrifice this token."
    """)
    private val skiff = Cards.invent("Tomb Skiff", "{3}", "Artifact — Vehicle", """
        Flying
        Invasion Beams — When this Vehicle enters, create a 2/2 black Necron Warrior artifact creature token.
        Crew 2 (Tap any number of creatures you control with total power 2 or more: This Vehicle becomes an artifact creature until end of turn.)
    """, "3/1")
    private val flock = Cards.invent("Gyrocopter Flock", "{5}", "Artifact Creature — Thopter", """
        Flying
        This creature enters with three +1/+1 counters on it.
        {1}, Remove a +1/+1 counter from this creature: Create a 1/1 colorless Thopter artifact creature token with flying. Activate only as a sorcery.
        {1}, Sacrifice another Thopter: Put a +1/+1 counter on this creature. Activate only as a sorcery.
    """, "0/0")

    private val bear = Cards.invent("Pcube02 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cub = Cards.invent("Pcube02 Cub", "{G}", "Creature — Bear", "", "1/1")
    private val ox = Cards.invent("Pcube02 Ox", "{1}{G}", "Creature — Ox", "", "3/3")
    private val giant = Cards.invent("Pcube02 Giant", "{3}{R}", "Creature — Giant", "", "4/4")
    private val shifter = Cards.invent("Pcube02 Shifter", "{2}{U}", "Creature — Shapeshifter", "Changeling (This card is every creature type.)", "2/2")
    private val walker = Cards.invent("Pcube02 Walker", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "5")
    private val cull = Cards.invent("Pcube02 Cull", "{B}", "Instant", "Destroy target creature.")
    private val sweep = Cards.invent("Pcube02 Sweep", "{B}", "Instant", "Destroy all artifacts and creatures.")
    private val unweave = Cards.invent("Pcube02 Unweave", "{G}", "Instant", "Destroy target enchantment.")
    private val seize = Cards.invent("Pcube02 Seize", "{R}", "Instant", "Gain control of target creature.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun Scenario.stock(cards: Int = 6) = players.forEach { it.library(*Array(cards) { "Island" }) }
    private fun Scenario.tokensOf(player: ScenarioPlayer, name: String) = player.battlefield.names.count { it == name }
    /** [attacker]'s attack, creature to what it attacks, and then every trigger resolved. */
    private fun Scenario.declares(attacker: ScenarioPlayer, vararg attacks: Pair<String, String>) {
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(attacker.id, attacks.map { (who, at) -> Attack(card(who), target(at)) }))
    }

    // ---- Equipment

    // CR 613.4c, 702.19b, 702.15b: both bonuses add up; the excess tramples over and all of the damage is life
    @Test
    fun twoMaulsOnOneCreature() = scenario {
        alice.battlefield(maul, kingMaul, bear, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(ox)
        alice.activates(maul, target = bear)
        resolveAll()
        expect { bear.power shouldBe 4 }
        alice.activates(kingMaul, target = bear)
        resolveAll()
        expect {
            bear.power shouldBe 7
            bear.toughness shouldBe 2
            bear hasKeyword Keyword.Trample.kind
            bear hasKeyword Keyword.Lifelink.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to bear)
        allPass()
        if (pending is Decision.Divide) divideAsSuggested()
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 27
        }
    }

    // CR 603.10a, 608.2h, 701.20a: a creature card that shares no type with the one that died is passed over, like the land
    @Test
    fun saberFindsTheNextCreatureOfTheSameType() = scenario {
        alice.battlefield(saber, bear, "Swamp")
        attach(saber, bear)
        alice.hand(cull)
        alice.library(giant, "Forest", cub, "Island")
        alice.casts(cull, target = bear)
        resolveAll()
        alice.answers(Answer.YesNo(true))
        resolveAll()
        expect {
            alice.hand has cub
            alice.hand.size shouldBe 1
            alice.library.names.first() shouldBe "Island"
            alice.library.names.drop(1).toSet() shouldBe setOf(giant, "Forest")
        }
    }

    // CR 608.2d: declined, nothing is revealed or moved
    @Test
    fun saberCanBeDeclined() = scenario {
        alice.battlefield(saber, bear, "Swamp")
        attach(saber, bear)
        alice.hand(cull)
        alice.library(giant, "Forest", cub, "Island")
        alice.casts(cull, target = bear)
        resolveAll()
        alice.answers(Answer.YesNo(false))
        resolveAll()
        expect {
            alice.hand.isEmpty()
            alice.library.names shouldBe listOf(giant, "Forest", cub, "Island")
        }
    }

    // CR 609.3: with no such card the whole library is revealed and put back in a random order
    @Test
    fun saberWithNoSharingCardFindsNothing() = scenario {
        alice.battlefield(saber, bear, "Swamp")
        attach(saber, bear)
        alice.hand(cull)
        alice.library(giant, "Forest")
        alice.casts(cull, target = bear)
        resolveAll()
        alice.answers(Answer.YesNo(true))
        resolveAll()
        expect {
            alice.hand.isEmpty()
            alice.library.names.toSet() shouldBe setOf(giant, "Forest")
        }
    }

    // CR 608.2h: the types it had as it died, an added one too; not those printed on the card in the graveyard
    @Test
    fun saberCountsTypesTheCreatureHadGained() = scenario {
        alice.battlefield(saber, bear, "Swamp")
        attach(saber, bear)
        effect(alice, Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Giant")))), on = listOf(bear), duration = Duration.Indefinitely)
        alice.hand(cull)
        alice.library(ox, giant, cub)
        alice.casts(cull, target = bear)
        resolveAll()
        alice.answers(Answer.YesNo(true))
        resolveAll()
        expect {
            alice.hand has giant
            alice.hand.size shouldBe 1
        }
    }

    // CR 702.73a: a card with changeling shares a type with any creature that has one; CR 603.10a: the Equipment leaving at the same time still
    // triggers; CR 109.5: "you" is the Equipment's controller, here with Bob's creature equipped
    @Test
    fun saberTriggersForItsControllerWhenEverythingDiesAtOnce() = scenario(players = 3) {
        alice.battlefield(saber, "Swamp")
        bob.battlefield(bear)
        attach(saber, bear)
        alice.hand(sweep)
        alice.library(ox, shifter, cub)
        bob.library(cub)
        alice.casts(sweep)
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        alice.answers(Answer.YesNo(true))
        resolveAll()
        expect {
            saber.zone shouldBe Zone.Graveyard
            alice.hand has shifter
            alice.hand.size shouldBe 1
            bob.hand.isEmpty()
        }
    }

    private fun Scenario.hitsWithDiadem() {
        alice.battlefield(diadem, bear)
        attach(diadem, bear)
        alice.hand("Forest")
        alice.library("Plains", "Island", "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
    }

    // CR 608.2c, 608.2d: two cards, then a discard of your choice, also of a card you had
    @Test
    fun diademDrawsTwoThenDiscards() = scenario {
        hitsWithDiadem()
        alice.answers(Answer.YesNo(true))
        alice.chooses("Forest")
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf("Plains", "Island")
            alice.graveyard has "Forest"
        }
    }

    // CR 118.12, 608.2d: the draw is a choice; declined, nothing is discarded either
    @Test
    fun diademDeclinedDiscardsNothing() = scenario {
        hitsWithDiadem()
        alice.answers(Answer.YesNo(false))
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Forest")
            alice.graveyard.isEmpty()
        }
    }

    // ---- Auras

    // CR 613.1b, 611.3b: the Aura's controller has the creature for as long as the Aura stays; then it is its owner's again
    @Test
    fun usurpTakesTheCreatureUntilTheAuraLeaves() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        bob.battlefield("Forest")
        carol.battlefield(ox)
        alice.hand(usurp)
        bob.hand(unweave)
        alice.casts(usurp, target = ox)
        resolveAll()
        expect { ox.controller shouldBe alice.id }
        alice.passes()
        bob.casts(unweave, target = usurp)
        resolveAll()
        expect {
            ox.controller shouldBe carol.id
            ox.zone shouldBe Zone.Battlefield
        }
    }

    // CR 303.4a, 110.5b, 613.4c: another player's creature card, tapped, under your control; CR 502.3: it stays tapped in your untap step;
    // CR 118.12: paid, it untaps
    @Test
    fun waltzReturnsTheCreatureTappedAndUntapsItForMana() = scenario {
        alice.battlefield("Swamp", "Swamp")
        bob.graveyard(ox)
        stock()
        alice.hand(waltz)
        alice.casts(waltz, target = ox)
        resolveAll()
        expect {
            ox.zone shouldBe Zone.Battlefield
            ox.controller shouldBe alice.id
            ox.tapped shouldBe true
            ox.power shouldBe 4
            ox.toughness shouldBe 4
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { ox.tapped shouldBe true }
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        alice.answers(Answer.YesNo(true))
        paySuggested()
        resolveAll()
        expect {
            ox.tapped shouldBe false
            card("Swamp", 0).tapped shouldBe true
            card("Swamp", 1).tapped shouldBe true
        }
    }

    // CR 118.12: declined, it stays tapped
    @Test
    fun waltzDeclinedLeavesTheCreatureTapped() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(ox)
        stock()
        alice.hand(waltz)
        alice.casts(waltz, target = ox)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        alice.answers(Answer.YesNo(false))
        resolveAll()
        expect {
            ox.tapped shouldBe true
            card("Swamp", 0).tapped shouldBe false
        }
    }

    // CR 503.1a, 109.5: the creature's controller is asked, in their own upkeep, not the Aura's; CR 603.7c, 701.21a: once the Aura leaves, that
    // controller sacrifices it
    @Test
    fun waltzAsksAndBurdensWhoeverControlsTheCreature() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        bob.battlefield("Mountain", "Forest", "Swamp", "Swamp")
        carol.graveyard(ox)
        stock()
        alice.hand(waltz)
        bob.hand(seize, unweave)
        alice.casts(waltz, target = ox)
        resolveAll()
        alice.passes()
        bob.casts(seize, target = ox)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            ox.controller shouldBe bob.id
            ox.tapped shouldBe true
        }
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        bob.answers(Answer.YesNo(true))
        assertEquals(bob.id, decision<Decision.ManaPayment>().player)
        bob.answers(Answer.ManaPayment(decision<Decision.ManaPayment>().options.filterIsInstance<arcanum.engine.decision.ManaUse.Ability>()
            .filter { nameOf(state.objOrThrow(it.source)) == "Swamp" }))
        resolveAll()
        expect { ox.tapped shouldBe false }
        bob.casts(unweave, target = waltz)
        resolveAll()
        expect {
            ox.zone shouldBe Zone.Graveyard
            carol.graveyard has ox
        }
    }

    // ---- Curses

    /** Alice's [curse] on Bob; [active]'s turn. */
    private fun Scenario.cursed(curse: String, active: ScenarioPlayer, number: Int) {
        alice.battlefield(curse)
        attach(curse, "bob")
        turn(number = number, active = active)
    }

    // CR 508.3b: one trigger for two attackers; CR 508.6, 111.2: Alice and the opponent attacking Bob create one each, Bob none
    @Test
    fun unrestPaysTheAttackingOpponentToo() = scenario(players = 3) {
        cursed(unrest, carol, 3)
        carol.battlefield(bear, ox)
        declares(carol, bear to "bob", ox to "bob")
        assertEquals(1, state.stack.size)
        resolveAll()
        expect {
            tokensOf(alice, "Zombie Token") shouldBe 1
            tokensOf(bob, "Zombie Token") shouldBe 0
            tokensOf(carol, "Zombie Token") shouldBe 1
        }
    }

    // CR 109.5: "opponent" is the Curse's controller's: Alice's own attack gives one Zombie only
    @Test
    fun unrestGivesItsControllerOneForTheirOwnAttack() = scenario(players = 3) {
        cursed(unrest, alice, 1)
        alice.battlefield(bear)
        declares(alice, bear to "bob")
        resolveAll()
        expect {
            tokensOf(alice, "Zombie Token") shouldBe 1
            tokensOf(bob, "Zombie Token") shouldBe 0
            tokensOf(carol, "Zombie Token") shouldBe 0
        }
    }

    // CR 508.6, 608.2h: an opponent whose only creature attacking Bob is gone isn't attacking him any more; one of hers attacking Alice doesn't count
    @Test
    fun unrestLooksForAttackersAsItResolves() = scenario(players = 3) {
        cursed(unrest, carol, 3)
        alice.battlefield("Swamp")
        alice.hand(cull)
        carol.battlefield(bear, ox)
        declares(carol, bear to "bob", ox to "alice")
        carol.passes()
        alice.casts(cull, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            tokensOf(alice, "Zombie Token") shouldBe 1
            tokensOf(carol, "Zombie Token") shouldBe 0
        }
    }

    // CR 508.3b: neither an attack on another player nor one on the enchanted player's planeswalker
    @Test
    fun unrestIgnoresAttacksOnOthersAndOnPlaneswalkers() = scenario(players = 3) {
        cursed(unrest, carol, 3)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 5))
        carol.battlefield(bear, ox)
        declares(carol, bear to "alice", ox to walker)
        assertTrue(state.stack.isEmpty())
    }

    // CR 508.3a: once for each creature attacking Bob himself; any player's, here an opponent's of the Curse's controller
    @Test
    fun huntedGrowsEachCreatureAttackingTheEnchantedPlayer() = scenario(players = 3) {
        cursed(hunted, carol, 3)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 5))
        carol.battlefield(bear, ox, giant, cub)
        declares(carol, bear to "bob", ox to "bob", giant to "alice", cub to walker)
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 1
            ox.counters(p1p1) shouldBe 1
            giant.counters(p1p1) shouldBe 0
            cub.counters(p1p1) shouldBe 0
        }
    }

    // ---- Other permanents

    // CR 111.2, 111.4: the player whose upkeep it is gets the token, with its name, keywords and ability; CR 508.1c: it can't attack the enchantment's
    // controller or their planeswalker, but anyone else, the turn it is created (haste); CR 513.1: its own ability sacrifices it
    @Test
    fun riteGivesEachPlayerARunnerThatSparesItsController() = scenario(players = 3) {
        alice.battlefield(rite)
        alice.battlefield(walker, counters = listOf(CounterKind.Loyalty to 5))
        stock()
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect {
            "Gale Runner".controller shouldBe bob.id
            "Gale Runner".power shouldBe 5
            "Gale Runner".toughness shouldBe 1
            "Gale Runner".colors shouldBe listOf(Color.Red)
            "Gale Runner" hasKeyword Keyword.Trample.kind
            "Gale Runner" hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { bob.attacks("Gale Runner", defender = "alice") }
        assertFailsWith<IllegalArgumentException> { bob.attacks("Gale Runner", defender = walker) }
        bob.attacks("Gale Runner", defender = "carol")
        advanceTo(TurnStep.CombatDamage)
        expect { carol.life shouldBe 15 }
        advanceTo(TurnStep.End)
        expect { tokensOf(bob, "Gale Runner") shouldBe 1 }
        resolveAll()
        expect { tokensOf(bob, "Gale Runner") shouldBe 0 }
    }

    // CR 508.1c: "you" is the enchantment's controller: their own token may attack anyone
    @Test
    fun ritesControllerAttacksWithTheirOwnRunner() = scenario(players = 3) {
        alice.battlefield(rite)
        stock()
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            tokensOf(alice, "Gale Runner") shouldBe 1
            tokensOf(bob, "Gale Runner") shouldBe 0
            tokensOf(carol, "Gale Runner") shouldBe 0
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Gale Runner", defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 15 }
    }

    // CR 207.2d, 302.6, 702.122a: crewing isn't a {T} cost, so the token just created may crew
    @Test
    fun skiffIsCrewedByTheTokenItBrings() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(skiff)
        alice.casts(skiff)
        resolveAll()
        expect {
            "Necron Warrior Token".power shouldBe 2
            "Necron Warrior Token".toughness shouldBe 2
            "Necron Warrior Token".colors shouldBe listOf(Color.Black)
            "Necron Warrior Token".types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            "Necron Warrior Token".subtypes shouldBe listOf(Subtype("Necron"), Subtype("Warrior"))
            skiff.types shouldBe listOf(CardType.Artifact)
        }
        alice.activates(skiff, choosing = listOf("Necron Warrior Token"))
        resolveAll()
        expect {
            "Necron Warrior Token".tapped shouldBe true
            skiff.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            skiff.power shouldBe 3
            skiff hasKeyword Keyword.Flying.kind
        }
    }

    // CR 614.1c, 122.1: three counters as it enters; each ability trades one counter for one Thopter; "another": it can't sacrifice itself
    @Test
    fun flockTradesCountersForThopters() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(flock)
        alice.casts(flock)
        resolveAll()
        expect { flock.power shouldBe 3 }
        alice.activates(flock, ability = 0)
        resolveAll()
        expect {
            flock.counters(p1p1) shouldBe 2
            "Thopter Token".power shouldBe 1
            "Thopter Token" hasKeyword Keyword.Flying.kind
        }
        alice.activates(flock, ability = 1, choosing = listOf("Thopter Token"))
        resolveAll()
        expect {
            flock.counters(p1p1) shouldBe 3
            tokensOf(alice, "Thopter Token") shouldBe 0
        }
        assertFails { alice.activates(flock, ability = 1) }
    }
}
