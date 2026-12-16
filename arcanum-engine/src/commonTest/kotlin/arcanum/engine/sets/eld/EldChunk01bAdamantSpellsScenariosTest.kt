package arcanum.engine.sets.eld

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** ELD chunk 01b: adamant on spells: a fight with a protected winner, damage to a creature's controller, "instead" damage, life per creature. */
class EldChunk01bAdamantSpellsScenariosTest {
    private val outwrestle = Cards.invent("Outwrestle", "{3}{G}", "Sorcery", """
        Put a +1/+1 counter on target creature you control, then it fights target creature you don't control.
        Adamant — If at least three green mana was spent to cast this spell, the creature you control gains indestructible until end of turn.
    """)
    private val barrage = Cards.invent("Scorching Barrage", "{4}{R}", "Instant", """
        Scorching Barrage deals 5 damage to target creature.
        Adamant — If at least three red mana was spent to cast this spell, Scorching Barrage deals 3 damage to that creature's controller.
    """)
    private val blaze = Cards.invent("Slaying Blaze", "{2}{R}", "Instant", """
        Slaying Blaze deals 3 damage to any target.
        Adamant — If at least three red mana was spent to cast this spell, it deals 4 damage instead.
    """)
    private val rally = Cards.invent("Rally for the Hearth", "{2}{W}", "Instant", """
        Create two 1/1 white Human creature tokens.
        Adamant — If at least three white mana was spent to cast this spell, you gain 1 life for each creature you control.
    """)
    private val ox = Cards.invent("Pennyfield Ox", "{1}{G}", "Creature — Ox", "", "2/2")
    private val brute = Cards.invent("Thornwick Bruiser", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 701.14a, 122.1, 702.12, 608.2c: three green mana; the counter makes it 3/3, it takes 3 and survives, the brute dies
    @Test
    fun outwrestleWithAdamantSurvivesTheFight() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Island", ox)
        bob.battlefield(brute)
        alice.hand(outwrestle)
        alice.casts(outwrestle, targets = listOf(ox, brute))
        resolveAll()
        expect {
            ox.counters(p1p1) shouldBe 1
            alice.battlefield has ox
            ox hasKeyword Keyword.Indestructible.kind
            bob.graveyard has brute
        }
    }

    // CR 601.2h, 704.5g: two green mana only: the 3/3 takes 3 damage and dies with the brute
    @Test
    fun outwrestleWithoutAdamantTradesOff() = scenario {
        alice.battlefield("Forest", "Forest", "Island", "Island", ox)
        bob.battlefield(brute)
        alice.hand(outwrestle)
        alice.casts(outwrestle, targets = listOf(ox, brute))
        resolveAll()
        expect {
            alice.graveyard has ox
            bob.graveyard has brute
        }
    }

    // CR 601.2h, 608.2c, 109.4; three players: the controller of the targeted creature (Carol), not an opponent in general, takes the 3
    @Test
    fun barrageHurtsTheCreaturesController() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Forest", "Forest")
        carol.battlefield(brute)
        alice.hand(barrage)
        alice.casts(barrage, targets = listOf(brute))
        resolveAll()
        expect {
            carol.graveyard has brute
            carol.life shouldBe 17
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 601.2h: two red mana: only the creature takes damage
    @Test
    fun barrageWithoutAdamantSparesTheController() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Forest", "Forest", "Forest")
        carol.battlefield(brute)
        alice.hand(barrage)
        alice.casts(barrage, targets = listOf(brute))
        resolveAll()
        expect {
            carol.graveyard has brute
            carol.life shouldBe 20
        }
    }

    // CR 608.2c: with adamant it deals 4 damage instead of 3, not 7
    @Test
    fun blazeDealsFourWithAdamant() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(blaze)
        alice.casts(blaze, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 16 }
    }

    @Test
    fun blazeDealsThreeWithoutAdamant() = scenario {
        alice.battlefield("Mountain", "Mountain", "Forest")
        alice.hand(blaze)
        alice.casts(blaze, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 17 }
    }

    // CR 608.2c: the life is counted as the line resolves, after the two tokens: one creature already there, so three
    @Test
    fun rallyCountsTheNewTokens() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", ox)
        alice.hand(rally)
        alice.casts(rally)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    @Test
    fun rallyWithoutAdamantGainsNothing() = scenario {
        alice.battlefield("Plains", "Plains", "Island", ox)
        alice.hand(rally)
        alice.casts(rally)
        resolveAll()
        expect { alice.life shouldBe 20 }
    }
}
