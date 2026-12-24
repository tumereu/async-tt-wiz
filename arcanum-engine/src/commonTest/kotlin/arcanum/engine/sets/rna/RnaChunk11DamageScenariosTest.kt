package arcanum.engine.sets.rna

import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** RNA chunk 11, played: an opponent's noncreature spell punished (three players), a target opponent and up to one target creature or
 * planeswalker, and a free cast of a spell with mana value X or less: a split card's half and an Adventure judged as the spell they would
 * be, a sorcery half cast during another player's turn. The other cards' shapes are played elsewhere (RVR's Cindervines sacrifice and
 * Ill-Gotten Inheritance, FDN's Thrash); their parser tests are in RnaChunk11DamageTest. */
class RnaChunk11DamageScenariosTest {
    private val vines = Cards.invent("Rna11 Emberbriar Vines", "{R}{G}", "Enchantment", """
        Whenever an opponent casts a noncreature spell, this enchantment deals 1 damage to that player.
        {1}, Sacrifice this enchantment: Destroy target artifact or enchantment. This enchantment deals 2 damage to that permanent's controller.
    """)
    private val wheeler = Cards.invent("Rna11 Cultist Flamewheeler", "{B}{B}{R}{R}", "Creature — Human Rogue",
        "When this creature enters, it deals 2 damage to target opponent and 2 damage to up to one target creature or planeswalker.", "4/3")
    private val mastery = Cards.invent("Rna11 Voltaic Mastery", "{X}{R}{R}", "Instant",
        "Rna11 Voltaic Mastery deals X damage to any target. You may cast a spell with mana value X or less from your hand without paying its mana cost.")
    private val revelry = Cards.inventFaces("Split",
        face("Rna11 Revelry", "{B/R}", "Instant",
            "Rna11 Revelry deals 1 damage to target creature or planeswalker and 1 damage to that permanent's controller.", null, null, null),
        face("Rna11 Ravage", "{2}{B}{R}", "Sorcery", "Rna11 Ravage deals 3 damage to target opponent. That player discards two cards.", null, null, null))
    private val squire = Cards.inventFaces("Adventure",
        face("Rna11 Taproot Squire", "{3}{G}", "Creature — Human Knight", "", "4/4", null, null),
        face("Rna11 Hearthsong", "{G}", "Sorcery — Adventure", "You gain 3 life.", null, null, null))
    private val bear = Cards.invent("Rna11 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val tonic = Cards.invent("Rna11 Tonic", "{W}", "Instant", "You gain 2 life.")
    private val trinket = Cards.invent("Rna11 Brass Trinket", "{1}", "Artifact", "")
    private val note1 = Cards.invent("Rna11 Note A", "{U}", "Sorcery", "")
    private val note2 = Cards.invent("Rna11 Note B", "{U}", "Sorcery", "")

    /** The faces (options) offered when the free cast asks which to cast, or none when it asks nothing. */
    private fun Scenario.halvesOffered(): List<String> = (pending as? Decision.ChooseOption)?.options ?: emptyList()

    // CR 603.2, 603.3: each opponent's noncreature spell (Carol's instant, Bob's artifact on his turn) costs that player 1, the spell's
    // caster being "that player"; Bob's creature spell triggers nothing
    @Test
    fun vinesPunishEachOpponentsNoncreatureSpell() = scenario(players = 3) {
        alice.battlefield(vines)
        bob.hand(bear, trinket)
        carol.hand(tonic)
        turn(number = 2, active = bob, priority = carol)
        carol.castsWithoutCosts(tonic)
        resolveAll()
        expect {
            carol.life shouldBe 21
            bob.life shouldBe 20
        }
        bob.castsWithoutCosts(bear)
        resolveAll()
        expect { bob.life shouldBe 20 }
        bob.castsWithoutCosts(trinket)
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 21
            alice.life shouldBe 20
        }
    }

    // CR 603.3d, 115.1: the trigger targets one opponent (Carol here) and up to one creature or planeswalker (Bob's bear)
    @Test
    fun wheelerHitsTheChosenOpponentAndCreature() = scenario(players = 3) {
        bob.battlefield(bear)
        alice.hand(wheeler)
        alice.castsWithoutCosts(wheeler)
        playOut("carol", bear)
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
            bob.graveyard has bear
        }
    }

    // CR 601.2c: "up to one" target may be none: the opponent alone takes the damage
    @Test
    fun wheelerWithNoCreatureChosen() = scenario(players = 3) {
        bob.battlefield(bear)
        alice.hand(wheeler)
        alice.castsWithoutCosts(wheeler)
        playOut("bob")
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 20
            bob.battlefield has bear
        }
    }

    /** Audit (unsure) of the free cast, a false alarm: the split card (mana value 5 in the hand) is cast as its half of mana value 1. */
    // CR 709.3a: only the chosen half is evaluated to see if it can be cast (mana value X = 1 or less); CR 608.2g: cast during the
    // resolution; CR 120.3: the bear takes 1 from each spell and dies (CR 704.5g), Bob takes Revelry's 1
    @Test
    fun masteryCastsTheSplitHalfWithinX() = scenario {
        bob.battlefield(bear)
        alice.hand(mastery, revelry)
        alice.castsWithoutCosts(mastery, target = bear, x = 1)
        playOut(revelry)
        val offered = halvesOffered()
        if (offered.isNotEmpty()) assertEquals(listOf("Rna11 Revelry"), offered, "only the half of mana value 1 or less")
        playOut(revelry, bear, options = listOf("Rna11 Revelry"))
        expect {
            bob.graveyard has bear
            bob.life shouldBe 19
            alice.graveyard has revelry
        }
    }

    // CR 716.3a: an adventurer card (a 4-mana creature) is cast as its Adventure of mana value 1 (X = 1); CR 716.3d: it is exiled
    @Test
    fun masteryCastsTheAdventureWithinX() = scenario {
        alice.hand(mastery, squire)
        alice.castsWithoutCosts(mastery, target = "bob", x = 1)
        playOut(squire, options = listOf("Rna11 Hearthsong"))
        expect {
            bob.life shouldBe 19
            alice.life shouldBe 23
            alice.exile has squire
            alice.battlefield lacks squire
        }
    }

    // CR 608.2g, 307.1: cast during the resolution, a sorcery half is cast during another player's turn (X = 4: Ravage's mana value);
    // the target opponent (Carol) takes 3 and discards both her cards (CR 701.9a)
    @Test
    fun masteryCastsASorceryHalfOnAnotherPlayersTurn() = scenario(players = 3) {
        alice.hand(mastery, revelry)
        carol.hand(note1, note2)
        turn(number = 2, active = bob, priority = alice)
        alice.castsWithoutCosts(mastery, target = "bob", x = 4)
        playOut(revelry, "carol", options = listOf("Rna11 Ravage"))
        expect {
            bob.life shouldBe 16
            carol.life shouldBe 17
            carol.graveyard has note1
            carol.graveyard has note2
            alice.graveyard has revelry
        }
    }
}
