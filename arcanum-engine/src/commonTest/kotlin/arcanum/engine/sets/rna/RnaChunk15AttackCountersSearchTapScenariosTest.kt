package arcanum.engine.sets.rna

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertFails

/** RNA chunk 15, played: a reflexive damage after an upkeep sacrifice of the creature itself (3 players), a search for a Gate card,
 * a search for a creature of exactly 1 plus the sacrificed creature's mana value, dying triggers of your permanents doubled (also as the
 * doubler dies with them; an opponent's not), Deploy's life counted with its new Thopters, and an untap of another creature you control.
 * Rubblebelt-style must-attack, Stony Strength-style counter and untap and Syndicate-style tap and ping are mechanically tested elsewhere;
 * every card's parser test is in RnaChunk15AttackCountersSearchTapTest. */
class RnaChunk15AttackCountersSearchTapScenariosTest {
    private val artist = Cards.invent("Ashbrand Artisan", "{B}{R}", "Creature — Human Shaman", """
        Haste
        At the beginning of your upkeep, you may sacrifice a creature. When you do, this creature deals 2 damage to target opponent or planeswalker.
    """.trimIndent(), "2/2")
    private val gates = Cards.invent("Gatefinder's Path", "{G}", "Sorcery",
        "Search your library for a basic land card or Gate card, reveal it, put it into your hand, then shuffle.")
    private val gate = Cards.invent("Rna15 Thornwatch Gate", null, "Land — Gate", "{T}: Add {G}.")
    private val vista = Cards.invent("Rna15 Thornwatch Vista", null, "Land", "{T}: Add {G}.")
    private val speaker = Cards.invent("Speaker Ilvessa, Ooze Sage", "{2}{G}{U}", "Legendary Creature — Elf Ooze Wizard",
        "{T}, Sacrifice another creature: Search your library for a creature card with mana value equal to 1 plus the sacrificed creature's mana value, put that card onto the battlefield, then shuffle. Activate only as a sorcery.",
        "2/4")
    private val velka = Cards.invent("Velka Marrow, Advisor", "{2}{W}{B}", "Legendary Creature — Human Advisor", """
        If a creature dying causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.
        Creature tokens you control have vigilance and lifelink.
    """.trimIndent(), "2/4")
    private val mourner = Cards.invent("Rna15 Ashen Mourner", "{1}{B}", "Creature — Zombie", "When this creature dies, you gain 1 life.", "1/1")
    private val wrath = Cards.invent("Rna15 Ashen Reckoning", "{W}", "Sorcery", "Destroy all creatures.")
    private val unseat = Cards.inventFaces("Split",
        face("Unseat", "{1}{W/U}", "Instant", "Tap target creature.\nDraw a card.", null, null, null),
        face("Unfurl", "{2}{W}{U}", "Instant",
            "Create two 1/1 colorless Thopter artifact creature tokens with flying, then you gain 1 life for each creature you control.", null, null, null))
    private val sentry = Cards.invent("Ward District Sentry", "{2}{W}", "Creature — Human Soldier", """
        Vigilance
        Whenever this creature attacks, untap another target creature you control.
    """.trimIndent(), "2/3")

    // CR 603.12: the reflexive trigger is made only once the creature is sacrificed; the artist may sacrifice itself and still deals
    // the damage, as it last existed (CR 608.2h, 113.7a); its target is chosen then, here the second opponent (3 players)
    @Test
    fun artistSacrificesItselfAndStillDealsTheDamage() = scenario(players = 3) {
        turn(number = 1, active = alice, step = TurnStep.Untap)
        alice.battlefield(artist)
        advanceTo(TurnStep.Upkeep)
        resolveAll()
        if (pending is Decision.May) alice.answers(Answer.YesNo(true))
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses(artist)
        resolveAll()
        alice.answers(Answer.Targets(listOf(target("carol"))))
        resolveAll()
        expect {
            artist.zone shouldBe Zone.Graveyard
            carol.life shouldBe 18
            bob.life shouldBe 20
        }
    }

