package arcanum.engine.sets.avr

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.LtrPlain
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.soulbond.Soulbond
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Avacyn Restored chunk 03a in play: the invented names carry the oracle text of Treacherous Pit-Dweller, Demonlord of Ashmouth, Howlgeist, Gisela,
 * Blade of Goldnight, Descendants' Path, Joint Assault and Flowering Lumberknot; and the order of effects that prevent part of the damage (CR 616.1e).
 */
class AvrChunk03UndyingPairingAndPreventionScenariosTest {
    private val undyingLine = "Undying (When this creature dies, if it had no +1/+1 counters on it, return it to the battlefield under its owner's control with a +1/+1 counter on it.)"
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val turncoat = Cards.invent("Pitbound Turncoat", "{B}{B}", "Creature — Demon",
        "When this creature enters from a graveyard, target opponent gains control of it.\n$undyingLine", "4/3")
    private val tyrant = Cards.invent("Tyrant of Cinder Maw", "{2}{B}{B}", "Creature — Demon",
        "Flying\nWhen this creature enters, exile it unless you sacrifice another creature.\n$undyingLine", "5/4")
    private val howlspirit = Cards.invent("Moonlit Howlspirit", "{5}{G}", "Creature — Spirit Wolf",
        "Creatures with power less than this creature's power can't block it.\n$undyingLine", "4/2")
    private val serah = Cards.invent("Serah, Edge of Sunrise", "{4}{R}{W}{W}", "Legendary Creature — Angel", """
        Flying, first strike
        If a source would deal damage to an opponent or a permanent an opponent controls, that source deals double that damage to that player or permanent instead.
        If a source would deal damage to you or a permanent you control, prevent half that damage, rounded up.
    """, "5/5")
    private val trail = Cards.invent("Lineage Trail", "{2}{G}", "Enchantment", "At the beginning of your upkeep, reveal the top card of your library. " +
        "If it's a creature card that shares a creature type with a creature you control, you may cast it without paying its mana cost. " +
        "If you don't cast it, put it on the bottom of your library.")
    private val offensive = Cards.invent("Paired Offensive", "{G}", "Instant",
        "Target creature gets +2/+2 until end of turn. If it's paired with a creature, that creature also gets +2/+2 until end of turn.")
    private val knotwood = Cards.invent("Blooming Knotwood", "{3}{G}", "Creature — Treefolk",
        "This creature can't attack or block unless it's paired with a creature with soulbond.", "5/5")

    private val reckoning = Cards.invent("Moorland Reckoning", "{B}", "Instant", "Destroy target creature.")
    private val graveCall = Cards.invent("Hollow Grave Call A03", "{3}{B}", "Sorcery", "Put target creature card from a graveyard onto the battlefield under your control.")
    private val kinbinder = Cards.invent("Bramble Kinbinder A03", "{1}{G}", "Creature — Human Druid", """
        Soulbond (You may pair this creature with another unpaired creature when either enters. They remain paired for as long as you control both of them.)
        As long as this creature is paired with another creature, both creatures have vigilance.
    """, "2/2")
    private val elf = Cards.invent("Mossback Elfkin A03", "{G}", "Creature — Elf", "", "1/1")
    private val elder = Cards.invent("Elfkin Elder A03", "{3}{G}", "Creature — Elf Druid", "", "3/4")
    private val ox = Cards.invent("Fenland Ox A03", "{2}{G}", "Creature — Ox", "", "3/3")
    private val brute = Cards.invent("Fenland Brute A03", "{3}{G}", "Creature — Giant", "", "5/5")
    private val rook = Cards.invent("Fenland Rook A03", "{W}", "Creature — Bird", "", "1/1")
    private val bruin = Cards.invent("Fenland Bruin A03", "{3}{G}", "Creature — Bear", "", "4/4")
    private val mimicry = Cards.invent("Lanternlit Shapechanger A03", "{2}", "Creature — Shapeshifter", "Changeling (This card is every creature type.)", "2/2")
    private val hush = Cards.invent("Witless Hush A03", "{U}", "Instant", "Target creature loses all abilities until end of turn.")
    private val tremor = Cards.invent("Tremor of Ash A03", "{2}{R}", "Sorcery", "Tremor of Ash A03 deals 3 damage to each player.")
    private val scorch = Cards.invent("Measured Scorch A03", "{X}{R}", "Sorcery", "Measured Scorch A03 deals X damage to target player.")
    private val runes = Cards.invent("Threshold Runes A03", "{2}{W}", "Enchantment", "If a source would deal damage to you, prevent 1 of that damage.")
    private val aegis = Cards.invent("Threshold Aegis A03", "{2}{W}", "Enchantment", "If a source would deal damage to you, prevent all but 1 of that damage.")

