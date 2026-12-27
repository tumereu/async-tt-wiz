package arcanum.engine.sets.aer

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * AER chunk 11 in play: the invented names carry the oracle text of Metallic Mimic, Renegade Map, Submerged Boneyard, Tranquil Expanse, Walking
 * Ballista, Treasure Keeper, Planar Bridge, Trophy Mage, Pacification Array and Paradox Engine.
 */
class AerChunk11ReplaceSearchTapScenariosTest {
    private val impostor = Cards.invent("Tinwork Impostor", "{2}", "Artifact Creature — Shapeshifter", """
        As this creature enters, choose a creature type.
        This creature is the chosen type in addition to its other types.
        Each other creature you control of the chosen type enters with an additional +1/+1 counter on it.
    """, "2/1")
    private val chart = Cards.invent("Guildless Chart", "{1}", "Artifact", """
        This artifact enters tapped.
        {T}, Sacrifice this artifact: Search your library for a basic land card, reveal it, put it into your hand, then shuffle.
    """)
    private val causeway = Cards.invent("Bogmist Causeway", null, "Land", """
        This land enters tapped.
        {T}: Add {U} or {B}.
    """)
    private val expanse = Cards.invent("Hushleaf Expanse", null, "Land", """
        This land enters tapped.
        {T}: Add {G} or {W}.
    """)
    private val trebuchet = Cards.invent("Ratchet Trebuchet", "{X}{X}", "Artifact Creature — Construct", """
        This creature enters with X +1/+1 counters on it.
        {4}: Put a +1/+1 counter on this creature.
        Remove a +1/+1 counter from this creature: It deals 1 damage to any target.
    """, "0/0")
    private val steward = Cards.invent("Vaultbound Steward", "{4}", "Artifact Creature — Construct",
        "When this creature dies, reveal cards from the top of your library until you reveal a nonland card with mana value 3 or less. You may cast that card without paying its mana cost. Put all revealed cards not cast this way on the bottom of your library in a random order.", "3/3")
    private val gate = Cards.invent("Aetherspan Gate", "{6}", "Legendary Artifact",
        "{8}, {T}: Search your library for a permanent card, put it onto the battlefield, then shuffle.")
    private val mage = Cards.invent("Medalkeeper Mage", "{2}{U}", "Creature — Human Wizard",
        "When this creature enters, you may search your library for an artifact card with mana value 3, reveal it, put it into your hand, then shuffle.", "2/2")
    private val lattice = Cards.invent("Stillness Lattice", "{1}", "Artifact", "{2}, {T}: Tap target artifact or creature.")
    private val drive = Cards.invent("Contradiction Drive", "{5}", "Legendary Artifact",
        "Whenever you cast a spell, untap all nonland permanents you control.")

