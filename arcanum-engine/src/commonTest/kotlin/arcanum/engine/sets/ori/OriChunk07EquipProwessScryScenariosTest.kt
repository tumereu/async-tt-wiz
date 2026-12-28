package arcanum.engine.sets.ori

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.permitted
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Magic Origins chunk 07: Equipment, regeneration (CR 701.19), playing an exiled card, and scry (CR 701.22) among other instructions, played. */
class OriChunk07EquipProwessScryScenariosTest {
    private val harness = Cards.invent("Pit Brawler's Harness", "{3}", "Artifact — Equipment", "Equipped creature gets +2/+2 and has trample.\nEquip {4}")
    private val helm = Cards.invent("Helm of the Votaries", "{1}", "Artifact — Equipment",
        "Equipped creature gets +1/+1 for each enchantment you control.\nEquip {1}")
    private val sword = Cards.invent("Sword of the Wayfinder", "{2}", "Legendary Artifact — Equipment",
        "Equipped creature gets +1/+1.\nWhenever equipped creature attacks, you may search your library for a basic land card, " +
            "put it onto the battlefield tapped, then shuffle.\nEquip {2}")
    private val dirk = Cards.invent("Balanced Dirk", "{2}", "Artifact — Equipment",
        "Equipped creature gets +2/+0.\nWhenever equipped creature attacks, you may sacrifice this Equipment. " +
            "If you do, this Equipment deals 2 damage to any target.\nEquip {2}")
    private val dabbling = Cards.invent("Murky Dabbling", "{2}{B}", "Instant",
        "Regenerate target creature. Draw a card.\nSpell mastery — If there are two or more instant and/or sorcery cards in your graveyard, " +
            "also regenerate each other creature you control.")
    private val troll = Cards.invent("Sewer Troll", "{1}{G}", "Creature — Troll", "Renown 1\n{2}{G}: Regenerate this creature.", "2/2")
    private val abbot = Cards.invent("Abbot of Ember Hold", "{1}{R}", "Creature — Human Monk",
        "Prowess\nWhen this creature enters, exile the top card of your library. Until end of turn, you may play that card.", "2/1")
    private val tether = Cards.invent("Tether to the Aether", "{2}{U}", "Sorcery", "Put target creature on top of its owner's library. Scry 1.")
    private val rebuff = Cards.invent("Considered Rebuff", "{2}{U}", "Instant",
        "Counter target spell unless its controller pays {3}.\nSpell mastery — If there are two or more instant and/or sorcery cards in your graveyard, scry 2.")
    private val sanctum = Cards.invent("Mindsage's Sanctum", "{3}{U}", "Enchantment",
        "Instant and sorcery spells you cast cost {1} less to cast.\nWhenever you cast an instant or sorcery spell, scry 1.")
    private val javelin = Cards.invent("Stormcast Javelin", "{3}{R}", "Sorcery", "Stormcast Javelin deals 3 damage to any target. Scry 1.")
    private val empath = Cards.invent("Leafway Empath", "{3}{G}", "Creature — Elf Shaman",
        "When this creature enters, scry 2, then reveal the top card of your library. If it's a creature card, put it into your hand.", "2/2")
    private val bones = Cards.invent("Consult the Bones", "{2}{B}", "Sorcery", "Scry 2, then draw two cards. You lose 2 life.")
    private val echoes = Cards.invent("Echoes of the Fallen", "{1}{B}", "Enchantment",
        "Whenever a creature dies, scry 1.\n{4}{B}: Each opponent loses 2 life and you gain 2 life. " +
            "Activate only if there are four or more creature cards in your graveyard.")

    private val boar = Cards.invent("Bramble Boar O5", "{1}{G}", "Creature — Boar", "", "2/2")
    private val giant = Cards.invent("Hill Giant O5", "{3}{R}", "Creature — Giant", "", "3/3")
    private val elf = Cards.invent("Glade Elf O5", "{G}", "Creature — Elf", "", "1/1")
    private val imp = Cards.invent("Attic Imp O5", "{B}", "Creature — Imp", "", "1/1")
    private val banner = Cards.invent("Plain Banner O5", "{W}", "Enchantment", "You have no maximum hand size.")
    private val smite = Cards.invent("Swift Smite O5", "{B}", "Instant", "Destroy target creature.")
    private val recede = Cards.invent("Recede O5", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val spark = Cards.invent("Spent Spark", "{R}", "Instant", "You gain 1 life.")
    private val verse = Cards.invent("Faded Verse", "{1}{U}", "Sorcery", "You gain 2 life.")

    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun Scenario.canActivate(name: String) = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(name) }
    private fun Scenario.smites(name: String) {
        alice.casts(smite, target = name)
        resolveAll()
    }

