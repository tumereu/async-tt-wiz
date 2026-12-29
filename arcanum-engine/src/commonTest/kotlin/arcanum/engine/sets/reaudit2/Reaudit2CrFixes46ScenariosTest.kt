package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 46, played: when abilities trigger on others triggering and how often (CR 603.2, 603.3b, 603.8), an
 * intervening "if" of a delayed trigger (603.4), pairs of linked abilities another object gives (607.5), what "from anywhere" sees (603.6c, 603.10),
 * control lost within a resolution (603.10d), shields split between sources (615.7), tokens that are a copy for a turn (614.12, 707.5), unpreventable
 * damage (615.12) and permanents judged as they entered. The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes46ScenariosTest {
    private val cub = Cards.invent("Grove Cub C46", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Mossback Brute C46", "{3}{G}", "Creature — Beast", "", "5/5")
    private val spark = Cards.invent("Stray Spark C46", "{R}", "Instant", "Stray Spark C46 deals 1 damage to any target.")
    private val sweep = Cards.invent("Clean Slate C46", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val ruin = Cards.invent("Sudden Ruin C46", "{1}{B}", "Instant", "Destroy target permanent.")
    private val theft = Cards.invent("Brief Loan C46", "{2}{R}", "Sorcery", "Gain control of target creature until end of turn.")

    // ---- 1. An ability that triggers on another ability triggering does so as that one triggers

    private val usher = Cards.invent("Strict Usher C46", "{1}{W}", "Creature — Spirit Cleric",
        "Whenever a permanent entering causes a triggered ability to trigger, counter that ability unless its controller pays {2}.", "1/3")
    private val envoy = Cards.invent("Plague Envoy C46", "{4}{B}", "Creature — Phyrexian Horror",
        "Creatures your opponents control get -3/-3.\nWhen this creature enters, draw a card.", "4/4")
    private val herald = Cards.invent("Paper Herald C46", "{1}{W}", "Creature — Human", "When this creature enters, draw a card.", "1/1")
    private val procession = Cards.invent("Slow Procession C46", "{3}{W}", "Sorcery",
        "Return target creature card from your graveyard to the battlefield. Put target creature card from an opponent's graveyard onto the battlefield under your control.")

    // CR 603.2: the Herald's ability triggers before the Usher enters, in one resolution: nothing for the Usher to trigger on
    @Test
    fun aWatcherThatEntersAfterTheAbilityTriggeredDoesntTrigger() = scenario(players = 3) {
        alice.graveyard(herald)
        bob.graveyard(usher)
        alice.hand(procession)
        alice.library(cub)
        alice.castsWithoutCosts(procession, targets = listOf(herald, usher))
        playOut(may = false)
        expect {
            alice.battlefield has usher
            alice.hand has cub
        }
    }

    // CR 603.2, 704.3: the Usher is there as the Envoy's ability triggers, though it dies before anything goes on the Stack
    @Test
    fun aWatcherThatDiesBeforeTheTriggerIsPutOnTheStackStillTriggers() = scenario(players = 3) {
        bob.battlefield(usher)
        alice.hand(envoy)
        alice.library(cub)
        alice.castsWithoutCosts(envoy)
        playOut(may = false)
        expect {
            bob.graveyard has usher
            alice.hand.isEmpty()
        }
    }

    // ---- 2. "Triggers only once each turn", and state triggers, while triggers are put on the Stack

    private val shepherd = Cards.invent("Wary Shepherd C46", "{1}{G}", "Creature — Human Scout",
        "Whenever a creature you control becomes the target of a spell or ability, draw a card. This ability triggers only once each turn.", "2/2")
    private val drummer = Cards.invent("Echo Drummer C46", "{1}{R}", "Creature — Goblin",
        "Whenever an opponent casts a spell, target creature you control gets +1/+0 until end of turn.", "2/2")

    // CR 603.2, 603.3b: the Shepherd's ability has triggered already as the Drummer's is put on the Stack with a target
    @Test
    fun aTriggerWaitingItsTurnCountsForOnlyOnceEachTurn() = scenario(players = 3) {
        alice.battlefield(shepherd, drummer, brute)
        alice.library(cub, cub, cub)
        bob.hand(spark)
        bob.castsWithoutCosts(spark, target = shepherd)
        val order = decision<Decision.OrderTriggers>()
        val first = order.triggers.single { it.source == card(drummer) }
        answer(Answer.Order(listOf(first.index) + order.triggers.map { it.index }.filter { it != first.index }))
        playOut(brute)
        expect { alice.hand.size shouldBe 1 }
    }

    private val castaway = Cards.invent("Stranded Castaway C46", "{U}", "Creature — Human", "When you control no Islands, sacrifice this creature.", "3/3")
    private val drifter = Cards.invent("Stranded Drifter C46", "{U}", "Creature — Human", "When you control no Islands, sacrifice this creature.", "2/3")

    // CR 603.8: each triggers once until its ability has left the Stack, also while the other's is being put there
    @Test
    fun twoStateTriggersAreEachPutOnTheStackOnce() = scenario {
        alice.battlefield(castaway, drifter)
        settle()
        while (pending is Decision.OrderTriggers) answer(Answer.Order(decision<Decision.OrderTriggers>().triggers.map { it.index }))
        assertEquals(2, state.stack.size)
        playOut()
        expect {
            alice.graveyard has castaway
            alice.graveyard has drifter
        }
    }

    // ---- 3. The intervening "if" of a delayed trigger

    private val bargain = Cards.invent("Last Bargain C46", "{B}", "Instant",
        "Target creature gets +2/+0 until end of turn. When it dies this turn, if you control an artifact, draw a card.")
    private val trinket = Cards.invent("Quick Trinket C46", "{1}", "Artifact", "Flash")

    // CR 603.4: with no artifact as the creature dies nothing triggers; with one it does
    @Test
    fun aDelayedTriggerWhoseIfIsFalseDoesntTrigger() {
        for (artifact in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(cub)
            if (artifact) alice.battlefield(trinket)
            alice.hand(bargain, ruin)
            alice.library(brute)
            alice.castsWithoutCosts(bargain, target = cub)
            playOut()
            alice.castsWithoutCosts(ruin, target = cub)
            resolve()
            assertEquals(if (artifact) 1 else 0, state.stack.size)
            playOut()
            expect { alice.hand.size shouldBe if (artifact) 1 else 0 }
        }
    }

    // ---- 4. Linked abilities another object gives

    private val crawler = Cards.invent("Graft Crawler C46", "{1}{U}", "Creature — Homunculus",
        "{2}{U}: Exile target creature card from your graveyard and put a +1/+1 counter on this creature.\n" +
            "This creature has all activated abilities of all creature cards exiled with it.", "1/2")
    private val lantern = Cards.invent("Thief's Lantern C46", "{2}", "Artifact — Equipment",
        "Equipped creature has \"Whenever this creature deals combat damage to a player, exile the top card of that player's library\" and " +
            "\"This creature gets +1/+1 for each card exiled with it.\"\nEquip {1}")
    private val pinger = Cards.invent("Ember Pinger C46", "{1}{R}", "Creature — Shaman", "{T}: This creature deals 1 damage to any target.", "1/1")

    private fun Scenario.powerOf(name: String): Int? = view()[card(name)]?.characteristics?.power

    // CR 607.5: the pair the Equipment gives is linked only to each other: the Crawler's own exiles don't count for it, nor its exiles for the Crawler
    @Test
    fun aGivenPairOfLinkedAbilitiesIsApartFromTheObjectsOwn() = scenario(players = 3) {
        alice.battlefield(crawler, lantern)
        alice.graveyard(cub)
        bob.library(pinger, "Island")
        alice.activatesWithoutCosts(crawler, targets = listOf(cub))
        playOut()
        assertEquals(2, powerOf(crawler))
        alice.activatesWithoutCosts(lantern, target = crawler)
        playOut()
        assertEquals(2, powerOf(crawler))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(crawler, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect { bob.exile has pinger }
        // the card the given ability exiled counts for the given bonus only
        assertEquals(3, powerOf(crawler))
        assertTrue(view()[card(crawler)]!!.characteristics!!.abilities.none { it.ability.toString().contains("deal-damage") || (it.ability as? arcanum.api.Ability.Activated)?.text?.contains("1 damage") == true })
    }

    // ---- 5. "From anywhere" never looks back

    private val choir = Cards.invent("Grave Choir C46", "{2}{B}", "Creature — Spirit",
        "Whenever a creature card is put into your graveyard from anywhere, draw a card.", "2/2")
    private val wurm = Cards.invent("Rootcoil Wurm C46", "{5}{G}", "Creature — Wurm",
        "When this card is put into a graveyard from anywhere, you gain 5 life.", "6/6")

    // CR 603.6c, 603.10: the Choir isn't on the battlefield just after they all died; one that stays sees a creature die
    @Test
    fun aPermanentThatLeavesInTheEventDoesntSeeCardsPutIntoTheGraveyardFromAnywhere() = scenario(players = 3) {
        alice.battlefield(choir, cub, brute)
        alice.library(spark, spark, spark, spark)
        alice.hand(sweep, ruin)
        alice.castsWithoutCosts(ruin, target = cub)
        playOut()
        expect { alice.hand.size shouldBe 2 }
        alice.castsWithoutCosts(sweep)
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // CR 603.6c, 603.10, 113.6k: the card in its owner's graveyard triggers, whoever controlled the permanent
    @Test
    fun aCardPutIntoAGraveyardFromAnywhereTriggersThereForItsOwner() = scenario(players = 3) {
        alice.battlefield(wurm)
        bob.hand(theft, ruin)
        turn(2, active = bob)
        bob.castsWithoutCosts(theft, target = wurm)
        playOut()
        bob.castsWithoutCosts(ruin, target = wurm)
        playOut()
        expect {
            alice.life shouldBe 25
            bob.life shouldBe 20
        }
    }

    private val husk = Cards.invent("Restless Husk C46", "{1}{B}", "Creature — Zombie",
        "When this card is put into your graveyard from anywhere, you may exile this card from your graveyard. If you do, create a 2/2 black Zombie creature token.", "2/2")
    private val cull = Cards.invent("Quiet Culling C46", "{B}", "Sorcery", "Mill a card.")

    // CR 603.6c, 603.10 (found on the way): "this card" is the one that is there, also when it was milled
    @Test
    fun aCardMilledIsTheOneItsAbilityExiles() = scenario(players = 3) {
        alice.hand(cull)
        alice.library(husk)
        alice.castsWithoutCosts(cull)
        playOut(may = true)
        expect {
            alice.exile has husk
            alice.battlefield has "Zombie Token"
        }
    }

    // ---- 6. Control lost and the permanent gone within one resolution

    private val broker = Cards.invent("Bargain Broker C46", "{2}{B}", "Creature — Human Advisor",
        "Whenever an opponent gains control of a permanent from you, you create a Treasure token.", "2/3")
    private val seize = Cards.invent("Seize and Spend C46", "{2}{B}{R}", "Sorcery", "Gain control of target creature. Sacrifice it.")

    // CR 603.2, 603.10d
    @Test
    fun aPermanentStolenAndSacrificedAtOnceChangedControl() = scenario(players = 3) {
        alice.battlefield(broker, cub)
        bob.hand(seize)
        turn(2, active = bob)
        bob.castsWithoutCosts(seize, target = cub)
        playOut()
        expect {
            alice.graveyard has cub
            alice.battlefield has "Treasure Token"
        }
    }

    // ---- 7. A shield split between sources

    private val moment = Cards.invent("Guarded Moment C46", "{W}", "Instant", "Prevent the next 2 damage that would be dealt to you this turn.")
    private val rat = Cards.invent("Blight Rat C46", "{1}{B}", "Creature — Phyrexian Rat", "Infect", "2/2")

    // CR 615.7: 1 of each source's damage: 1 life and 9 poison counters
    @Test
    fun aShieldsPlayerSplitsItBetweenTheSources() = scenario(players = 3) {
        alice.life = 2
        alice.counters(CounterKind.Poison, 8)
        alice.hand(moment)
        bob.battlefield(cub, rat)
        turn(2, active = bob)
        alice.castsWithoutCosts(moment)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(cub, rat, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) alice.blocks()
        var guard = 10
        while (pending == null && guard-- > 0) passPriority()
        val divide = decision<Decision.Divide>()
        assertEquals(alice.id, divide.player)
        assertEquals(2, divide.amount)
        // no more than a source deals
        val sources = listOf(TargetRef.Object(card(cub)), TargetRef.Object(card(rat)))
        assertFailsWith<IllegalArgumentException> { answer(Answer.Division(listOf(Share(sources[0], 3), Share(sources[1], -1)))) }
        answer(Answer.Division(sources.map { Share(it, 1) }))
        assertNull(pending)
        expect { alice.life shouldBe 1 }
        assertEquals(9, alice.counters(CounterKind.Poison))
    }

    // ---- 8. A token that is a copy only for a turn

    private val glass = Cards.invent("Shifting Glass C46", "{2}{R}", "Artifact",
        "{T}: Add {R}.\nAs this artifact enters, you may have it become a copy of any creature on the battlefield until end of turn, except it has haste.")
    private val replica = Cards.invent("Careful Replica C46", "{1}{U}", "Sorcery", "Create a token that's a copy of target artifact you control.")
    private val echo = Cards.invent("Forked Echo C46", "{U}{U}", "Instant", "Copy target artifact spell.")
    private val hydra = Cards.invent("Budding Hydra C46", "{3}{G}", "Creature — Hydra", "This creature enters with two +1/+1 counters on it.", "3/3")

    private fun Scenario.token() = view()[state.battlefield.single { state.objOrThrow(it).isToken }]!!

    // CR 614.12, 707.5: the token enters as the copy, with what that says about entering, and is the Glass again in the next turn
    @Test
    fun aTokenMayBecomeACopyUntilEndOfTurnAsItEnters() = scenario(players = 3) {
        alice.battlefield(glass)
        bob.battlefield(hydra)
        alice.hand(replica)
        alice.castsWithoutCosts(replica, target = glass)
        playOut(hydra)
        assertEquals(hydra, token().characteristics!!.name)
        assertTrue(token().characteristics!!.hasKeyword(Keyword.Haste))
        assertEquals(5, token().characteristics!!.power)
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(glass, token().characteristics!!.name)
    }

    // CR 608.3f, 707.10f: so may the token a copy of the spell becomes; declined, it is the Glass
    @Test
    fun soMayTheTokenOfACopiedSpell() {
        for (copied in listOf(true, false)) scenario(players = 3) {
            bob.battlefield(brute)
            alice.hand(glass, echo)
            alice.castsWithoutCosts(glass)
            alice.castsWithoutCosts(echo, target = glass)
            var guard = 20
            while (guard-- > 0 && (state.stack.isNotEmpty() || pending != null)) when (pending) {
                null -> allPass()
                else -> if (copied && state.battlefield.none { state.objOrThrow(it).isToken }) alice.chooses(brute) else alice.chooses()
            }
            assertEquals(if (copied) brute else glass, token().characteristics!!.name)
        }
    }

    // ---- 9. "If damage is prevented this way, create that many"

    private val stubborn = Cards.invent("Stubborn Blaze C46", "{R}", "Instant", "Damage can't be prevented this turn.")
    private val marshal = Cards.invent("Mite Marshal C46", "{2}{W}{B}", "Creature — Phyrexian Knight",
        "At the beginning of combat on your turn, the next time target creature would deal combat damage to one or more players this combat, prevent that " +
            "damage. If damage is prevented this way, create that many 1/1 colorless Mite creature tokens.", "3/4")

    // CR 615.12: unpreventable damage is dealt, and nothing was prevented; prevented, it makes as many tokens
    @Test
    fun unpreventableDamageMakesNoTokens() {
        for (unpreventable in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(marshal, brute)
            alice.hand(stubborn)
            if (unpreventable) {
                alice.castsWithoutCosts(stubborn)
                playOut()
            }
            advanceTo(TurnStep.BeginningOfCombat)
            playOut(brute)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(brute, defender = "bob")
            advanceTo(TurnStep.DeclareBlockers)
            if (state.priority.holder == null) bob.blocks()
            advanceTo(TurnStep.CombatDamage)
            playOut()
            expect { bob.life shouldBe if (unpreventable) 15 else 20 }
            assertEquals(if (unpreventable) 0 else 5, state.battlefield.count { state.objOrThrow(it).isToken })
        }
    }

    // ---- 10. "From anywhere": the card as it is where it was put

    private val keeper = Cards.invent("Loam Keeper C46", "{1}{B}{G}", "Creature — Frog",
        "Whenever one or more land cards are put into your graveyard from anywhere, draw a card.", "3/3")
    private val vale = Cards.inventFaces("ModalDoubleFaced",
        face("Ember Verdict C46", "{3}{R}", "Sorcery", "Ember Verdict C46 deals 3 damage to any target.", null, null, null),
        face("Ember Vale C46", null, "Land", "{T}: Add {R}.", null, null, null))
    private val mourner = Cards.invent("Quiet Mourner C46", "{1}{B}", "Creature — Human Cleric",
        "Whenever a creature card is put into your graveyard from anywhere, you gain 1 life.", "1/1")
    private val god = Cards.invent("Dormant Idol C46", "{3}{W}", "Legendary Enchantment Creature — God",
        "As long as your devotion to white is less than five, Dormant Idol C46 isn't a creature.", "5/5")
    private val reckoning = Cards.invent("Slow Reckoning C46", "{2}{B}", "Enchantment",
        "At the beginning of each end step, if a creature card was put into your graveyard from anywhere this turn, you gain 3 life.")

    // CR 603.6c, 603.10, 712.8: the land face was on the battlefield, a sorcery card is in the graveyard
    @Test
    fun aModalCardsLandIsASorceryCardInTheGraveyard() = scenario(players = 3) {
        alice.battlefield(keeper, "Forest")
        alice.hand(vale, ruin, ruin)
        alice.library(cub, cub)
        alice.plays(vale, face = 1)
        alice.castsWithoutCosts(ruin, target = vale)
        playOut()
        expect { alice.hand.size shouldBe 1 }
        alice.castsWithoutCosts(ruin, target = "Forest")
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // CR 603.10: the God wasn't a creature on the battlefield, but its card is a creature card; also for "was put … this turn"
    @Test
    fun aGodThatWasntACreatureIsACreatureCardInTheGraveyard() = scenario(players = 3) {
        alice.battlefield(mourner, god, reckoning)
        bob.battlefield(mourner)
        alice.hand(ruin)
        alice.castsWithoutCosts(ruin, target = god)
        playOut()
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 20
        }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.life shouldBe 24 }
    }

    // ---- Extra: what entered this turn is judged as it entered

    private val census = Cards.invent("Evening Census C46", "{1}{G}", "Enchantment",
        "At the beginning of your end step, if a creature entered the battlefield under your control this turn, you gain 2 life.")
    private val waken = Cards.invent("Waken the Loam C46", "{G}", "Instant", "Target land you control becomes a 3/3 Elemental creature until end of turn. It's still a land.")

    // CR 603.4, 603.10: a land that became a creature later didn't enter as one
    @Test
    fun aLandAnimatedAfterItEnteredDidntEnterAsACreature() = scenario(players = 3) {
        alice.battlefield(census)
        alice.hand("Forest", waken)
        alice.plays("Forest")
        alice.castsWithoutCosts(waken, target = "Forest")
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.life shouldBe 20 }
    }

    private val overgrowth = Cards.invent("Song of Stillwood C46", "{2}{G}", "Enchantment — Aura",
        "Enchant permanent\nEnchanted permanent is a colorless land with \"{T}: Add {C}\" and loses all other card types and abilities.")
    private val nymph = Cards.invent("Lantern Nymph C46", "{1}{W}", "Enchantment Creature — Nymph",
        "Bestow {3}{W} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached to a creature.)\n" +
            "Enchanted creature gets +1/+1.", "1/1")

    // CR 603.4, 603.10: a creature that has become a land since, or has died as one, entered as a creature
    @Test
    fun aCreatureThatBecameALandEnteredAsACreature() {
        for (gone in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(census)
            alice.hand(cub, overgrowth, ruin)
            alice.castsWithoutCosts(cub)
            playOut()
            alice.castsWithoutCosts(overgrowth, target = cub)
            playOut()
            if (gone) {
                alice.castsWithoutCosts(ruin, target = cub)
                playOut()
            }
            advanceTo(TurnStep.End)
            playOut()
            expect { alice.life shouldBe 22 }
        }
    }

    // CR 702.103b, f, 603.10: a bestowed Aura entered as an Aura, though it is a creature once its host is gone
    @Test
    fun aBestowedAuraDidntEnterAsACreature() = scenario(players = 3) {
        alice.battlefield(census)
        bob.battlefield(brute)
        repeat(4) { alice.battlefield("Plains") }
        alice.hand(nymph, ruin)
        alice.casts(nymph, target = brute, way = alternativeOf(nymph, Keyword.Bestow.Kind))
        playOut()
        expect { nymph.zone shouldBe arcanum.api.Zone.Battlefield }
        assertEquals(6, powerOf(brute))
        alice.castsWithoutCosts(ruin, target = brute)
        playOut()
        assertEquals(1, powerOf(nymph))
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.life shouldBe 20 }
    }
}
