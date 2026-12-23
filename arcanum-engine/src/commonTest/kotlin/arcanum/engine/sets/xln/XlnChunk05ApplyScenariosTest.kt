package arcanum.engine.sets.xln

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * XLN chunk 05 in play: the invented names carry the oracle text of Blinding Fog, Deeproot Warrior, Emergent Growth, Skulduggery and
 * Tilonalli's Skinshifter. The chunk's other cards play as wordings other sets already play and are parser tests only.
 */
class XlnChunk05ApplyScenariosTest {
    private val haze = Cards.invent("Veil of Blinding Haze", "{2}{G}", "Instant",
        "Prevent all damage that would be dealt to creatures this turn. Creatures you control gain hexproof until end of turn.")
    private val brawler = Cards.invent("Rootdeep Brawler", "{1}{G}", "Creature — Merfolk Warrior",
        "Whenever Rootdeep Brawler becomes blocked, it gets +1/+1 until end of turn.", "2/2")
    private val bloom = Cards.invent("Surging Bloom", "{3}{G}", "Sorcery",
        "Target creature gets +5/+5 until end of turn and must be blocked this turn if able.")
    private val trickery = Cards.invent("Backalley Trickery", "{B}", "Instant",
        "Until end of turn, target creature you control gets +1/+1 and target creature an opponent controls gets -1/-1.")
    private val dancer = Cards.invent("Mimic Hide-Dancer", "{2}{R}", "Creature — Human Shaman", """
        Haste
        Whenever Mimic Hide-Dancer attacks, it becomes a copy of another target nonlegendary attacking creature until end of turn.
    """, "0/1")

    private val sapling = Cards.invent("Mossback Sapling", "{1}{G}", "Creature — Plant", "", "2/2")
    private val pikeman = Cards.invent("Tidewall Pikeman", "{W}", "Creature — Human Soldier", "", "1/1")
    private val sentry = Cards.invent("Tidewall Sentry", "{W}", "Creature — Human Soldier", "", "1/1")
    private val charger = Cards.invent("Cragmaw Charger", "{2}{R}", "Creature — Dinosaur", "", "3/3")
    private val warlord = Cards.invent("Ixtla, Sunfire Warlord", "{1}{R}", "Legendary Creature — Human Warrior", "", "2/2")
    private val scorch = Cards.invent("Scorching Rebuke", "{R}", "Instant", "Scorching Rebuke deals 3 damage to any target.")

    // ---- Veil of Blinding Haze (Blinding Fog)

    // CR 615.1a, 615.3: the shield covers damage dealt to creatures this turn, whatever is a creature when the damage would be dealt: the
    // creature Alice casts after it resolves (audit unsure: not a set fixed at resolution, CR 611.2c is about characteristics) and Bob's
    // creature too; damage to a player isn't prevented
    @Test
    fun hazePreventsDamageToEveryCreatureThisTurnEvenOneCastLater() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Mountain", "Mountain", "Mountain")
        bob.battlefield(pikeman)
        alice.hand(haze, sapling, scorch, scorch, scorch)
        alice.casts(haze)
        resolveAll()
        alice.casts(sapling)
        resolveAll()
        alice.casts(scorch, target = sapling)
        resolveAll()
        alice.casts(scorch, target = pikeman)
        resolveAll()
        alice.casts(scorch, target = "bob")
        resolveAll()
        expect {
            sapling.zone shouldBe Zone.Battlefield
            pikeman.zone shouldBe Zone.Battlefield
            bob.life shouldBe 17
        }
    }

    // ---- Rootdeep Brawler (Deeproot Warrior)

    // CR 509.3c: "becomes blocked" triggers once however many creatures block it, and "it" is the attacker (audit unsure: false alarm):
    // two blockers give it +1/+1 once, so it is 3/3 and survives their 2 damage (CR 510.2), while the blockers stay 1/1
    @Test
    fun brawlerGetsPlusOneOnceWhenTwoCreaturesBlockIt() = scenario {
        alice.battlefield(brawler)
        bob.battlefield(pikeman, sentry)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brawler)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(pikeman to brawler, sentry to brawler)
        resolveAll()
        expect {
            brawler.power shouldBe 3
            brawler.toughness shouldBe 3
            pikeman.power shouldBe 1
            sentry.power shouldBe 1
        }
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect { brawler.zone shouldBe Zone.Battlefield }
    }

    // ---- Surging Bloom (Emergent Growth)

    // CR 509.1c: the requirement binds the player it attacks, who must block it when able (Carol); Bob, not attacked, blocks nothing
    // (CR 506.2, 3 players); CR 613.4c: +5/+5 until end of turn
    @Test
    fun bloomForcesTheAttackedPlayerToBlock() = scenario(players = 3) {
        alice.battlefield(sapling, "Forest", "Forest", "Forest", "Forest")
        carol.battlefield(sentry)
        alice.hand(bloom)
        alice.casts(bloom, target = sapling)
        resolveAll()
        expect { sapling.power shouldBe 7 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sapling, defender = "carol")
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { carol.blocks() }
        carol.blocks(sentry to sapling)
    }

    // ---- Backalley Trickery (Skulduggery)

    // CR 115.1, 601.2c: the second target may be any opponent's creature (Carol's, 3 players); Alice's 1/1 becomes 2/2 and Carol's 1/1 dies
    // as a 0/0 (CR 704.5f)
    @Test
    fun trickeryPumpsAliceCreatureAndShrinksCarols() = scenario(players = 3) {
        alice.battlefield(pikeman, "Swamp")
        bob.battlefield(charger)
        carol.battlefield(sentry)
        alice.hand(trickery)
        alice.casts(trickery, targets = listOf(pikeman, sentry))
        resolveAll()
        expect {
            pikeman.power shouldBe 2
            pikeman.toughness shouldBe 2
            sentry.zone shouldBe Zone.Graveyard
            charger.power shouldBe 3
        }
    }

    // ---- Mimic Hide-Dancer (Tilonalli's Skinshifter)

    // CR 115.1: only another nonlegendary attacking creature can be targeted (not the legendary attacker); CR 707.2,
    // 613.2a: it becomes a 3/3 copy and stays attacking (CR 506.4), so Bob takes 3 + 3 + 2 + 2
    @Test
    fun dancerBecomesACopyOfAnotherNonlegendaryAttacker() = scenario {
        alice.battlefield(dancer, charger, sapling, warlord)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dancer, charger, sapling, warlord)
        assertEquals(setOf(target(charger), target(sapling)), decision<Decision.Targets>().options.toSet())
        targets(charger)
        resolveAll()
        expect {
            dancer.power shouldBe 3
            dancer.toughness shouldBe 3
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 10 }
    }
}
