package arcanum.engine.sets.m20

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals

/** M20 chunk 03c, played: one card of each kind taken from the top six, a creature exiled with its namesakes from the battlefield, hand and
 * graveyard of its controller only, a search for a card named like another creature you control, the next loyalty ability copied twice (and
 * nothing after), and a trigger once for each opponent's spell targeting you and/or your permanents. */
class M20Chunk03cEffectsScenariosTest {
    private val vessa = Cards.invent("Vessa, Zenith Caller", "{R}{W}{B}", "Legendary Creature — Human Cleric", """
        Flying, vigilance
        When Vessa enters, look at the top six cards of your library. You may reveal an Angel card, a Demon card, and/or a Dragon card from among them and put them into your hand. Put the rest on the bottom of your library in a random order.
    """, "3/3")
    private val herald = Cards.invent("Zenith Angel Herald", "{3}{W}", "Creature — Angel", "Flying", "3/3")
    private val sentinel = Cards.invent("Zenith Angel Sentinel", "{4}{W}", "Creature — Angel", "Flying", "4/4")
    private val demon = Cards.invent("Zenith Pit Demon", "{4}{B}", "Creature — Demon", "Flying", "5/5")
    private val wyrm = Cards.invent("Zenith Drake Wyrm", "{4}{R}", "Creature — Dragon", "Flying", "4/4")
    private val erasure = Cards.invent("Phalanx Erasure", "{1}{B}", "Sorcery",
        "Exile target creature an opponent controls with mana value 2 or less and all other creatures that player controls with the same name as that creature. Then that player reveals their hand and exiles all cards with that name from their hand and graveyard.")
    private val footman = Cards.invent("Phalanx Footman", "{1}{W}", "Creature — Human Soldier", "", "2/1")
    private val brute = Cards.invent("Phalanx Brute", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val golem = Cards.invent("Echo Seeker Golem", "{4}", "Artifact Creature — Golem",
        "When this creature enters, you may search your library for a card with the same name as another creature you control, reveal it, put it into your hand, then shuffle.", "3/3")
    private val twin = Cards.invent("Echo Bear Twin", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Echo Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val resonance = Cards.invent("Echoing Resonance", "{2}{R}{R}", "Instant",
        "When you next cast an instant spell, cast a sorcery spell, or activate a loyalty ability this turn, copy that spell or ability twice. You may choose new targets for the copies.")
    private val adept = Cards.invent("Resonance Adept", "{2}{R}", "Legendary Planeswalker — Chandra", "[+1]: Target player loses 1 life.", null)
    private val jab = Cards.invent("Resonance Jab", "{R}", "Instant", "Target player loses 1 life.")
    private val leyline = Cards.invent("Leyline of Cinders", "{2}{R}{R}", "Enchantment", """
        If this card is in your opening hand, you may begin the game with it on the battlefield.
        Whenever you and/or at least one permanent you control becomes the target of a spell or ability an opponent controls, this enchantment deals 2 damage to that player.
    """)
    private val bear = Cards.invent("Cinder Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wolf = Cards.invent("Cinder Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val snare = Cards.invent("Cinder Snare", "{U}", "Instant", "Tap up to two target creatures.")
    private val hex = Cards.invent("Cinder Hex", "{B}", "Instant", "Target player loses 1 life.")

    /** The top six hold two Angels, a Demon and lands, the Dragon is seventh: one Angel and the Demon are taken, the other Angel goes to the
     * bottom. */
    // CR 701.20, 608.2c, 401.4
    @Test
    fun vessaTakesAtMostOneCardOfEachKind() = scenario {
        alice.battlefield("Mountain", "Plains", "Swamp")
        alice.hand(vessa)
        alice.library(herald, sentinel, "Forest", demon, "Island", "Forest", wyrm)
        alice.casts(vessa)
        resolveAll()
        playOut(herald, sentinel, demon, wyrm)
        expect {
            alice.hand has herald
            alice.hand has demon
            alice.hand lacks sentinel
            alice.hand lacks wyrm
            alice.hand.size shouldBe 2
            alice.library.size shouldBe 5
            alice.library.names.first() shouldBe wyrm
        }
    }

    /** Bob's two Footmen leave the battlefield, his Footman cards in hand and graveyard are exiled; Carol's Footman and Bob's other cards stay. */
    // CR 406.2, 201.2, 608.2h, 701.20a
    @Test
    fun erasureExilesTheNamesakesOfThatPlayerOnly() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(erasure)
        bob.battlefield(footman, footman, brute)
        bob.hand(footman, "Forest")
        bob.graveyard(footman)
        carol.battlefield(footman)
        alice.casts(erasure, target = footman)
        playOut()
        expect {
            bob.battlefield lacks footman
            bob.battlefield has brute
            bob.hand lacks footman
            bob.hand has "Forest"
            bob.graveyard lacks footman
            bob.exile.names.count { it == footman } shouldBe 4
            carol.battlefield has footman
        }
    }

    /** Only the Bear Twin shares a name with another creature Alice controls: the Ogre and the second Golem aren't offered. */
    // CR 701.23a, 201.2
    @Test
    fun golemFindsOnlyANamesakeOfAnotherCreature() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", twin)
        alice.hand(golem)
        alice.library(ogre, golem, twin, "Forest")
        alice.casts(golem)
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        val offered = (pending as Decision.ChooseObjects).options.map { state.obj(it)?.let { o -> nameOf(o) } }
        assertEquals(listOf(twin), offered)
        playOut(twin)
        expect {
            alice.hand has twin
            alice.library.size shouldBe 3
        }
    }

    /** The loyalty ability and its two copies each make Bob lose 1 life; the instant after it isn't copied (the delayed trigger is used up). */
    // CR 603.7c, 707.10, 606.4
    @Test
    fun resonanceCopiesTheNextLoyaltyAbilityTwice() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.battlefield(adept, counters = listOf(CounterKind.Loyalty to 3))
        alice.hand(resonance, jab)
        alice.casts(resonance)
        playOut()
        alice.activates(adept, ability = 0, target = "bob")
        playOut("bob")
        expect { bob.life shouldBe 17 }
        alice.casts(jab, target = "bob")
        playOut("bob")
        expect { bob.life shouldBe 16 }
    }

    /** Bob's spell targeting two of Alice's creatures triggers once: 2 damage to Bob, none to Carol. */
    // CR 603.2c, 115.10, 608.2h
    @Test
    fun leylineTriggersOnceForEachOpponentsSpell() = scenario(players = 3) {
        alice.battlefield(leyline, bear, wolf)
        bob.battlefield("Island")
        bob.hand(snare)
        turn(number = 2, active = bob)
        bob.casts(snare, targets = listOf(bear, wolf))
        playOut()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    /** Carol's spell targeting Alice herself: 2 damage to Carol, the spell's controller. */
    // CR 115.10, 608.2h
    @Test
    fun leylineDamagesTheControllerOfASpellTargetingYou() = scenario(players = 3) {
        alice.battlefield(leyline)
        carol.battlefield("Swamp")
        carol.hand(hex)
        turn(number = 3, active = carol)
        carol.casts(hex, target = "alice")
        playOut()
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
            alice.life shouldBe 19
        }
    }

    /** Alice's own spell on her creatures isn't an opponent's: nothing happens. */
    // CR 102.2
    @Test
    fun leylineIgnoresYourOwnSpells() = scenario(players = 3) {
        alice.battlefield(leyline, bear, wolf, "Island")
        alice.hand(snare)
        alice.casts(snare, targets = listOf(bear, wolf))
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }
}
