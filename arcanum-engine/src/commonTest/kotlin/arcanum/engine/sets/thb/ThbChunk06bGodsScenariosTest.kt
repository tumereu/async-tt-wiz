package arcanum.engine.sets.thb

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** Chunk 6b of THB, the Gods: a God that isn't a creature while its controller's devotion to its colours is low, a return of any creature
 * with a coin counter that dies, a first-main-phase exile whose result depends on the card's type, a bonus while any one graveyard holds ten
 * cards, and an instant whose extra keywords need an enchanted creature or an enchantment creature. */
class ThbChunk06bGodsScenariosTest {
    private val pheralos = Cards.invent("Thb Pheralos, Dusk-Veiled", "{4}{W}{B}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to white and black is less than seven, Thb Pheralos, Dusk-Veiled isn't a creature.
        At the beginning of your end step, put a coin counter on another target creature.
        Whenever a creature with a coin counter on it dies or is put into exile, return that card to the battlefield under your control.
    """.trimIndent(), "4/7")
    private val moirath = Cards.invent("Thb Moirath, God of Threads", "{1}{R}{G}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to red and green is less than seven, Thb Moirath, God of Threads isn't a creature.
        At the beginning of your first main phase, exile target card from a graveyard. If it was a land card, add {R} or {G}. Otherwise, you gain 2 life and Thb Moirath, God of Threads deals 2 damage to each opponent.
    """.trimIndent(), "4/5")
    private val dreamer = Cards.invent("Thb Dreamer in Depths", "{2}{U}", "Creature — Nightmare Merfolk", """
        This creature gets +3/+0 as long as there are ten or more cards in a single graveyard.
        This creature can't be blocked as long as you control an Ashiok planeswalker.
    """.trimIndent(), "1/4")
    private val favor = Cards.invent("Thb Amaranth's Favor", "{W}", "Instant",
        "Target creature gets +2/+2 until end of turn. If it's an enchanted creature or enchantment creature, it also gains hexproof and indestructible until end of turn.")
    private val hybridKnight = Cards.invent("Thb Twilight Hybrid Knight", "{W/B}{W/B}{W/B}", "Creature — Human Knight", "", "3/3")
    private val pairedAcolyte = Cards.invent("Thb Paired Acolyte", "{W}{B}", "Creature — Human Cleric", "", "2/2")
    private val swampHorror = Cards.invent("Thb Deep Swamp Horror", "{W}{W}{B}{B}", "Creature — Horror", "", "4/4")
    private val shimmerAura = Cards.invent("Thb Shimmer Aura", "{W}", "Enchantment — Aura", "Enchant creature")
    private val bear = Cards.invent("Thb Gods Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Thb Gods Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val bolt = Cards.invent("Thb Gods Bolt", "{R}", "Instant", "Thb Gods Bolt deals 3 damage to target creature.")

    // CR 700.5: devotion to white and black counts each symbol that is white, black or both once (three hybrid symbols are 3, not 6), only
    // among permanents its controller controls (another player's are not counted); at seven the God is a creature (layer 4, CR 613.1d)
    @Test
    fun godBecomesACreatureAtSevenDevotionToItsTwoColours() = scenario(players = 3) {
        alice.battlefield(pheralos, hybridKnight, "Plains", "Swamp")
        bob.battlefield(swampHorror)
        alice.hand(pairedAcolyte)
        expect {
            (CardType.Creature in pheralos.types) shouldBe false
            (CardType.Enchantment in pheralos.types) shouldBe true
        }
        alice.casts(pairedAcolyte)
        playOut()
        expect {
            (CardType.Creature in pheralos.types) shouldBe true
            pheralos.power shouldBe 4
        }
    }

    // CR 603.10a, 400.7: another player's creature with a coin counter that dies returns under the God's controller's control
    @Test
    fun aCoinCounteredCreatureThatDiesReturnsUnderYourControl() = scenario(players = 3) {
        alice.battlefield(pheralos, "Mountain")
        alice.hand(bolt)
        bob.battlefield(ogre, counters = listOf(CounterKind.Named("coin") to 1))
        alice.casts(bolt, target = ogre)
        playOut()
        expect {
            alice.battlefield has ogre
            bob.battlefield lacks ogre
        }
    }

    // CR 505.1a (the first main phase), 608.2c: a nonland card exiled: you gain 2 life and each opponent is dealt 2 damage
    @Test
    fun aNonlandCardExiledGainsLifeAndDamagesEachOpponent() = scenario(players = 3) {
        alice.battlefield(moirath)
        alice.library("Island")
        bob.graveyard(bear)
        turn(number = 2, active = alice, step = TurnStep.Upkeep)
        advanceTo(TurnStep.PrecombatMain)
        playOut(bear)
        expect {
            bob.graveyard lacks bear
            alice.life shouldBe 22
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 404.1, 611.3a: ten cards in any one player's graveyard turn the bonus on; nine in each of several graveyards don't
    @Test
    fun tenCardsInASingleGraveyardGiveTheBonus() = scenario(players = 3) {
        alice.battlefield(dreamer)
        bob.graveyard(*Array(9) { "Island" })
        carol.graveyard(*Array(9) { "Swamp" })
        expect { dreamer.power shouldBe 1 }
    }

    // CR 404.1, 611.3a: the tenth card in one graveyard
    @Test
    fun theTenthCardInOneGraveyardTurnsTheBonusOn() = scenario(players = 3) {
        alice.battlefield(dreamer)
        bob.graveyard(*Array(9) { "Island" })
        carol.graveyard(*Array(10) { "Swamp" })
        expect { dreamer.power shouldBe 4 }
    }

    // CR 303.4: a creature with an Aura attached (whoever controls the Aura) gains hexproof and indestructible; a plain creature gets only +2/+2
    @Test
    fun anEnchantedCreatureAlsoGainsHexproofAndIndestructible() = scenario {
        alice.battlefield(bear, ogre, "Plains", "Plains")
        bob.battlefield(shimmerAura)
        attach(shimmerAura, bear)
        alice.hand(favor, favor)
        alice.casts(favor, target = bear)
        playOut()
        alice.casts(favor, target = ogre)
        playOut()
        expect {
            bear.power shouldBe 4
            bear hasKeyword Keyword.Hexproof.kind
            bear hasKeyword Keyword.Indestructible.kind
            ogre.power shouldBe 5
            ogre lacksKeyword Keyword.Hexproof.kind
        }
    }
}
