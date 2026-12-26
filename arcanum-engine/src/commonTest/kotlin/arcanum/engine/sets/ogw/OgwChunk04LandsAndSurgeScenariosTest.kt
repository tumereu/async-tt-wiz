package arcanum.engine.sets.ogw

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.casting.Legality
import arcanum.engine.casting.Snapshot
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** OGW chunks 04 and 05, played: lands that enter tapped, three of them becoming creatures and one copying spells and creatures, and surge
 * (CR 702.117): whose spells allow it, X in the surge cost, and "if its surge cost was paid" on spells, permanents and copies of both. */
class OgwChunk04LandsAndSurgeScenariosTest {
    private val barrens = Cards.invent("Soot Barrens", null, "Land", """
        This land enters tapped.
        {T}: Add {B} or {R}.
    """)
    private val relicstead = Cards.invent("Crumbling Relicstead", null, "Land", """
        This land enters tapped.
        When this land enters, add one mana of any color.
        {T}: Add {C}. ({C} represents colorless mana.)
    """)
    private val quagmire = Cards.invent("Seething Quagmire", null, "Land", """
        This land enters tapped.
        {T}: Add {B} or {G}.
        {1}{B}{G}: Until end of turn, this land becomes a 2/2 black and green Elemental creature with deathtouch. It's still a land.
    """)
    private val spires = Cards.invent("Thornneedle Spires", null, "Land", """
        This land enters tapped.
        {T}: Add {R} or {W}.
        {2}{R}{W}: Until end of turn, this land becomes a 2/1 red and white Elemental creature with double strike. It's still a land.
    """)
    private val fumarole = Cards.invent("Drifting Fumarole", null, "Land", """
        This land enters tapped.
        {T}: Add {U} or {R}.
        {2}{U}{R}: Until end of turn, this land becomes a 1/4 blue and red Elemental creature with "{0}: Switch this creature's power and toughness until end of turn." It's still a land.
    """)
    private val mirrormere = Cards.invent("Echoing Mirrormere", null, "Land", """
        This land enters tapped.
        {T}: Add {C}.
        {2}{C}, {T}, Sacrifice this land: Copy target instant or sorcery spell you control. You may choose new targets for the copy.
        {4}{C}, {T}, Sacrifice this land: Create a token that's a copy of target creature you control.
    """)
    private val ruins = Cards.invent("Ruins of Senn-Tal", null, "Land", """
        This land enters tapped.
        {T}: Add {C}. ({C} represents colorless mana.)
        {T}: Put a +1/+1 counter on target colorless creature that entered this turn.
    """)

    private val reminder = "(You may cast this spell for its surge cost if you or a teammate has cast another spell this turn.)"
    private val clutch = Cards.invent("Clutch of Tentacles", "{4}{U}{U}", "Sorcery", """
        Surge {3}{U}{U} $reminder
        Return all nonland permanents to their owners' hands. If this spell's surge cost was paid, create an 8/8 blue Octopus creature token.
    """)
    private val titans = Cards.invent("Ruin of the Titans", "{X}{X}{R}", "Instant", """
        Surge {X}{R} $reminder
        Ruin of the Titans deals X damage to each of up to two targets.
    """)
    private val avenger = Cards.invent("Coral Isle Avenger", "{4}{U}", "Creature — Sphinx", """
        Surge {2}{U} $reminder
        Flying
    """, "3/3")
    private val denial = Cards.invent("Overbearing Denial", "{2}{U}{U}", "Instant", """
        Surge {U}{U} $reminder
        This spell can't be countered.
        Counter target spell.
    """)
    private val bushbeater = Cards.invent("Heedless Bushbeater", "{2}{R}", "Creature — Goblin Warrior Ally", """
        Surge {1}{R} $reminder
        Haste
        When this creature enters, if its surge cost was paid, other creatures you control get +1/+0 and gain haste until end of turn.
    """, "2/1")
    private val despot = Cards.invent("Despot of Valakut", "{5}{R}{R}", "Creature — Dragon", """
        Surge {3}{R}{R} $reminder
        Flying
        When this creature enters, if its surge cost was paid, it deals 3 damage to any target.
    """, "5/4")

    private val quip = Cards.invent("Passing Quip", "{W}", "Instant", "You gain 1 life.")
    private val rod = Cards.invent("Recall Rod", "{2}", "Artifact", "{T}: Return target creature to its owner's hand.")
    private val husk = Cards.invent("Slagstone Husk", "{2}", "Creature — Eldrazi", "", "2/2")
    private val gateHusk = Cards.invent("Gatecrawl Husk", "{1}", "Creature — Eldrazi", "", "1/1")