    // CR 702.19b: the equipped 3/3 deals 5, three of it past a 2/2 blocker, and survives
    @Test
    fun harnessTramplesOver() = scenario {
        alice.battlefield(harness, giant, *lands("Mountain", 4))
        bob.battlefield(boar)
        alice.activates(harness, target = giant)
        resolveAll()
        expect {
            giant.power shouldBe 5
            giant.toughness shouldBe 5
            giant hasKeyword Keyword.Trample
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(boar to giant)
        while (pending == null && state.turn.step != TurnStep.CombatDamage) passPriority()
        if (pending is Decision.Divide) divideAsSuggested()
        expect {
            bob.life shouldBe 17
            bob.graveyard has boar
            giant.zone shouldBe Zone.Battlefield
        }
    }

    // CR 109.5, 611.3a: only its controller's enchantments, counted anew as they come
    @Test
    fun helmCountsYourEnchantments() = scenario(players = 3) {
        alice.battlefield(helm, boar, "Plains")
        attach(helm, boar)
        alice.hand(banner)
        bob.battlefield(sanctum)
        carol.battlefield(echoes)
        expect { boar.power shouldBe 2 }
        alice.casts(banner)
        resolveAll()
        expect {
            boar.power shouldBe 3
            boar.toughness shouldBe 3
        }
    }

    // CR 109.5, 603.3a, 301.5d: "you" is the Equipment's controller, also while another player's creature wears it; only a basic land card fits
    @Test
    fun swordFindsALandForItsController() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(sword)
        alice.library(elf, "Forest", imp)
        bob.battlefield(boar)
        attach(sword, boar)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(boar, defender = "carol")
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        may(true)
        assertFails { alice.chooses(elf) }
        alice.chooses("Forest")
        resolveAll()
        expect {
            boar.power shouldBe 3
            "Forest".zone shouldBe Zone.Battlefield
            "Forest".controller shouldBe alice.id
            "Forest".tapped shouldBe true
        }
    }

    // CR 603.3d, 608.2h: the target is chosen before the choice to sacrifice; the Equipment in the graveyard still deals the damage
    @Test
    fun dirkIsThrownAtATargetChosenBefore() {
        for (thrown in listOf(true, false)) scenario {
            alice.battlefield(dirk, boar)
            attach(dirk, boar)
            bob.battlefield(elf)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(boar)
            expect { dirk.zone shouldBe Zone.Battlefield }
            decision<Decision.Targets>()
            targets("bob")
            resolveAll()
            expect { dirk.zone shouldBe Zone.Battlefield }
            may(thrown)
            resolveAll()
            expect {
                dirk.zone shouldBe if (thrown) Zone.Graveyard else Zone.Battlefield
                bob.life shouldBe if (thrown) 18 else 20
                boar.power shouldBe if (thrown) 2 else 4
            }
        }
    }

    // CR 608.2c, 701.19a: with mastery each other creature you control gets a shield; the target gets just the one of the paragraph before
    @Test
    fun dabblingGivesTheTargetOneShield() = scenario(players = 3) {
        alice.battlefield(boar, giant, *lands("Swamp", 6))
        alice.graveyard(spark, verse)
        alice.library("Forest", "Island")
        alice.hand(dabbling, smite, smite, smite)
        alice.casts(dabbling, target = boar)
        resolveAll()
        expect { alice.hand has "Forest" }
        smites(boar)
        expect {
            boar.zone shouldBe Zone.Battlefield
            boar.tapped shouldBe true
        }
        smites(giant)
        expect {
            giant.zone shouldBe Zone.Battlefield
            giant.tapped shouldBe true
        }
        smites(boar)
        expect { alice.graveyard has boar }
    }

