package arcanum.engine.sets.eld

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** ELD sweep: siblings of the rules fixes found while working the set, each played here: effects that existed just before a creature
 * died judge the abilities its death triggers (CR 603.10a), a creature entering with a mute, a discarded card exiled instead, and "its
 * controller's hand" in a filter's number. */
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

    private val hush = Cards.invent("EldSweep Hushwing Sentinel", "{1}{W}", "Artifact Creature — Faerie",
        "Creatures entering or dying don't cause abilities to trigger.", "1/1")
    private val scholar = Cards.invent("EldSweep Eager Scholar", "{2}{U}", "Creature — Human Wizard",
        "When this creature enters, draw a card.", "2/2")
    private val reunion = Cards.invent("EldSweep Graveside Reunion", "{4}{B}", "Sorcery",
        "Return all creature cards from your graveyard to the battlefield.")

    // CR 603.6a, 603.2: entering is judged after the event, so a creature entering together with the mute triggers nothing either
    @Test
    fun aCreatureEnteringWithTheMuteDoesntTrigger() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(hush, scholar)
        alice.library("Island", "Island")
        alice.hand(reunion)
        alice.casts(reunion)
        resolveAll()
        expect {
            alice.battlefield has scholar
            alice.battlefield has hush
            alice.hand.names.size shouldBe 0
        }
    }

    // ---- an ability that works in the hand and on the battlefield (eld chunk 02: "When this creature dies and when you discard this card",
    // found on the discarded card wherever it went). Its sibling: the discarded card put into exile instead of the graveyard

    private val cow = Cards.invent("EldSweep Bartered Heifer", "{3}{W}", "Creature — Ox",
        "When this creature dies and when you discard this card, create a Food token.", "3/3")
    private val ward = Cards.invent("EldSweep Hallowed Silence", "{1}{W}", "Enchantment",
        "If a card or token would be put into a graveyard from anywhere, exile it instead.")
    private val purgeHand = Cards.invent("EldSweep Emptied Purse", "{B}", "Sorcery", "Discard a card.")

    // CR 701.9a, 701.9c, 603.2: the card is still discarded though a replacement exiles it, so its "when you discard this card" triggers
    @Test
    fun aDiscardedCardExiledInsteadStillTriggers() = scenario {
        alice.battlefield("Swamp", ward)
        alice.hand(purgeHand, cow)
        alice.casts(purgeHand)
        resolveAll()
        (pending as? Decision.ChooseObjects)?.let { answer(Answer.Objects(listOf(it.options.first()))) }
        resolveAll()
        expect {
            alice.exile has cow
            alice.battlefield.names.count { it?.startsWith("Food") == true } shouldBe 1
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
