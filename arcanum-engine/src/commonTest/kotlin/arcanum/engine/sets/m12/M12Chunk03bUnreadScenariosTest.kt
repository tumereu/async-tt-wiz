package arcanum.engine.sets.m12

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * Magic 2012 chunk 03b in play: the invented names carry the oracle text of Fireball, Hunter's Insight, Monomania, Scrambleverse, Skinshifter,
 * Throne of Empires, Scepter of Empires (with Crown of Empires beside them) and Combust.
 */
class M12Chunk03bUnreadScenariosTest {
    private val ox = Cards.invent("Ashen Hill Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Marsh Path Boar", "{1}{G}", "Creature — Boar", "", "2/2")
    private val kite = Cards.invent("Gale Ridge Kite", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val mammoth = Cards.invent("Pale Steppe Mammoth", "{4}{W}", "Creature — Elephant", "", "4/5")
    private val duelist = Cards.invent("Twinstrike Duelist of Orl", "{2}{R}", "Creature — Human Warrior", "Double strike", "2/2")
    private val pinger = Cards.invent("Cinder Pinger of Orl", "{2}{R}", "Creature — Human Wizard", "{T}: This creature deals 1 damage to target player or planeswalker.", "1/1")
    private val idol = Cards.invent("Brasswork Idol of Nhal", "{2}", "Artifact", "")
    private val sage = Cards.invent("Oruen, Quiet Sage", "{3}{W}", "Legendary Planeswalker — Oruen", "[+1]: You gain 1 life.", loyalty = "5")
    private val lance = Cards.invent("Jolting Thrice Lance", "{2}{R}", "Instant", "Jolting Thrice Lance deals 3 damage to any target.")
    private val spite = Cards.invent("Unraveled Gearwork Spite", "{1}{R}", "Instant", "Destroy target artifact.")
    private val blessing = Cards.invent("Veilmother's Blessing", "{W}", "Instant", "Prevent all damage that would be dealt to target creature this turn.")
    private val stop = Cards.invent("Unseen Stop of Orl", "{U}{U}", "Instant", "Counter target spell.")

    private val barrage = Cards.invent("Cinderfall Barrage", "{X}{R}", "Sorcery", """
        This spell costs {1} more to cast for each target beyond the first.
        Cinderfall Barrage deals X damage divided evenly, rounded down, among any number of targets.
    """)
    private val lesson = Cards.invent("Trailfinder's Lesson", "{2}{G}", "Instant",
        "Choose target creature you control. Whenever that creature deals combat damage to a player or planeswalker this turn, draw that many cards.")
    private val obsession = Cards.invent("Single Obsession", "{3}{B}{B}", "Sorcery", "Target player chooses a card in their hand and discards the rest.")
    private val realm = Cards.invent("Topsy-Turvy Realm", "{6}{R}{R}", "Sorcery",
        "For each nonland permanent, choose a player at random. Then each player gains control of each permanent for which they were chosen. Untap those permanents.")
    private val changer = Cards.invent("Wyrdskin Changer", "{1}{G}", "Creature — Human Shaman", """
        {G}: Choose one. Activate only once each turn.
        • Until end of turn, this creature becomes a Rhino with base power and toughness 4/4 and gains trample.
        • Until end of turn, this creature becomes a Bird with base power and toughness 2/2 and gains flying.
        • Until end of turn, this creature becomes a Plant with base power and toughness 0/8.
    """, "1/1")
    private val seat = Cards.invent("Gilded Seat of Aldrath", "{4}", "Artifact",
        "{1}, {T}: Create a 1/1 white Soldier creature token. Create five of those tokens instead if you control artifacts named Gilded Circlet of Aldrath and Gilded Rod of Aldrath.")
    private val rod = Cards.invent("Gilded Rod of Aldrath", "{3}", "Artifact",
        "{T}: This artifact deals 1 damage to target player or planeswalker. It deals 3 damage instead if you control artifacts named Gilded Circlet of Aldrath and Gilded Seat of Aldrath.")
    private val circlet = Cards.invent("Gilded Circlet of Aldrath", "{2}", "Artifact",
        "{3}, {T}: Tap target creature. Gain control of that creature instead if you control artifacts named Gilded Rod of Aldrath and Gilded Seat of Aldrath.")
    private val sunder = Cards.invent("Sunder the Pale", "{1}{R}", "Instant", """
        This spell can't be countered.
        Sunder the Pale deals 5 damage to target white or blue creature. The damage can't be prevented.
    """)

    private fun Scenario.fullLibraries() = listOf(alice, bob, carol).forEach { it.library(*Array(8) { "Plains" }) }
    private fun lands(count: Int, name: String = "Mountain") = Array(count) { name }

    // ---- Cinderfall Barrage (Fireball)

    // CR 601.2f, 107.1a: X = 5 on two players and a creature costs {5}{R} and {2} more, all eight lands, and deals 1 to each; nobody is asked to divide
    @Test
    fun theBarrageIsDividedEvenlyRoundedDown() = scenario(players = 3) {
        alice.battlefield(*lands(8))
        alice.hand(barrage)
        bob.battlefield(kite)
        alice.casts(barrage, targets = listOf("bob", "carol", kite), x = 5)
        assertEquals(null, pending)
        playOut()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            bob.graveyard has kite
            alice.graveyard has barrage
        }
        assertEquals(8, (0 until 8).count { state.obj(card("Mountain", it))!!.tapped })
    }

