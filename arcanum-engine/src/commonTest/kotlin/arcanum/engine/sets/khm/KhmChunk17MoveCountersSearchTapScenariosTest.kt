package arcanum.engine.sets.khm

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.modes
import kotlin.test.Test
import arcanum.engine.Engine
import arcanum.engine.input.Input
import arcanum.engine.sets.dsk.grantedWay
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * KHM chunk 17: what the engine hadn't played: a graveyard return gated on an Angel or Berserker entering this turn, a reflexive counter
 * trigger that reads the exiled card's creature type (not this creature, nor the other players' creatures), "Rune spells you cast"
 * costing {1} for the permanent's controller only, a sacrifice that only your own creature can pay, and X counted from Elves you control.
 */
class KhmChunk17MoveCountersSearchTapScenariosTest {
    private val reaper = Cards.invent("Khm17s Pale Reaper", "{3}{B}{B}", "Creature — Angel Berserker",
        "Flying, trample\nPay 3 life: Return this card from your graveyard to your hand. Activate only if you had an Angel or Berserker enter the battlefield under your control this turn.", "5/3")
    private val angel = Cards.invent("Khm17s Lesser Angel", "{W}", "Creature — Angel", "", "1/1")
    private val bearCub = Cards.invent("Khm17s Cub", "{G}", "Creature — Bear", "", "1/1")
    private val marshal = Cards.invent("Khm17s Radiant Herald", "{1}{W}{W}", "Creature — Angel Warrior",
        "Flying\nWhen this creature enters or dies, you may exile another creature card from your graveyard. When you do, put a +1/+1 counter on each creature you control other than this creature that shares a creature type with the exiled card.", "3/3")
    private val elfWarriorCard = Cards.invent("Khm17s Elf Warden", "{1}{G}", "Creature — Elf Warrior", "", "2/2")
    private val warriorOnly = Cards.invent("Khm17s Plain Warrior", "{1}{W}", "Creature — Human Warrior", "", "2/2")
    private val elfRogue = Cards.invent("Khm17s Elf Scout", "{1}{G}", "Creature — Elf Rogue", "", "2/2")
    private val elfOfBob = Cards.invent("Khm17s Elf Rival", "{1}{G}", "Creature — Elf Druid", "", "2/2")
    private val champion = Cards.invent("Khm17s Glyph Smith", "{2}{W}", "Creature — Dwarf Warrior",
        "When this creature enters, you may search your library and/or graveyard for a Rune card, reveal it, and put it into your hand. If you search your library this way, shuffle.\nYou may pay {1} rather than pay the mana cost for Rune spells you cast.", "2/3")
    private val rune = Cards.invent("Khm17s Cheap Rune", "{2}{W}{W}", "Enchantment — Rune", "Flash")
    private val saga = Cards.invent("Khm17s Chieftain's Revenge", "{2}{B}{R}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — You may sacrifice a creature. When you do, this Saga deals 3 damage to any target.
        II — Each player discards a card.
        III — Return target creature card from your graveyard to the battlefield. Put a +1/+1 counter on it. It gains haste until your next turn.
    """)
    private val striker = Cards.invent("Khm17s Briar Cutter", "{4}{B}", "Creature — Elf Rogue", """
        When this creature enters, choose one —
        • Remove X counters from target permanent, where X is the number of Elves you control.
        • Target creature an opponent controls gets -X/-X until end of turn, where X is the number of Elves you control.
    """, "4/3")
    private val ogre = Cards.invent("Khm17s Big Ogre", "{3}{R}", "Creature — Ogre", "", "4/4")

    // CR 602.5b: the activation needs an Angel or Berserker entering under your control this turn; CR 113.6m: it works from the graveyard
    @Test
    fun reaperReturnsOnlyAfterAnAngelEntered() = scenario {
        alice.graveyard(reaper)
        assertFails { alice.activates(reaper, ability = 0) }
    }

    @Test
    fun reaperReturnsToHandForThreeLifeAfterAnAngelEntered() = scenario {
        alice.graveyard(reaper)
        alice.battlefield("Plains")
        alice.hand(angel)
        alice.casts(angel)
        resolveAll()
        alice.activates(reaper, ability = 0)
        resolveAll()
        expect { alice.hand has reaper; alice.life shouldBe 17 }
    }

    // CR 700.4: a creature that isn't an Angel or Berserker doesn't enable it
    @Test
    fun reaperNeedsAnAngelOrBerserkerNotAnyCreature() = scenario {
        alice.graveyard(reaper)
        alice.battlefield("Forest")
        alice.hand(bearCub)
        alice.casts(bearCub)
        resolveAll()
        assertFails { alice.activates(reaper, ability = 0) }
    }

    // CR 603.12, 205.3m: of the other creatures you control only the one sharing a creature type (Elf) with the exiled Elf Warrior gets a
    // counter: not the Bear, not this Angel Warrior (excluded although it shares Warrior), not bob's Elf
    @Test
    fun marshalPutsCountersOnOtherCreaturesSharingATypeWithTheExiledCard() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", elfRogue, bearCub)
        alice.graveyard(elfWarriorCard)
        bob.battlefield(elfOfBob)
        alice.hand(marshal)
        alice.casts(marshal)
        playOut(elfWarriorCard)
        resolveAll()
        expect {
            elfWarriorCard.zone shouldBe Zone.Exile
            elfRogue.power shouldBe 3
            bearCub.power shouldBe 1
            marshal.power shouldBe 3
            elfOfBob.power shouldBe 2
        }
    }

    // CR 603.12: the exiled card's own types: a Warrior shares "Warrior" with another Warrior you control, the Marshal itself is excluded
    @Test
    fun marshalSharedTypeWarriorSkipsTheMarshalItself() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", warriorOnly, elfRogue)
        alice.graveyard(elfWarriorCard)
        alice.hand(marshal)
        alice.casts(marshal)
        playOut(elfWarriorCard)
        resolveAll()
        expect {
            warriorOnly.power shouldBe 3
            elfRogue.power shouldBe 3
            marshal.power shouldBe 3
        }
    }

    // CR 603.12: "you may" decline: no exile, no counters
    @Test
    fun marshalDeclinedDoesNothing() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", elfRogue)
        alice.graveyard(elfWarriorCard)
        alice.hand(marshal)
        alice.casts(marshal)
        playOut(elfWarriorCard, may = false)
        resolveAll()
        expect { elfWarriorCard.zone shouldBe Zone.Graveyard; elfRogue.power shouldBe 2 }
    }

    // CR 118.9, 601.2f: its controller casts a Rune spell for {1} (an alternative cost, offered as its own way of casting)
    @Test
    fun runeCostsOneWithTheChampion() = scenario {
        alice.battlefield(champion, "Plains")
        alice.hand(rune)
        val way = grantedWay(rune)
        assertNotNull(way)
        alice.casts(rune, way = way)
        resolveAll()
        expect { rune.zone shouldBe Zone.Battlefield }
    }

    @Test
    fun runeHasNoAlternativeWayWithoutTheChampion() = scenario {
        alice.battlefield("Plains")
        alice.hand(rune)
        assertNull(grantedWay(rune))
    }

    // audit "Rune spells you cast" has no controller in the model: the engine grants it only to the Champion's controller (3 players)
    @Test
    fun runeCostsOneOnlyForTheChampionsController() = scenario(players = 3) {
        alice.battlefield(champion)
        bob.battlefield("Plains", "Plains", "Plains", "Plains")
        bob.hand(rune)
        alice.passes()
        val casts = Engine.options(state, bob.id).filterIsInstance<Input.Cast>().filter { it.card == card(rune) }
        assertTrue(casts.isNotEmpty())
        assertTrue(casts.none { it.way.alternative != null })
    }

    // CR 701.21a: only your own creature can be sacrificed: with only bob's creature there is nothing to sacrifice, so no damage
    @Test
    fun kardurSagaCantSacrificeAnOpponentsCreature() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Mountain", "Mountain")
        bob.battlefield(ogre)
        alice.hand(saga)
        alice.casts(saga)
        playOut(ogre)
        resolveAll()
        expect { ogre.zone shouldBe Zone.Battlefield; bob.life shouldBe 20; carol.life shouldBe 20 }
    }

    @Test
    fun kardurSagaSacrificesYourCreatureAndDealsThreeDamage() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Mountain", "Mountain", bearCub)
        alice.hand(saga)
        alice.casts(saga)
        playOut("carol")
        resolveAll()
        expect { bearCub.zone shouldBe Zone.Graveyard; carol.life shouldBe 17; bob.life shouldBe 20 }
    }

    // CR 107.3, 613.4: X is the number of Elves you control (itself included); the other mode's target is an opponent's creature
    @Test
    fun strikerGivesAnOpponentsCreatureMinusXWhereXIsYourElves() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", elfRogue)
        bob.battlefield(ogre)
        alice.hand(striker)
        alice.casts(striker)
        playOut()
        modes(1)
        playOut(ogre)
        expect { ogre.power shouldBe 2; ogre.toughness shouldBe 2 }
    }
}
