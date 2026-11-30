package arcanum.engine.sets.stx

import arcanum.api.Zone
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * STX chunk 12: lands and artifacts whose two abilities share one {T}, a mana ability that returns its creature to hand, an activation that
 * needs a spell cast earlier, additional costs (a choice of sacrifice or mana, an exile from your own graveyard, a sacrifice whose power is
 * read afterwards), a spell that ward cannot counter, and spells that cost less (by target, by life gained, by type and mana value).
 * Invented cards with the real cards' oracle text.
 */
class StxChunk12MechanicsScenariosTest {
    private val tunnel = Cards.invent("Passage Culvert", null, "Land", """
        {T}: Add {C}.
        {3}, {T}: Target creature with power 3 or less can't be blocked this turn.
    """)
    private val distiller = Cards.invent("Adept Distiller", "{3}{G}", "Creature — Elf Druid", """
        {T}: Add one mana of any color.
        {T}: Add X mana of any one color, where X is the amount of life you gained this turn.
    """, "2/5")
    private val cinder = Cards.invent("Smirking Cinder", "{2}{R}", "Creature — Elemental",
        "{R}, Return this creature to its owner's hand: Add {C}{C}{R}. Activate only as a sorcery.", "2/2")
    private val chamber = Cards.invent("Chamber of Seers", null, "Land", """
        {T}: Add {C}.
        {1}, {T}: Add one mana of any color.
        {T}: Put a +1/+1 counter on target creature. Activate only as a sorcery and only if you've cast an instant or sorcery spell this turn.
    """)
    private val missive = Cards.invent("Missive of Welcome", "{3}", "Artifact", """
        {T}: Add one mana of any color.
        {2}, {T}, Sacrifice this artifact: Draw a card.
    """)
    private val gnarlhound = Cards.invent("Marsh Gnarlhound", "{1}{G}", "Creature — Plant Dog",
        "As an additional cost to cast this spell, sacrifice a creature or pay {3}.", "5/4")
    private val reckoning = Cards.invent("Wyrm Reckoning", "{2}{R}{R}", "Sorcery", """
        As an additional cost to cast this spell, exile an instant or sorcery card from your graveyard.
        Wyrm Reckoning deals X damage to each non-Dragon creature, where X is the exiled card's mana value. If a creature dealt damage this way would die this turn, exile it instead.
        Exile Wyrm Reckoning.
    """)
    private val vermin = Cards.invent("Mind the Vermin", "{B}{G}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature.
        Create X 1/1 black and green Pest creature tokens with "When this token dies, you gain 1 life," where X is the sacrificed creature's power.
    """)
    private val quarrel = Cards.invent("Blazing Quarrel", "{2}{R}", "Instant", """
        This spell can't be countered. (This includes by the ward ability.)
        Blazing Quarrel deals 4 damage to target creature or planeswalker.
    """)
    private val shelve = Cards.invent("Shelve Away", "{4}{U}", "Instant", """
        This spell costs {2} less to cast if it targets an attacking creature.
        Put target creature into its owner's library second from the top.
    """)
    private val snatch = Cards.invent("Prankster Snatch", "{3}{R}", "Sorcery", """
        This spell costs {3} less to cast if it targets a creature token.
        Gain control of target creature until end of turn. Untap that creature. It gets +2/+0 and gains haste until end of turn.
    """)
    private val lance = Cards.invent("Lance of Mending", "{2}{B}{G}", "Instant", """
        This spell costs {2} less to cast if you gained life this turn.
        Destroy target nonland permanent.
    """)
    private val conjurer = Cards.invent("Lens Conjurer", "{1}{U}{R}", "Creature — Bird Shaman", """
        Flying
        Instant and sorcery spells you cast with mana value 5 or greater cost {1} less to cast.
    """, "2/2")
    private val pulse = Cards.invent("Mend Pulse", "{W}", "Instant", "You gain 3 life.")
    private val hulk = Cards.invent("Wardbound Hulk", "{2}{U}", "Creature — Golem", "Ward {2}", "2/2")
    private val whelp = Cards.invent("Ember Whelp Dragon", "{3}{R}{R}", "Creature — Dragon", "", "4/4")
    private val bear = Cards.invent("Spare Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hedge Ogre", "{3}{G}", "Creature — Ogre", "", "3/3")
    private val torrent = Cards.invent("Spark Torrent", "{3}{R}{R}", "Instant", "Spark Torrent deals 2 damage to any target.")
    private val flicker = Cards.invent("Tinder Flicker", "{1}{R}{R}", "Instant", "Tinder Flicker deals 1 damage to any target.")
    private val cheapFlicker = Cards.invent("Cheap Flicker", "{R}", "Instant", "Cheap Flicker deals 1 damage to any target.")
    private val spawner = Cards.invent("Flash Spawner", "{U}", "Creature — Wizard", """
        Flash
        When this creature enters, create a 1/1 white Spirit creature token.
    """, "1/1")
    private val wall = Cards.invent("Granite Bulwark", "{2}{R}", "Creature — Wall", "", "0/5")

    /** How many lands [player] has tapped: what a spell really cost, whatever the pool and the auto-payment did. */
    private fun Scenario.tappedLands(player: ScenarioPlayer) = state.objects.values.count {
        it.controller == player.id && it.zone == Zone.Battlefield && it.tapped && nameOf(it) in setOf("Mountain", "Island", "Swamp", "Forest", "Plains")
    }

    // CR 602.2, 605.1a,: tapping for mana taps the land, so its second ability (also {T}) can no longer be paid
    @Test
    fun tunnelsTwoAbilitiesShareItsTappedState() = scenario {
        alice.battlefield(tunnel, "Forest", "Forest", "Forest")
        bob.battlefield(bear)
        alice.activates(tunnel, ability = 0)
        expect { alice.pool.size shouldBe 1 }
        assertFailsWith<IllegalArgumentException> { alice.activates(tunnel, ability = 1, target = bear) }
    }

    // CR 509.1b via the effect, 115.1: only a creature with power 3 or less can be chosen
    @Test
    fun tunnelMakesALowPowerCreatureUnblockable() = scenario {
        alice.battlefield(tunnel, "Forest", "Forest", "Forest", bear, ogre, whelp)
        alice.activates(tunnel, ability = 1, target = bear)
        resolveAll()
        expect { bear hasMechanic { it is Mechanic.CantBeBlocked } }
    }

    @Test
    fun tunnelCantTargetAPowerFourCreature() = scenario {
        alice.battlefield(tunnel, "Forest", "Forest", "Forest", whelp)
        assertFailsWith<IllegalArgumentException> { alice.activates(tunnel, ability = 1, target = whelp) }
    }

    // CR 106.1b, 119.3: X is the life gained this turn (nothing yet: no mana), then three mana of one color after gaining 3
    @Test
    fun distillerAddsManaForLifeGainedThisTurn() = scenario {
        alice.battlefield(distiller, "Plains")
        alice.hand(pulse)
        alice.casts(pulse)
        resolveAll()
        expect { alice.life shouldBe 23 }
        alice.activates(distiller, ability = 1, color = arcanum.api.Color.Green)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(arcanum.api.Color.Green))
        expect { alice.pool.size shouldBe 3 }
        assertEquals(listOf(arcanum.api.Color.Green, arcanum.api.Color.Green, arcanum.api.Color.Green), alice.pool.map { it.color }, "one color for all of it")
    }

    @Test
    fun distillerAddsNothingWithoutLifeGain() = scenario {
        alice.battlefield(distiller)
        alice.activates(distiller, ability = 1, color = arcanum.api.Color.Green)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(arcanum.api.Color.Green))
        expect { alice.pool.size shouldBe 0 }
    }

    // CR 605.1a: a mana ability (no stack) with a return-to-hand cost, usable only as a sorcery (CR 602.5d)
    @Test
    fun cinderReturnsItselfForThreeMana() = scenario {
        alice.battlefield(cinder, "Mountain")
        alice.activates(cinder)
        expect {
            alice.pool.size shouldBe 3
            alice.hand has cinder
            stack.isEmpty()
        }
    }

    @Test
    fun cinderCantBeActivatedOnAnOpponentsTurn() = scenario {
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        alice.battlefield(cinder, "Mountain")
        assertFailsWith<IllegalArgumentException> { alice.activates(cinder) }
    }

    // CR 602.5b: the counter ability needs an instant or sorcery cast this turn; a creature spell doesn't count
    @Test
    fun chamberNeedsAnInstantOrSorceryCastThisTurn() = scenario {
        alice.battlefield(chamber, bear)
        alice.hand(pulse, bear)
        assertFailsWith<IllegalArgumentException> { alice.activates(chamber, ability = 2, target = bear) }
        alice.castsWithoutCosts(bear)
        resolveAll()
        assertFailsWith<IllegalArgumentException> { alice.activates(chamber, ability = 2, target = bear) }
        alice.castsWithoutCosts(pulse)
        resolveAll()
        alice.activates(chamber, ability = 2, target = bear)
        resolveAll()
        expect { bear.power shouldBe 3 }
    }

    // CR 602.2, 701.21: either ability taps the artifact, so only one of them works; sacrificing draws a card
    @Test
    fun missiveTapsOrSacrificesNotBoth() = scenario {
        alice.battlefield(missive, "Forest", "Forest")
        alice.library("Island", "Island")
        alice.activates(missive, ability = 0, color = arcanum.api.Color.Green)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(arcanum.api.Color.Green))
        assertFailsWith<IllegalArgumentException> { alice.activates(missive, ability = 1) }
    }

    @Test
    fun missiveSacrificesToDraw() = scenario {
        alice.battlefield(missive, "Forest", "Forest")
        alice.library("Island", "Island")
        alice.activates(missive, ability = 1)
        resolveAll()
        expect {
            alice.graveyard has missive
            alice.hand has "Island"
        }
    }

    // CR 601.2b, 601.2f: sacrifice a creature or pay {3}: both ways
    @Test
    fun gnarlhoundBySacrifice() = scenario {
        alice.battlefield("Forest", "Forest", bear)
        alice.hand(gnarlhound)
        alice.casts(gnarlhound, option = "Sacrifice", choosing = listOf(bear))
        resolveAll()
        expect {
            alice.battlefield has gnarlhound
            alice.graveyard has bear
        }
    }

    @Test
    fun gnarlhoundByMana() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", bear)
        alice.hand(gnarlhound)
        alice.casts(gnarlhound, option = "Pay {3}")
        resolveAll()
        expect {
            alice.battlefield has gnarlhound
            alice.battlefield has bear
        }
    }

    // CR 118.8, 601.2b: the card exiled as the cost comes from the caster's own graveyard (Bob's is not offered); its mana value is X,
    // each non-Dragon creature takes X, a creature dying of it is exiled instead (CR 614.6), the spell is exiled (CR 608.2n)
    @Test
    fun reckoningExilesFromYourOwnGraveyardAndHitsNonDragons() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", whelp)
        alice.graveyard(flicker, cheapFlicker)
        bob.graveyard(torrent)
        bob.battlefield(bear, ogre)
        alice.hand(reckoning)
        assertFailsWith<IllegalArgumentException> { alice.casts(reckoning, choosing = listOf(torrent)) }
    }

    @Test
    fun reckoningDealsDamageEqualToTheExiledCardsManaValue() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", whelp)
        alice.graveyard(flicker, cheapFlicker)
        bob.graveyard(torrent)
        bob.battlefield(bear, ogre, whelp, wall)
        alice.hand(reckoning)
        alice.casts(reckoning, choosing = listOf(flicker))
        resolveAll()
        expect {
            alice.exile has flicker
            alice.exile has reckoning
            alice.graveyard has cheapFlicker
            bob.exile has bear
            bob.exile has ogre
            bob.graveyard has torrent
            bob.battlefield has whelp
            card(wall).view.obj!!.damage shouldBe 3
            card(whelp, 0).view.obj!!.damage shouldBe 0
            bob.battlefield has wall
        }
    }

    // CR 701.21a: only your own creatures can be sacrificed (Bob's isn't offered); the Pests number the sacrificed creature's power (CR 608.2h)
    @Test
    fun verminMakesAPestForEachPowerOfTheSacrificedCreature() = scenario(players = 3) {
        alice.battlefield("Swamp", "Forest", ogre)
        bob.battlefield(whelp)
        alice.hand(vermin)
        alice.casts(vermin, choosing = listOf(ogre))
        resolveAll()
        expect {
            alice.graveyard has ogre
            alice.battlefield.names.count { it == "Pest Token" } shouldBe 3
            bob.battlefield has whelp
            bob.battlefield.names.count { it == "Pest Token" } shouldBe 0
            carol.battlefield.names.count { it == "Pest Token" } shouldBe 0
        }
    }

    @Test
    fun verminCantSacrificeAnOpponentsCreature() = scenario {
        alice.battlefield("Swamp", "Forest", ogre)
        bob.battlefield(whelp)
        alice.hand(vermin)
        alice.casts(vermin, choosing = listOf(whelp))
        resolveAll()
        expect {
            bob.battlefield has whelp
            alice.graveyard has ogre
        }
    }

    // CR 101.2, 702.21a: ward's counter does nothing to a spell that can't be countered, even with the ward cost unpaid
    @Test
    fun quarrelIsNotCounteredByWard() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(quarrel)
        bob.battlefield(hulk)
        alice.casts(quarrel, target = hulk)
        playOut()
        expect { bob.graveyard has hulk }
    }

    // CR 601.2f: with an attacking target only {2}{U} is needed (three lands, not five); the card goes second from the top (CR 401.4)
    @Test
    fun shelveIsCheaperOnAnAttackerAndGoesSecondFromTheTop() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(shelve)
        bob.battlefield(ogre)
        bob.library("Forest", "Forest", "Forest")
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(ogre)
        bob.passes()
        alice.casts(shelve, target = ogre)
        resolveAll()
        // Bob drew his first card at the start of his turn: two Forests remain and the creature goes between them
        expect { bob.library.names shouldBe listOf("Forest", ogre, "Forest"); tappedLands(alice) shouldBe 3 }
    }

    @Test
    fun shelveIsFullPriceOnACreatureThatIsNotAttacking() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(shelve)
        bob.battlefield(ogre)
        alice.casts(shelve, target = ogre)
        expect { tappedLands(alice) shouldBe 5 }
    }

    // CR 601.2f, 111.1, 613.1b: a token target makes it cost {R}; control until end of turn, untapped, +2/+0 and haste
    @Test
    fun snatchOnATokenCostsOneMana() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(snatch)
        bob.hand(spawner)
        bob.battlefield("Island")
        alice.passes()
        bob.casts(spawner)
        resolveAll()
        expect { bob.battlefield.names.count { it == "Spirit Token" } shouldBe 1 }
        alice.casts(snatch, target = "Spirit Token")
        resolveAll()
        expect {
            tappedLands(alice) shouldBe 1
            alice.battlefield.names.count { it == "Spirit Token" } shouldBe 1
            "Spirit Token".power shouldBe 3
            "Spirit Token".tapped shouldBe false
        }
    }

    @Test
    fun snatchOnANonTokenCostsFourMana() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(snatch)
        bob.battlefield(ogre)
        alice.casts(snatch, target = ogre)
        expect { tappedLands(alice) shouldBe 4 }
    }

    // CR 601.2f, 119.3: {B}{G} after gaining life this turn, {2}{B}{G} before it
    @Test
    fun lanceCostsFourBeforeGainingLife() = scenario {
        alice.battlefield("Swamp", "Swamp", "Forest", "Forest")
        alice.hand(lance)
        bob.battlefield(ogre)
        alice.casts(lance, target = ogre)
        resolveAll()
        expect { tappedLands(alice) shouldBe 4; bob.graveyard has ogre }
    }

    @Test
    fun lanceCostsLessAfterGainingLife() = scenario {
        alice.battlefield("Plains", "Swamp", "Forest", "Swamp", "Forest")
        alice.hand(pulse, lance)
        bob.battlefield(ogre)
        alice.casts(pulse)
        resolveAll()
        expect { tappedLands(alice) shouldBe 1 }
        alice.casts(lance, target = ogre)
        resolveAll()
        expect { tappedLands(alice) shouldBe 3; bob.graveyard has ogre }
    }

    // CR 601.2f: only instants and sorceries with mana value 5+ that you cast cost {1} less: {3}{R}{R} for four mana
    @Test
    fun conjurerReducesYourBigSpells() = scenario(players = 3) {
        alice.battlefield(conjurer, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(torrent)
        alice.casts(torrent, target = "carol")
        resolveAll()
        expect { carol.life shouldBe 18; tappedLands(alice) shouldBe 4 }
    }

    // CR 601.2f: "you cast": Bob's own five-mana instant is not reduced by Alice's Conjurer
    @Test
    fun conjurerDoesNotReduceAnOpponentsSpells() = scenario(players = 3) {
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = bob)
        alice.battlefield(conjurer)
        bob.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        bob.hand(torrent)
        bob.casts(torrent, target = "carol")
        resolveAll()
        expect { carol.life shouldBe 18; tappedLands(bob) shouldBe 5 }
    }

    @Test
    fun conjurerDoesNotReduceASmallSpell() = scenario {
        alice.battlefield(conjurer, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(flicker)
        alice.casts(flicker, target = "bob")
        resolveAll()
        expect { tappedLands(alice) shouldBe 3 }
    }
}
