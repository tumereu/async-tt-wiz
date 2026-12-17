package arcanum.engine.sets.eld

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** ELD sweep: siblings of the rules fixes found while working the set, each played here: effects that existed just before a creature
 * died judge the abilities its death triggers (CR 603.10a). */
class EldSweepScenariosTest {
    private val bear = Cards.invent("EldSweep Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wrath = Cards.invent("EldSweep Final Hour", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")

    // ---- an effect of a creature dying at the same time (eld chunk 05a: Hushbringer's mute is judged with the effects of just before
    // the creatures died, CR 603.10a). Its sibling: "triggers an additional time" of a permanent that dies with them

    private val doubler = Cards.invent("EldSweep Grave Herald", "{3}{B}", "Legendary Creature — Human Advisor",
        "If a creature dying causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.", "2/4")
    private val mourner = Cards.invent("EldSweep Lamenting Mourner", "{1}{B}", "Creature — Human Cleric",
        "Whenever another creature dies, you gain 1 life.", "1/1")

    // CR 603.10a, 603.2d: the herald, the mourner and three other creatures die at once; the mourner's ability triggers for each of the
    // four others, and each time an additional time, since the herald and the mourner both existed just before the event (3 players)
    @Test
    fun aDoublerDyingWithTheCreaturesStillDoublesTheirTriggers() = scenario(players = 3) {
        alice.battlefield(doubler, mourner, bear, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(bear)
        carol.battlefield(bear)
        alice.hand(wrath)
        alice.casts(wrath)
        resolveAll()
        expect {
            alice.graveyard has doubler
            alice.life shouldBe 28
        }
    }

    // ---- "its" in a filter's number is the object tested (eld chunk 04c: "the number of cards in its controller's graveyard"). Its
    // sibling: the tested object's controller's hand

    private val purge = Cards.invent("EldSweep Measured Purge", "{2}{B}", "Sorcery",
        "Destroy each creature with mana value less than or equal to the number of cards in its controller's hand.")
    private val ox = Cards.invent("EldSweep Plough Ox", "{3}{G}", "Creature — Ox", "", "3/3")

    // CR 404.1, 608.2h: each creature is measured by its own controller's hand: bob holds two cards (his bear dies, his ox doesn't),
    // carol none (her bear stays), and alice's empty hand after casting doesn't decide for the others (3 players)
    @Test
    fun eachCreatureIsMeasuredByItsControllersHand() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(purge)
        bob.battlefield(bear, ox)
        bob.hand("Forest", "Forest")
        carol.battlefield(bear)
        alice.casts(purge)
        resolveAll()
        expect {
            bob.graveyard has bear
            bob.battlefield has ox
            carol.battlefield has bear
        }
    }
}