    private fun Scenario.kills(name: String) {
        alice.castsWithoutCosts(reckoning, target = name)
        resolveAll()
    }

    // ---- Treacherous Pit-Dweller

    // CR 603.6a, 702.93a, 603.3a, 613.1b: cast, it stays Alice's; back from her graveyard, she chooses the opponent who gains control of it; dying again with
    // the counter it stays in its owner's graveyard (3 players)
    @Test
    fun turncoatGoesToTheChosenOpponentOnceItReturns() = scenario(players = 3) {
        alice.hand(turncoat, reckoning, reckoning)
        alice.castsWithoutCosts(turncoat)
        resolveAll()
        assertNull(pending)
        expect { turncoat.controller shouldBe alice.id }
        kills(turncoat)
        val asked = decision<Decision.Targets>()
        assertEquals(alice.id, asked.player)
        assertEquals(setOf(target("bob"), target("carol")), asked.options.toSet())
        answer(Answer.Targets(listOf(target("carol"))))
        resolveAll()
        expect {
            turncoat.controller shouldBe carol.id
            turncoat.counters(p1p1) shouldBe 1
            turncoat.power shouldBe 5
        }
        kills(turncoat)
        expect { alice.graveyard has turncoat }
    }

    // CR 603.3a: Bob put it onto the battlefield, so its trigger is his and the opponent he targets may be its owner
    @Test
    fun turncoatPutOntoTheBattlefieldByBobGoesToAnOpponentOfHis() = scenario(players = 3) {
        alice.graveyard(turncoat)
        bob.hand(graveCall)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(graveCall, target = turncoat)
        resolveAll()
        val asked = decision<Decision.Targets>()
        assertEquals(bob.id, asked.player)
        assertEquals(setOf(target("alice"), target("carol")), asked.options.toSet())
        answer(Answer.Targets(listOf(target("alice"))))
        resolveAll()
        expect { turncoat.controller shouldBe alice.id }
    }

    // CR 400.7: killed in response to its trigger, it isn't the permanent the trigger is about any more: nobody gains control of anything
    @Test
    fun turncoatKilledInResponseStaysInTheGraveyard() = scenario {
        alice.hand(turncoat, reckoning, reckoning)
        alice.castsWithoutCosts(turncoat)
        resolveAll()
        alice.castsWithoutCosts(reckoning, target = turncoat)
        resolve()
        resolve()
        expect { turncoat.controller shouldBe alice.id }
        assertEquals(1, state.stack.size)
        kills(turncoat)
        expect {
            alice.graveyard has turncoat
            bob.battlefield.names shouldBe emptyList()
        }
    }

    // ---- Demonlord of Ashmouth

    // CR 118.12, 702.93a: another creature is sacrificed and it stays; it dies, returns, and asks again; with no other creature it is exiled, for good
    @Test
    fun tyrantAsksForACreatureEachTimeItEnters() = scenario {
        alice.battlefield(ox)
        alice.hand(tyrant, reckoning)
        alice.castsWithoutCosts(tyrant)
        playOut(ox)
        expect {
            alice.battlefield has tyrant
            alice.graveyard has ox
        }
        alice.castsWithoutCosts(reckoning, target = tyrant)
        playOut()
        expect { tyrant.zone shouldBe Zone.Exile }
    }

