package arcanum.engine.sets.mh1

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.ownAlternative
import kotlin.test.Test
import kotlin.test.assertEquals

/** MH1 chunk 06b, played: a bounce whose creature's controller pays to copy it at another player's creature (three players), tokens made on
 * an opponent's turn for an exiled red card and sacrificed at their controller's next upkeep only, a search limited by this creature's power
 * as it resolves, a token followed by life loss counting the Spiders, the new token included (three players), and a permanent spell's X doubled
 * on the Stack, an X instant and an ability with {X} in its activation cost copied, an instant without X not. */
class Mh1Chunk06bPaymentsRevealsAndGraveyardCastsScenariosTest {
    private val string = Cards.invent("Thread of Vanishing", "{U}", "Instant",
        "Return target creature to its owner's hand. Then that creature's controller may pay {U}{U}. If the player does, they may copy this spell and may choose a new target for that copy.")
    private val rage = Cards.invent("Surge of Wrath", "{1}{R}{R}", "Instant", """
        If it's not your turn, you may exile a red card from your hand rather than pay this spell's mana cost.
        Create two 3/1 red Elemental creature tokens with trample and haste. Sacrifice those tokens at the beginning of your next upkeep.
    """.trimIndent())
    private val sisay = Cards.invent("Tavira, Skyship Captain", "{2}{W}", "Legendary Creature — Human Soldier", """
        Tavira gets +1/+1 for each color among other legendary permanents you control.
        {W}{U}{B}{R}{G}: Search your library for a legendary permanent card with mana value less than Tavira's power, put that card onto the battlefield, then shuffle.
    """.trimIndent(), "2/2")
    private val rotwidow = Cards.invent("Gravebrood Nest", "{2}{B}{G}", "Creature — Spider", """
        Reach
        {3}{B}{G}, Exile a creature card from your graveyard: Create a 1/2 green Spider creature token with reach, then each opponent loses 1 life for each Spider you control.
    """.trimIndent(), "2/4")
    private val otter = Cards.invent("Tidecrest Otter", "{1}{U}", "Creature — Otter", "", "2/2")
    private val heron = Cards.invent("Marsh Heron", "{1}{G}", "Creature — Bird", "", "1/2")
    private val wilda = Cards.invent("Wilda, Grove Warden", "{G}", "Legendary Creature — Elf", "", "1/1")
    private val spyglass = Cards.invent("Orrin's Spyglass", "{1}", "Legendary Artifact", "")
    private val compass = Cards.invent("Orrin's Compass", "{2}", "Legendary Artifact", "")
    private val lantern = Cards.invent("Orrin's Lantern", "{3}", "Legendary Artifact", "")
    private val pup = Cards.invent("Emberling Pup", "{R}", "Creature — Elemental", "", "1/1")
    private val whelp = Cards.invent("Ossuary Whelp", "{1}{B}", "Creature — Dog", "", "2/1")
    private val flourishing = Cards.invent("Teeming Spiral Sigil", "{2}{G}", "Enchantment", """
        Whenever you cast a permanent spell with a mana cost that contains {X}, double the value of X.
        Whenever you cast an instant or sorcery spell or activate an ability, if that spell's mana cost or that ability's activation cost contains {X}, copy that spell or ability. You may choose new targets for the copy.
    """.trimIndent())
    private val hydra = Cards.invent("Spiralback Hydra", "{X}{G}", "Creature — Hydra", "This creature enters with X +1/+1 counters on it.", "0/0")
    private val torrent = Cards.invent("Kindled Torrent", "{X}{R}", "Instant", "Kindled Torrent deals X damage to any target.")
    private val rod = Cards.invent("Emberwrought Rod", "{2}", "Artifact", "{X}, {T}: This artifact deals X damage to any target.")
    private val flick = Cards.invent("Ember Snap", "{R}", "Instant", "Ember Snap deals 1 damage to any target.")

    /** Bob pays {U}{U} and copies it at Carol's creature; Carol, with no blue mana, doesn't pay: both creatures are back in hand. */
    // CR 608.2h (the creature's controller as it last existed), 118.12, 707.10 (the copy is Bob's), 707.10c (its new target)
    @Test
    fun stringLetsTheReturnedCreaturesControllerCopyIt() = scenario(players = 3) {
        alice.battlefield("Island")
        alice.hand(string)
        bob.battlefield(otter, "Island", "Island")
        carol.battlefield(heron)
        alice.casts(string, target = otter)
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        answer(Answer.Targets(listOf(target(heron))))
        resolveAll()
        // Carol can't pay {U}{U}: asked at most with only "no" accepted
        (pending as? Decision.May)?.let { carols ->
            assertEquals(carol.id, carols.player)
            assertEquals(false, carols.payable)
            answer(Answer.YesNo(false))
        }
        resolveAll()
        expect {
            bob.hand has otter
            carol.hand has heron
            state.stack.isEmpty() shouldBe true
        }
    }