    private val elf = Cards.invent("Aer11 Glade Elf", "{G}", "Creature — Elf", "", "1/1")
    private val cub = Cards.invent("Aer11 Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Aer11 Kiln Ogre", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val cog = Cards.invent("Aer11 Cog", "{2}", "Artifact")
    private val idol = Cards.invent("Aer11 Brass Idol", "{3}", "Artifact")
    private val golem = Cards.invent("Aer11 Copper Golem", "{3}", "Artifact Creature — Golem", "", "2/3")
    private val wheel = Cards.invent("Aer11 Great Wheel", "{4}", "Artifact")
    private val charm = Cards.invent("Aer11 Charm", "{2}{W}", "Enchantment")
    private val twinStone = Cards.invent("Aer11 Twin Stone", "{3}", "Artifact", "{T}: Add {C}{C}.")
    private val grove = Cards.invent("Aer11 Grove", null, "Land", "{T}: Add {G}.")
    private val ruin = Cards.invent("Aer11 Ruin", "{1}{B}", "Instant", "Destroy target creature.")
    private val lesson = Cards.invent("Aer11 Lesson", "{1}{U}", "Sorcery", "Draw a card.")
    private val elfCall = Cards.invent("Aer11 Elf Call", "{G}", "Sorcery", "Create a 1/1 green Elf Warrior creature token.")
    private val twinning = Cards.invent("Aer11 Twinning", "{U}", "Sorcery", "Create a token that's a copy of target creature you control.")
    private val mentor = Cards.invent("Aer11 Splice Mentor", "{2}{G}{U}", "Creature — Elf Wizard",
        "Each other creature you control enters with a number of additional +1/+1 counters on it equal to this creature's power and as a Mutant in addition to its other types.", "2/4")
    private val slimeTide = Cards.invent("Aer11 Slime Tide", "{3}{G}{G}", "Enchantment",
        "Creatures you control have base power and toughness 6/6 and are Oozes in addition to their other types.")
    private val rootRegent = Cards.invent("Aer11 Root Regent", "{3}{G}{G}", "Creature — Elemental",
        "Nontoken creatures you control are Forest lands in addition to their other types. (They're still affected by summoning sickness.)", "4/4")
    private val borderWarden = Cards.invent("Aer11 Border Warden", "{2}{W}", "Creature — Human", "Nonbasic lands your opponents control enter tapped.", "2/3")
    private val god = Cards.invent("Aer11 Kindled God", "{3}{W}", "Enchantment Creature — God",
        "As long as your devotion to white is less than five, Aer11 Kindled God isn't a creature.", "5/6")
    private val oath = Cards.invent("Aer11 Dawn Oath", "{W}{W}{W}{W}", "Enchantment", "You have no maximum hand size.")
    private val sidestep = Cards.invent("Aer11 Sidestep", "{1}{U}", "Instant",
        "Exile target permanent you control. Return that card to the battlefield under its owner's control at the beginning of the next end step. If it enters as a creature, it enters with an additional +1/+1 counter on it.")
    private val thicket = Cards.invent("Aer11 Thicket Mimic", "{3}{G}{G}", "Creature — Spirit", "Creatures you control enter as a copy of this creature.", "6/6")
    private val echo = Cards.invent("Aer11 Echo", "{2}{U}", "Sorcery", "Create a token that's a copy of target permanent you control.")
    private val muster = Cards.invent("Aer11 Grave Muster", "{4}{W}{W}", "Sorcery", "Return all creature cards from your graveyard to the battlefield.")

    private val maw = Cards.invent("Aer11 Maw Drake", "{3}{B}{R}", "Creature — Dragon",
        "Devour 2 (As this creature enters, you may sacrifice any number of creatures. It enters with twice that many +1/+1 counters on it.)", "3/3")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Names the creature type an entering Impostor asks for. */
    private fun Scenario.names(type: String) {
        decision<Decision.ChooseSubtype>()
        answer(Answer.SubtypeChoice(Subtype(type)))
    }

    /** The names of the cards the open choice offers. */
    private fun Scenario.offered(): List<String> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it))!! }.sorted()

    /** Alice's Steward is destroyed with [library] on top of her library, and its trigger resolves up to its first question. */
    private fun Scenario.stewardDies(vararg library: String) {
        alice.battlefield(steward)
        alice.hand(ruin)
        alice.library(*library)
        alice.castsWithoutCosts(ruin, target = steward)
        resolve()
        resolve()
    }

    // ---- Tinwork Impostor (Metallic Mimic)

    // CR 614.1c, 614.12: a token of the chosen type gets the counter too; the Impostor itself and another player's creature of that type don't
    @Test
    fun impostorGivesCountersToYourTokensButNotToOthersCreatures() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(impostor, elfCall)
        bob.hand(elf)
        alice.casts(impostor)
        allPass()
        names("Elf")
        alice.castsWithoutCosts(elfCall)
        resolve()
        bob.castsWithoutCosts(elf)
        resolve()
        expect {
            "Elf Warrior Token".counters(p1p1) shouldBe 1
            "Elf Warrior Token".power shouldBe 2
            impostor.counters(p1p1) shouldBe 0
            impostor.subtypes.toSet() shouldBe setOf(Subtype("Shapeshifter"), Subtype("Elf"))
            elf.counters(p1p1) shouldBe 0
            elf.power shouldBe 1
        }
    }

    // CR 616.1, 616.1f: two Impostors of one type each add their counter
    @Test
    fun twoImpostorsOfOneTypeGiveTwoCounters() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(impostor, impostor, elf)
        repeat(2) {
            alice.casts(impostor)
            allPass()
            names("Elf")
        }
        alice.casts(elf)
        allPass()
        expect {
            elf.counters(p1p1) shouldBe 2
            elf.power shouldBe 3
        }
    }

    // CR 614.12, 616.1f: the second Impostor is a Shapeshifter whatever type it names, so the first one, naming Shapeshifter, gives it a counter
    @Test
    fun impostorNamingShapeshifterGivesTheNextImpostorACounter() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(impostor, impostor)
        alice.casts(impostor)
        allPass()
        names("Shapeshifter")
        alice.casts(impostor)
        allPass()
        names("Elf")
        expect {
            listOf(card(impostor, 0), card(impostor, 1)).map { it.counters(p1p1) }.sorted() shouldBe listOf(0, 1)
        }
    }

    // CR 614.12, 614.12a, 616.1f: the type is chosen before the second Impostor enters, and it is checked as it would exist on the battlefield, with
    // its own "is the chosen type": naming Elf, it is an Elf the first Impostor gives a counter
    @Test
    fun aSecondImpostorNamingTheSameTypeEntersWithACounter() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(impostor, impostor)
        repeat(2) {
            alice.casts(impostor)
            allPass()
            names("Elf")
        }
        expect {
            listOf(card(impostor, 0), card(impostor, 1)).map { it.counters(p1p1) }.sorted() shouldBe listOf(0, 1)
        }
    }

    // CR 614.12, 616.1f, 707.2: a token copy asks for a type of its own. The one that names Goblin enters without a counter; the one that names Elf
    // enters with the counter of the Impostor that named Elf, and none for the Goblin one
    @Test
    fun aTokenCopyOfAnImpostorNamingTheSameTypeEntersWithACounter() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(impostor, twinning, twinning)
        alice.casts(impostor)
        allPass()
        names("Elf")
        listOf("Goblin", "Elf").forEach { type ->
            alice.castsWithoutCosts(twinning, target = impostor)
            resolve()
            names(type)
        }
        expect {
            tokens(impostor).map { CardRef(it, "a copy").counters(p1p1) }.sorted() shouldBe listOf(0, 1)
            card(impostor, 0).counters(p1p1) shouldBe 0
        }
    }

    // CR 614.12, 616.1f: the Mentor makes the Cub and the Elf token Mutants as they enter, so the Impostor that named Mutant adds its counter to the
    // Mentor's two
    @Test
    fun creaturesEnteringAsMutantsGetTheMutantNamingImpostorsCounter() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(impostor, mentor, cub, elfCall)
        alice.casts(impostor)
        allPass()
        names("Mutant")
        listOf(mentor, cub, elfCall).forEach {
            alice.castsWithoutCosts(it)
            resolve()
        }
        expect {
            mentor.counters(p1p1) shouldBe 0
            cub.counters(p1p1) shouldBe 3
            "Elf Warrior Token".counters(p1p1) shouldBe 3
            "Elf Warrior Token".subtypes.toSet() shouldBe setOf(Subtype("Elf"), Subtype("Warrior"), Subtype("Mutant"))
        }
    }

    // CR 616.1e, 616.1f, 702.82a: what gives the Drake counters applies before its devour, an order its controller may choose, so the Impostor it then
    // devours has given its counter and the Mentor counters for the power it had
    @Test
    fun whatIsDevouredHasGivenItsCountersFirst() {
        scenario(players = 3) {
            alice.battlefield("Forest", "Forest")
            alice.hand(impostor, maw)
            alice.casts(impostor)
            allPass()
            names("Dragon")
            alice.castsWithoutCosts(maw)
            resolve()
            alice.chooses(impostor)
            expect {
                alice.graveyard has impostor
                maw.counters(p1p1) shouldBe 3
            }
        }
        scenario(players = 3) {
            alice.battlefield(mentor)
            alice.hand(maw)
            alice.castsWithoutCosts(maw)
            resolve()
            alice.chooses(mentor)
            expect {
                alice.graveyard has mentor
                maw.counters(p1p1) shouldBe 4
                maw.subtypes.toSet() shouldBe setOf(Subtype("Dragon"), Subtype("Mutant"))
            }
        }
    }

    // CR 614.12: "continuous effects that already exist and would apply to the permanent": the Slime Tide makes the Cub and the Elf token Oozes as
    // they will exist on the battlefield, so the Impostor that named Ooze gives each its counter
    @Test
    fun creaturesAnotherPermanentMakesOozesGetTheOozeNamingImpostorsCounter() = scenario {
        alice.battlefield("Forest", "Forest", slimeTide)
        alice.hand(impostor, cub, elfCall)
        alice.casts(impostor)
        allPass()
        names("Ooze")
        listOf(cub, elfCall).forEach {
            alice.castsWithoutCosts(it)
            resolve()
        }
        expect {
            cub.counters(p1p1) shouldBe 1
            "Elf Warrior Token".counters(p1p1) shouldBe 1
            impostor.counters(p1p1) shouldBe 0
        }
    }

    // CR 614.12: under Alice's Root Regent her Cub will be a nonbasic land, so it enters tapped for Bob's Border Warden; a token won't be one, and
    // neither will Bob's own Cub
    @Test
    fun aCreatureThatWillBeANonbasicLandEntersTappedForAnOpponentsWarden() = scenario {
        alice.battlefield(rootRegent)
        alice.hand(cub, elfCall)
        bob.battlefield(borderWarden)
        bob.hand(elf)
        listOf(cub, elfCall).forEach {
            alice.castsWithoutCosts(it)
            resolve()
        }
        bob.castsWithoutCosts(elf)
        resolve()
        expect {
            cub.tapped shouldBe true
            "Elf Warrior Token".tapped shouldBe false
            elf.tapped shouldBe false
        }
    }

    // CR 614.12, 614.1c: whether the God returns "as a creature" depends on Alice's devotion, its own {W} included: it gets the counter only with the
    // Oath's {W}{W}{W}{W}
    @Test
    fun aGodReturnsWithACounterOnlyWhenItWillBeACreature() {
        listOf(false, true).forEach { devoted ->
            scenario {
                alice.battlefield(god, "Island", "Island")
                if (devoted) alice.battlefield(oath)
                alice.hand(sidestep)
                alice.casts(sidestep, target = god)
                resolveAll()
                expect { god.zone shouldBe Zone.Exile }
                advanceTo(TurnStep.End)
                resolveAll()
                expect {
                    god.zone shouldBe Zone.Battlefield
                    (CardType.Creature in god.types) shouldBe devoted
                    god.counters(p1p1) shouldBe if (devoted) 1 else 0
                }
            }
        }
    }

    // CR 614.12, 616.1c: a token copy of the God enters as a copy of the Thicket Mimic only when it would be a creature: with the devotion
    @Test
    fun aTokenOfAGodEntersAsACopyOnlyWhenItWillBeACreature() {
        listOf(false, true).forEach { devoted ->
            scenario(players = 3) {
                alice.battlefield(thicket, god)
                if (devoted) alice.battlefield(oath)
                alice.hand(echo)
                alice.castsWithoutCosts(echo, target = god)
                playOut(thicket)
                expect {
                    tokens(thicket).size shouldBe if (devoted) 1 else 0
                    tokens(god).size shouldBe if (devoted) 0 else 1
                }
            }
        }
    }

    // CR 614.4, 614.12: a creature entering at the same time gets none: the Impostor's effect doesn't exist before the event
    @Test
    fun impostorGivesNoCounterToACreatureEnteringWithIt() = scenario {
        alice.graveyard(impostor, elf)
        alice.hand(muster)
        alice.castsWithoutCosts(muster)
        resolve()
        names("Elf")
        expect {
            impostor.zone shouldBe Zone.Battlefield
            elf.zone shouldBe Zone.Battlefield
            elf.counters(p1p1) shouldBe 0
            impostor.counters(p1p1) shouldBe 0
        }
    }

    // ---- Guildless Chart (Renegade Map)

    // CR 614.1d, 118.3: it enters tapped, so its {T} can't be paid
    @Test
    fun chartEntersTappedAndCantBeUsedAtOnce() = scenario {
        alice.battlefield("Forest")
        alice.hand(chart)
        alice.casts(chart)
        allPass()
        expect { chart.tapped shouldBe true }
        assertFailsWith<IllegalArgumentException> { alice.activates(chart) }
    }

    // CR 701.23a, 205.4c, 602.2b: only basic land cards are found; the sacrifice is a cost, paid before the search
    @Test
    fun chartFindsABasicLand() = scenario {
        alice.battlefield(chart)
        alice.library("Island", grove, elf, "Forest")
        alice.activates(chart)
        expect { alice.graveyard has chart }
        allPass()
        assertEquals(listOf("Forest", "Island"), offered())
        alice.chooses("Forest")
        expect {
            alice.hand.names shouldBe listOf("Forest")
            alice.library.names.toSet() shouldBe setOf("Island", grove, elf)
        }
    }

    // CR 701.23b: a basic land there needn't be found
    @Test
    fun chartMayFindNothing() = scenario {
        alice.battlefield(chart)
        alice.library("Island", elf)
        alice.activates(chart)
        allPass()
        alice.chooses()
        expect {
            alice.hand.isEmpty()
            alice.library.size shouldBe 2
        }
    }

    // ---- Bogmist Causeway and Hushleaf Expanse (Submerged Boneyard, Tranquil Expanse)

    // CR 614.1d, 118.3
    @Test
    fun landsEnterTappedAndMakeNoManaAtOnce() = scenario {
        alice.hand(causeway)
        alice.plays(causeway)
        expect { causeway.tapped shouldBe true }
        assertFailsWith<IllegalArgumentException> { alice.activates(causeway, color = Color.Blue) }
    }

    // CR 605.3b, 106.4: either colour, at once, without the Stack
    @Test
    fun landsMakeEitherOfTheirColors() = scenario {
        alice.battlefield(causeway, expanse)
        alice.activates(causeway, color = Color.Black)
        alice.activates(expanse, color = Color.White)
        assertEquals(listOf<Color?>(Color.Black, Color.White), alice.pool.map { it.color })
        expect { stack.isEmpty() }
    }

    // ---- Ratchet Trebuchet (Walking Ballista)

    // CR 107.3a, 107.3m: {X}{X} with X = 1 takes two mana and gives one counter
    @Test
    fun trebuchetPaysXTwiceForItsCounters() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(trebuchet)
        alice.casts(trebuchet, x = 1)
        allPass()
        expect {
            trebuchet.counters(p1p1) shouldBe 1
            trebuchet.power shouldBe 1
            (0..2).count { card("Forest", it).tapped } shouldBe 2
        }
    }

    // CR 107.3m, 107.3g, 704.5f: put onto the battlefield without being cast, X is 0: a 0/0 that dies
    @Test
    fun trebuchetNotCastHasNoCounters() = scenario {
        alice.graveyard(trebuchet, cub)
        alice.hand(muster)
        alice.castsWithoutCosts(muster)
        resolve()
        expect {
            alice.battlefield.names shouldBe listOf(cub)
            alice.graveyard has trebuchet
        }
    }

    // CR 602.2b, 704.5f, 113.7a, 608.2h: in response to removal every counter is removed; the Trebuchet dies at 0/0, and its abilities still deal
    // their damage as it last existed; the removal spell has no legal target left (CR 608.2b)
    @Test
    fun trebuchetShootsItsCountersInResponse() = scenario {
        alice.battlefield(trebuchet, counters = listOf(p1p1 to 2))
        bob.battlefield("Swamp", "Swamp", elf)
        bob.hand(ruin)
        turn(number = 2, active = bob)
        bob.casts(ruin, target = trebuchet)
        bob.passes()
        alice.activates(trebuchet, ability = 1, target = "bob")
        alice.activates(trebuchet, ability = 1, target = elf)
        expect {
            alice.graveyard has trebuchet
            stack.size shouldBe 3
        }
        resolveAll()
        expect {
            bob.life shouldBe 19
            bob.graveyard.names.toSet() shouldBe setOf(elf, ruin)
        }
    }

    // ---- Vaultbound Steward (Treasure Keeper)

    // CR 701.20a, 608.2g, 202.3: past the land and the card of mana value 4 to the one of mana value 2, cast for free as the trigger resolves; the
    // rest go below the cards never revealed
    @Test
    fun stewardCastsTheCheapCardItReveals() = scenario {
        stewardDies("Forest", ogre, cub, "Island", "Swamp")
        may(true)
        expect {
            stack.names shouldBe listOf(cub)
            alice.library.names.take(2) shouldBe listOf("Island", "Swamp")
            alice.library.names.drop(2).toSet() shouldBe setOf("Forest", ogre)
            alice.library.size shouldBe 4
        }
        resolveStack()
        expect {
            cub.zone shouldBe Zone.Battlefield
            alice.graveyard.names.toSet() shouldBe setOf(steward, ruin)
        }
    }

    // CR 608.2d: declined, the card isn't cast and goes to the bottom with the others
    @Test
    fun stewardMayLeaveTheCardUncast() = scenario {
        stewardDies("Forest", ogre, cub, "Island", "Swamp")
        may(false)
        expect {
            stack.isEmpty()
            alice.library.names.take(2) shouldBe listOf("Island", "Swamp")
            alice.library.names.drop(2).toSet() shouldBe setOf("Forest", ogre, cub)
        }
    }

    // CR 202.3e, 107.3b: an {X}{X} card has mana value 0 in the library, and cast without paying its mana cost X can only be 0
    @Test
    fun stewardCastsAnXCardForZero() = scenario {
        stewardDies("Forest", trebuchet, "Island")
        may(true)
        assertNull(pending)
        expect { stack.names shouldBe listOf(trebuchet) }
        resolveStack()
        expect {
            alice.graveyard has trebuchet
            alice.library.names shouldBe listOf("Island", "Forest")
        }
    }

    // CR 601.2c, 608.2g: a spell with no legal target can't be cast, so its card is one "not cast this way"
    @Test
    fun stewardCantCastASpellWithoutATarget() = scenario {
        stewardDies("Forest", ruin, "Island")
        playOut()
        expect {
            stack.isEmpty()
            alice.library.names.first() shouldBe "Island"
            alice.library.names.drop(1).toSet() shouldBe setOf("Forest", ruin)
        }
    }

    // CR 609.3: no such card in the library: all of it is revealed and put back, nothing is cast
    @Test
    fun stewardFindingNothingKeepsTheLibrary() = scenario {
        stewardDies("Forest", ogre, "Island")
        playOut()
        expect {
            stack.isEmpty()
            alice.library.names.toSet() shouldBe setOf("Forest", ogre, "Island")
            alice.library.size shouldBe 3
        }
    }

    // CR 603.3a, 608.2g: its controller reveals and casts, a creature card on another player's turn too
    @Test
    fun stewardOfAnotherPlayerCastsOnAlicesTurn() = scenario(players = 3) {
        bob.battlefield(steward)
        bob.library(cub, "Island")
        alice.hand(ruin)
        alice.library("Forest")
        alice.castsWithoutCosts(ruin, target = steward)
        resolve()
        resolve()
        assertEquals(bob.id, decision<Decision.May>().player)
        may(true)
        resolveStack()
        expect {
            cub.controller shouldBe bob.id
            bob.library.names shouldBe listOf("Island")
            alice.library.names shouldBe listOf("Forest")
        }
    }

    // ---- Aetherspan Gate (Planar Bridge)

    // CR 110.4a, 701.23a: any permanent card, lands included, never an instant or sorcery; put onto the battlefield it isn't cast, so the Drive
    // doesn't trigger and the Gate stays tapped
    @Test
    fun gatePutsAPermanentCardOntoTheBattlefield() = scenario {
        alice.battlefield(gate, drive, *Array(8) { "Island" })
        alice.library(ruin, cub, grove, lesson, idol, charm)
        alice.activates(gate)
        allPass()
        assertEquals(listOf(cub, grove, idol, charm).sorted(), offered())
        alice.chooses(cub)
        expect {
            cub.zone shouldBe Zone.Battlefield
            cub.tapped shouldBe false
            gate.tapped shouldBe true
            stack.isEmpty()
            alice.library.names.toSet() shouldBe setOf(ruin, grove, lesson, idol, charm)
        }
    }

    // ---- Medalkeeper Mage (Trophy Mage)

    // CR 202.3: artifact cards of mana value exactly 3, an artifact creature too, no other card of mana value 3
    @Test
    fun mageFindsAnArtifactOfManaValueThree() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(mage)
        alice.library(cog, idol, wheel, charm, golem)
        alice.casts(mage)
        resolveAll()
        may(true)
        assertEquals(listOf(idol, golem).sorted(), offered())
        alice.chooses(golem)
        expect {
            alice.hand.names shouldBe listOf(golem)
            alice.library.names.toSet() shouldBe setOf(cog, idol, wheel, charm)
        }
    }

    // CR 608.2d: declined, nothing is searched and the library isn't shuffled
    @Test
    fun mageMayNotSearch() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(mage)
        alice.library(cog, idol, wheel, charm, golem)
        alice.casts(mage)
        resolveAll()
        may(false)
        expect {
            alice.hand.isEmpty()
            alice.library.names shouldBe listOf(cog, idol, wheel, charm, golem)
        }
    }

    // ---- Stillness Lattice (Pacification Array)

    // CR 115.1, 701.26a: any artifact or creature, whoever controls it, no enchantment or land
    @Test
    fun latticeTargetsArtifactsAndCreatures() = scenario {
        alice.battlefield(lattice, cub, "Island", "Island")
        bob.battlefield(idol, ogre, charm, grove)
        alice.activates(lattice)
        assertEquals(listOf(lattice, cub, idol, ogre).map { target(it) }.toSet(), decision<Decision.Targets>().options.toSet())
        targets(idol)
        payIfAsked()
        resolveAll()
        expect {
            idol.tapped shouldBe true
            ogre.tapped shouldBe false
            lattice.tapped shouldBe true
        }
    }

    // CR 508.1a: tapped at the beginning of combat, the creature can't attack
    @Test
    fun latticeKeepsACreatureFromAttacking() = scenario {
        alice.battlefield(lattice, "Island", "Island")
        bob.battlefield(ogre, cub)
        turn(number = 2, active = bob, step = TurnStep.BeginningOfCombat, priority = alice)
        alice.activates(lattice, target = ogre)
        resolveAll()
        expect { ogre.tapped shouldBe true }
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { bob.attacks(ogre) }
    }

    // ---- Contradiction Drive (Paradox Engine)

    // CR 601.2i, 603.3, 701.26b: the trigger resolves before the spell; your nonland permanents untap, your lands and other players' permanents don't
    @Test
    fun driveUntapsYourNonlandPermanents() = scenario {
        alice.battlefield(drive, "Forest")
        alice.battlefield(cub, idol, tapped = true)
        bob.battlefield(ogre, tapped = true)
        alice.hand(elf)
        alice.casts(elf)
        expect { stack.names.toSet() shouldBe setOf(elf, "ability of $drive") }
        allPass()
        expect {
            stack.names shouldBe listOf(elf)
            cub.tapped shouldBe false
            idol.tapped shouldBe false
            "Forest".tapped shouldBe true
            ogre.tapped shouldBe true
        }
    }

    // CR 601.2g-i: an artifact tapped for the spell's mana is untapped again
    @Test
    fun driveUntapsTheArtifactThatPaidForTheSpell() = scenario {
        alice.battlefield(drive, twinStone)
        alice.hand(cog)
        alice.casts(cog)
        expect { twinStone.tapped shouldBe true }
        allPass()
        expect { twinStone.tapped shouldBe false }
    }

    // CR 113.6, 603.2: cast itself it isn't on the battlefield yet; another player's spell isn't yours
    @Test
    fun driveIgnoresItsOwnCastAndOtherPlayersSpells() = scenario {
        alice.battlefield(cub, tapped = true)
        alice.hand(drive)
        bob.hand(elf)
        alice.castsWithoutCosts(drive)
        expect { stack.names shouldBe listOf(drive) }
        resolve()
        bob.castsWithoutCosts(elf)
        expect { stack.names shouldBe listOf(elf) }
        resolve()
        expect { cub.tapped shouldBe true }
    }
}
