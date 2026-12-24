package arcanum.engine.sets.rix

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The RIX transforming legends and the chunk's new conditions and effects in play: the invented names carry the oracle text of Azor's
 * Gateway, Path of Mettle, Profane Procession, Charging Tuskodon, Temple Altisaur, Form of the Dinosaur, Angrath, Minotaur Pirate,
 * Angrath, the Flame-Chained, Release to the Wind, Sphinx's Decree, Induced Amnesia, Silent Gravestone, Bishop of Binding, Blood Sun,
 * Paladin of Atonement and Crafty Cutpurse. The chunk's other cards play as wordings other sets already play and are parser tests only.
 */
class RixChunk03TransformConditionsEffectsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val minnow = Cards.invent("Mistral Minnow", "{U}", "Creature — Fish", "", "1/1")
    private val crab = Cards.invent("Reefback Crab", "{1}{U}", "Creature — Crab", "", "1/3")
    private val courier = Cards.invent("Gullwing Courier", "{2}{U}", "Creature — Bird", "", "2/2")
    private val hulk = Cards.invent("Kelpwood Hulk", "{3}{U}", "Creature — Elemental", "", "3/5")
    private val runner = Cards.invent("Blazehoof Runner", "{1}{R}", "Creature — Elemental Horse", "Haste", "2/1")
    private val lancer = Cards.invent("Watchful Lancer", "{1}{W}", "Creature — Human Soldier", "Vigilance", "2/2")
    private val shrewling = Cards.invent("Meek Shrewling", "{G}", "Creature — Shrew", "", "1/1")
    private val aurochs = Cards.invent("Sturdy Aurochs", "{1}{G}", "Creature — Aurochs", "", "2/3")
    private val stomper = Cards.invent("Ashscale Stomper", "{3}{R}", "Creature — Dinosaur", "", "4/4")
    private val golem = Cards.invent("Bastion Golem", "{3}", "Artifact Creature — Golem", "Indestructible", "2/2")
    private val varra = Cards.invent("Varra, Tidecaller", "{2}{U}{U}", "Legendary Planeswalker — Varra", "[+1]: Draw a card.", loyalty = "3")
    private val jolt = Cards.invent("Quick Jolt", "{R}", "Instant", "Quick Jolt deals 1 damage to any target.")
    private val lash = Cards.invent("Magma Lash", "{2}{R}", "Instant", "Magma Lash deals 5 damage to target creature.")
    private val writ = Cards.invent("Purging Writ", "{1}{W}", "Instant", "Destroy target enchantment.")
    private val recall = Cards.invent("Barrow Recall", "{1}{B}", "Sorcery", "Return target creature card from your graveyard to your hand.")
    private val wisps = Cards.invent("Rally of Wisps", "{1}{W}", "Sorcery", "Create two 1/1 white Spirit creature tokens with flying.")
    private val hymn = Cards.invent("Twinning Hymn", "{2}{G}{G}", "Enchantment",
        "If an effect would create one or more tokens under your control, it creates twice that many of those tokens instead.")
    private val quarry = Cards.invent("Scorched Quarry", null, "Land", """
        This land enters tapped.
        When this land enters, you gain 1 life.
        {T}: Add {R}.
        {2}, {T}: Draw a card.
    """)

    private val portal = Cards.inventFaces("Transform",
        face("Lorekeeper's Portal", "{2}", "Legendary Artifact",
            "{1}, {T}: Draw a card, then exile a card from your hand. If cards with five or more different mana values are exiled with " +
                "Lorekeeper's Portal, you gain 5 life, untap Lorekeeper's Portal, and transform it.", null, null, null),
        face("Sanctum of the Noon Ember", null, "Legendary Land", """
            (Transforms from Lorekeeper's Portal.)
            {T}: Add X mana of any one color, where X is your life total.
        """.trimIndent(), null, null, null))
    private val trail = Cards.inventFaces("Transform",
        face("Trail of Valor", "{R}{W}", "Legendary Enchantment", """
            When Trail of Valor enters, it deals 1 damage to each creature that doesn't have first strike, double strike, vigilance, or haste.
            Whenever you attack with at least two creatures that have first strike, double strike, vigilance, and/or haste, transform Trail of Valor.
        """.trimIndent(), null, null, null),
        face("Tezzol, Spire of Triumph", null, "Legendary Land", """
            (Transforms from Trail of Valor.)
            {T}: Add one mana of any color.
            {1}{R}, {T}: Tezzol deals 2 damage to each opponent.
            {2}{W}, {T}: Choose a creature at random that attacked this turn. Destroy that creature.
        """.trimIndent(), null, null, null))
    private val procession = Cards.inventFaces("Transform",
        face("Grim Procession of Ashes", "{1}{W}{B}", "Legendary Enchantment",
            "{3}{W}{B}: Exile target creature. Then if there are three or more cards exiled with Grim Procession of Ashes, transform it.",
            null, null, null),
        face("Crypt of the Ashen Rose", null, "Legendary Land", """
            (Transforms from Grim Procession of Ashes.)
            {T}: Add one mana of any color.
            {2}{W}{B}, {T}: Put a creature card exiled with this permanent onto the battlefield under your control.
        """.trimIndent(), null, null, null))
    private val hornsnout = Cards.invent("Thundering Hornsnout", "{3}{R}{R}", "Creature — Dinosaur", """
        Trample
        If this creature would deal combat damage to a player, it deals double that damage to that player instead.
    """, "4/4")
    private val warden = Cards.invent("Sanctum Warden Saurian", "{4}{W}", "Creature — Dinosaur",
        "If a source would deal damage to another Dinosaur you control, prevent all but 1 of that damage.", "3/4")
    private val shape = Cards.invent("Shape of the Saurian", "{4}{R}{R}", "Enchantment", """
        When this enchantment enters, your life total becomes 15.
        At the beginning of your upkeep, this enchantment deals 15 damage to target creature an opponent controls and that creature deals damage equal to its power to you.
    """)
    private val bull = Cards.invent("Kragga, Bull of the Seas", "{4}{B}{R}", "Legendary Planeswalker — Angrath", """
        [+2]: Kragga deals 1 damage to target opponent or planeswalker and each creature that player or that planeswalker's controller controls.
        [−3]: Return target Pirate card from your graveyard to the battlefield.
        [−11]: Destroy all creatures target opponent controls. Kragga deals damage to that player equal to their total power.
    """, loyalty = "5")
    private val ember = Cards.invent("Kragga, Ember-Chained", "{3}{B}{R}", "Legendary Planeswalker — Angrath", """
        [+1]: Each opponent discards a card and loses 2 life.
        [−3]: Gain control of target creature until end of turn. Untap it. It gains haste until end of turn. Sacrifice it at the beginning of the next end step if it has mana value 3 or less.
        [−8]: Each opponent loses life equal to the number of cards in their graveyard.
    """, loyalty = "4")
    private val gale = Cards.invent("Unbinding Gale", "{2}{U}", "Instant",
        "Exile target nonland permanent. For as long as that card remains exiled, its owner may cast it without paying its mana cost.")
    private val edict = Cards.invent("Edict of the Sphinx", "{1}{W}", "Sorcery",
        "Each opponent can't cast instant or sorcery spells during that player's next turn.")
    private val forgetting = Cards.invent("Forced Forgetting", "{2}{U}", "Enchantment", """
        When this enchantment enters, target player exiles all cards from their hand face down, then draws that many cards.
        When this enchantment is put into a graveyard from the battlefield, return the exiled cards to their owner's hand.
    """)
    private val tombstone = Cards.invent("Hushed Tombstone", "{1}", "Artifact", """
        Cards in graveyards can't be the targets of spells or abilities.
        {4}, {T}: Exile this artifact and all cards from all graveyards. Draw a card.
    """)
    private val abbot = Cards.invent("Abbot of Shackles", "{3}{W}", "Creature — Vampire Cleric", """
        When this creature enters, exile target creature an opponent controls until this creature leaves the battlefield.
        Whenever this creature attacks, target Vampire gets +X/+X until end of turn, where X is the power of the exiled card.
    """, "1/1")
    private val sun = Cards.invent("Crimson Sun", "{2}{R}", "Enchantment", """
        When this enchantment enters, draw a card.
        All lands lose all abilities except mana abilities.
    """)
    private val knight = Cards.invent("Knight of Penance", "{1}{W}", "Creature — Vampire Knight", """
        At the beginning of each upkeep, if you lost life last turn, put a +1/+1 counter on this creature.
        When this creature dies, you gain life equal to its toughness.
    """, "1/1")
    private val pursecutter = Cards.invent("Sly Pursecutter", "{3}{U}", "Creature — Human Pirate", """
        Flash
        When this creature enters, each token that would be created under an opponent's control this turn is created under your control instead.
    """, "2/2")

    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face

    /** Passes priority until combat damage is to be divided or the combat damage step has begun. */
    private fun Scenario.toDamage() {
        while (pending !is Decision.Divide && state.turn.step != TurnStep.CombatDamage && state.turn.step != TurnStep.EndOfCombat) passPriority()
    }

    private fun Scenario.libraries(vararg players: arcanum.engine.scenario.ScenarioPlayer) =
        players.forEach { it.library(*Array(12) { "Plains" }) }

    // ---- Lorekeeper's Portal (Azor's Gateway)

    /** Exiling a card from hand each turn: two 1s, a 2, a 3 and a land's 0 are four different mana values, not five; a 4 makes five,
     * and the same ability gains 5 life, untaps the Portal and transforms it. The land then taps for as much mana as her life total. */
    // CR 607.2a (the cards exiled with it, by every activation), 202.3 (a land's mana value is 0), 608.2c; 701.27a, 701.27c; 106.1b, 605.1a
    @Test
    fun portalTransformsAtFiveDifferentManaValues() = scenario {
        alice.battlefield(portal, "Plains")
        alice.hand(minnow, minnow, crab, courier, "Island", hulk)
        libraries(alice, bob)
        listOf(minnow, minnow, crab, courier, "Island").forEachIndexed { i, exiled ->
            if (i > 0) advanceTo(TurnStep.PrecombatMain, turn = 1 + 2 * i)
            alice.activates(portal)
            playOut(exiled)
            alice.plays("Plains")
        }
        expect {
            alice.exile has "Island"
            alice.life shouldBe 20
        }
        assertEquals(0, face(portal))
        advanceTo(TurnStep.PrecombatMain, turn = 11)
        alice.activates(portal)
        playOut(hulk)
        assertEquals(1, face(portal))
        expect {
            alice.life shouldBe 25
            portal.tapped shouldBe false
        }
        alice.activates(portal, ability = 0, color = Color.White)
        expect { alice.pool.size shouldBe 25 }
    }

    // ---- Trail of Valor (Path of Mettle)

    /** Entering, it deals 1 damage to each creature without the four keywords (a 1/1 dies, a 2/3 survives, the haste and vigilance
     * creatures are untouched); attacking with those two transforms it, and the land destroys one of them chosen at random. */
    // CR 120.2, 704.5g; 508.1, 603.2 (two of the declared attackers have one of the keywords), 701.27a; 608.2c, 701.8a (at random among
    // the creatures that attacked this turn)
    @Test
    fun trailTransformsWhenTwoSwiftCreaturesAttack() = scenario {
        alice.battlefield("Mountain", "Mountain", "Plains", "Plains", "Plains", runner, lancer, shrewling)
        alice.hand(trail)
        bob.battlefield(aurochs)
        libraries(alice, bob)
        alice.casts(trail)
        resolveAll()
        expect {
            alice.graveyard has shrewling
            bob.battlefield has aurochs
            alice.battlefield has runner
            alice.battlefield has lancer
        }
        assertEquals(0, face(trail))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(runner, lancer)
        playOut()
        assertEquals(1, face(trail))
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 16 }
        random(Answer.RandomObjects(listOf(card(lancer))))
        alice.activates(trail, ability = 2)
        playOut()
        expect {
            alice.graveyard has lancer
            alice.battlefield has runner
        }
    }

    // ---- Grim Procession of Ashes (Profane Procession)

    /** Two creatures exiled with it are not three; the third transforms it, and the land puts one of those cards, Bob's, onto the
     * battlefield under Alice's control. */
    // CR 607.2a, 608.2c; 701.27a, 701.27c, 607.1b (the same permanent: the back face's "exiled with this permanent" are the front face's cards);
    // 110.2a (under her control, Bob still its owner)
    @Test
    fun processionTransformsAtThreeAndReturnsOneUnderItsController() = scenario {
        alice.battlefield(procession, "Plains", "Plains", "Plains", "Swamp", "Swamp")
        bob.battlefield(aurochs, courier, hulk)
        libraries(alice, bob)
        alice.activates(procession, target = aurochs)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(procession, target = courier)
        resolveAll()
        assertEquals(0, face(procession))
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        alice.activates(procession, target = hulk)
        resolveAll()
        assertEquals(1, face(procession))
        expect { bob.exile has hulk }
        advanceTo(TurnStep.PrecombatMain, turn = 7)
        alice.activates(procession, ability = 1)
        playOut(hulk)
        expect {
            hulk.zone shouldBe Zone.Battlefield
            hulk.controller shouldBe alice.id
            bob.exile has aurochs
        }
        assertEquals(bob.id, state.obj(card(hulk))!!.owner)
    }

    // ---- Thundering Hornsnout (Charging Tuskodon)

    /** Blocked by a 1/1, it assigns 1 to the blocker and tramples over 3, which become 6 to Bob. */
    // CR 702.19b, 510.1c; 614.1a (only the damage to the player is doubled)
    @Test
    fun hornsnoutDoublesTheTrampleDamageToThePlayer() = scenario {
        alice.battlefield(hornsnout)
        bob.battlefield(shrewling)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hornsnout)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(shrewling to hornsnout)
        toDamage()
        answer(Answer.Division(listOf(Share(target(shrewling), 1), Share(TargetRef.Player(bob.id), 3))))
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 14
            bob.graveyard has shrewling
        }
    }

    /** Its damage to a creature isn't doubled: a 3/5 blocker survives its 4 damage. */
    // CR 614.1a, 510.2; 704.5g
    @Test
    fun hornsnoutDealsNormalDamageToABlocker() = scenario {
        alice.battlefield(hornsnout)
        bob.battlefield(hulk)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hornsnout)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(hulk to hornsnout)
        toDamage()
        if (pending is Decision.Divide) divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 20
            hulk.zone shouldBe Zone.Battlefield
            hulk.view.obj?.damage shouldBe 4
        }
    }

    // ---- Sanctum Warden Saurian (Temple Altisaur)

    /** Of 5 damage to another Dinosaur only 1 is dealt, and 1 damage stays 1; the Warden itself takes all 5 and dies. */
    // CR 615.1a, 615.7 (all but 1 of each damage event), 120.3; 704.5g
    @Test
    fun wardenPreventsAllButOneToAnotherDinosaur() = scenario {
        alice.battlefield(warden, stomper, *Array(7) { "Mountain" })
        alice.hand(lash, jolt, lash)
        alice.casts(lash, target = stomper)
        resolveAll()
        expect { stomper.view.obj?.damage shouldBe 1 }
        alice.casts(jolt, target = stomper)
        resolveAll()
        expect { stomper.view.obj?.damage shouldBe 2 }
        alice.casts(lash, target = warden)
        resolveAll()
        expect {
            alice.graveyard has warden
            alice.battlefield has stomper
        }
    }

    // ---- Shape of the Saurian (Form of the Dinosaur)

    /** Her life total becomes 15; at her upkeep it deals 15 damage to Bob's 3/5, which deals its 3 power to her before it dies. */
    // CR 119.5; 120.3, 608.2h (its power as the ability resolves, still on the battlefield), 704.5g
    @Test
    fun shapeSetsLifeAndTradesDamageEachUpkeep() = scenario {
        alice.battlefield(*Array(6) { "Mountain" })
        alice.hand(shape)
        bob.battlefield(hulk)
        libraries(alice, bob)
        alice.casts(shape)
        resolveAll()
        expect { alice.life shouldBe 15 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut(hulk)
        expect {
            alice.life shouldBe 12
            bob.graveyard has hulk
        }
    }

    // ---- Kragga, Bull of the Seas (Angrath, Minotaur Pirate)

    /** Targeting Bob's planeswalker, it deals 1 damage to it and to each of Bob's creatures, not to Carol's or to Bob himself. */
    // CR 115.1, 120.3c (damage to a planeswalker removes loyalty), 120.2; 704.5g (3 players)
    @Test
    fun bullDamagesThePlaneswalkerAndItsControllersCreatures() = scenario(players = 3) {
        alice.battlefield(bull, counters = listOf(CounterKind.Loyalty to 5))
        bob.battlefield(varra, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(shrewling)
        carol.battlefield(shrewling)
        alice.activates(bull, ability = 0, target = varra)
        resolveAll()
        expect {
            varra.counters(CounterKind.Loyalty) shouldBe 2
            bob.graveyard has shrewling
            carol.battlefield has shrewling
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    /** It destroys Bob's creatures and deals damage equal to all their power: the destroyed 3/5's 3 and the indestructible 2/2's 2. */
    // CR 608.2h (the creatures he controlled as it resolved, each as it last existed), 702.12b; 120.3 (3 players: Carol's creature stays)
    @Test
    fun bullDealsTheTotalPowerOfTheCreaturesItDestroys() = scenario(players = 3) {
        alice.battlefield(bull, counters = listOf(CounterKind.Loyalty to 11))
        bob.battlefield(hulk, golem)
        carol.battlefield(shrewling)
        alice.activates(bull, ability = 2, target = "bob")
        resolveAll()
        expect {
            bob.graveyard has hulk
            bob.battlefield has golem
            bob.life shouldBe 15
            carol.battlefield has shrewling
            carol.life shouldBe 20
        }
    }

    // ---- Kragga, Ember-Chained (Angrath, the Flame-Chained)

    /** A stolen creature of mana value 2 is sacrificed at the end step (to Bob's graveyard); one of mana value 4 isn't, and goes back to
     * Bob as the turn ends. */
    // CR 608.2c, 603.7 (the delayed trigger made only if the mana value is 3 or less as it resolves), 701.21a, 404.1; 613.1b, 514.2
    @Test
    fun emberSacrificesOnlyASmallStolenCreature() = scenario {
        alice.battlefield(ember, counters = listOf(CounterKind.Loyalty to 7))
        bob.battlefield(crab, tapped = true)
        bob.battlefield(hulk)
        libraries(alice, bob)
        alice.activates(ember, ability = 1, target = crab)
        resolveAll()
        expect {
            crab.controller shouldBe alice.id
            crab.tapped shouldBe false
            crab hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { bob.graveyard has crab }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(ember, ability = 1, target = hulk)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect { hulk.controller shouldBe alice.id }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            hulk.zone shouldBe Zone.Battlefield
            hulk.controller shouldBe bob.id
        }
    }

    /** Each opponent loses life equal to the cards in their own graveyard: Bob 3, Carol 1; Alice's graveyard doesn't count. */
    // CR 404.1, 119.3 (3 players)
    @Test
    fun emberDrainsEachOpponentByTheirGraveyard() = scenario(players = 3) {
        alice.battlefield(ember, counters = listOf(CounterKind.Loyalty to 8))
        alice.graveyard(aurochs, shrewling)
        bob.graveyard(minnow, crab, courier)
        carol.graveyard(hulk)
        alice.activates(ember, ability = 2)
        resolveAll()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 19
            alice.life shouldBe 20
        }
    }

    // ---- Unbinding Gale (Release to the Wind)

    /** Alice exiles Bob's creature: Bob, its owner, may cast it without paying its mana cost on his turn; Alice may not. */
    // CR 611.2a, 400.7, 601.2a; 118.9a (without paying its mana cost: Bob has no lands)
    @Test
    fun galeLetsTheOwnerCastTheCardFree() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(gale)
        bob.battlefield(courier)
        libraries(alice, bob)
        alice.casts(gale, target = courier)
        resolveAll()
        expect { bob.exile has courier }
        assertFailsWith<IllegalArgumentException> { alice.casts(courier) }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(courier, way = permitted(courier, bob))
        resolveAll()
        expect { bob.battlefield has courier }
    }

    // ---- Edict of the Sphinx (Sphinx's Decree)

    /** Bob can't cast an instant during his next turn while Carol can; Carol can't during hers; on Alice's next turn Bob can again. */
    // CR 611.2a, 500.1 (each opponent's own next turn), 601.2 (3 players)
    @Test
    fun edictStopsEachOpponentDuringTheirOwnNextTurn() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(edict)
        bob.battlefield("Mountain")
        bob.hand(jolt)
        carol.battlefield("Mountain")
        carol.hand(jolt, jolt)
        libraries(alice, bob, carol)
        alice.casts(edict)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertFailsWith<IllegalArgumentException> { bob.casts(jolt, target = "alice") }
        bob.passes()
        carol.casts(jolt, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 19 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertFailsWith<IllegalArgumentException> { carol.casts(jolt, target = "alice") }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.passes()
        bob.casts(jolt, target = "carol")
        resolveAll()
        expect { carol.life shouldBe 19 }
    }

    // ---- Forced Forgetting (Induced Amnesia)

    /** Bob exiles his three cards face down and draws three; when the enchantment is destroyed, the three come back to his hand. */
    // CR 406.3, 608.2c ("that many"), 121.2; 607.2a, 603.6c, 603.10a
    @Test
    fun forgettingSwapsTheHandAndGivesItBack() = scenario {
        alice.battlefield("Island", "Island", "Island", "Plains", "Plains", "Plains", "Plains")
        alice.hand(forgetting, writ)
        bob.hand(jolt, aurochs, shrewling)
        libraries(alice, bob)
        alice.casts(forgetting)
        resolveAll()
        playOut("bob")
        expect {
            bob.hand.size shouldBe 3
            bob.hand has "Plains"
            bob.exile has jolt
            bob.exile has aurochs
            bob.exile has shrewling
        }
        assertTrue(state.obj(card(jolt))!!.faceDown)
        alice.casts(writ, target = forgetting)
        playOut()
        expect {
            bob.hand.size shouldBe 6
            bob.hand has jolt
            bob.hand has shrewling
        }
    }

    // ---- Hushed Tombstone (Silent Gravestone)

    /** A card in her graveyard can't be targeted; the Tombstone exiles itself and every graveyard's cards, and she draws. */
    // CR 115.1, 601.2c; 608.2c, 406.3, 121.1
    @Test
    fun tombstoneShieldsGraveyardsThenExilesThem() = scenario {
        alice.battlefield(tombstone, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(recall)
        alice.graveyard(shrewling)
        bob.graveyard(aurochs)
        libraries(alice, bob)
        assertFailsWith<IllegalArgumentException> { alice.casts(recall, target = shrewling) }
        alice.activates(tombstone)
        resolveAll()
        expect {
            alice.exile has tombstone
            alice.exile has shrewling
            bob.exile has aurochs
            alice.hand has "Plains"
        }
    }

    // ---- Abbot of Shackles (Bishop of Binding)

    /** It exiles Bob's 3/5; attacking, it gives a Vampire (itself) +3/+3, the exiled card's power. */
    // CR 610.3, 607.2a; 208.1 (the card's printed power in exile), 608.2h, 613.4c
    @Test
    fun abbotGivesTheExiledCardsPower() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(abbot)
        bob.battlefield(hulk)
        libraries(alice, bob)
        alice.casts(abbot)
        resolveAll()
        playOut(hulk)
        expect { bob.exile has hulk }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(abbot)
        playOut(abbot)
        expect {
            abbot.power shouldBe 4
            abbot.toughness shouldBe 4
        }
    }

    // ---- Crimson Sun (Blood Sun)

    /** A land entering under it keeps only its mana ability: it enters untapped (its own "enters tapped" is gone), its enters trigger
     * doesn't trigger, and its draw ability is gone. */
    // CR 605.1a, 613.1f; 614.12 (the entering land's replacement is checked as it would exist on the battlefield), 603.6a
    @Test
    fun crimsonSunLeavesLandsOnlyTheirManaAbilities() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(sun, quarry)
        libraries(alice, bob)
        alice.casts(sun)
        resolveAll()
        expect { alice.hand has "Plains" }
        alice.plays(quarry)
        resolveAll()
        expect {
            quarry.tapped shouldBe false
            alice.life shouldBe 20
        }
        assertEquals(1, view()[card(quarry)]!!.characteristics!!.abilities.count { it.ability is Ability.Activated })
        alice.activates(quarry)
        expect { alice.pool.size shouldBe 1 }
    }

    // ---- Knight of Penance (Paladin of Atonement)

    /** Alice loses life on Bob's turn: at Carol's upkeep the Knight gets a counter; nothing is lost on Carol's turn, so none at Alice's. */
    // CR 603.4, 119.3 ("last turn" is the previous turn, whoever's it was; 3 players)
    @Test
    fun knightCountsLifeLostDuringThePreviousTurn() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(knight)
        bob.battlefield("Mountain")
        bob.hand(jolt)
        libraries(alice, bob, carol)
        bob.casts(jolt, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 19 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { knight.counters(p1p1) shouldBe 1 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect { knight.counters(p1p1) shouldBe 1 }
    }

    // ---- Sly Pursecutter (Crafty Cutpurse)

    /** Flashed in on Bob's turn, it makes his two Spirits be created under Alice's control: his doubler then doesn't apply, hers does,
     * so she gets four; Bob, who created them, owns them. */
    // CR 614.1a, 616.1b (the control replacement first), 616.1e; 111.2, 110.2
    @Test
    fun pursecutterTakesTheTokensAndOnlyItsControllersDoublerApplies() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(hymn, "Island", "Island", "Island", "Island")
        alice.hand(pursecutter)
        bob.battlefield(hymn, "Plains", "Plains")
        bob.hand(wisps)
        alice.casts(pursecutter)
        resolveAll()
        resolveAll()
        bob.casts(wisps)
        resolveAll()
        val spirits = tokens("Spirit Token")
        assertEquals(4, spirits.size)
        assertTrue(spirits.all { view()[it]?.controller == alice.id })
        assertTrue(spirits.all { state.obj(it)!!.owner == bob.id })
    }
}