    /** Whether Alice may cast [name] for its surge cost now. */
    private fun Scenario.surgeOffered(name: String): Boolean =
        Legality.alternativeCosts(Snapshot(state), card(name), alice.id).any { it.second.keyword == Keyword.Surge.Kind }

    private fun Scenario.surgeOf(name: String) = alternativeOf(name, Keyword.Surge.Kind)

    /** Alice casts another spell, which resolves: surge is allowed for the rest of the turn. */
    private fun Scenario.anotherSpell() {
        alice.castsWithoutCosts(quip)
        resolveAll()
    }

    // ---- Lands

    // CR 614.1c, 110.5b: it can't be tapped for mana the turn it is played; untapped, it adds black or red, no other colour (CR 106.1)
    @Test
    fun aDualLandEntersTappedAndLaterAddsEitherColor() = scenario {
        alice.hand(barrens, Plain.shock, Plain.doom, Plain.growth)
        alice.library("Plains", "Plains")
        bob.library("Plains", "Plains")
        bob.battlefield(Plain.bear)
        alice.plays(barrens)
        expect { barrens.tapped shouldBe true }
        assertEquals(emptyList(), castable())
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { barrens.tapped shouldBe false }
        assertEquals(setOf<String?>(Plain.shock, Plain.doom), castable().toSet())
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            bob.graveyard has Plain.bear
            barrens.tapped shouldBe true
        }
    }

    // CR 605.1b, 605.5, 603.3: triggered by the land entering, it is no mana ability: it uses the Stack, and the mana is there only once it
    // resolves, its colour chosen then
    @Test
    fun aLandsEntersTriggerAddsItsManaOnResolution() = scenario {
        alice.battlefield(Plain.bear)
        alice.hand(relicstead, Plain.growth)
        alice.plays(relicstead)
        expect {
            relicstead.tapped shouldBe true
            stack.size shouldBe 1
            alice.pool.size shouldBe 0
        }
        assertEquals(emptyList(), castable())
        resolveAll()
        decision<Decision.ChooseColor>()
        answer(Answer.ColorChoice(Color.Green))
        expect {
            stack.isEmpty()
            alice.pool.map { it.color } shouldBe listOf<Color?>(Color.Green)
        }
        alice.casts(Plain.growth, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 3
            alice.pool.size shouldBe 0
        }
    }

    // CR 205.1b, 613.1d–f, 613.4b: a 2/1 red and white Elemental that is still a land; CR 702.4b: it deals its damage in both combat damage
    // steps; CR 514.2: only a land again after the turn
    @Test
    fun aLandCreatureWithDoubleStrikeDealsDamageTwice() = scenario {
        alice.battlefield(spires, "Mountain", "Mountain", "Plains", "Plains")
        alice.activates(spires, ability = 1, paying = listOf("Mountain", "Mountain", "Plains", "Plains"))
        resolveAll()
        expect {
            spires.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            spires.subtypes shouldBe listOf(Subtype("Elemental"))
            spires.colors.toSet() shouldBe setOf(Color.Red, Color.White)
            spires.power shouldBe 2
            spires.toughness shouldBe 1
            spires hasKeyword Keyword.DoubleStrike.kind
        }
        hits(spires)
        expect { bob.life shouldBe 18 }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            spires.types.toSet() shouldBe setOf(CardType.Land)
            spires.colors.size shouldBe 0
            spires lacksKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 702.2b, 704.5g: animated on another player's turn, the 2/2 blocks a 5/5 and both die
    @Test
    fun aLandCreatureWithDeathtouchBlocks() = scenario {
        alice.battlefield(quagmire, "Swamp", "Swamp", "Forest")
        bob.battlefield(Plain.giant)
        turn(number = 2, active = bob, priority = alice)
        alice.activates(quagmire, ability = 1, paying = listOf("Swamp", "Swamp", "Forest"))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.giant)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(quagmire to Plain.giant)
        advanceTo(TurnStep.CombatDamage)
        expect {
            bob.graveyard has Plain.giant
            alice.graveyard has quagmire
            alice.life shouldBe 20
        }
    }

    /** The index of the "{0}: Switch …" ability the animated Fumarole has. */
    private fun Scenario.switchAbility(): Int = view()[card(fumarole)]!!.characteristics!!.abilities.map { it.ability }
        .filterIsInstance<Ability.Activated>().indexOfFirst { it.text?.startsWith("{0}") == true }.also { assertTrue(it >= 0, "no {0} ability") }

    // CR 613.4b, 613.4d: becoming a 1/4 again sets the values a switch already there applies to, whatever the order (still 4/1); each further
    // switch applies too, so two of them leave a 1/4
    @Test
    fun switchingAppliesAfterTheValuesAreSetAgain() = scenario {
        alice.battlefield(fumarole, "Island", "Island", "Island", "Island", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.activates(fumarole, ability = 1, paying = listOf("Island", "Island#1", "Mountain", "Mountain#1"))
        resolveAll()
        expect {
            fumarole.power shouldBe 1
            fumarole.toughness shouldBe 4
        }
        alice.activates(fumarole, ability = switchAbility())
        resolveAll()
        expect {
            fumarole.power shouldBe 4
            fumarole.toughness shouldBe 1
        }
        alice.activates(fumarole, ability = 1, paying = listOf("Island#2", "Island#3", "Mountain#2", "Mountain#3"))
        resolveAll()
        expect {
            fumarole.power shouldBe 4
            fumarole.toughness shouldBe 1
        }
        alice.activates(fumarole, ability = switchAbility())
        resolveAll()
        expect {
            fumarole.power shouldBe 1
            fumarole.toughness shouldBe 4
        }
    }

    // CR 105.2c, 115.1: colourless creatures that entered this turn, any player's; not a green one, nor a colourless one that was there before
    @Test
    fun ruinsTargetsAColorlessCreatureThatEnteredThisTurn() = scenario {
        alice.battlefield(ruins, Plain.golem)
        alice.hand(husk, Plain.bear)
        bob.hand(gateHusk)
        alice.castsWithoutCosts(husk)
        resolve()
        alice.castsWithoutCosts(Plain.bear)
        resolve()
        bob.castsWithoutCosts(gateHusk)
        resolve()
        alice.activates(ruins, ability = 1)
        assertEquals(setOf<TargetRef>(TargetRef.Object(card(husk)), TargetRef.Object(card(gateHusk))), decision<Decision.Targets>().options.toSet())
        targets(husk)
        resolveAll()
        expect {
            husk.counters(Plain.p1p1) shouldBe 1
            ruins.tapped shouldBe true
        }
    }

    // ---- Surge: whose spells allow it

    // CR 702.117a, 601.2i: an opponent's spell doesn't allow surge, a spell of one's own does as soon as it is cast; CR 101.2: Overbearing Denial
    // may be the target of a counterspell, which does nothing to it
    @Test
    fun onlyYourOwnSpellsAllowSurge() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield("Island", "Island")
        alice.hand(denial, quip)
        bob.hand(Plain.ogre)
        carol.hand(Plain.counterspell)
        bob.castsWithoutCosts(Plain.ogre)
        bob.passes()
        carol.passes()
        assertFalse(surgeOffered(denial))
        alice.castsWithoutCosts(quip)
        assertTrue(surgeOffered(denial))
        alice.casts(denial, target = Plain.ogre, way = surgeOf(denial))
        carol.castsWithoutCosts(Plain.counterspell, target = denial)
        resolveAll()
        expect {
            bob.graveyard has Plain.ogre
            alice.graveyard has denial
            carol.graveyard has Plain.counterspell
            alice.life shouldBe 21
        }
    }

    // CR 702.117a, 400.7: the Avenger cast earlier this turn and returned to its owner's hand is a new object there, so the spell it was is
    // another spell
    @Test
    fun aCardCastEarlierThisTurnAllowsItsOwnSurge() = scenario {
        alice.battlefield(rod, "Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(avenger)
        assertFalse(surgeOffered(avenger))
        alice.casts(avenger, paying = List(5) { "Island" })
        resolveAll()
        alice.activates(rod, target = avenger)
        resolveAll()
        expect { alice.hand has avenger }
        assertTrue(surgeOffered(avenger))
        alice.casts(avenger, way = surgeOf(avenger))
        resolveAll()
        expect {
            avenger.zone shouldBe Zone.Battlefield
            card("Island", 7).tapped shouldBe true
        }
    }

    // ---- The surge cost paid

    // CR 107.3a, 601.2f: X = 3 for {X}{R}, four mana, and 3 damage to each target; CR 118.9c, 202.3e: the spell's mana value is still that of
    // {X}{X}{R}
    @Test
    fun xInASurgeCostIsPaidOnce() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(quip, titans)
        bob.battlefield(Plain.ogre)
        anotherSpell()
        alice.casts(titans, targets = listOf("bob", Plain.ogre), x = 3, way = surgeOf(titans))
        val spell = card(titans)
        val snap = Snapshot(state)
        assertEquals(7, snap.evaluator(alice.id).manaValue(spell, snap.view[spell]!!.characteristics!!))
        resolveAll()
        expect {
            bob.life shouldBe 17
            bob.graveyard has Plain.ogre
            card("Mountain", 3).tapped shouldBe true
        }
    }

    // CR 400.3, 608.2c: each player's nonland permanents go to their hands; the surge cost wasn't paid, so there is no Octopus
    @Test
    fun clutchCastForItsManaCostOnlyReturnsPermanents() = scenario(players = 3) {
        alice.battlefield(Plain.idol, "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(quip, clutch)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.charm, "Plains")
        anotherSpell()
        alice.casts(clutch)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(Plain.idol)
            bob.hand.names shouldBe listOf(Plain.bear)
            carol.hand.names shouldBe listOf(Plain.charm)
            carol.battlefield.names shouldBe listOf("Plains")
            alice.battlefield.size shouldBe 6
        }
        assertEquals(emptyList(), tokens("Octopus Token"))
    }

    // CR 707.10: a copy copies the alternative cost paid, so it creates an Octopus too; CR 608.2c, 111.7: the original returns that one,
    // which ceases to exist, before creating its own
    @Test
    fun aCopyOfASurgedSpellWasSurgedToo() = scenario {
        alice.battlefield(mirrormere, OgwPlain.barren, "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(quip, clutch)
        bob.battlefield(Plain.bear)
        anotherSpell()
        alice.casts(clutch, way = surgeOf(clutch), paying = List(5) { "Island" })
        alice.activates(mirrormere, ability = 1, target = clutch, paying = listOf(OgwPlain.barren, "Island#5", "Island#6"))
        expect { alice.graveyard has mirrormere }
        resolve()
        expect { stack.size shouldBe 2 }
        resolve()
        val first = tokens("Octopus Token").single()
        expect {
            bob.hand has Plain.bear
            stack.names shouldBe listOf(clutch)
        }
        resolve()
        val second = tokens("Octopus Token").single()
        assertNotEquals(first, second)
        expect {
            stack.isEmpty()
            alice.hand.size shouldBe 0
            alice.graveyard has clutch
        }
        assertEquals(8, view()[second]!!.characteristics!!.power)
    }

    // CR 603.4: the Despot cast for its surge cost deals 3 damage; CR 707.2, 111.1: the token that's a copy of it wasn't cast, so no surge cost
    // was paid for it and nothing triggers
    @Test
    fun aTokenCopyOfASurgedCreatureWasNotSurged() = scenario {
        alice.battlefield(mirrormere, OgwPlain.barren, *Array(9) { "Mountain" })
        alice.hand(quip, despot)
        anotherSpell()
        alice.casts(despot, way = surgeOf(despot), paying = List(5) { "Mountain" })
        resolveAll()
        targets("bob")
        resolveAll()
        expect { bob.life shouldBe 17 }
        alice.activates(mirrormere, ability = 2, target = despot,
            paying = listOf(OgwPlain.barren, "Mountain#5", "Mountain#6", "Mountain#7", "Mountain#8"))
        resolveAll()
        assertEquals(null, pending)
        val token = state.battlefield.single { state.objOrThrow(it).token }
        assertEquals(5, view()[token]!!.characteristics!!.power)
        expect {
            stack.isEmpty()
            bob.life shouldBe 17
        }
    }

    // CR 603.4, 611.2c, 702.10b: your other creatures of that moment get +1/+0 and haste, so one that came this turn attacks; not the
    // Bushbeater itself, an opponent's creature or one that enters later
    @Test
    fun surgedBushbeaterHastensYourOtherCreatures() = scenario {
        alice.battlefield(Plain.bear, sick = true)
        alice.battlefield("Mountain", "Mountain")
        alice.hand(quip, bushbeater, Plain.elf)
        bob.battlefield(Plain.ogre)
        anotherSpell()
        alice.casts(bushbeater, way = surgeOf(bushbeater))
        resolveAll()
        alice.castsWithoutCosts(Plain.elf)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 3
            Plain.bear.toughness shouldBe 2
            Plain.bear hasKeyword Keyword.Haste.kind
            bushbeater.power shouldBe 2
            Plain.elf.power shouldBe 1
            Plain.elf lacksKeyword Keyword.Haste.kind
            Plain.ogre.power shouldBe 3
            Plain.ogre lacksKeyword Keyword.Haste.kind
        }
        hits(Plain.bear, bushbeater)
        expect { bob.life shouldBe 15 }
    }

    // CR 603.4: cast for its mana cost though surge was allowed, it triggers nothing
    @Test
    fun bushbeaterCastForItsManaCostHastensNothing() = scenario {
        alice.battlefield(Plain.bear, "Mountain", "Mountain", "Mountain")
        alice.hand(quip, bushbeater)
        anotherSpell()
        alice.casts(bushbeater)
        resolve()
        expect {
            bushbeater.zone shouldBe Zone.Battlefield
            stack.isEmpty()
            Plain.bear.power shouldBe 2
            Plain.bear lacksKeyword Keyword.Haste.kind
        }
    }
}
