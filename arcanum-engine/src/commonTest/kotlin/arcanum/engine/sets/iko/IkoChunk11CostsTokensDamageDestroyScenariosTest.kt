package arcanum.engine.sets.iko

import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** IKO chunk 11: excess damage dealt to the creature's controller, a {1},{T} damage ability that untaps on a noncreature spell. */
class IkoChunk11CostsTokensDamageDestroyScenariosTest {
    private val spill = Cards.invent("Cindersplash", "{2}{R}", "Instant",
        "Cindersplash deals 4 damage to target creature. Excess damage is dealt to that creature's controller instead.")
    private val imp = Cards.invent("Spark Imp", "{R}", "Creature — Gremlin", """
        {1}, {T}: This creature deals 1 damage to each opponent.
        Whenever you cast a noncreature spell, untap this creature.
    """.trimIndent(), "1/1")
    private val bolt = Cards.invent("Iko11 Pebble Jab", "{R}", "Instant", "Iko11 Pebble Jab deals 1 damage to any target.")
    private val bear = Cards.invent("Iko11 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Iko11 Ox", "{3}", "Creature — Ox", "", "5/5")

    // CR 120.4a, 120.4b: lethal damage to a 2/2 is 2, so 2 of the 4 go to that creature's controller only (not to the other opponent)
    @Test
    fun cindersplashSendsTheExcessToTheCreaturesController() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        bob.battlefield(bear)
        carol.battlefield(ox)
        alice.hand(spill)
        alice.casts(spill, target = bear)
        resolveAll()
        expect {
            bob.graveyard has bear
            bob.life shouldBe 18
            carol.life shouldBe 20
        }
    }

    // CR 120.4a: damage that is not beyond lethal all goes to the creature
    @Test
    fun cindersplashOnALargeCreatureHasNoExcess() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        bob.battlefield(ox)
        alice.hand(spill)
        alice.casts(spill, target = ox)
        resolveAll()
        expect {
            bob.life shouldBe 20
            "Iko11 Ox".view.obj!!.damage shouldBe 4
        }
    }

    // CR 602.2, 118.1 ({1} and {T} paid together), 120.3, 603.2 (untaps on a noncreature spell), 3 players: every opponent takes it
    @Test
    fun impPaysOneAndTapsToPingEachOpponentAndUntapsOnANoncreatureSpell() = scenario(players = 3) {
        alice.battlefield(imp, "Mountain", "Mountain")
        alice.hand(bolt)
        alice.activates(imp)
        resolveAll()
        expect {
            bob.life shouldBe 19
            players[2].life shouldBe 19
            imp.tapped shouldBe true
        }
        alice.casts(bolt, target = "bob")
        resolveAll()
        expect {
            imp.tapped shouldBe false
            bob.life shouldBe 18
        }
    }
}
