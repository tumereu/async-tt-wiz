package arcanum.engine.sets.jou

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** JOU chunk 02: constellation, "Whenever this creature or another enchantment you control enters" (CR 207.2c, 603.6a), and what it does. */
class JouChunk02ConstellationScenariosTest {
    private fun constellation(self: String, effect: String) = "Constellation — Whenever this $self or another enchantment you control enters, $effect"
    private val ox = Cards.invent("Tawny Shrine-Ox", "{5}{G}", "Enchantment Creature — Ox", constellation("creature", "target creature must be blocked this turn if able."), "5/4")
    private val eidolon = Cards.invent("Eidolon of Seedlings", "{2}{G}{G}", "Enchantment Creature — Spirit", constellation("creature", "draw a card."), "2/2")
    private val guardians = Cards.invent("Reapfield Guardians", "{2}{W}", "Enchantment Creature — Nymph",
        constellation("creature", "prevent all damage that would be dealt to target creature this turn."), "2/3")
    private val skyknot = Cards.invent("Skyknot", "{3}{W}{W}", "Enchantment", constellation("enchantment",
        "exile target nonenchantment permanent. Return that card to the battlefield under its owner's control at the beginning of the next end step."))
    private val vigor = Cards.invent("Vigor of the Departed", "{1}{G}", "Enchantment", constellation("enchantment",
        "target creature gets +X/+X until end of turn, where X is the number of creature cards in your graveyard."))

    private fun Scenario.toBlockers(attacker: String, defender: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(attacker, defender = defender)
        advanceTo(TurnStep.DeclareBlockers)
    }

    // CR 603.6a, 603.2: it sees itself and each other enchantment of yours enter, creature or not; not a creature that is no enchantment, nor an
    // opponent's enchantment
    @Test
    fun itTriggersForItselfAndYourOtherEnchantments() = scenario(players = 3) {
        alice.library(*Array(6) { "Forest" })
        alice.hand(eidolon, ox, Plain.charm, Plain.bear)
        carol.hand(Plain.charm)
        fun drawn(player: arcanum.engine.scenario.ScenarioPlayer, name: String): Int {
            val before = alice.library.size
            player.castsWithoutCosts(name)
            playOut(eidolon)
            return before - alice.library.size
        }
        assertEquals(1, drawn(alice, eidolon), "itself")
        assertEquals(1, drawn(alice, Plain.charm), "another enchantment")
        assertEquals(0, drawn(alice, Plain.bear), "no enchantment")
        assertEquals(1, drawn(alice, ox), "an enchantment creature")
        assertEquals(0, drawn(carol, Plain.charm), "an opponent's")
    }

    // CR 509.1c, 802.4a: the attacked player (Carol) must block it with one creature, whichever she likes, and nothing asks more of her; Bob, not
    // attacked, has nothing to do with it
    @Test
    fun theTargetMustBeBlockedByOneCreature() = scenario(players = 3) {
        alice.battlefield(Plain.bear)
        alice.hand(ox)
        bob.battlefield(Plain.wall)
        carol.battlefield(Plain.turtle, Plain.elf)
        alice.castsWithoutCosts(ox)
        playOut(Plain.bear)
        toBlockers(Plain.bear, "carol")
        assertFailsWith<IllegalArgumentException> { carol.blocks() }
        carol.blocks(Plain.elf to Plain.bear)
        assertEquals(null, pending)
    }

    // CR 509.1c: "if able": her only creature is tapped, so blocking with none is allowed
    @Test
    fun withNoCreatureAbleToBlockNoneBlocks() = scenario {
        alice.battlefield(Plain.bear)
        alice.hand(ox)
        bob.battlefield(Plain.turtle, tapped = true)
        alice.castsWithoutCosts(ox)
        playOut(Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 615.1: damage to the target is prevented, from a spell and in combat; to another creature it isn't
    @Test
    fun allDamageToTheTargetIsPrevented() = scenario {
        alice.battlefield(Plain.elf, Plain.ogre)
        alice.hand(guardians)
        bob.battlefield(Plain.bear)
        bob.hand(Plain.shock, Plain.bolt)
        alice.castsWithoutCosts(guardians)
        playOut(Plain.elf)
        bob.castsWithoutCosts(Plain.shock, target = Plain.elf)
        resolveAll()
        bob.castsWithoutCosts(Plain.bolt, target = Plain.ogre)
        resolveAll()
        toBlockers(Plain.elf, "bob")
        bob.blocks(Plain.bear to Plain.elf)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            Plain.elf.zone shouldBe Zone.Battlefield
            Plain.elf.view.obj?.damage shouldBe 0
            Plain.ogre.view.obj?.damage shouldBe 1
            Plain.bear.view.obj?.damage shouldBe 1
        }
    }

    // CR 603.7a, 400.7, 110.2a: an enchantment is no target; a creature of Carol's that Alice controls comes back at the next end step under Carol's
    // control
    @Test
    fun theExiledPermanentReturnsUnderItsOwnersControl() = scenario(players = 3) {
        alice.battlefield(Plain.charm)
        alice.hand(skyknot)
        bob.battlefield(Plain.golem)
        carol.battlefield(Plain.bear)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(Plain.bear), duration = Duration.Indefinitely)
        alice.castsWithoutCosts(skyknot)
        resolveAll()
        assertEquals(setOf(target(Plain.golem), target(Plain.bear)), decision<Decision.Targets>().options.toSet())
        targets(Plain.bear)
        resolveAll()
        expect { Plain.bear.zone shouldBe Zone.Exile }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.controller shouldBe carol.id
        }
    }

    // CR 608.2h: X is counted once, as the ability resolves: a creature that dies later that turn adds nothing; lands and an opponent's cards don't count
    @Test
    fun theNumberOfCreatureCardsIsFixedAsItResolves() = scenario {
        alice.battlefield(Plain.ogre, Plain.elf)
        alice.graveyard(Plain.bear, Plain.giant, "Forest")
        alice.hand(vigor)
        bob.graveyard(Plain.turtle)
        bob.hand(Plain.doom)
        alice.castsWithoutCosts(vigor)
        playOut(Plain.ogre)
        expect { Plain.ogre.power shouldBe 5 }
        bob.castsWithoutCosts(Plain.doom, target = Plain.elf)
        resolveAll()
        expect {
            Plain.elf.zone shouldBe Zone.Graveyard
            Plain.ogre.power shouldBe 5
            Plain.ogre.toughness shouldBe 5
        }
    }
}
