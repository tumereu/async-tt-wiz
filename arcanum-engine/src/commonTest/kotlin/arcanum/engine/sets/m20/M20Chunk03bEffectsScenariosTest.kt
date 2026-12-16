package arcanum.engine.sets.m20

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** M20 chunk 03b, played: a life total becoming the creatures' total toughness, "a player lost 4 or more life this turn" (one player's own
 * total), playing exiled cards for free, counters for each token entering, returning one creature card then another, a creature returned with
 * an opponent's Aura, and a revealed hand of six different mana values. */
class M20Chunk03bEffectsScenariosTest {
    private val lifewarden = Cards.invent("Ivory Lifewarden", "{5}{W}", "Creature — Elephant Cleric", """
        When this creature enters, you may have your life total become the total toughness of creatures you control.
        {5}{W}: This creature gets +X/+X until end of turn, where X is your life total.
    """, "4/6")
    private val knight = Cards.invent("Ebon Lance Knight", "{B}", "Creature — Vampire Knight", """
        {2}{B}: This creature gets +3/+3 and gains deathtouch until end of turn.
        At the beginning of your end step, if a player lost 4 or more life this turn, put a +1/+1 counter on this creature. (Damage causes loss of life.)
    """, "1/2")
    private val taro = Cards.invent("Taro, Wandering Golem", "{5}", "Legendary Artifact Creature — Scout", """
        When Taro enters, you may search your library for a land card, put that card onto the battlefield tapped, then shuffle.
        {2}{W}{U}{B}{R}{G}: Exile the top three cards of your library. You may play them this turn without paying their mana costs.
    """, "3/5")
    private val champion = Cards.invent("Sapling Champion", "{1}{G}", "Creature — Elf Scout",
        "Whenever one or more tokens you control enter, put that many +1/+1 counters on this creature.", "2/2")
    private val marrow = Cards.invent("Marrow for Sinew", "{3}{B}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice a creature.
        Return a creature card from your graveyard to the battlefield, then return another creature card from your graveyard to your hand.
    """)
    private val gate = Cards.invent("Gate of Refuge", "{2}{U}", "Artifact",
        "{1}, {T}: Return target creature you control and each Aura attached to it to their owners' hands. Activate only during your turn.")
    private val ossiru = Cards.invent("Ossiru, All-Knowing", "{3}{U}{U}{U}", "Legendary Creature — Sphinx", """
        Flying
        {2}{U}, {T}: Draw two cards, then discard a card.
        Whenever Ossiru deals damage to an opponent, you may reveal your hand. If cards with at least six different mana values are revealed this way, that player loses the game.
    """, "4/5")
    private val ox = Cards.invent("Lowland Ox", "{2}{W}", "Creature — Ox", "", "2/3")
    private val colossus = Cards.invent("Thicket Colossus", "{4}{G}{G}", "Creature — Giant", "", "6/6")
    private val muster = Cards.invent("Soldier Muster", "{1}{W}", "Sorcery", "Create two 1/1 white Soldier creature tokens.")
    private val drain = Cards.invent("Twin Drain", "{B}", "Sorcery", "Each opponent loses 2 life.")
    private val tithe = Cards.invent("Sour Tithe", "{B}", "Instant", "Target player loses 2 life.")
    private val hound = Cards.invent("Boneyard Hound", "{2}{B}", "Creature — Dog", "", "2/2")
    private val rat = Cards.invent("Boneyard Rat", "{B}", "Creature — Rat", "", "1/1")
    private val lackey = Cards.invent("Gallows Lackey", "{B}", "Creature — Imp", "", "1/1")
    private val hex = Cards.invent("Binding Hex", "{1}{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't attack.
    """)
    private val sprite = Cards.invent("Speck Sprite", "{U}", "Creature — Faerie", "", "1/1")
    private val squire = Cards.invent("Pebble Squire", "{1}{U}", "Creature — Human", "", "1/2")
    private val guard = Cards.invent("Hedge Guard", "{2}{U}", "Creature — Human", "", "2/2")
    private val keeper = Cards.invent("Moat Keeper", "{3}{U}", "Creature — Human", "", "2/4")
    private val warden = Cards.invent("Tower Warden", "{4}{U}", "Creature — Human", "", "3/5")
    private val otter = Cards.invent("Seabright Otter", "{1}{U}", "Creature — Otter", "", "2/1")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** With a 2/3 beside it, the life total becomes 6 + 3 = 9 (lost, not gained). */
    // CR 119.5, 208.1
    @Test
    fun lifewardenSetsLifeToTotalToughness() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", ox)
        alice.hand(lifewarden)
        alice.casts(lifewarden)
        playOut()
        expect { alice.life shouldBe 9 }
    }

    /** Two opponents each losing 2 life is no player losing 4: no counter. */
    // CR 119.3, 603.4
    @Test
    fun knightCountsEachPlayerSeparately() = scenario(players = 3) {
        alice.battlefield(knight, "Swamp")
        alice.hand(drain)
        alice.casts(drain)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            knight.counters(p1p1) shouldBe 0
        }
    }

    /** One opponent losing 2 life twice has lost 4 this turn: a counter. */
    // CR 119.3, 603.4
    @Test
    fun knightGetsACounterWhenOnePlayerLostFour() = scenario(players = 3) {
        alice.battlefield(knight, "Swamp", "Swamp")
        alice.hand(drain, tithe)
        alice.casts(drain)
        playOut()
        alice.casts(tithe, target = "bob")
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect {
            bob.life shouldBe 16
            knight.counters(p1p1) shouldBe 1
        }
    }

    /** With every land tapped for the ability, the exiled six-mana creature is still cast this turn, for nothing. */
    // CR 118.9, 611.2a
    @Test
    fun taroCastsAnExiledCardWithoutPaying() = scenario {
        alice.battlefield(taro, "Plains", "Island", "Swamp", "Mountain", "Forest", "Plains", "Island")
        alice.library(colossus, ox, otter, rat)
        alice.activates(taro)
        playOut()
        alice.casts(colossus)
        playOut()
        expect {
            alice.battlefield has colossus
            alice.exile has ox
            alice.exile has otter
            alice.library has rat
        }
    }

    /** Two tokens entering at once trigger once, for two counters. */
    // CR 603.2c, 122.1a
    @Test
    fun championGetsACounterForEachToken() = scenario {
        alice.battlefield(champion, "Plains", "Plains")
        alice.hand(muster)
        alice.casts(muster)
        playOut()
        expect { champion.counters(p1p1) shouldBe 2 }
    }

    /** The hound comes back to the battlefield; the creature sacrificed to cast the spell is already in the graveyard and is the other card. */
    // CR 601.2b, 118.8, 608.2c
    @Test
    fun marrowReturnsOneToBattlefieldAndAnotherToHand() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", lackey)
        alice.hand(marrow)
        alice.graveyard(hound, rat)
        alice.casts(marrow)
        playOut(hound, lackey)
        expect {
            alice.battlefield has hound
            alice.hand has lackey
            alice.graveyard has rat
        }
    }

    /** The opponent's Aura on your creature goes to that opponent's hand; the creature to yours. */
    // CR 303.4, 400.3, 602.5b
    @Test
    fun gateReturnsCreatureAndAnOpponentsAura() = scenario {
        alice.battlefield(gate, "Island", ox)
        bob.battlefield(hex)
        attach(hex, ox)
        alice.activates(gate, target = ox)
        playOut()
        expect {
            alice.hand has ox
            bob.hand has hex
        }
    }

    /** Damage to an opponent with six different mana values in hand (a land's 0 among them): that opponent loses, the other plays on. */
    // CR 202.3, 104.3a, 701.20a
    @Test
    fun ossiruRevealsSixManaValuesAndTheOpponentLoses() = scenario(players = 3) {
        alice.battlefield(ossiru)
        alice.hand("Island", sprite, squire, guard, keeper, warden)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ossiru, defender = "carol")
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            state.player(carol.id).lost shouldBe true
            state.player(bob.id).lost shouldBe false
        }
    }

    /** Two cards share mana value 2: five different values, no loss. */
    // CR 202.3, 608.2c
    @Test
    fun ossiruWithFiveManaValuesDoesNothing() = scenario {
        alice.battlefield(ossiru)
        alice.hand("Island", sprite, squire, otter, keeper, warden)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ossiru)
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            bob.life shouldBe 16
            state.player(bob.id).lost shouldBe false
        }
    }
}