    // CR 603.12: declined, no reflexive trigger and no damage
    @Test
    fun artistDeclinedDealsNothing() = scenario(players = 3) {
        turn(number = 1, active = alice, step = TurnStep.Untap)
        alice.battlefield(artist, Plain.bear)
        advanceTo(TurnStep.Upkeep)
        resolveAll()
        alice.answers(Answer.YesNo(false))
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 205.3i: Gate is a land type, so a nonbasic Gate card is found; a nonbasic land of another type isn't (CR 701.23a)
    @Test
    fun openTheGatesFindsAGateButNotAnotherNonbasicLand() = scenario {
        alice.battlefield("Forest")
        alice.hand(gates)
        alice.library(vista, gate, Plain.bear)
        alice.casts(gates)
        resolveAll()
        assertFails { alice.chooses(vista) }
        alice.chooses(gate)
        resolveAll()
        expect {
            alice.hand has gate
            vista.zone shouldBe Zone.Library
        }
    }

    // CR 608.2h: the sacrificed creature's mana value (2) as it last existed; only a creature card of mana value exactly 3 is found
    @Test
    fun speakerFindsACreatureOfOneMoreManaValue() = scenario {
        alice.battlefield(speaker, Plain.bear)
        alice.library(Plain.elf, Plain.ogre, Plain.giant)
        alice.activates(speaker, choosing = listOf(Plain.bear))
        resolveAll()
        assertFails { alice.chooses(Plain.giant) }
        alice.chooses(Plain.ogre)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Battlefield
            Plain.giant.zone shouldBe Zone.Library
        }
    }

    // CR 603.2d: a creature's own dies trigger of a permanent you control triggers an additional time; CR 603.10a: dying together
    // with the doubler, it still applies (looked back); an opponent's permanent's trigger isn't doubled (3 players)
    @Test
    fun velkaDoublesYourDyingTriggersEvenAsItDiesWithThem() = scenario(players = 3) {
        alice.battlefield(velka, mourner, "Plains")
        bob.battlefield(mourner)
        alice.hand(wrath)
        alice.casts(wrath)
        resolveAll()
        expect {
            velka.zone shouldBe Zone.Graveyard
            alice.life shouldBe 22
            bob.life shouldBe 21
            carol.life shouldBe 20
        }
    }

    // CR 709.3: Deploy cast as its half; CR 608.2c: the creatures counted after the Thopters are created (two Thopters and the bear)
    @Test
    fun deployCountsItsOwnThopters() = scenario {
        alice.battlefield(Plain.bear, "Plains", "Plains", "Island", "Island")
        alice.hand(unseat)
        alice.casts(unseat, way = CastWay(face = 1))
        resolveAll()
        expect {
            alice.battlefield.names.count { it == "Thopter Token" } shouldBe 2
            alice.life shouldBe 23
        }
    }

    // CR 115.1d, 701.26b: "another target creature you control": the tapped bear untaps; neither the sentry nor an opponent's
    // creature can be the target
    @Test
    fun sentryUntapsAnotherCreatureYouControl() = scenario {
        turn(number = 1, active = alice, step = TurnStep.PrecombatMain)
        alice.battlefield(sentry)
        alice.battlefield(Plain.bear, tapped = true)
        bob.battlefield(Plain.ogre, tapped = true)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sentry)
        resolveAll()
        assertFails { alice.answers(Answer.Targets(listOf(target(Plain.ogre)))) }
        assertFails { alice.answers(Answer.Targets(listOf(target(sentry)))) }
        if (pending is Decision.Targets) alice.answers(Answer.Targets(listOf(target(Plain.bear))))
        resolveAll()
        expect {
            card(Plain.bear).tapped shouldBe false
            card(Plain.ogre).tapped shouldBe true
            card(sentry).tapped shouldBe false
        }
    }
}
