package arcanum.engine.sets.ori

import arcanum.api.Color
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** Magic Origins chunk 13: the cards the audit doubted, played. */
class OriChunk13AuditScenariosTest {
    private val isle = Cards.invent("Tidewashed Isle", null, "Basic Land — Island", "({T}: Add {U}.)")
    private val mire = Cards.invent("Sunken Mire", null, "Basic Land — Swamp", "({T}: Add {B}.)")
    private val shard = Cards.invent("Fallen Star Shard", "{5}", "Artifact",
        "When this artifact enters, it deals 2 damage to any target.\n{T}: Add one mana of any color.")
    private val spectacles = Cards.invent("Emberglass Spectacles", "{5}", "Legendary Artifact",
        "{T}: Add {R}. When that mana is spent to cast a red instant or sorcery spell, copy that spell and you may choose new targets for the copy.")
    private val otter = Cards.invent("Brook Otter O13", "{U}{B}", "Creature — Otter", "", "2/2")
    private val dart = Cards.invent("Cinder Dart O13", "{R}", "Instant", "Cinder Dart O13 deals 2 damage to any target.")

    // CR 305.6: the land types alone give {U} and {B}
    @Test
    fun basicLandsTapForTheirTypesMana() = scenario {
        alice.battlefield(isle, mire)
        alice.hand(otter)
        alice.casts(otter, paying = listOf("$isle:U", "$mire:B"))
        playOut()
        expect {
            alice.battlefield has otter
            isle.tapped shouldBe true
            mire.tapped shouldBe true
        }
    }

    // CR 105.4, 106.1b: the five colours, never colorless
    @Test
    fun shardAddsAnyOfTheFiveColors() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(shard)
        alice.casts(shard)
        resolveAll()
        targets("carol")
        playOut()
        expect { carol.life shouldBe 18 }
        alice.activates(shard)
        val asked = decision<Decision.ChooseColor>()
        assertEquals(setOf(Color.White, Color.Blue, Color.Black, Color.Red, Color.Green), asked.among.toSet())
        assertEquals(false, asked.colorless)
        answer(Answer.ColorChoice(Color.Black))
        assertEquals(listOf<Color?>(Color.Black), alice.pool.map { it.color })
    }

    // CR 707.10c: new targets are offered, and may be chosen
    @Test
    fun spectaclesCopyMayTakeANewTarget() = scenario(players = 3) {
        alice.battlefield(spectacles)
        alice.hand(dart)
        alice.casts(dart, target = "bob")
        resolveAll()
        may(true)
        targets("carol")
        playOut()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 707.10c: or declined: the copy keeps the original's target
    @Test
    fun spectaclesCopyMayKeepItsTarget() = scenario(players = 3) {
        alice.battlefield(spectacles)
        alice.hand(dart)
        alice.casts(dart, target = "bob")
        resolveAll()
        may(false)
        playOut()
        expect {
            bob.life shouldBe 16
            carol.life shouldBe 20
        }
    }
}
