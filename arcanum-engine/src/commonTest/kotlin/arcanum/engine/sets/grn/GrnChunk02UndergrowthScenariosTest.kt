package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** GRN chunk 02, played: undergrowth counts the creature cards in its controller's own graveyard (CR 404.1) as the ability resolves or the
 * permanent enters (CR 608.2h, 614.1c): damage to a target opponent, a cast trigger's reveal of X cards, counters as it enters, a -X/-X
 * fixed as it resolves with its exile replacement. The cards are invented, with the real card's oracle text. */
class GrnChunk02UndergrowthScenariosTest {
    private val colossus = Cards.invent("Rotfield Colossus", "{6}{B}", "Creature — Zombie Giant",
        "Undergrowth — When this creature enters, it deals 1 damage to target opponent for each creature card in your graveyard.", "6/5")
    private val spider = Cards.invent("Broodwarren Spider", "{5}{G}{G}", "Creature — Spider", """
        Reach
        Undergrowth — When you cast this spell, reveal the top X cards of your library, where X is the number of creature cards in your graveyard. You may put a green permanent card with mana value X or less from among them onto the battlefield. Put the rest on the bottom of your library in a random order.
    """, "5/7")
    private val marauders = Cards.invent("Loamcrypt Marauders", "{3}{G}", "Creature — Elf Warrior", """
        Haste
        Undergrowth — This creature enters with a +1/+1 counter on it for each creature card in your graveyard.
    """, "0/0")
    private val laceration = Cards.invent("Putrid Laceration", "{B}", "Instant",
        "Undergrowth — Target creature gets -X/-X until end of turn, where X is the number of creature cards in your graveyard. If that creature would die this turn, exile it instead.")
    private val scuttler = Cards.invent("Sewer Scuttler", "{1}{B}", "Creature — Rat", "", "1/1")
    private val grubling = Cards.invent("Thicket Grubling", "{1}{G}", "Creature — Insect", "", "2/1")
    private val brute = Cards.invent("Thornback Brute", "{4}{G}", "Creature — Beast", "", "5/5")
    private val whelp = Cards.invent("Ashen Whelp", "{R}", "Creature — Elemental", "", "1/1")
    private val sprout = Cards.invent("Moss Sprout", "{G}", "Creature — Plant", "", "1/1")
    private val strider = Cards.invent("Bog Strider", "{2}{G}", "Creature — Beast", "", "3/3")
    private val nip = Cards.invent("Ember Nip", "{R}", "Instant", "Ember Nip deals 1 damage to any target.")
    private val toss = Cards.invent("Cinder Toss", "{R}", "Instant", "Cinder Toss deals 2 damage to any target.")
    private val musings = Cards.invent("Idle Musings", "{U}", "Sorcery", "Draw a card.")

    // CR 120.3, 608.2h: one amount, 1 for each creature card in alice's own graveyard as the trigger resolves (two: not her land or sorcery
    // card, not bob's creature card, CR 404.1), dealt by the creature to the opponent she targets and not to the other one (CR 115.1)
    @Test
    fun colossusDealsDamageForEachCreatureCardInYourGraveyardToTheTargetOpponent() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(scuttler, grubling, "Forest", musings)
        bob.graveyard(brute)
        alice.hand(colossus)
        alice.casts(colossus)
        resolveAll()
        assertEquals(setOf(target("bob"), target("carol")), decision<Decision.Targets>().options.toSet())
        playOut("carol")
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
            alice.life shouldBe 20
            colossus.zone shouldBe Zone.Battlefield
        }
    }

    // CR 601.2i, 603.3: the cast trigger resolves before the spell; X is the three creature cards in alice's graveyard as it resolves (bob's
    // two don't count, CR 404.1, 608.2h); of the three revealed (CR 701.20a), only the green permanent card with mana value 3 or less may be
    // put onto the battlefield (CR 110.4a): not the red creature, not the green mana value 5 one, nor the fourth card (not revealed); the
    // other two go to the bottom (CR 401.4)
    @Test
    fun spiderRevealsXCardsAndPutsAGreenPermanentCardWithManaValueXOrLessOntoTheBattlefield() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.graveyard(scuttler, scuttler, whelp, "Swamp")
        bob.graveyard(scuttler, scuttler)
        alice.library(brute, whelp, grubling, sprout, "Island")
        alice.hand(spider)
        alice.casts(spider)
        resolveAll()
        assertEquals(setOf(card(grubling)), decision<Decision.ChooseObjects>().options.toSet())
        playOut(grubling)
        expect {
            grubling.zone shouldBe Zone.Battlefield
            spider.zone shouldBe Zone.Battlefield
            alice.library.size shouldBe 4
            alice.library.names.take(2) shouldBe listOf(sprout, "Island")
            alice.library.names.takeLast(2).toSet() shouldBe setOf(brute, whelp)
        }
    }

    // CR 614.1c, 122.6: it enters with a +1/+1 counter for each creature card in alice's graveyard as it enters (two: not her land, not
    // bob's creature card); CR 702.10b: with haste it attacks the turn it arrives
    @Test
    fun maraudersEnterWithACounterForEachCreatureCardAndAttackAtOnce() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.graveyard(scuttler, grubling, "Swamp")
        bob.graveyard(brute)
        alice.hand(marauders)
        alice.casts(marauders)
        resolveAll()
        expect {
            marauders.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            marauders.power shouldBe 2
            marauders.toughness shouldBe 2
        }
        hits(marauders)
        expect { bob.life shouldBe 18 }
    }

    // CR 608.2h: X is fixed as the spell resolves (one creature card: -1/-1); a creature card reaching the graveyard afterwards doesn't
    // change it; CR 614.1a, 700.4: that creature dying later this turn, to damage, is exiled instead, while another creature dying isn't
    @Test
    fun lacerationFixesXAndExilesTheCreatureWhenItDiesThisTurn() = scenario {
        alice.battlefield("Swamp", "Mountain", "Mountain", whelp)
        alice.graveyard(scuttler, "Forest")
        bob.battlefield(strider)
        alice.hand(laceration, nip, toss)
        alice.casts(laceration, target = strider)
        resolveAll()
        expect {
            strider.power shouldBe 2
            strider.toughness shouldBe 2
        }
        alice.casts(nip, target = whelp)
        resolveAll()
        expect {
            whelp.zone shouldBe Zone.Graveyard
            strider.toughness shouldBe 2
        }
        alice.casts(toss, target = strider)
        resolveAll()
        expect {
            strider.zone shouldBe Zone.Exile
            bob.graveyard.isEmpty()
        }
    }
}
