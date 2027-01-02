package arcanum.engine.sets.dka

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ogw.castable
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** DKA chunk 06, first half, in play: an artifact that is a creature in every other player's turn, attackers removed from combat by a revealed Forest card, a
 * creature made to attack in each combat of the turn, mana only for flashback spells cast from a graveyard, and a free spell sharing a card type with the
 * spell just countered. Invented names carry the real cards' oracle text. */
class DkaChunk06aUnreadScenariosTest {
    private val sentinel = Cards.invent("Parapet Sentinel", "{3}", "Artifact", """
        This artifact enters tapped.
        {T}: Add {C}.
        During turns other than yours, this artifact is a 2/3 Gargoyle artifact creature with flying.
    """)
    private val thicket = Cards.invent("Trackless Thicket", "{3}{G}{G}", "Enchantment",
        "Whenever a creature attacks you or a planeswalker you control, reveal the top card of your library. If it's a Forest card, remove that creature from combat. Then put the revealed card on the bottom of your library.")
    private val imps = Cards.invent("Jeering Imps", "{2}{R}", "Creature — Devil", "{2}{R}: Target creature attacks this turn if able.", "2/2")
    private val altar = Cards.invent("Altar of the Departed", "{3}", "Artifact", """
        This artifact enters tapped.
        {T}: Add two mana in any combination of colors. Spend this mana only to cast spells with flashback from a graveyard.
    """)
    private val backlash = Cards.invent("Backlash of Thought", "{4}{U}{U}", "Instant",
        "Counter target spell. You may cast a spell that shares a card type with it from your hand without paying its mana cost.")

