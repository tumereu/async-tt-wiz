package arcanum.engine.sets.m13

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** Magic 2013 sweep in play: what stands next to the set's fixes, on invented cards. */
class M13SweepScenariosTest {
    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })
    private fun Scenario.libraries() = players.forEach { it.library("Forest", "Forest", "Forest", "Forest") }
    private fun Scenario.offered() = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }

    private val undertow = Cards.invent("Sweep Undertow", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val scrapping = Cards.invent("Sweep Scrapping", "{W}", "Instant", "Destroy target artifact or enchantment.")

    // ---- "Sacrifice this Aura: Regenerate enchanted creature."

    private val renewal = Cards.invent("Mosswrapped Renewal", "{1}{G}", "Enchantment — Aura", """
        Enchant creature
        Sacrifice this Aura: Regenerate enchanted creature.
    """)
    private val mirror = Cards.invent("Sweep Mirror", "{2}", "Artifact",
        "{1}, {T}: Copy target activated or triggered ability you control. You may choose new targets for the copy.")

    private fun Scenario.renewalBoard() {
        alice.battlefield(renewal, mirror, Plain.bear, Plain.ogre, "Swamp", "Swamp", "Swamp", "Swamp", "Island")
        alice.hand(Plain.doom, Plain.doom, undertow)
    }

    // CR 608.2h, 701.19a: the Aura is gone as its cost is paid; the creature it was last attached to (not one before that) is known from its last known information
    @Test
    fun theSacrificedAurasLastCreatureRegenerates() = scenario {
        renewalBoard()
        attach(renewal, Plain.ogre)
        attach(renewal, Plain.bear)
        alice.activates(renewal)
        resolveAll()
        expect { alice.graveyard has renewal }
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        alice.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.tapped shouldBe true
            alice.graveyard has Plain.ogre
        }
    }

    // CR 707.10, 608.2h: a copy of the ability knows the creature too: two shields
    @Test
    fun aCopyOfTheAbilityKnowsTheCreatureToo() = scenario {
        renewalBoard()
        attach(renewal, Plain.bear)
        alice.activates(renewal)
        val ability = state.stack.last()
        alice.activates(mirror)
        while (pending != null) when (val d = pending) {
            is Decision.Targets -> answer(Answer.Targets(listOf(TargetRef.Object(ability))))
            is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
            else -> error("unexpected $d")
        }
        resolveAll()
        repeat(2) {
            alice.casts(Plain.doom, target = Plain.bear)
            resolveAll()
        }
        expect { Plain.bear.zone shouldBe Zone.Battlefield }
    }

    // CR 400.7, 701.19a: returned to hand in response, the creature that comes back is a new object without the shield
    @Test
    fun aCreatureThatLeftIsNotShieldedAsItReturns() = scenario {
        renewalBoard()
        attach(renewal, Plain.bear)
        alice.activates(renewal)
        alice.casts(undertow, target = Plain.bear)
        resolveAll()
        alice.castsWithoutCosts(Plain.bear)
        resolveAll()
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect { alice.graveyard has Plain.bear }
    }

    // ---- "it" and "its" are the equipped creature (CR 608.2c)

    private val harness = Cards.invent("Sweep Harness", "{2}", "Artifact — Equipment", """
        {2}: Untap equipped creature. It gains first strike until end of turn.
        {1}: Equipped creature gets +X/+0 until end of turn, where X is its toughness.
        Equip {1}
    """)

    // CR 608.2c, 608.2h: also when the Equipment has been destroyed in response
    @Test
    fun theEquippedCreatureGainsTheKeyword() = scenario {
        alice.battlefield(harness, "Plains", "Plains", "Plains")
        alice.battlefield(Plain.turtle, tapped = true)
        alice.hand(scrapping)
        attach(harness, Plain.turtle)
        alice.activates(harness)
        alice.casts(scrapping, target = harness)
        resolveAll()
        expect {
            alice.graveyard has harness
            Plain.turtle.tapped shouldBe false
            Plain.turtle hasKeyword Keyword.FirstStrike
        }
    }

    // CR 608.2h: 1/4, so +4/+0
    @Test
    fun xIsTheEquippedCreaturesToughness() = scenario {
        alice.battlefield(harness, Plain.turtle, "Plains")
        attach(harness, Plain.turtle)
        alice.activates(harness, ability = 1)
        resolveAll()
        expect {
            Plain.turtle.power shouldBe 5
            Plain.turtle.toughness shouldBe 4
        }
    }

    // ---- "[A], then [B] if [condition]" (CR 608.2c)

    private val tempering = Cards.invent("Sweep Tempering", "{W}", "Sorcery", "Put a +1/+1 counter on target creature, then draw a card if its power is 4 or greater.")
    private val salvage = Cards.invent("Sweep Salvage", "{W}", "Sorcery", "Destroy target artifact, then draw a card if it's legendary.")
    private val relic = Cards.invent("Sweep Relic", "{3}", "Legendary Artifact", "")

    // CR 608.2c: the counter is put either way; the power is asked about after it
    @Test
    fun theFirstInstructionHappensWhateverTheLastOnesIfSays() = scenario {
        libraries()
        alice.battlefield(Plain.bear, Plain.ogre, "Plains", "Plains")
        alice.hand(tempering, tempering)
        alice.casts(tempering, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.counters(Plain.p1p1) shouldBe 1
            alice.hand.size shouldBe 1
        }
        alice.casts(tempering, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.ogre.counters(Plain.p1p1) shouldBe 1
            alice.hand.names shouldBe listOf<String?>("Forest")
        }
    }

    // CR 608.2c, 608.2h: the destroyed artifact is judged as it last existed
    @Test
    fun theDestroyedArtifactIsJudgedAsItWas() = scenario {
        libraries()
        alice.battlefield("Plains", "Plains")
        bob.battlefield(Plain.idol, relic)
        alice.hand(salvage, salvage)
        alice.casts(salvage, target = Plain.idol)
        resolveAll()
        expect {
            bob.graveyard has Plain.idol
            alice.hand.size shouldBe 1
        }
        alice.casts(salvage, target = relic)
        resolveAll()
        expect {
            bob.graveyard has relic
            alice.hand.names shouldBe listOf<String?>("Forest")
        }
    }

    // ---- "Until end of turn, [A] and [B]": both end (CR 611.2a, 514.2)

    private val fervor = Cards.invent("Sweep Fervor", "{R}", "Sorcery", "Until end of turn, target creature gets +2/+0 and that creature gains trample.")
    private val dominion = Cards.invent("Sweep Dominion", "{R}", "Sorcery", "Until end of turn, you gain control of target creature and it gains haste.")

    @Test
    fun bothHalvesEndWithTheTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(Plain.bear, "Mountain", "Mountain")
        carol.battlefield(Plain.ogre)
        alice.hand(fervor, dominion)
        alice.casts(fervor, target = Plain.bear)
        resolveAll()
        alice.casts(dominion, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 4
            Plain.bear hasKeyword Keyword.Trample
            Plain.ogre.controller shouldBe alice.id
            Plain.ogre hasKeyword Keyword.Haste
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            Plain.bear.power shouldBe 2
            Plain.bear lacksKeyword Keyword.Trample
            Plain.ogre.controller shouldBe carol.id
            Plain.ogre lacksKeyword Keyword.Haste
        }
    }

    // ---- "Tap those creatures." after damage

    private val squall = Cards.invent("Sweep Squall", "{2}{R}", "Sorcery", "Sweep Squall deals 1 damage to each creature with flying. Tap those creatures.")
    private val redproof = Cards.invent("Sweep Redproof Hawk", "{1}{W}", "Creature — Bird", "Flying, protection from red", "1/1")
    private val shrinker = Cards.invent("Sweep Cloudling", "{1}{U}", "Creature — Elemental", "Flying", "1/3")

    // CR 608.2c, 702.16e: every creature with flying is one of "those", also one the damage was prevented to
    @Test
    fun aCreatureWhoseDamageWasPreventedIsOneOfThose() = scenario(players = 3) {
        alice.battlefield(shrinker, "Mountain", "Mountain", "Mountain")
        bob.battlefield(redproof, Plain.bear)
        carol.battlefield(Plain.flyer)
        alice.hand(squall)
        alice.casts(squall)
        resolveAll()
        expect {
            redproof.zone shouldBe Zone.Battlefield
            redproof.tapped shouldBe true
            Plain.flyer.tapped shouldBe true
            shrinker.tapped shouldBe true
            Plain.bear.tapped shouldBe false
        }
    }

    // ---- A card of each of several kinds

    private val prism = Cards.invent("Sweep Prism", "{3}", "Sorcery",
        "Search your library for an Island card, a Swamp card, and a Mountain card. Reveal those cards, put them into your hand, then shuffle.")
    private val strand = Cards.invent("Sweep Strand", null, "Land — Island Swamp", "({T}: Add {U} or {B}.)")
    private val tricolor = Cards.invent("Sweep Tricolor Summons", "{3}", "Sorcery",
        "Search your library for a white card, a blue card, and a black card. Reveal those cards, put them into your hand, then shuffle.")
    private val golden = Cards.invent("Sweep Azorling", "{W}{U}", "Creature — Bird", "", "1/1")

    // CR 701.23a, 701.23b: the Island not found, the same land may be found as the Swamp
    @Test
    fun aCardOfTwoKindsMayBeFoundAsTheSecond() = scenario {
        alice.lands("Forest", 3)
        alice.hand(prism)
        alice.library(strand, "Island", "Swamp", "Mountain")
        alice.casts(prism)
        resolveAll()
        assertEquals(setOf<String?>(strand, "Island"), offered().toSet())
        alice.chooses("Island")
        resolveAll()
        assertEquals(setOf<String?>(strand, "Swamp"), offered().toSet())
        alice.chooses(strand)
        resolveAll()
        alice.chooses("Mountain")
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>("Island", strand, "Mountain")
            alice.library.names shouldBe listOf<String?>("Swamp")
        }
    }

    // CR 701.23h: a white and blue card found as the white one isn't offered as the blue one
    @Test
    fun aGoldCardIsFoundOnce() = scenario {
        alice.lands("Forest", 3)
        alice.hand(tricolor)
        alice.library(golden, Plain.turtle, Plain.doom, "Forest")
        alice.casts(tricolor)
        resolveAll()
        assertEquals(listOf<String?>(golden), offered())
        alice.chooses(golden)
        resolveAll()
        assertEquals(listOf<String?>(Plain.turtle), offered())
        alice.chooses(Plain.turtle)
        resolveAll()
        alice.chooses(Plain.doom)
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(golden, Plain.turtle, Plain.doom)
            alice.library.names shouldBe listOf<String?>("Forest")
        }
    }

    // ---- "Whenever a creature you control deals combat damage to a player, it deals that much damage to the chosen player."

    private val grudge = Cards.invent("Sweep Grudgekeeper", "{3}{R}", "Creature — Human", """
        As this creature enters, choose a player.
        Whenever a creature you control deals combat damage to a player, it deals that much damage to the chosen player.
    """, "1/1")
    private val leech = Cards.invent("Sweep Leech", "{1}{B}", "Creature — Leech", "Lifelink", "3/3")

    /** Alice's Grudgekeeper chose Carol; on turn 4 the Leech hits Bob: one trigger on the Stack, Alice at 23. */
    private fun Scenario.leechHitsBob() {
        libraries()
        alice.battlefield(leech, "Swamp", "Swamp")
        alice.hand(grudge, Plain.doom, Plain.doom)
        alice.castsWithoutCosts(grudge)
        resolveAll()
        answer(Answer.Player(carol.id))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(leech, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        assertEquals(1, state.stack.size)
        expect {
            bob.life shouldBe 17
            alice.life shouldBe 23
        }
    }

    // CR 608.2h, 113.7a, 702.15c: both the creature that deals it and the one that remembers the player are gone: the damage is dealt, with lifelink
    @Test
    fun theDamageIsDealtByACreatureThatHasLeft() = scenario(players = 3) {
        leechHitsBob()
        alice.casts(Plain.doom, target = leech)
        allPass()
        alice.casts(Plain.doom, target = grudge)
        resolveAll()
        expect {
            alice.graveyard has leech
            alice.graveyard has grudge
            carol.life shouldBe 17
            bob.life shouldBe 17
            alice.life shouldBe 26
        }
    }

    // CR 800.4a: nobody is dealt the damage in the place of a chosen player who has left
    @Test
    fun aChosenPlayerWhoLeftIsDealtNothing() = scenario(players = 3) {
        leechHitsBob()
        perform(Input.Concede(carol.id))
        resolveAll()
        expect {
            bob.life shouldBe 17
            alice.life shouldBe 23
        }
    }

    // ---- "Since your last turn" when the host trims the log and turns leave the regular order (CR 500.1, 500.7)

    private val warden = Cards.invent("Sweep Warden", "{1}{W}", "Enchantment",
        "At the beginning of your upkeep, if you haven't been dealt combat damage since your last turn, you draw a card and you lose 1 life.")
    private val moment = Cards.invent("Sweep Moment", "{1}{U}", "Sorcery", "Take an extra turn after this one.")

    // CR 500.7: Bob's turns 2 and 3 (extra) are both since Alice's turn 1; the events of turn 2 are kept until her turn 4 is over
    @Test
    fun damageBeforeAnExtraTurnIsSinceYourLastTurnAfterALogTrim() = scenario {
        libraries()
        alice.battlefield(warden)
        bob.battlefield(Plain.bear)
        bob.hand(moment)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.castsWithoutCosts(moment)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(Plain.bear)
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(bob.id, state.turn.active)
        state.forgetOlderTurns()
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(alice.id, state.turn.active)
        state.forgetOlderTurns()
        resolveAll()
        expect {
            alice.life shouldBe 18
            alice.hand.size shouldBe 0
        }
        advanceTo(TurnStep.Upkeep, turn = 5)
        state.forgetOlderTurns()
        assertEquals(emptyList(), state.eventsOf(2))
    }
}