    // CR 700.4: declined, it is exiled: it didn't die, so undying doesn't return it
    @Test
    fun tyrantIsExiledWhenDeclined() = scenario {
        alice.battlefield(ox)
        alice.hand(tyrant)
        alice.castsWithoutCosts(tyrant)
        playOut(may = false)
        expect {
            tyrant.zone shouldBe Zone.Exile
            alice.battlefield has ox
        }
    }

    // ---- Howlgeist

    private fun howlspiritAttacks(returned: Boolean, blocks: Boolean) = scenario {
        alice.battlefield(howlspirit, counters = if (returned) listOf(p1p1 to 1) else emptyList())
        bob.battlefield(bruin)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(howlspirit)
        advanceTo(TurnStep.DeclareBlockers)
        if (blocks) bob.blocks(bruin to howlspirit) else assertFailsWith<Throwable> { bob.blocks(bruin to howlspirit) }
    }

    // CR 509.1b: a 4/4 may block the 4/2, its power isn't less
    @Test
    fun aCreatureOfEqualPowerBlocksHowlspirit() = howlspiritAttacks(returned = false, blocks = true)

    // CR 509.1b, 613.4c: with undying's counter it is 5/3 and the 4/4 can't
    @Test
    fun theCounterKeepsItFromBlocking() = howlspiritAttacks(returned = true, blocks = false)

    // ---- Gisela, Blade of Goldnight

    // CR 615.10, 701.10g, 107.1a: 3 damage to each player: Alice, whose spell it is, is dealt 1, each opponent 6 (3 players)
    @Test
    fun serahHalvesForAliceAndDoublesForEachOpponent() = scenario(players = 3) {
        alice.battlefield(serah)
        alice.hand(tremor)
        alice.castsWithoutCosts(tremor)
        resolveAll()
        assertNull(pending)
        expect {
            alice.life shouldBe 19
            bob.life shouldBe 14
            carol.life shouldBe 14
        }
    }

    // CR 701.10g: whoever controls the source: Bob's damage to Carol is doubled too
    @Test
    fun serahDoublesBobsDamageToCarol() = scenario(players = 3) {
        alice.battlefield(serah)
        bob.hand(scorch)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(scorch, target = "carol", x = 2)
        resolveAll()
        expect { carol.life shouldBe 16 }
    }

    // CR 615.10, 107.1a: each attacker's damage is halved by itself: 1 is prevented, of 5 is 2 left
    @Test
    fun serahHalvesEachAttackersDamage() = scenario {
        alice.battlefield(serah)
        bob.battlefield(rook, brute)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(rook, brute)
        advanceTo(TurnStep.DeclareBlockers)
        declareNone()
        advanceTo(TurnStep.EndOfCombat)
        expect { alice.life shouldBe 18 }
    }

    /** [damage] is dealt to Alice by Bob's spell: she is asked which applies first [asked] times, each time taking [first]'s. */
    private fun scorched(damage: Int, mine: List<String>, bobs: List<String> = emptyList(), first: String? = null, life: Int) = scenario {
        alice.battlefield(*mine.toTypedArray())
        bob.battlefield(*bobs.toTypedArray())
        bob.hand(scorch)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(scorch, target = "alice", x = damage)
        resolveAll()
        if (first != null) {
            val asked = decision<Decision.ChooseReplacement>()
            assertEquals(alice.id, asked.player)
            val source = if (first == "bobs") card(bobs.single(), owner = bob) else card(first, owner = alice)
            answer(Answer.Replacement(asked.options.single { it.source == source }.index))
            resolveAll()
        }
        assertNull(pending)
        expect { alice.life shouldBe life }
    }

    // CR 616.1e, f: prevention effects whose order changes what is left are ordered by the player the damage would be dealt to: half of 7, then 1 less
    @Test
    fun halfFirstThenOne() = scorched(7, mine = listOf(serah, runes), first = serah, life = 18)