    // CR 608.2c: another player's creature as the target: all of yours are "other"; its controller's others aren't yours
    @Test
    fun dabblingOnAnotherPlayersCreatureShieldsAllOfYours() {
        for (mastered in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(boar, *lands("Swamp", 6))
            if (mastered) alice.graveyard(spark, verse) else alice.graveyard(spark)
            alice.library("Forest", "Island")
            alice.hand(dabbling, smite, smite, smite)
            bob.battlefield(giant, elf)
            alice.casts(dabbling, target = giant)
            resolveAll()
            smites(giant)
            smites(elf)
            smites(boar)
            expect {
                giant.zone shouldBe Zone.Battlefield
                elf.zone shouldBe Zone.Graveyard
                boar.zone shouldBe if (mastered) Zone.Battlefield else Zone.Graveyard
            }
        }
    }

    // CR 701.19a, 702.112b: regenerated, it is the same permanent: still renowned, with its counter
    @Test
    fun trollStaysRenownedWhenItRegenerates() = scenario {
        alice.battlefield(troll, "Swamp", *lands("Forest", 3))
        alice.hand(smite)
        hits(troll)
        expect { troll.power shouldBe 3 }
        alice.activates(troll)
        resolveAll()
        smites(troll)
        expect {
            troll.zone shouldBe Zone.Battlefield
            troll.tapped shouldBe true
            troll.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    // CR 305.1, 611.2a: a land exiled this way may be played, this turn only
    @Test
    fun abbotsLandMayBePlayedThisTurn() {
        for (now in listOf(true, false)) scenario {
            alice.battlefield("Mountain", "Mountain")
            alice.hand(abbot)
            alice.library("Island", "Swamp", "Swamp", "Swamp")
            bob.library("Swamp", "Swamp", "Swamp")
            alice.casts(abbot)
            resolveAll()
            expect { "Island".zone shouldBe Zone.Exile }
            if (now) {
                alice.plays("Island")
                expect { "Island".zone shouldBe Zone.Battlefield }
            } else {
                advanceTo(TurnStep.PrecombatMain, turn = 3)
                assertFails { alice.plays("Island") }
            }
        }
    }

    // CR 601.3, 702.108a: a spell cast from exile costs its mana and triggers prowess
    @Test
    fun abbotGrowsWithTheExiledSpell() = scenario {
        alice.battlefield(*lands("Mountain", 3))
        alice.hand(abbot)
        alice.library(spark, "Swamp")
        alice.casts(abbot)
        resolveAll()
        alice.casts(spark, way = permitted(spark))
        resolveAll()
        expect {
            abbot.power shouldBe 3
            abbot.toughness shouldBe 2
            alice.life shouldBe 21
            alice.graveyard has spark
            card("Mountain", 2).tapped shouldBe true
        }
    }

    // CR 608.2c, 701.22a: your own creature is the card the scry then looks at
    @Test
    fun tetherThenScryMayBuryYourOwnCreature() = scenario {
        alice.battlefield(boar, *lands("Island", 3))
        alice.hand(tether)
        alice.library("Forest", "Swamp")
        alice.casts(tether, target = boar)
        resolveAll()
        alice.chooses(boar)
        expect { alice.library.names shouldBe listOf("Forest", "Swamp", boar) }
    }

    // CR 400.3, 701.22a: another player's creature goes to its owner's library, and you scry your own
    @Test
    fun tetherOnAnotherPlayersCreatureScriesYourLibrary() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 3))
        alice.hand(tether)
        alice.library("Forest", "Swamp")
        bob.battlefield(boar)
        bob.library("Plains")
        alice.casts(tether, target = boar)
        resolveAll()
        alice.chooses("Forest")
        expect {
            bob.library.names shouldBe listOf(boar, "Plains")
            alice.library.names shouldBe listOf("Swamp", "Forest")
        }
    }

    // CR 118.12a, 608.2n: the scry happens whether or not {3} is paid; the resolving Rebuff isn't in the graveyard yet
    @Test
    fun rebuffScriesWithMasteryPaidOrNot() {
        for (mastered in listOf(true, false)) for (paid in listOf(true, false)) scenario {
            turn(number = 2, active = bob)
            bob.battlefield(*lands("Mountain", 4))
            bob.hand(spark)
            alice.battlefield(*lands("Island", 3))
            alice.hand(rebuff)
            if (mastered) alice.graveyard(verse, smite) else alice.graveyard(verse)
            alice.library("Forest", "Swamp", "Plains")
            bob.casts(spark)
            bob.passes()
            alice.casts(rebuff, target = spark)
            resolveAll()
            assertEquals(bob.id, decision<Decision.May>().player)
            may(paid)
            (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
            if (mastered) alice.chooses("Forest")
            resolveAll()
            expect {
                bob.life shouldBe if (paid) 21 else 20
                alice.library.names shouldBe if (mastered) listOf("Swamp", "Plains", "Forest") else listOf("Forest", "Swamp", "Plains")
            }
        }
    }

    // CR 601.2f, 603.3b: one Island pays for a {1}{U} sorcery, and the scry resolves before it
    @Test
    fun sanctumScriesBeforeTheCheaperSpell() = scenario {
        alice.battlefield(sanctum, "Island")
        alice.hand(verse)
        alice.library("Forest", "Swamp")
        alice.casts(verse)
        expect { stack.size shouldBe 2 }
        resolveAll()
        alice.chooses("Forest")
        expect {
            alice.library.names shouldBe listOf("Swamp", "Forest")
            alice.life shouldBe 20
        }
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 608.2b: with its only target gone the Javelin doesn't resolve, so nobody scries
    @Test
    fun javelinScriesOnlyIfItResolves() {
        for (saved in listOf(true, false)) scenario {
            alice.battlefield(*lands("Mountain", 4))
            alice.hand(javelin)
            alice.library("Forest", "Swamp")
            bob.battlefield(giant, "Island")
            bob.hand(recede)
            alice.casts(javelin, target = giant)
            if (saved) {
                alice.passes()
                bob.casts(recede, target = giant)
            }
            resolveAll()
            assertEquals(!saved, pending is Decision.ChooseObjects)
            if (!saved) alice.chooses("Forest")
            expect {
                giant.zone shouldBe if (saved) Zone.Hand else Zone.Graveyard
                alice.graveyard has javelin
                alice.library.names shouldBe if (saved) listOf("Forest", "Swamp") else listOf("Swamp", "Forest")
            }
        }
    }

    // CR 701.22a, 701.20a: what the scry left on top is revealed: a creature card goes to the hand, another card stays
    @Test
    fun empathRevealsWhatTheScryLeftOnTop() {
        for (creatureOnTop in listOf(true, false)) scenario {
            alice.battlefield(*lands("Mountain", 3), "Forest")
            alice.hand(empath)
            alice.library("Island", boar, "Swamp")
            alice.casts(empath)
            resolveAll()
            alice.chooses(if (creatureOnTop) "Island" else boar)
            resolveAll()
            expect {
                alice.hand.names shouldBe if (creatureOnTop) listOf(boar) else emptyList()
                alice.library.names shouldBe if (creatureOnTop) listOf("Swamp", "Island") else listOf("Island", "Swamp", boar)
            }
        }
    }

    // CR 608.2c: scry first, then draw what it left on top
    @Test
    fun bonesDrawsAfterTheScry() = scenario {
        alice.battlefield(*lands("Swamp", 3))
        alice.hand(bones)
        alice.library("Forest", "Island", "Plains", "Mountain")
        alice.casts(bones)
        resolveAll()
        alice.chooses("Forest")
        expect {
            alice.hand.names.toSet() shouldBe setOf("Island", "Plains")
            alice.library.names shouldBe listOf("Mountain", "Forest")
            alice.life shouldBe 18
        }
    }

    // CR 602.5b, 119.3: any player's creature dying scries; the fourth creature card in your own graveyard allows the drain
    @Test
    fun echoesDrainWithFourCreatureCards() = scenario(players = 3) {
        alice.battlefield(echoes, giant, *lands("Swamp", 7))
        alice.graveyard(elf, imp, troll)
        alice.hand(smite, smite)
        alice.library("Forest", "Island")
        bob.battlefield(boar)
        smites(boar)
        alice.chooses("Forest")
        expect { alice.library.names shouldBe listOf("Island", "Forest") }
        assertFalse(canActivate(echoes), "Bob's graveyard doesn't count")
        smites(giant)
        alice.chooses()
        assertTrue(canActivate(echoes))
        alice.activates(echoes)
        resolveAll()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }
}