    private val bear = Cards.invent("Dka06a Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Dka06a Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("Dka06a Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val hawk = Cards.invent("Dka06a Hawk", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    private val sentry = Cards.invent("Dka06a Sentry", "{1}{W}", "Creature — Soldier", "Vigilance", "2/2")
    private val walker = Cards.invent("Dka06a Walker", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "3")
    private val grove = Cards.invent("Dka06a Grove", null, "Land — Forest Plains")
    private val idol = Cards.invent("Dka06a Idol", "{2}", "Artifact")
    private val charm = Cards.invent("Dka06a Charm", "{W}", "Enchantment")
    private val golem = Cards.invent("Dka06a Golem", "{0}", "Artifact Creature — Golem", "", "3/3")
    private val stubborn = Cards.invent("Dka06a Stubborn Ox", "{0}", "Creature — Ox", "This spell can't be countered.", "2/4")
    private val shade = Cards.invent("Dka06a Shade", "{W}", "Enchantment Creature — Spirit",
        "Bestow {W} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)\nEnchanted creature gets +1/+1.", "1/1")
    private val refit = Cards.invent("Dka06a Refit", "{0}", "Instant", "Untap target artifact.")
    private val salve = Cards.invent("Dka06a Salve", "{0}", "Instant", "You gain 2 life.")
    private val encore = Cards.invent("Dka06a Encore", "{0}", "Sorcery",
        "Untap all creatures you control. After this main phase, there is an additional combat phase followed by an additional main phase.")
    private val echo = Cards.invent("Dka06a Echo", "{1}{U}", "Instant", "You gain 2 life.\nFlashback {U}{R}")
    private val murmur = Cards.invent("Dka06a Murmur", "{U}{R}", "Instant", "You gain 2 life.\nFlashback {8}{U}")
    private val revenant = Cards.invent("Dka06a Revenant", "{6}{U}{R}", "Creature — Spirit", "Escape—{U}{R}, Exile two other cards from your graveyard.", "2/2")
    private val spark = Cards.invent("Dka06a Spark", "{U}{R}", "Instant", "You gain 1 life.")
    private val kindle = Cards.invent("Dka06a Kindle", "{0}", "Sorcery",
        "Each instant and sorcery card in your graveyard gains flashback until end of turn. The flashback cost is equal to its mana cost.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island") }
    private fun Scenario.priorityTo(player: ScenarioPlayer) { while (state.priority.holder != player.id) passPriority() }
    private fun Scenario.attack(by: ScenarioPlayer, vararg attacks: Pair<String, TargetRef>) =
        perform(Input.DeclareAttackers(by.id, attacks.map { (attacker, defender) -> Attack(card(attacker), defender) }))
    private fun at(player: ScenarioPlayer): TargetRef = TargetRef.Player(player.id)
    private fun Scenario.offered(): Set<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet()

    // ---- Parapet Sentinel

    // CR 611.3a, 205.1b, 613.4b, 702.9b: an artifact only in your turn; in each other player's a 2/3 flying Gargoyle artifact creature, which blocks a flyer
    @Test
    fun theSentinelIsACreatureInEveryOtherPlayersTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(sentinel)
        bob.battlefield(hawk)
        expect { sentinel.types shouldBe listOf(CardType.Artifact) }
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        expect {
            sentinel.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            sentinel.subtypes shouldBe listOf(Subtype("Gargoyle"))
            sentinel.power shouldBe 2
            sentinel.toughness shouldBe 3
            sentinel hasKeyword Keyword.Flying
        }
        bob.attacks(hawk, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(sentinel to hawk)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 20
            bob.graveyard has hawk
            sentinel.zone shouldBe Zone.Battlefield
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { sentinel.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature) }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            sentinel.types shouldBe listOf(CardType.Artifact)
            sentinel.subtypes shouldBe emptyList()
            sentinel lacksKeyword Keyword.Flying
        }
    }

    // CR 109.5: "yours" is its controller's turn: under Bob's control it is a creature in Alice's
    @Test
    fun theSentinelFollowsItsControllersTurns() = scenario(players = 3) {
        alice.battlefield(sentinel)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(sentinel), duration = Duration.Indefinitely)
        expect {
            sentinel.controller shouldBe bob.id
            sentinel.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
        }
    }

    // CR 302.6: while it is a creature, its {T} ability waits until its controller has begun a turn with it
    @Test
    fun theSentinelIsSummoningSickUntilItsControllersNextTurn() {
        for ((turn, canTap) in listOf(2 to false, 5 to true)) scenario(players = 3) {
            libraries()
            alice.battlefield(*lands("Plains", 3))
            alice.hand(sentinel, refit)
            alice.casts(sentinel)
            resolveAll()
            expect { sentinel.tapped shouldBe true }
            alice.casts(refit, target = sentinel)
            resolveAll()
            expect { sentinel.tapped shouldBe false }
            advanceTo(TurnStep.Upkeep, turn = turn)
            priorityTo(alice)
            if (canTap) {
                alice.activates(sentinel)
                expect { sentinel.tapped shouldBe true }
                assertEquals(1, alice.pool.size)
            } else assertFailsWith<IllegalArgumentException> { alice.activates(sentinel) }
        }
    }

    // CR 302.6, 605.3a: no creature in the turn it came, so once untapped it can be tapped for mana at once
    @Test
    fun theSentinelTapsForManaInYourTurn() = scenario {
        alice.battlefield(sentinel, sick = true)
        alice.activates(sentinel)
        assertEquals(1, alice.pool.size)
    }

    // ---- Trackless Thicket

    // CR 506.4, 701.20a: the attacker is removed from combat, still tapped; the Forest goes to the bottom
    @Test
    fun aForestRemovesTheAttackerFromCombat() = scenario(players = 3) {
        alice.battlefield(thicket)
        alice.library("Forest", "Island", "Swamp")
        bob.battlefield(ogre)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, defender = "alice")
        resolveAll()
        expect {
            alice.library.names shouldBe listOf("Island", "Swamp", "Forest")
            ogre.tapped shouldBe true
        }
        assertEquals(emptyList(), state.combat?.attackers.orEmpty())
        advanceTo(TurnStep.PostcombatMain)
        expect { alice.life shouldBe 20 }
    }

    // CR 608.2c: another card goes to the bottom as well, and the attack goes on; CR 701.20b: with no card there nothing is revealed
    @Test
    fun anotherCardLetsTheAttackThrough() {
        for (library in listOf(listOf(bear, "Forest"), emptyList())) scenario {
            alice.battlefield(thicket)
            alice.library(*library.toTypedArray())
            bob.battlefield(ogre)
            turn(number = 2, active = bob)
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks(ogre)
            resolveAll()
            expect { alice.library.names shouldBe library.reversed() }
            advanceTo(TurnStep.EndOfCombat)
            expect { alice.life shouldBe 17 }
        }
    }

    // CR 508.3a: one trigger for each creature attacking Alice or her planeswalker, each revealing a new card; none for the attack on Carol; 205.3i: a
    // nonbasic land with the type Forest is a Forest card
    @Test
    fun eachAttackerOfAliceOrHerPlaneswalkerIsJudgedAlone() = scenario(players = 3) {
        alice.battlefield(thicket)
        alice.battlefield(walker, counters = listOf(CounterKind.Loyalty to 3))
        alice.library("Forest", grove, "Forest", "Island")
        bob.battlefield(ogre, bear, giant)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        attack(bob, ogre to at(alice), bear to TargetRef.Object(card(walker)), giant to at(carol))
        resolveAll()
        expect { alice.library.names shouldBe listOf("Forest", "Island", "Forest", grove) }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 20
            walker.counters(CounterKind.Loyalty) shouldBe 3
            carol.life shouldBe 15
        }
    }

    // ---- Jeering Imps

    // CR 508.1d, 514.2: the creature must attack in each combat of the turn, any player it may attack; the next turn it is free again
    @Test
    fun theTauntedCreatureAttacksInEachCombatOfTheTurn() = scenario(players = 3) {
        turn(number = 2, active = bob, step = TurnStep.Upkeep, priority = alice)
        libraries()
        alice.battlefield(imps, *lands("Mountain", 3))
        bob.battlefield(sentry)
        bob.hand(encore)
        alice.activates(imps, target = sentry)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain)
        bob.casts(encore)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { attack(bob) }
        attack(bob, sentry to at(carol))
        advanceTo(TurnStep.PostcombatMain)
        expect { carol.life shouldBe 18 }
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { attack(bob) }
        attack(bob, sentry to at(carol))
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 16 }
        advanceTo(TurnStep.DeclareAttackers, turn = 5)
        attack(bob)
    }

    // CR 508.1a, 508.1d: a tapped creature is a legal target but can't attack, so nothing is asked of its controller
    @Test
    fun aTappedCreatureNeedNotAttack() = scenario {
        turn(number = 2, active = bob, step = TurnStep.BeginningOfCombat, priority = alice)
        alice.battlefield(imps, *lands("Mountain", 3))
        bob.battlefield(bear, tapped = true)
        bob.battlefield(ogre)
        alice.activates(imps, target = bear)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        attack(bob)
        expect { bear.tapped shouldBe true }
    }

    // ---- Altar of the Departed

    // CR 106.6, 702.34a: two different colors pay the flashback cost
    @Test
    fun theAltarPaysForAFlashbackSpell() = scenario {
        alice.battlefield(altar)
        alice.graveyard(echo)
        alice.casts(echo)
        resolveAll()
        expect {
            alice.life shouldBe 22
            altar.tapped shouldBe true
            echo.zone shouldBe Zone.Exile
        }
    }

    // CR 106.6, 601.2a: neither a card with flashback cast from the hand nor a spell without it cast from the graveyard (escape, CR 702.138a)
    @Test
    fun theAltarPaysForNothingElse() {
        for ((mana, offered) in listOf(arrayOf(altar) to setOf(echo), arrayOf("Island", "Mountain") to setOf(echo, murmur, revenant))) scenario {
            alice.battlefield(*mana)
            alice.hand(murmur)
            alice.graveyard(echo, revenant, "Plains", "Plains")
            assertEquals<Set<String?>>(offered, castable().toSet())
        }
    }

    // CR 702.34a, 400.7g: a card that was given flashback has it as a spell too
    @Test
    fun theAltarPaysForAGrantedFlashback() = scenario {
        alice.battlefield(altar)
        alice.hand(kindle)
        alice.graveyard(spark)
        alice.casts(kindle)
        resolveAll()
        alice.casts(spark)
        resolveAll()
        expect {
            alice.life shouldBe 21
            altar.tapped shouldBe true
            spark.zone shouldBe Zone.Exile
        }
    }

    // ---- Backlash of Thought

    /** Alice has the mana for her counterspell, and [hand] with it; it is Bob's turn. */
    private fun Scenario.backlashIn(vararg hand: String) {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Island", 6))
        alice.hand(backlash, *hand)
    }

    /** Alice answers the spell [on] with the counterspell, which resolves up to its choice. */
    private fun Scenario.backlashes(on: String) {
        priorityTo(alice)
        alice.casts(backlash, target = on)
        resolveAll()
    }

    // CR 608.2g, 608.2h, 305.9: an artifact or creature card may be cast, also in another player's turn; an instant shares no type, a land is never cast
    @Test
    fun aSpellSharingATypeIsCastFree() = scenario(players = 3) {
        backlashIn(bear, idol, salve, "Plains")
        bob.hand(golem)
        bob.casts(golem)
        backlashes(golem)
        assertEquals<Set<String?>>(setOf(bear, idol), offered())
        alice.chooses(bear)
        resolveAll()
        expect {
            bob.graveyard has golem
            alice.battlefield has bear
            alice.graveyard has backlash
            alice.hand has idol
        }
    }

    // CR 608.2c, 101.2: the free spell doesn't depend on the countering: the spell that can't be countered stays on the Stack
    @Test
    fun aSpellThatCantBeCounteredStillLetsAliceCast() = scenario {
        backlashIn(bear, charm)
        bob.hand(stubborn)
        bob.casts(stubborn)
        backlashes(stubborn)
        assertEquals<Set<String?>>(setOf(bear), offered())
        alice.chooses(bear)
        resolveAll()
        expect {
            alice.battlefield has bear
            bob.battlefield has stubborn
        }
    }

    // CR 702.103b, 608.2h: a bestowed spell was an enchantment, not a creature, as it last existed on the Stack
    @Test
    fun theTypesAreTheOnesTheSpellHadOnTheStack() = scenario {
        backlashIn(bear, charm)
        bob.battlefield("Plains", ogre)
        bob.hand(shade)
        bob.casts(shade, way = alternativeOf(shade, Keyword.Bestow.Kind), target = ogre)
        backlashes(shade)
        assertEquals<Set<String?>>(setOf(charm), offered())
        alice.chooses(charm)
        resolveAll()
        expect {
            bob.graveyard has shade
            alice.battlefield has charm
            alice.hand has bear
        }
    }

    // CR 608.2d: declined, or with no card sharing a type, the spell is just countered
    @Test
    fun theFreeSpellIsOptional() {
        for (spell in listOf(golem, salve)) scenario {
            backlashIn(bear)
            bob.hand(spell)
            bob.casts(spell)
            backlashes(spell)
            if (spell == golem) alice.chooses()
            resolveAll()
            assertNull(pending)
            expect {
                bob.graveyard has spell
                bob.life shouldBe 20
                alice.hand.names shouldBe listOf(bear)
            }
        }
    }
}