    // CR 616.1e, f: 1 less than 7, then half
    @Test
    fun oneFirstThenHalf() = scorched(7, mine = listOf(serah, runes), first = runes, life = 17)

    // CR 616.1e: 8 damage is 3 in either order, so nothing is asked
    @Test
    fun theSameEitherWayIsntAsked() = scorched(8, mine = listOf(serah, runes), life = 17)

    // CR 616.1e: two effects that each prevent 1 leave the same in any order
    @Test
    fun twoThatPreventOneArentAsked() = scorched(5, mine = listOf(runes, runes), life = 17)

    // CR 616.1e, 615.1a: "all but 1" first leaves 1, which the other prevents
    @Test
    fun allButOneFirst() = scorched(5, mine = listOf(aegis, runes), first = aegis, life = 20)

    // CR 616.1e, 615.1a: 1 first, then all but 1 of the 4 left
    @Test
    fun allButOneLast() = scorched(5, mine = listOf(aegis, runes), first = runes, life = 19)

    // CR 616.1e: Bob's Serah doubles what Alice's halves: 3 doubled is 6, half of it 3
    @Test
    fun doubledThenHalved() = scorched(3, mine = listOf(serah), bobs = listOf(serah), first = "bobs", life = 17)

    // CR 616.1e: 3 halved is 1, doubled 2
    @Test
    fun halvedThenDoubled() = scorched(3, mine = listOf(serah), bobs = listOf(serah), first = serah, life = 18)

    // CR 616.1e: 4 halved and doubled is 4 in either order
    @Test
    fun anEvenAmountHalvedAndDoubledIsntAsked() = scorched(4, mine = listOf(serah), bobs = listOf(serah), life = 16)

    // ---- Descendants' Path