    // CR 601.2f: seven lands can't pay for the same
    @Test
    fun theBarrageCostsMoreForEachTargetBeyondTheFirst() = scenario(players = 3) {
        alice.battlefield(*lands(7))
        alice.hand(barrage)
        bob.battlefield(kite)
        alice.casts(barrage, targets = listOf("bob", "carol", kite), x = 5)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 601.2f: one target costs nothing more and is dealt all of X
    @Test
    fun theBarrageAtOneTargetDealsAllOfIt() = scenario {
        alice.battlefield(*lands(4))
        alice.hand(barrage)
        bob.battlefield(ox)
        alice.casts(barrage, target = ox, x = 3)
        playOut()
        expect { bob.graveyard has ox }
    }

    // CR 608.2b: a target gone in response isn't counted: 5 among the two left is 2 each
    @Test
    fun theBarrageIsDividedAmongTheTargetsStillLegal() = scenario(players = 3) {
        alice.hand(barrage)
        bob.battlefield(boar)
        carol.hand(lance)
        alice.castsWithoutCosts(barrage, targets = listOf("bob", "carol", boar), x = 5)
        carol.castsWithoutCosts(lance, target = boar)
        playOut()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            bob.graveyard has boar
        }
    }

    // CR 107.1a, 120.8: more targets than X is allowed, and each is dealt nothing (CR 601.2d's 1 for each is for damage a player divides)
    @Test
    fun theBarrageMayHaveMoreTargetsThanX() = scenario(players = 3) {
        alice.battlefield(*lands(3))
        alice.hand(barrage)
        alice.casts(barrage, targets = listOf("bob", "carol"), x = 1)
        playOut()
        expect {
            alice.graveyard has barrage
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // ---- Trailfinder's Lesson (Hunter's Insight)

    // CR 603.7b, 510.4: each of its two combat damage steps draws that many
    @Test
    fun theLessonDrawsEachTimeItDealsCombatDamage() = scenario {
        alice.library(*lands(8, "Plains"))
        alice.battlefield(duelist)
        alice.hand(lesson)
        alice.castsWithoutCosts(lesson, target = duelist)
        playOut()
        hits(duelist)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 16
            alice.hand.size shouldBe 4
        }
    }

    // CR 120.3c: damage to a planeswalker counts; another creature's damage and damage that isn't combat damage don't
    @Test
    fun theLessonDrawsForDamageToAPlaneswalker() = scenario {
        alice.library(*lands(8, "Plains"))
        alice.battlefield(ox, boar)
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 5))
        alice.hand(lesson)
        alice.castsWithoutCosts(lesson, target = ox)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(ox), TargetRef.Object(card(sage))), Attack(card(boar), TargetRef.Player(bob.id)))))
        advanceTo(TurnStep.EndOfCombat)
        expect {
            sage.counters(CounterKind.Loyalty) shouldBe 2
            bob.life shouldBe 18
            alice.hand.size shouldBe 3
        }
    }

    // CR 603.2: its ability's damage isn't combat damage
    @Test
    fun theLessonIgnoresNoncombatDamage() = scenario {
        alice.library(*lands(8, "Plains"))
        alice.battlefield(pinger)
        alice.hand(lesson)
        alice.castsWithoutCosts(lesson, target = pinger)
        playOut()
        alice.activates(pinger, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 19
            alice.hand.size shouldBe 0
        }
    }

    // ---- Single Obsession (Monomania)

    // CR 608.2d, 701.9a: the target player, not its controller, picks the card to keep; the other players keep theirs
    @Test
    fun theTargetPlayerKeepsTheCardTheyChoose() = scenario(players = 3) {
        alice.hand(obsession)
        bob.hand(ox, boar, kite)
        carol.hand(mammoth, idol)
        alice.castsWithoutCosts(obsession, target = "bob")
        playOut()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        assertEquals(3, decision<Decision.ChooseObjects>().options.size)
        bob.chooses(boar)
        playOut()
        expect {
            bob.hand.size shouldBe 1
            bob.hand has boar
            bob.graveyard has ox
            bob.graveyard has kite
            carol.hand.size shouldBe 2
        }
    }

    // CR 609.3: with one card that card is kept, with none nothing happens
    @Test
    fun aLoneCardIsKept() = scenario(players = 3) {
        alice.hand(obsession, obsession)
        bob.hand(ox)
        alice.castsWithoutCosts(obsession, target = "bob")
        playOut()
        alice.castsWithoutCosts(obsession, target = "carol")
        playOut()
        expect {
            bob.hand has ox
            bob.graveyard.size shouldBe 0
            carol.graveyard.size shouldBe 0
            alice.graveyard.size shouldBe 2
        }
    }

    // ---- Topsy-Turvy Realm (Scrambleverse)

    // CR 608.2c, 611.2a: every nonland permanent goes to the player picked for it, one already controlling it too, and untaps; lands are left alone;
    // the change doesn't end
    @Test
    fun theRealmScattersAndUntapsNonlandPermanents() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(idol, "Mountain", tapped = true)
        bob.battlefield(ox, tapped = true)
        carol.battlefield(boar, tapped = true)
        alice.hand(realm)
        // for the Idol, the Ox and the Boar: the 3rd player in turn order, the 1st, the 3rd
        random(Answer.DieRolls(listOf(3)), Answer.DieRolls(listOf(1)), Answer.DieRolls(listOf(3)))
        alice.castsWithoutCosts(realm)
        playOut()
        expect {
            idol.controller shouldBe carol.id
            ox.controller shouldBe alice.id
            boar.controller shouldBe carol.id
            idol.tapped shouldBe false
            ox.tapped shouldBe false
            boar.tapped shouldBe false
            "Mountain".controller shouldBe alice.id
            "Mountain".tapped shouldBe true
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            idol.controller shouldBe carol.id
            ox.controller shouldBe alice.id
        }
    }

    // CR 302.6: a creature that came to another player's control can't attack this turn; one that stayed can, untapped again
    @Test
    fun theRealmsNewControllerCantAttackWithItAtOnce() = scenario {
        alice.battlefield(kite, tapped = true)
        bob.battlefield(ox)
        alice.hand(realm)
        random(Answer.DieRolls(listOf(1)), Answer.DieRolls(listOf(1)))
        alice.castsWithoutCosts(realm)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(ox) }
        alice.attacks(kite)
        expect {
            ox.controller shouldBe alice.id
            kite.tapped shouldBe true
        }
    }

    // ---- Wyrdskin Changer (Skinshifter)

    // CR 205.1a, 613.4b: its creature types are replaced and its base power and toughness set; it is activated once this turn, whatever the mode
    @Test
    fun theChangerBecomesARhinoOnce() = scenario {
        alice.battlefield(changer, *lands(3, "Forest"))
        alice.activates(changer, modes = listOf(0))
        playOut()
        expect {
            changer.power shouldBe 4
            changer.toughness shouldBe 4
            changer.subtypes shouldBe listOf(Subtype("Rhino"))
            changer hasKeyword Keyword.Trample
        }
        // CR 602.5b
        assertFails { alice.activates(changer, modes = listOf(1)) }
    }

    // CR 613.4c: a counter counts on top of the base 0/8; itself again next turn, when it can be activated again
    @Test
    fun theChangerBecomesAPlantAndNextTurnABird() = scenario {
        alice.library(*lands(4, "Plains"))
        bob.library(*lands(4, "Plains"))
        alice.battlefield(changer, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.battlefield(*lands(2, "Forest"))
        alice.activates(changer, modes = listOf(2))
        playOut()
        expect {
            changer.power shouldBe 1
            changer.toughness shouldBe 9
            changer.subtypes shouldBe listOf(Subtype("Plant"))
            changer lacksKeyword Keyword.Trample
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            changer.power shouldBe 2
            changer.toughness shouldBe 2
            changer.subtypes shouldBe listOf(Subtype("Human"), Subtype("Shaman"))
        }
        bob.passes()
        alice.activates(changer, modes = listOf(1))
        playOut()
        expect {
            changer.power shouldBe 3
            changer hasKeyword Keyword.Flying
        }
    }

    // ---- Gilded Seat and Rod of Aldrath (Throne and Scepter of Empires)

    private fun Scenario.soldiers() = state.battlefield.count { id -> state.obj(id)?.let { nameOf(it) } == "Soldier Token" }

    // CR 608.2c, 201.2: with both others, five instead of one, not six
    @Test
    fun theSeatMakesFiveWithTheOtherTwo() = scenario {
        alice.battlefield(seat, rod, circlet, "Plains")
        alice.activates(seat)
        playOut()
        assertEquals(5, soldiers())
    }

    // CR 109.5, 201.2: two of one name aren't both names, nor does an opponent's count
    @Test
    fun theSeatMakesOneWithoutBothOfThem() = scenario {
        alice.battlefield(seat, circlet, circlet, "Plains")
        bob.battlefield(rod)
        alice.activates(seat)
        playOut()
        assertEquals(1, soldiers())
    }

    // CR 608.2c: read as the ability resolves
    @Test
    fun theSeatMakesOneWhenOneOfThemIsGoneInResponse() = scenario {
        alice.battlefield(seat, rod, circlet, "Plains")
        bob.hand(spite)
        alice.activates(seat)
        bob.castsWithoutCosts(spite, target = rod)
        playOut()
        assertEquals(1, soldiers())
    }

    // CR 608.2c, 120.3: 1 damage alone, 3 with both others
    @Test
    fun theRodDealsThreeWithTheOtherTwo() = scenario(players = 3) {
        alice.battlefield(rod, seat, circlet)
        carol.battlefield(rod)
        alice.activates(rod, target = "bob")
        playOut()
        expect { bob.life shouldBe 17 }
        alice.passes()
        bob.passes()
        carol.activates(rod, target = "bob")
        playOut()
        expect { bob.life shouldBe 16 }
    }

    // ---- Sunder the Pale (Combust)

    // CR 615.12: prevented by nothing; CR 101.2: the counterspell resolves and doesn't counter it
    @Test
    fun theSunderIsNeitherPreventedNorCountered() = scenario {
        alice.hand(sunder)
        bob.battlefield(mammoth)
        bob.hand(blessing, stop)
        bob.castsWithoutCosts(blessing, target = mammoth)
        playOut()
        alice.castsWithoutCosts(sunder, target = mammoth)
        bob.castsWithoutCosts(stop, target = sunder)
        playOut()
        expect {
            bob.graveyard has mammoth
            bob.graveyard has stop
            alice.graveyard has sunder
        }
    }

    // CR 615.1a: the same Blessing stops damage that can be prevented
    @Test
    fun theBlessingStopsOtherDamage() = scenario {
        alice.hand(lance, lance)
        bob.battlefield(mammoth)
        bob.hand(blessing)
        bob.castsWithoutCosts(blessing, target = mammoth)
        playOut()
        alice.castsWithoutCosts(lance, target = mammoth)
        alice.castsWithoutCosts(lance, target = mammoth)
        playOut()
        expect { mammoth.zone shouldBe Zone.Battlefield }
    }
}
