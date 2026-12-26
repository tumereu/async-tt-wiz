package arcanum.engine.sets.hou

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Hour of Devastation chunk 05 in play: the damaged player discarding as many cards as the combat damage (3 players); an eternalize cost with a
 * discard, refused without a card to discard, and the 4/4 black Zombie token's enters trigger reading its power (life, draws); a creature that
 * can't block chosen by this creature's power, the token's 4, also once the token is destroyed (its last known power); vigilance and
 * deathtouch while any creature has a -1/-1 counter; the Liliana check after a destroy, indestructible too (3 players); a planeswalker's free
 * cast later in the turn and each opponent exiling two cards from hand (3 players); a God exiled with the cards of its name in its controller's
 * hand (3 players). */
class HouChunk05EternalizeScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val m1m1 = CounterKind.PowerToughness(-1, -1)

    private val thief = Cards.invent("Slumber Thief", "{2}{B}", "Creature — Human Wizard", """
        Menace
        Whenever this creature deals combat damage to a player, that player discards that many cards.
        Eternalize {4}{B}{B} ({4}{B}{B}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Human Wizard with no mana cost. Eternalize only as a sorcery.)
    """.trimIndent(), "1/2")
    private val khenra = Cards.invent("Quakestride Khenra", "{1}{R}", "Creature — Jackal Warrior", """
        Haste
        When this creature enters, target creature with power less than or equal to this creature's power can't block this turn.
        Eternalize {4}{R}{R} ({4}{R}{R}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Jackal Warrior with no mana cost. Eternalize only as a sorcery.)
    """.trimIndent(), "2/1")
    private val lasher = Cards.invent("Coiling Lasher", "{2}{U}", "Creature — Snake Warrior", """
        {U}: This creature gets +1/-1 until end of turn.
        Eternalize—{3}{U}{U}, Discard a card. ({3}{U}{U}, Discard a card, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Snake Warrior with no mana cost. Eternalize only as a sorcery.)
    """.trimIndent(), "2/2")
    private val champion = Cards.invent("Dawnscorch Champion", "{2}{W}", "Creature — Human Wizard", """
        When this creature enters, you gain life equal to its power.
        Eternalize—{2}{W}{W}, Discard a card. ({2}{W}{W}, Discard a card, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Human Wizard with no mana cost. Eternalize only as a sorcery.)
    """.trimIndent(), "2/3")
    private val paragon = Cards.invent("Paragon of Insight", "{2}{U}", "Creature — Snake Wizard", """
        When this creature enters, you may draw cards equal to its power. If you do, discard two cards.
        Eternalize {5}{U}{U} ({5}{U}{U}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Snake Wizard with no mana cost. Eternalize only as a sorcery.)
    """.trimIndent(), "2/1")
    private val stalker = Cards.invent("Patient Stalker", "{2}{G}{G}", "Creature — Crocodile",
        "As long as a creature has a -1/-1 counter on it, this creature has vigilance and deathtouch.", "4/4")
    private val downfall = Cards.invent("Necromancer's Downfall", "{B}", "Sorcery",
        "Destroy target black creature or black planeswalker. If that permanent was a Liliana planeswalker, her controller loses 3 life.")
    private val vorthax = Cards.invent("Vorthax, God-Tyrant", "{4}{U}{B}{R}", "Legendary Planeswalker — Bolas", """
        [+2]: Target opponent exiles cards from the top of their library until they exile a nonland card. Until end of turn, you may cast that card without paying its mana cost.
        [+1]: Each opponent exiles two cards from their hand.
        [−4]: Vorthax deals 7 damage to target opponent, creature an opponent controls, or planeswalker an opponent controls.
        [−12]: Exile each nonland permanent your opponents control.
    """.trimIndent(), loyalty = "7")
    private val hour = Cards.invent("Hour of Exaltation", "{3}{B}", "Instant",
        "Exile target creature. If that creature was a God, its controller reveals their hand and exiles all cards from it with the same name as that creature.")

    private val bolt = Cards.invent("Hou05 Searing Bolt", "{R}", "Instant", "Hou05 Searing Bolt deals 2 damage to target creature.")
    private val verdict = Cards.invent("Hou05 Final Verdict", "{1}{B}", "Instant", "Destroy target creature.")
    private val bear = Cards.invent("Hou05 Moss Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hou05 Hill Ogre", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val giant = Cards.invent("Hou05 Stone Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val liliana = Cards.invent("Hou05 Liliana, Grave Mourner", "{2}{B}{B}", "Legendary Planeswalker — Liliana", "[+1]: You gain 1 life.", loyalty = "3")
    private val unbrokenLiliana = Cards.invent("Hou05 Liliana, the Unbroken", "{2}{B}{B}", "Legendary Planeswalker — Liliana", """
        Indestructible
        [+1]: You gain 1 life.
    """.trimIndent(), loyalty = "3")
    private val prowler = Cards.invent("Hou05 Night Prowler", "{1}{B}", "Creature — Horror", "", "2/2")
    private val insight = Cards.invent("Hou05 Borrowed Insight", "{3}{U}", "Sorcery", "Draw two cards.")
    private val deity = Cards.invent("Hou05 Scarab Deity", "{3}{B}{B}", "Legendary Creature — God", "", "5/5")

    // CR 702.111b (menace: no single blocker), 510.2 + 603.2 (combat damage to a player), 120.3 + 608.2h ("that many": the 3 damage dealt to
    // that player), 701.9b (that player chooses the cards); only the player it damaged discards
    @Test
    fun thiefMakesTheDamagedPlayerDiscardAsManyAsTheDamage() = scenario(players = 3) {
        alice.battlefield(thief, counters = listOf(p1p1 to 2))
        bob.hand("Plains", "Island", "Swamp", "Mountain")
        carol.hand("Plains", "Island", "Swamp", "Mountain")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(thief, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        playOut("Plains", "Island", "Swamp")
        expect {
            bob.life shouldBe 17
            bob.hand.size shouldBe 1
            bob.hand has "Mountain"
            bob.graveyard.size shouldBe 3
            carol.hand.size shouldBe 4
        }
    }

    // CR 702.129a (the cost: mana, a discard and exiling this card from the graveyard; the token is a copy except a 4/4 black Zombie with no
    // mana cost, CR 707.9b), 603.6a + 608.2h (the token's enters trigger reads its power: 4)
    @Test
    fun eternalizedChampionDiscardsAndItsTokenGainsFourLife() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.graveyard(champion)
        alice.hand("Swamp")
        alice.activates(champion, ability = 0, choosing = listOf("Swamp"))
        playOut()
        val token = CardRef(tokens(champion).single(), "token")
        expect {
            alice.life shouldBe 24
            alice.hand.size shouldBe 0
            alice.graveyard has "Swamp"
            alice.exile has champion
            token.power shouldBe 4
            token.toughness shouldBe 4
            token.colors shouldBe listOf(Color.Black)
            token.view.characteristics!!.manaCost shouldBe null
            assertTrue(listOf("Zombie", "Human", "Wizard").all { token.view.characteristics!!.hasSubtype(Subtype(it)) })
        }
    }

    // CR 702.129a, 602.2b + 601.2h (a cost that can't be paid: no card in hand to discard)
    @Test
    fun lasherCantBeEternalizedWithoutACardToDiscard() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.graveyard(lasher)
        assertFailsWith<IllegalArgumentException> { alice.activates(lasher, ability = 1) }
    }

    // CR 702.129a + 707.9b (the token is 4/4), 603.6a + 608.2h (it draws as many cards as its power then: four), 608.2c (then discards two)
    @Test
    fun eternalizedParagonDrawsFourThenDiscardsTwo() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.graveyard(paragon)
        alice.library("Swamp", "Swamp", "Forest", "Forest", "Mountain")
        alice.activates(paragon, ability = 0)
        playOut("Swamp", "Swamp")
        expect {
            alice.hand.size shouldBe 2
            alice.hand has "Forest"
            alice.graveyard.size shouldBe 2
            alice.library.size shouldBe 1
        }
    }

    // CR 702.129a + 707.9b (the token is 4/4), 603.3d + 115.1 (a target with power less than or equal to its power: 4, not 5), 509.1b + 611.2a
    // (that creature can't block this turn)
    @Test
    fun eternalizedKhenraStopsACreatureWithPowerFourFromBlocking() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.graveyard(khenra)
        bob.battlefield(ogre, giant)
        alice.activates(khenra, ability = 0)
        allPass()
        val offered = decision<Decision.Targets>().options
        assertTrue(target(ogre) in offered)
        assertFalse(target(giant) in offered)
        answer(Answer.Targets(listOf(target(ogre))))
        playOut()
        expect {
            ogre hasMechanic { it is Mechanic.CantBlock }
            giant lacksMechanic { it is Mechanic.CantBlock }
        }
    }

    // CR 608.2b (the target checked again as the ability resolves), 113.7a + 608.2h (against this creature's power as it last existed: the
    // destroyed token has ceased to exist, CR 704.5d, its power was 4), 509.1b
    @Test
    fun khenraJudgesItsTargetByItsLastKnownPower() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Swamp", "Swamp")
        alice.graveyard(khenra)
        alice.hand(verdict)
        bob.battlefield(ogre)
        alice.activates(khenra, ability = 0,
            paying = listOf("Mountain", "Mountain#1", "Mountain#2", "Mountain#3", "Mountain#4", "Mountain#5"))
        allPass()
        answer(Answer.Targets(listOf(target(ogre))))
        alice.casts(verdict, target = khenra, paying = listOf("Swamp", "Swamp#1"))
        allPass()
        assertTrue(tokens(khenra).isEmpty())
        allPass()
        expect { ogre hasMechanic { it is Mechanic.CantBlock } }
    }

    // CR 611.3a (checked continuously), 122.1: a -1/-1 counter on any creature, an opponent's too; none once that creature is gone
    @Test
    fun stalkerHasVigilanceAndDeathtouchWhileACreatureHasAMinusOneCounter() = scenario {
        alice.battlefield(stalker, "Mountain")
        alice.hand(bolt)
        bob.battlefield(bear, counters = listOf(m1m1 to 1))
        expect {
            stalker hasKeyword Keyword.Vigilance.kind
            stalker hasKeyword Keyword.Deathtouch.kind
        }
        alice.casts(bolt, target = bear)
        allPass()
        expect {
            bob.graveyard has bear
            stalker lacksKeyword Keyword.Vigilance.kind
            stalker lacksKeyword Keyword.Deathtouch.kind
        }
    }

    // CR 701.8a, 205.3j, 608.2h (that permanent was a Liliana planeswalker; her controller as she last existed loses 3 life), 119.3: no one else
    @Test
    fun downfallOnALilianaCostsHerControllerThreeLife() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(downfall)
        carol.battlefield(liliana, counters = listOf(CounterKind.Loyalty to 3))
        alice.casts(downfall, target = liliana)
        allPass()
        expect {
            carol.graveyard has liliana
            carol.life shouldBe 17
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 702.12b (indestructible: not destroyed), 608.2h ("was a Liliana planeswalker" asks what it is, not whether it was destroyed)
    @Test
    fun downfallOnAnIndestructibleLilianaStillCostsLife() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(downfall)
        carol.battlefield(unbrokenLiliana, counters = listOf(CounterKind.Loyalty to 3))
        alice.casts(downfall, target = unbrokenLiliana)
        allPass()
        expect {
            carol.battlefield has unbrokenLiliana
            carol.life shouldBe 17
        }
    }

    // CR 701.8a, 608.2h: a black creature that isn't a Liliana planeswalker is destroyed and costs no life
    @Test
    fun downfallOnAnotherBlackCreatureCostsNoLife() = scenario {
        alice.battlefield("Swamp")
        alice.hand(downfall)
        bob.battlefield(prowler)
        alice.casts(downfall, target = prowler)
        allPass()
        expect {
            bob.graveyard has prowler
            bob.life shouldBe 20
        }
    }

    // CR 606.3, 701.13a (exiled from the top until a nonland card), 611.2a + 118.9 (until end of turn its controller may cast it without paying
    // its mana cost: later in the turn, not only as the ability resolves), 400.3 (the cast card goes to its owner's graveyard)
    @Test
    fun vorthaxLetsYouCastTheExiledCardForFreeLaterThisTurn() = scenario {
        alice.battlefield(vorthax, counters = listOf(CounterKind.Loyalty to 7))
        alice.library("Plains", "Plains", "Plains")
        bob.library("Island", "Island", insight, "Island")
        alice.activates(vorthax, ability = 0, target = "bob")
        allPass()
        expect {
            bob.exile has insight
            bob.exile.size shouldBe 3
            vorthax.counters(CounterKind.Loyalty) shouldBe 9
        }
        alice.casts(insight, way = permitted(insight))
        allPass()
        expect {
            alice.hand.size shouldBe 2
            bob.graveyard has insight
        }
    }

    // CR 606.3, 609.3 + 701.13a (each opponent exiles two cards of their own choice from their hand; one with a single card exiles it)
    @Test
    fun vorthaxMakesEachOpponentExileTwoCardsFromHand() = scenario(players = 3) {
        alice.battlefield(vorthax, counters = listOf(CounterKind.Loyalty to 7))
        alice.hand("Plains")
        bob.hand("Island", "Swamp", "Mountain")
        carol.hand("Forest")
        alice.activates(vorthax, ability = 1)
        allPass()
        playOut("Island", "Swamp")
        expect {
            bob.hand.size shouldBe 1
            bob.hand has "Mountain"
            bob.exile.size shouldBe 2
            carol.hand.size shouldBe 0
            carol.exile has "Forest"
            alice.hand.size shouldBe 1
            vorthax.counters(CounterKind.Loyalty) shouldBe 8
        }
    }

    // CR 701.13a, 608.2h (that creature was a God; its controller and name as it last existed), 701.20a, 201.2: every card of that name in that
    // player's hand is exiled, none of another player's
    @Test
    fun hourExilesTheGodAndItsNamesakesFromItsControllersHand() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(hour)
        bob.battlefield(deity)
        bob.hand(deity, "Island")
        carol.hand(deity)
        alice.casts(hour, target = deity)
        allPass()
        expect {
            bob.exile.size shouldBe 2
            bob.hand.size shouldBe 1
            bob.hand has "Island"
            carol.hand.size shouldBe 1
        }
    }

    // CR 608.2h: a creature that wasn't a God is exiled alone, its controller's hand untouched
    @Test
    fun hourExilesAnotherCreatureAlone() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(hour)
        bob.battlefield(bear)
        bob.hand(bear)
        alice.casts(hour, target = bear)
        allPass()
        expect {
            bob.exile.size shouldBe 1
            bob.hand.size shouldBe 1
        }
    }
}