    // CR 608.2g, 118.9: an Elf on top shares a type with Alice's Elf: cast free in her upkeep
    @Test
    fun trailCastsACreatureOfASharedType() = scenario {
        alice.battlefield(trail, elf)
        aliceUpkeep(elder)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            alice.battlefield has elder
            alice.library.names shouldBe listOf(LtrPlain.ogre, LtrPlain.ogre)
        }
    }

    // CR 608.2c: not cast, it goes to the bottom
    @Test
    fun trailPutsADeclinedCardOnTheBottom() = scenario {
        alice.battlefield(trail, elf)
        aliceUpkeep(elder)
        resolveAll()
        may(false)
        resolveAll()
        expect { alice.library.names shouldBe listOf(LtrPlain.ogre, LtrPlain.ogre, elder) }
    }

    // CR 608.2c, 109.5: only an opponent's creature shares a type: put on the bottom without a question (3 players)
    @Test
    fun trailDoesntLookAtOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(trail, ox)
        bob.battlefield(elf)
        carol.battlefield(elf)
        aliceUpkeep(elder)
        resolveAll()
        assertNull(pending)
        expect { alice.library.names shouldBe listOf(LtrPlain.ogre, LtrPlain.ogre, elder) }
    }

    // CR 608.2c: a card that isn't a creature card goes there too
    @Test
    fun trailPutsANoncreatureCardOnTheBottom() = scenario {
        alice.battlefield(trail, mimicry)
        aliceUpkeep(tremor)
        resolveAll()
        assertNull(pending)
        expect { alice.library.names shouldBe listOf(LtrPlain.ogre, LtrPlain.ogre, tremor) }
    }

    // CR 702.73a, 205.3m: a changeling shares a type with any creature that has one
    @Test
    fun trailCastsAChangeling() = scenario {
        alice.battlefield(trail, ox)
        aliceUpkeep(mimicry)
        resolveAll()
        may(true)
        resolveAll()
        expect { alice.battlefield has mimicry }
    }

    // CR 608.2h: what shares a type is judged as the trigger resolves: Alice's only Elf has died by then
    @Test
    fun trailJudgesSharedTypesAsItResolves() = scenario {
        alice.battlefield(trail, elf)
        alice.hand(reckoning)
        aliceUpkeep(elder)
        alice.castsWithoutCosts(reckoning, target = elf)
        resolveAll()
        assertNull(pending)
        expect { alice.library.names shouldBe listOf(LtrPlain.ogre, LtrPlain.ogre, elder) }
    }

    // ---- Joint Assault

    private fun Scenario.partnerOf(name: String): String? = Soulbond.partner(state, card(name))?.let { nameOf(state.objOrThrow(it)) }

    /** Alice's Kinbinder paired with [name] as that enters. */
    private fun Scenario.pairKinbinder(name: String) {
        alice.castsWithoutCosts(name)
        playOut(name)
        assertEquals(name, partnerOf(kinbinder))
    }

    // CR 702.95b, 608.2h: both creatures of the pair get +2/+2, each once, until end of turn though the pair ends before (CR 611.2c)
    @Test
    fun offensivePumpsThePair() = scenario {
        alice.battlefield(kinbinder)
        alice.hand(ox, offensive, reckoning)
        pairKinbinder(ox)
        alice.castsWithoutCosts(offensive, target = ox)
        resolveAll()
        expect {
            ox.power shouldBe 5
            ox.toughness shouldBe 5
            kinbinder.power shouldBe 4
            kinbinder.toughness shouldBe 4
        }
        kills(kinbinder)
        assertNull(partnerOf(ox))
        expect { ox.power shouldBe 5 }
    }

    // CR 702.95b: with no partner only the target, whatever else is paired
    @Test
    fun offensivePumpsAnUnpairedCreatureAlone() = scenario {
        alice.battlefield(kinbinder, brute)
        alice.hand(ox, offensive)
        pairKinbinder(ox)
        alice.castsWithoutCosts(offensive, target = brute)
        resolveAll()
        expect {
            brute.power shouldBe 7
            ox.power shouldBe 3
            kinbinder.power shouldBe 2
        }
    }

    // CR 608.2h: paired or not as it resolves: the partner destroyed in response
    @Test
    fun offensiveAfterThePairEnded() = scenario {
        alice.battlefield(kinbinder)
        alice.hand(ox, offensive, reckoning)
        pairKinbinder(ox)
        alice.castsWithoutCosts(offensive, target = ox)
        kills(kinbinder)
        expect {
            ox.power shouldBe 5
            alice.graveyard has kinbinder
        }
    }

    // ---- Flowering Lumberknot

    // CR 508.1c: an unpaired creature with soulbond beside it isn't enough
    @Test
    fun knotwoodCantAttackUnpaired() = scenario {
        alice.battlefield(knotwood, kinbinder)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<Throwable> { alice.attacks(knotwood) }
    }

    // CR 509.1b
    @Test
    fun knotwoodCantBlockUnpaired() = scenario {
        alice.battlefield(knotwood, kinbinder)
        bob.battlefield(rook)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(rook)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { alice.blocks(knotwood to rook) }
    }

    // CR 702.95a, b, 508.1c: paired by the other's soulbond as that enters, it attacks
    @Test
    fun knotwoodAttacksPaired() = scenario {
        alice.battlefield(knotwood)
        alice.hand(kinbinder)
        alice.castsWithoutCosts(kinbinder)
        playOut(knotwood)
        assertEquals(knotwood, partnerOf(kinbinder))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(knotwood)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 15 }
    }

    // CR 702.95e, 613.1f: a partner that lost its abilities is still paired with it, but isn't a creature with soulbond any more
    @Test
    fun knotwoodNeedsThePartnersSoulbondNow() = scenario {
        alice.battlefield(knotwood)
        alice.hand(kinbinder, hush)
        alice.castsWithoutCosts(kinbinder)
        playOut(knotwood)
        alice.castsWithoutCosts(hush, target = kinbinder)
        resolveAll()
        assertEquals(knotwood, partnerOf(kinbinder))
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<Throwable> { alice.attacks(knotwood) }
    }
}