    /** Cast on Bob's turn for a red card: the tokens stay through Carol's upkeep and are sacrificed at Alice's next upkeep. */
    // CR 118.9 (alternative cost), 603.7b (a delayed trigger once, at your next upkeep), 701.21a
    @Test
    fun rageTokensAreSacrificedAtYourNextUpkeep() = scenario(players = 3) {
        alice.hand(rage, pup)
        alice.library("Island", "Island")
        bob.library("Forest", "Forest")
        carol.library("Plains", "Plains")
        turn(number = 2, active = bob, priority = alice)
        alice.casts(rage, way = ownAlternative(rage), choosing = listOf(pup))
        resolveAll()
        expect {
            alice.exile has pup
            alice.battlefield.names.count { it == "Elemental Token" } shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { alice.battlefield.names.count { it == "Elemental Token" } shouldBe 2 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect { alice.battlefield.names.count { it == "Elemental Token" } shouldBe 0 }
    }

    /** With a green legendary creature, it is 3/3: only legendary permanent cards with mana value 2 or less are found. */
    // CR 105.2, 608.2h (its power as the ability resolves), 701.23a, 202.3
    @Test
    fun sisaySearchesBelowItsPower() = scenario {
        alice.battlefield(sisay, wilda, "Plains", "Island", "Swamp", "Mountain", "Forest")
        alice.library(spyglass, compass, lantern)
        expect { sisay.power shouldBe 3 }
        alice.activates(sisay)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(spyglass), card(compass)), choice.options.toSet())
        alice.chooses(compass)
        resolveAll()
        expect { compass.zone shouldBe Zone.Battlefield }
    }

    /** The new token makes two Spiders: each opponent loses 2 life, Alice none. */
    // CR 602.2 (the exile is part of the cost), 608.2c (counted after the token is created), 102.2
    @Test
    fun rotwidowCountsTheNewSpider() = scenario(players = 3) {
        alice.battlefield(rotwidow, "Swamp", "Forest", "Swamp", "Swamp", "Swamp")
        alice.graveyard(whelp)
        alice.activates(rotwidow)
        resolveAll()
        expect {
            alice.exile has whelp
            "Spider Token".zone shouldBe Zone.Battlefield
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 20
        }
    }

    /** X = 2 doubled to 4 on the Stack: the creature enters with four counters, for three mana paid. */
    // CR 107.3, 107.3m (what it enters with follows the spell's X), 202.3e
    @Test
    fun flourishingDoublesXOfAPermanentSpell() = scenario {
        alice.battlefield(flourishing, "Forest", "Forest", "Forest")
        alice.hand(hydra)
        alice.casts(hydra, x = 2)
        resolveAll()
        expect {
            hydra.counters(arcanum.api.CounterKind.PowerToughness(1, 1)) shouldBe 4
            hydra.power shouldBe 4
        }
    }

    /** An X instant aimed at Bob is copied, the copy aimed at Carol with the same X; an instant without X isn't copied. */
    // CR 603.2, 707.10 (the copy keeps X), 707.10c (a new target)
    @Test
    fun flourishingCopiesAnXInstantOnly() = scenario(players = 3) {
        alice.battlefield(flourishing, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(torrent, flick)
        alice.casts(torrent, target = "bob", x = 2)
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        answer(Answer.Targets(listOf(arcanum.engine.state.TargetRef.Player(carol.id))))
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
        alice.casts(flick, target = "bob")
        expect { state.stack.size shouldBe 1 }
        resolveAll()
        expect { bob.life shouldBe 17 }
    }

    /** An activated ability with {X} in its cost is copied too: X = 1, two damage in all to Bob. */
    // CR 602.1a, 707.10 (a copy of an activated ability isn't activated), 107.3k
    @Test
    fun flourishingCopiesAnAbilityWithXInItsCost() = scenario {
        alice.battlefield(flourishing, rod, "Mountain")
        alice.activates(rod, target = "bob", x = 1)
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(false))
        resolveAll()
        expect { bob.life shouldBe 18 }
    }
}
