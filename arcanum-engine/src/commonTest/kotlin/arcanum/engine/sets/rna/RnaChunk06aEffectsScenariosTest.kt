package arcanum.engine.sets.rna

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** RNA chunk 06a, played: a creature whose base power and toughness become twice a revealed creature card's until its controller's next turn
 * (and stay as they are when no creature card is revealed); a +1/+1 counter moved between two creatures you control, the activating creature
 * one of them, and kept when the other target is gone; a number of counters counted once for a can't-block that judges the creatures as the
 * turn goes on; tokens only for the permanents a "destroy all" destroyed, each for its controller; and damage to the player or planeswalker
 * an attacker attacks, from an enchantment watching small attackers and from a creature as it becomes blocked.
 * The other cards are mechanically the same as tested ones (mana of a type a land could produce, a token count of cards named so in your
 * graveyard). */
class RnaChunk06aEffectsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val amplifire = Cards.invent("Rna06 Doubling Flame", "{2}{R}{R}", "Creature — Elemental", """
        At the beginning of your upkeep, reveal cards from the top of your library until you reveal a creature card. Until your next turn, this creature's base power becomes twice that card's power and its base toughness becomes twice that card's toughness. Put the revealed cards on the bottom of your library in a random order.
    """, "1/1")
    private val brute = Cards.invent("Rna06 Hill Brute", "{2}{R}", "Creature — Ogre", "", "3/2")
    private val guildmage = Cards.invent("Rna06 Combine Adept", "{G}{U}", "Creature — Merfolk Wizard", """
        {1}{G}, {T}: This turn, each creature you control enters with an additional +1/+1 counter on it.
        {1}{U}, {T}: Move a +1/+1 counter from target creature you control onto another target creature you control.
    """, "2/2")
    private val cub = Cards.invent("Rna06 Grove Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val sprite = Cards.invent("Rna06 Glade Sprite", "{G}", "Creature — Faerie", "", "1/1")
    private val jab = Cards.invent("Rna06 Spark Jab", "{R}", "Instant", "Rna06 Spark Jab deals 3 damage to target creature.")
    private val ruin = Cards.invent("Rna06 Rumbling Wreck", "{5}{R}", "Creature — Elemental", """
        When this creature enters, count the number of +1/+1 counters on creatures you control. Creatures your opponents control with power less than or equal to that number can't block this turn.
    """, "6/6")
    private val growth = Cards.invent("Rna06 Growth Touch", "{1}", "Instant", "Put a +1/+1 counter on target creature.")
    private val wither = Cards.invent("Rna06 Wither Touch", "{1}", "Instant", "Target creature gets -1/-0 until end of turn.")
    private val raider = Cards.invent("Rna06 Ash Raider", "{1}{R}", "Creature — Human Warrior", "", "2/2")
    private val tinSentry = Cards.invent("Rna06 Tin Sentry", "{1}{W}", "Creature — Soldier", "", "2/2")
    private val ironSentry = Cards.invent("Rna06 Iron Sentry", "{2}{W}", "Creature — Soldier", "", "3/3")
    private val rampage = Cards.invent("Rna06 Clan Rampage", "{3}{G}", "Instant",
        "Destroy all artifacts and enchantments. For each permanent destroyed this way, its controller creates a 3/3 green Centaur creature token.")
    private val idol = Cards.invent("Rna06 Brass Idol", "{2}", "Artifact", "")
    private val agelessIdol = Cards.invent("Rna06 Ageless Idol", "{3}", "Artifact", "Indestructible")
    private val totem = Cards.invent("Rna06 Ward Totem", "{1}{W}", "Enchantment", "")
    private val cavalcade = Cards.invent("Rna06 Calamity Parade", "{1}{R}", "Enchantment",
        "Whenever a creature you control with power 1 or less attacks, this enchantment deals 1 damage to the player or planeswalker that creature is attacking.")
    private val runner = Cards.invent("Rna06 Goblin Runner", "{R}", "Creature — Goblin", "", "1/1")
    private val sneak = Cards.invent("Rna06 Goblin Sneak", "{R}", "Creature — Goblin", "", "1/1")
    private val vessa = Cards.invent("Rna06 Vessa, Watchful", "{2}{W}", "Legendary Planeswalker — Teferi", "[+1]: You gain 1 life.", loyalty = "4")
    private val roustabout = Cards.invent("Rna06 Carnival Bruiser", "{1}{B}{R}", "Creature — Ogre Warrior",
        "Whenever this creature becomes blocked, it deals 1 damage to the player or planeswalker it's attacking.", "3/2")

    /** The first creature card revealed is a 3/2: twice that is 6/4 until Alice's next turn, Bob's turn included; the revealed land and the
     * creature card go to the bottom, the card below them is now on top. */
    // CR 701.20a, 613.4b (layer 7b), 608.2h (the card's power and toughness as the ability resolves), 611.2a
    @Test
    fun amplifireBecomesTwiceTheRevealedCreatureUntilItsNextTurn() = scenario {
        alice.battlefield(amplifire)
        alice.library("Mountain", brute, "Island", "Island")
        bob.library("Plains", "Plains")
        turn(number = 3, step = TurnStep.Upkeep)
        beginStep(TurnStep.Upkeep)
        resolveAll()
        expect {
            amplifire.power shouldBe 6
            amplifire.toughness shouldBe 4
            alice.library.names.first() shouldBe "Island"
            alice.library.names.takeLast(2).toSet() shouldBe setOf("Mountain", brute)
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect {
            amplifire.power shouldBe 6
            amplifire.toughness shouldBe 4
        }
    }

    /** No creature card in the library: "that card" is undefined, so Amplifire keeps its 1/1 (it doesn't become 0/0 and die); every revealed card
     * goes back to the bottom. */
    // CR 701.20a, 608.2h; rulings register: an undefined "that card" changes nothing
    @Test
    fun amplifireRevealingNoCreatureCardStaysAsItIs() = scenario {
        alice.battlefield(amplifire)
        alice.library("Mountain", "Island")
        bob.library("Plains", "Plains")
        turn(number = 3, step = TurnStep.Upkeep)
        beginStep(TurnStep.Upkeep)
        resolveAll()
        expect {
            amplifire.zone shouldBe Zone.Battlefield
            amplifire.power shouldBe 1
            amplifire.toughness shouldBe 1
            alice.library.size shouldBe 2
        }
    }

    /** "Another target creature you control" is another than the first target: the activating creature itself may take the counter. */
    // CR 115.3, 122.5
    @Test
    fun guildmageMovesACounterOntoItself() = scenario {
        alice.battlefield("Island", "Island", guildmage)
        alice.battlefield(cub, counters = listOf(p1p1 to 1))
        alice.activates(guildmage, ability = 1, targets = listOf(cub, guildmage))
        resolveAll()
        expect {
            cub.counters(p1p1) shouldBe 0
            guildmage.counters(p1p1) shouldBe 1
        }
    }

    /** The creature that would take the counter dies in response: the counter can't be moved, so the first creature keeps it. */
    // CR 122.5, 608.2b
    @Test
    fun guildmageKeepsTheCounterWhenTheOtherTargetIsGone() = scenario {
        alice.battlefield("Island", "Island", "Mountain", "Mountain", guildmage, sprite)
        alice.battlefield(cub, counters = listOf(p1p1 to 1))
        alice.hand(jab)
        alice.activates(guildmage, ability = 1, targets = listOf(cub, sprite))
        alice.casts(jab, target = sprite)
        resolveAll()
        expect {
            alice.graveyard has sprite
            cub.counters(p1p1) shouldBe 1
        }
    }

    /** Two counters as the trigger resolves: Carol (an opponent too) can't block with her 2/2; a counter put afterwards doesn't raise the number,
     * so her 3/3 still can block. */
    // CR 608.2h, 611.2d (the number counted once), 509.1a
    @Test
    fun ruinCountsTheCountersOnceAsItResolves() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", raider)
        alice.battlefield(cub, counters = listOf(p1p1 to 2))
        alice.hand(ruin, growth)
        carol.battlefield(tinSentry, ironSentry)
        alice.casts(ruin)
        resolveAll()
        alice.casts(growth, target = cub)
        resolveAll()
        expect { cub.counters(p1p1) shouldBe 3 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { carol.blocks(tinSentry to raider) }
        carol.blocks(ironSentry to raider)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has raider
            carol.life shouldBe 20
        }
    }

    /** The can't-block is a rule for the rest of the turn, not a list of creatures fixed as it resolved: Bob's 3/3 shrunk to power 2 afterwards
     * can't block either. */
    // CR 611.2c
    @Test
    fun ruinJudgesTheOpponentsCreaturesAsTheTurnGoesOn() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", raider)
        alice.battlefield(cub, counters = listOf(p1p1 to 2))
        alice.hand(ruin, wither)
        bob.battlefield(ironSentry)
        alice.casts(ruin)
        resolveAll()
        alice.casts(wither, target = ironSentry)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(ironSentry to raider) }
    }

    /** Alice's artifact and Bob's enchantment are destroyed: a Centaur for each of them, under its own controller; Carol's indestructible artifact
     * isn't destroyed, so she gets none. */
    // CR 701.8a, 702.12b (indestructible), 608.2h, 111.2
    @Test
    fun rampageGivesEachDestroyedPermanentsControllerACentaur() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", idol)
        alice.hand(rampage)
        bob.battlefield(totem)
        carol.battlefield(agelessIdol)
        alice.casts(rampage)
        resolveAll()
        expect {
            alice.graveyard has idol
            bob.graveyard has totem
            carol.battlefield has agelessIdol
            alice.battlefield.names.count { it == "Centaur Token" } shouldBe 1
            bob.battlefield.names.count { it == "Centaur Token" } shouldBe 1
            carol.battlefield.names.count { it == "Centaur Token" } shouldBe 0
        }
    }

    /** Two 1/1s attack, one Bob and one Carol's planeswalker: each trigger damages what its own attacker attacks; the 2/2 attacking Bob triggers
     * nothing. */
    // CR 508.1, 603.2 (one trigger per attacker with power 1 or less), 506.3, 120.3c
    @Test
    fun cavalcadeDamagesWhatEachSmallAttackerAttacks() = scenario(players = 3) {
        alice.battlefield(cavalcade, runner, sneak, cub)
        carol.battlefield(vessa, counters = listOf(CounterKind.Loyalty to 4))
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(runner), TargetRef.Player(bob.id)), Attack(card(sneak), TargetRef.Object(card(vessa))),
            Attack(card(cub), TargetRef.Player(bob.id)))))
        resolveAll()
        expect {
            bob.life shouldBe 19
            vessa.counters(CounterKind.Loyalty) shouldBe 3
            carol.life shouldBe 20
        }
    }

    /** Blocked while attacking Carol's planeswalker: the planeswalker takes the 1 damage, not Carol or Bob. */
    // CR 509.1h, 509.3c, 506.4 (still attacking it once blocked), 120.3c
    @Test
    fun roustaboutDamagesThePlaneswalkerItAttacksWhenBlocked() = scenario(players = 3) {
        alice.battlefield(roustabout)
        carol.battlefield(vessa, counters = listOf(CounterKind.Loyalty to 4))
        carol.battlefield(ironSentry)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(roustabout, defender = vessa)
        advanceTo(TurnStep.DeclareBlockers)
        carol.blocks(ironSentry to roustabout)
        resolveAll()
        expect {
            vessa.counters(CounterKind.Loyalty) shouldBe 3
            carol.life shouldBe 20
            bob.life shouldBe 20
        }
    }
}
