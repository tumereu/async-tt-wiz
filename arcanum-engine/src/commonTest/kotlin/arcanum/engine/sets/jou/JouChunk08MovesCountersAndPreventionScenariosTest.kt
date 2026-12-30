package arcanum.engine.sets.jou

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/** JOU chunk 08: a creature returned with its Auras, a double striker's cards from exile, a spell that exiles itself, a creature put beneath cards of a library, permanents
 * returned to hands, opponents sacrificing for each death, a planeswalker's look, and a God protecting attackers. */
class JouChunk08MovesCountersAndPreventionScenariosTest {
    private val humble = Cards.invent("Humble the Proud", "{1}{U}", "Instant", "Return target creature and all Auras attached to it to their owners' hands.")
    private val oracle = Cards.invent("Ember-Tongue Oracle", "{1}{R}{R}", "Creature — Human Shaman", """
        Double strike, trample
        Whenever this creature deals combat damage to a player, exile the top card of your library. You may play it this turn.
    """, "1/3")
    private val dredge = Cards.invent("Dredge from the Depths", "{2}{U}{U}", "Sorcery",
        "Return up to one target instant card and up to one target sorcery card from your graveyard to your hand. Exile Dredge from the Depths.")
    private val behemoth = Cards.invent("Quarry Behemoth", "{5}{W}{W}", "Creature — Giant",
        "When this creature enters, put target creature into its owner's library just beneath the top X cards of that library, where X is the number of Plains you control.", "5/6")
    private val chimera = Cards.invent("Shoalwing Chimera", "{2}{U}", "Enchantment Creature — Chimera", """
        Flying
        At the beginning of your upkeep, return an enchantment you control to its owner's hand.
    """, "3/4")
    private val terror = Cards.invent("Terror of Armadas", "{5}{U}{U}", "Creature — Kraken",
        "When this creature enters, return each creature your opponents control with toughness X or less to its owner's hand, where X is the number of Islands you control.", "6/6")
    private val elspar = Cards.invent("Elspar, Mentor of Heroes", "{3}{G}{W}", "Legendary Planeswalker — Ajani", """
        [+1]: Distribute three +1/+1 counters among one, two, or three target creatures you control.
        [+1]: Look at the top four cards of your library. You may reveal an Aura, creature, or planeswalker card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
        [−8]: You gain 100 life.
    """, loyalty = "4")
    private val edict = Cards.invent("Edict of the Unlit Deep", "{3}{B}{B}", "Enchantment", """
        Flash
        Whenever a creature you control dies, each opponent sacrifices a creature of their choice.
    """)
    private val kalthros = Cards.invent("Kalthros, God of Triumph", "{2}{R}{W}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to red and white is less than seven, Kalthros isn't a creature.
        Creatures you control have menace.
        Prevent all damage that would be dealt to attacking creatures you control.
    """, "7/4")
    private val blessing = Cards.invent("Threadbare Blessing", "{W}", "Enchantment — Aura", "Enchant creature")
    private val shackle = Cards.invent("Ropewalk Shackle", "{W}", "Enchantment — Aura", "Enchant creature")
    private val mail = Cards.invent("Gilded Votary Mail", "{1}", "Artifact — Equipment", "Equip {1}")
    private val banner = Cards.invent("Ivory Banneret", "{R}{R}{R}{W}{W}{W}", "Creature — Human Knight", "", "3/3")
    private val tithe = Cards.invent("Tithe of the Household", "{0}", "Sorcery", "Destroy all creatures you control.")

    private fun namesIn(player: ScenarioPlayer): List<String?> = player.library.names

    // ---- Humble the Proud

    // CR 303.4b, 608.2f, 400.3: the Auras anyone controls go with it, each card to its owner's hand; an Equipment stays
    @Test
    fun humbleReturnsTheCreatureAndEveryAura() = scenario(players = 3) {
        alice.hand(humble)
        alice.battlefield(blessing)
        bob.battlefield(Plain.bear, mail)
        carol.battlefield(shackle, Plain.charm)
        attach(blessing, Plain.bear)
        attach(shackle, Plain.bear)
        attach(mail, Plain.bear)
        alice.castsWithoutCosts(humble, target = Plain.bear)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(blessing)
            bob.hand.names shouldBe listOf(Plain.bear)
            carol.hand.names shouldBe listOf(shackle)
            bob.battlefield.names shouldBe listOf(mail)
            carol.battlefield.names shouldBe listOf(Plain.charm)
        }
    }

    // ---- Ember-Tongue Oracle

    // CR 702.4b, 603.2: damage in both combat damage steps, a card each time; CR 305.1, 116.2a: a land from exile is the turn's land play
    @Test
    fun oracleExilesACardInEachDamageStep() = scenario {
        alice.battlefield(oracle, "Mountain")
        alice.library("Forest", Plain.bolt, "Island", "Island")
        bob.library("Island", "Island")
        hits(oracle)
        expect {
            bob.life shouldBe 19
            alice.exile.names shouldBe listOf("Forest")
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 18
            alice.exile.names.toSet() shouldBe setOf("Forest", Plain.bolt)
        }
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(listOf<String?>(Plain.bolt), castable())
        alice.plays("Forest")
        alice.casts(Plain.bolt, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 17
            alice.exile.isEmpty()
            "Forest".zone shouldBe Zone.Battlefield
        }
    }

    // CR 514.2: "this turn" is over; the card stays in exile
    @Test
    fun oraclesCardCantBePlayedLater() = scenario {
        alice.battlefield(oracle, "Mountain")
        alice.library(Plain.shock, Plain.shock, "Island", "Island")
        bob.library("Island", "Island")
        hits(oracle)
        assertEquals(listOf<String?>(Plain.shock), castable())
        advanceTo(TurnStep.Upkeep, turn = 2)
        while (state.priority.holder != alice.id) passPriority()
        assertEquals(emptyList(), castable())
        expect { alice.exile.size shouldBe 2 }
    }

    // ---- Dredge from the Depths

    // CR 115.6, 608.2n: with one of the two targets, or none, it resolves and is exiled
    @Test
    fun dredgeExilesItself() {
        for (picked in listOf(listOf(Plain.shock, Plain.study), listOf(Plain.study), emptyList())) scenario {
            alice.battlefield("Island", "Island", "Island", "Island")
            alice.hand(dredge)
            alice.graveyard(Plain.shock, Plain.study, Plain.bear)
            alice.casts(dredge)
            for (card in listOf(Plain.shock, Plain.study))
                answer(Answer.Targets(if (card in picked) listOf(target(card)) else emptyList()))
            payIfAsked()
            playOut()
            assertNull(pending)
            expect {
                alice.hand.names.toSet() shouldBe picked.toSet()
                alice.exile.names shouldBe listOf(dredge)
            }
        }
    }

    // CR 608.2b: its only target gone, it doesn't resolve, so it goes to the graveyard
    @Test
    fun dredgeWithoutItsTargetIsNotExiled() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(dredge)
        alice.graveyard(Plain.study)
        alice.casts(dredge, target = Plain.study)
        payIfAsked()
        expect { stack.names shouldBe listOf(dredge) }
        move(Plain.study, Zone.Exile)
        resolveAll()
        expect {
            alice.graveyard has dredge
            alice.exile lacks dredge
        }
    }

    // ---- Quarry Behemoth

    /** Alice's Behemoth enters with [plains] Plains of hers, Bob having two himself, and is aimed at Bob's Bear. */
    private fun Scenario.quarry(plains: Int) {
        alice.battlefield(*Array(plains) { "Plains" })
        alice.hand(behemoth)
        bob.battlefield(Plain.bear, "Plains", "Plains")
        bob.library("Island", "Swamp", "Mountain")
        alice.castsWithoutCosts(behemoth)
        playOut(Plain.bear)
    }

    // CR 608.2h, 401.7: beneath as many cards as Alice has Plains, on top with none, on the bottom of a library with fewer cards
    @Test
    fun behemothBuriesACreatureUnderItsOwnersCards() {
        for ((plains, expected) in listOf(
            0 to listOf(Plain.bear, "Island", "Swamp", "Mountain"),
            1 to listOf("Island", Plain.bear, "Swamp", "Mountain"),
            2 to listOf("Island", "Swamp", Plain.bear, "Mountain"),
            5 to listOf("Island", "Swamp", "Mountain", Plain.bear),
        )) scenario {
            quarry(plains)
            assertEquals<List<String?>>(expected, namesIn(bob), "$plains Plains")
        }
    }

    // ---- Shoalwing Chimera

    private fun Scenario.toAlicesUpkeep() {
        listOf(alice, bob).forEach { p -> p.library("Island", "Island", "Island") }
        turn(number = 2, active = bob, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
    }

    // CR 503.1a, 608.2d: any enchantment of yours, chosen as it resolves; not another player's, nor a permanent that isn't an enchantment
    @Test
    fun chimeraReturnsAnEnchantmentYouControl() = scenario {
        alice.battlefield(chimera, Plain.charm, Plain.bear)
        bob.battlefield(blessing, Plain.ogre)
        attach(blessing, Plain.ogre)
        toAlicesUpkeep()
        assertEquals(setOf(card(chimera), card(Plain.charm)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(Plain.charm)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(Plain.charm)
            chimera.zone shouldBe Zone.Battlefield
        }
    }

    // CR 609.3: with no other enchantment, itself
    @Test
    fun chimeraReturnsItself() = scenario {
        alice.battlefield(chimera, Plain.bear)
        toAlicesUpkeep()
        playOut(chimera)
        expect { alice.hand.names shouldBe listOf(chimera) }
    }

    // ---- Terror of Armadas

    // CR 608.2h: three Islands: every opponent's creatures of toughness 3 or less, not your own
    @Test
    fun terrorReturnsSmallCreaturesOfEachOpponent() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Forest", Plain.elf)
        alice.hand(terror)
        bob.battlefield(Plain.bear, Plain.turtle, "Island")
        carol.battlefield(Plain.ogre, Plain.giant)
        alice.castsWithoutCosts(terror)
        resolveAll()
        expect {
            alice.hand.isEmpty()
            Plain.elf.zone shouldBe Zone.Battlefield
            bob.hand.names shouldBe listOf(Plain.bear)
            carol.hand.names shouldBe listOf(Plain.ogre)
            Plain.turtle.zone shouldBe Zone.Battlefield
            Plain.giant.zone shouldBe Zone.Battlefield
        }
    }

    // ---- Elspar, Mentor of Heroes

    // CR 606.4, 701.20a, 303.4, 401.4: an Aura, creature or planeswalker card; the rest to the bottom in the order chosen
    @Test
    fun elsparFindsAnAuraCreatureOrPlaneswalker() = scenario {
        alice.battlefield(elspar, counters = listOf(CounterKind.Loyalty to 4))
        alice.library(blessing, Plain.charm, Plain.walker, Plain.bear, "Forest", Plain.elf)
        alice.activates(elspar, ability = 1)
        resolveAll()
        assertEquals(setOf(card(blessing), card(Plain.walker), card(Plain.bear)), decision<Decision.ChooseObjects>().options.toSet())
        assertFails { alice.chooses(Plain.charm) }
        alice.chooses(blessing)
        alice.chooses(Plain.bear, Plain.charm, Plain.walker)
        resolveAll()
        expect {
            elspar.counters(CounterKind.Loyalty) shouldBe 5
            alice.hand.names shouldBe listOf(blessing)
            alice.library.names shouldBe listOf("Forest", Plain.elf, Plain.bear, Plain.charm, Plain.walker)
        }
    }

    // ---- Edict of the Unlit Deep

    // CR 603.2c, 101.4: two creatures dying at once trigger it twice; each opponent gives up one creature each time, as long as they have one
    @Test
    fun edictTriggersForEachCreature() = scenario(players = 3) {
        alice.battlefield(edict, Plain.elf, Plain.giant)
        alice.hand(tithe)
        bob.battlefield(Plain.bear, Plain.ogre, Plain.turtle)
        carol.battlefield(Plain.golem)
        alice.castsWithoutCosts(tithe)
        playOut(Plain.ogre, Plain.turtle)
        expect {
            stack.isEmpty()
            alice.battlefield.names shouldBe listOf(edict)
            bob.battlefield.names shouldBe listOf(Plain.bear)
            carol.battlefield.isEmpty()
        }
    }

    // CR 701.21a: one creature's death costs each opponent one creature, their choice, and its controller none
    @Test
    fun edictTakesACreatureFromEachOpponent() = scenario(players = 3) {
        alice.battlefield(edict, Plain.elf, Plain.giant)
        alice.hand(Plain.doom)
        bob.battlefield(Plain.bear, Plain.ogre)
        carol.battlefield(Plain.turtle)
        alice.castsWithoutCosts(Plain.doom, target = Plain.elf)
        resolveAll()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(Plain.ogre)
        playOut(Plain.turtle)
        expect {
            alice.battlefield.names shouldBe listOf(edict, Plain.giant)
            bob.battlefield.names shouldBe listOf(Plain.bear)
            carol.battlefield.isEmpty()
            stack.isEmpty()
        }
    }

    // ---- Kalthros, God of Triumph

    // CR 615.1a, 120.3: no damage to an attacking creature of yours, in combat or from a spell, while it deals its own; CR 702.111b: menace
    @Test
    fun kalthrosProtectsAttackers() = scenario {
        alice.battlefield(kalthros, Plain.bear)
        bob.battlefield(Plain.elf, Plain.giant)
        bob.hand(Plain.shock)
        expect {
            (CardType.Creature in kalthros.types) shouldBe false
            Plain.bear hasKeyword Keyword.Menace.kind
            Plain.giant lacksKeyword Keyword.Menace.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        alice.passes()
        bob.castsWithoutCosts(Plain.shock, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.view.obj?.damage shouldBe 0 }
        while (state.turn.step == TurnStep.DeclareAttackers) passPriority()
        bob.blocks(Plain.elf to Plain.bear, Plain.giant to Plain.bear)
        while (pending == null && state.turn.step != TurnStep.EndOfCombat) passPriority()
        if (pending is Decision.Divide) divideAsSuggested()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.elf.zone shouldBe Zone.Graveyard
        }
    }

    // CR 509.1b, 702.111b: a lone creature can't block
    @Test
    fun kalthrosAttackersCantBeBlockedByOne() = scenario {
        alice.battlefield(kalthros, Plain.bear)
        bob.battlefield(Plain.elf, Plain.giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        while (state.turn.step == TurnStep.DeclareAttackers) passPriority()
        assertFails { bob.blocks(Plain.giant to Plain.bear) }
    }

    // CR 615.1a: a creature of yours that isn't attacking is dealt damage as usual; CR 700.5a: a creature at devotion seven, protected as an attacker itself
    @Test
    fun kalthrosProtectsOnlyAttackers() = scenario {
        alice.battlefield(kalthros, banner, Plain.bear)
        bob.hand(Plain.shock)
        expect { (CardType.Creature in kalthros.types) shouldBe true }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(kalthros)
        alice.passes()
        bob.castsWithoutCosts(Plain.shock, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.zone shouldBe Zone.Graveyard }
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 13 }
    }
}
