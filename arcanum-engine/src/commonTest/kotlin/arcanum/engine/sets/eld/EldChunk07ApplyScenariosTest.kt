package arcanum.engine.sets.eld

import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertFails

/** ELD chunk 07: a trigger on casting a creature spell that has an Adventure (not an Adventure cast, not a creature without one), and an
 * activated ability allowed only while you control a planeswalker of a given subtype. */
class EldChunk07ApplyScenariosTest {
    private val squire = Cards.invent("Meadowfield Squire", "{1}{G}", "Creature — Human Soldier",
        "Whenever you cast a creature spell that has an Adventure, this creature gets +1/+1 until end of turn. (It doesn't need to have gone on the adventure first.)", "2/2")
    private val reaper = Cards.inventFaces("Adventure",
        face("Hillfield Reaper", "{3}{G}", "Creature — Human Warrior", "", "3/2", null, null),
        face("Strength of the Field", "{1}{G}", "Instant — Adventure",
            "Target creature gets +2/+2 until end of turn. (Then exile this card. You may cast the creature later from exile.)", null, null, null))
    private val plainBear = Cards.invent("Hillfield Boar", "{1}{G}", "Creature — Boar", "", "2/2")
    private val sprite = Cards.invent("Thornfort Sprite", "{1}{G}", "Creature — Ouphe",
        "{8}: This creature has base power and toughness 10/10 until end of turn. Activate only if you control an Oko planeswalker.", "2/2")
    private val trickster = Cards.invent("Oko, Fieldmouse Trickster", "{1}{G}{U}", "Legendary Planeswalker — Oko", "[+2]: Create a Food token.", loyalty = "4")

    // CR 716.2a, 603.2: casting the creature side of a card that has an Adventure triggers the Squire
    @Test
    fun castingTheCreatureOfAnAdventureCardPumpsTheSquire() = scenario {
        alice.battlefield(squire, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(reaper)
        alice.casts(reaper)
        allPass()
        expect { squire.power shouldBe 3; squire.toughness shouldBe 3 }
    }

    // CR 716.3b: cast as an Adventure the spell has only the Adventure's characteristics, so it isn't a creature spell
    @Test
    fun castingTheAdventureSideDoesNotPumpTheSquire() = scenario {
        alice.battlefield(squire, "Forest", "Forest", "Forest", "Forest")
        alice.hand(reaper)
        alice.casts(reaper, target = squire, way = CastWay(face = 1))
        expect { squire.power shouldBe 2 }
    }

    // CR 716.2a: a creature spell without an Adventure doesn't trigger it
    @Test
    fun castingAnOrdinaryCreatureDoesNotPumpTheSquire() = scenario {
        alice.battlefield(squire, "Forest", "Forest", "Forest", "Forest")
        alice.hand(plainBear)
        alice.casts(plainBear)
        allPass()
        expect { squire.power shouldBe 2 }
    }

    // CR 602.5b: the activation is allowed only with an Oko planeswalker under your control
    @Test
    fun spriteGrowsOnlyWithAnOko() = scenario {
        alice.battlefield(sprite, trickster, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.activates(sprite)
        allPass()
        expect { sprite.power shouldBe 10; sprite.toughness shouldBe 10 }
    }

    @Test
    fun spriteCannotGrowWithoutAnOko() = scenario {
        alice.battlefield(sprite, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        assertFails { alice.activates(sprite) }
    }

    // CR 602.5b: an Oko an opponent controls doesn't count
    @Test
    fun spriteCannotGrowWithAnOpponentsOko() = scenario {
        alice.battlefield(sprite, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        bob.battlefield(trickster)
        assertFails { alice.activates(sprite) }
    }
}
