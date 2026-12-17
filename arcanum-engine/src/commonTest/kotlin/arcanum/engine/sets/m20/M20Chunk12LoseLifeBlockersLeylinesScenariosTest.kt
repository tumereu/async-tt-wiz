package arcanum.engine.sets.m20

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.setup.StartOptions
import arcanum.engine.setup.cards
import arcanum.engine.setup.inOrder
import arcanum.engine.setup.keep
import arcanum.engine.setup.startGame
import arcanum.engine.setup.table
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** M20 chunk 12, played: each opponent's life loss, the one-blocker limit, the opening-hand Leylines and their effects, the top-of-library cards, and the groups' power/toughness bonuses. The cards are invented, with the real cards' oracle text. */
class M20Chunk12LoseLifeBlockersLeylinesScenariosTest {
    private val knight = Cards.invent("Gravewalk Knight M20c12", "{W}{B}", "Creature — Zombie Knight",
        "Whenever another creature you control enters, each opponent loses 1 life.", "2/2")
    private val opportunist = Cards.invent("Blood Opportunist M20c12", "{1}{B}", "Creature — Vampire",
        "{6}{B}: Each opponent loses 2 life and you gain 2 life.", "2/1")
    private val boar = Cards.invent("Bristling Hog M20c12", "{3}{G}", "Creature — Boar",
        "This creature can't be blocked by more than one creature.", "4/3")
    private val abundance = Cards.invent("Line of Plenty M20c12", "{2}{G}{G}", "Enchantment", """
        If this card is in your opening hand, you may begin the game with it on the battlefield.
        Whenever you tap a creature for mana, add an additional {G}.
        {6}{G}{G}: Put a +1/+1 counter on each creature you control.
    """.trimIndent())
    private val anticipation = Cards.invent("Line of Foresight M20c12", "{2}{U}{U}", "Enchantment", """
        If this card is in your opening hand, you may begin the game with it on the battlefield.
        You may cast spells as though they had flash.
    """.trimIndent())
    private val sanctity = Cards.invent("Line of Refuge M20c12", "{2}{W}{W}", "Enchantment", """
        If this card is in your opening hand, you may begin the game with it on the battlefield.
        You have hexproof. (You can't be the target of spells or abilities your opponents control.)
    """.trimIndent())
    private val void = Cards.invent("Line of Emptiness M20c12", "{2}{B}{B}", "Enchantment", """
        If this card is in your opening hand, you may begin the game with it on the battlefield.
        If a card would be put into an opponent's graveyard from anywhere, exile it instead.
    """.trimIndent())
    private val forge = Cards.invent("Seer's Forge M20c12", "{4}", "Artifact", """
        You may look at the top card of your library any time.
        You may cast artifact spells and colorless spells from the top of your library.
        {T}, Pay 1 life: Exile the top card of your library.
    """.trimIndent())
    private val reclaimer = Cards.invent("Elvish Gleaner M20c12", "{G}", "Creature — Elf Warrior", """
        This creature gets +2/+2 as long as there are three or more land cards in your graveyard.
        {2}, {T}, Sacrifice a land: Search your library for a land card, put it onto the battlefield tapped, then shuffle.
    """.trimIndent(), "1/2")
    private val eagle = Cards.invent("Empyrean Gull M20c12", "{1}{W}{U}", "Creature — Bird Spirit", """
        Flying
        Other creatures you control with flying get +1/+1.
    """.trimIndent(), "2/3")
    private val ambusher = Cards.invent("Moonpack Ambusher M20c12", "{2}{G}{G}", "Creature — Wolf", """
        Flash
        Other Wolves and Werewolves you control get +1/+1.
        At the beginning of your end step, if you didn't cast a spell this turn, create a 2/2 green Wolf creature token.
    """.trimIndent(), "4/4")
    private val bloodlord = Cards.invent("Thirsting Bloodthane M20c12", "{2}{B}{B}", "Creature — Vampire",
        "Other Vampires you control get +1/+1.", "3/3")

    private val bear = Cards.invent("Hollow Bear M20c12", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Dull Ogre M20c12", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val sprite = Cards.invent("Mist Sprite M20c12", "{U}", "Creature — Faerie", "Flying", "1/1")
    private val oppSprite = Cards.invent("Dusk Sprite M20c12", "{U}", "Creature — Faerie", "Flying", "1/1")
    private val wolf = Cards.invent("Grey Wolf M20c12", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val werewolf = Cards.invent("Night Prowler M20c12", "{1}{G}", "Creature — Werewolf", "", "2/2")
    private val vampire = Cards.invent("Pale Fang M20c12", "{1}{B}", "Creature — Vampire", "", "2/1")
    private val elfMana = Cards.invent("Leaf Scout M20c12", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")
    private val bolt = Cards.invent("Sear M20c12", "{R}", "Instant", "Destroy target creature.")
    private val drain = Cards.invent("Hex of Dread M20c12", "{B}", "Instant", "Target player loses 2 life.")
    private val trinket = Cards.invent("Bronze Trinket M20c12", "{1}", "Artifact", "")
    private val greenOgre = Cards.invent("Moss Giant M20c12", "{2}{G}", "Creature — Giant", "", "3/3")
    private val flashCreature = Cards.invent("Plain Guard M20c12", "{W}", "Creature — Human", "", "1/1")

    // CR 603.2, 119.3, 102.2: another creature entering drains each opponent (3 players); the knight itself entering does not
    @Test
    fun eachOpponentLosesLifeWhenAnotherCreatureEnters() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Plains", "Forest", "Forest", knight)
        alice.hand(bear)
        alice.casts(bear)
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 20
        }
    }

    // CR 603.2: entering itself is not "another"; an opponent's creature entering does not trigger it
    @Test
    fun knightEnteringItselfDoesNotDrain() = scenario(players = 3) {
        alice.battlefield("Swamp", "Plains")
        alice.hand(knight)
        alice.casts(knight)
        resolveAll()
        expect { bob.life shouldBe 20; carol.life shouldBe 20 }
    }

    // CR 602.2, 119.3, 119.1, 102.2: each opponent loses 2 and you gain 2
    @Test
    fun opportunistDrainsEachOpponent() = scenario(players = 3) {
        alice.battlefield(opportunist, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.activates(opportunist, ability = 0)
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 22
        }
    }

    // CR 509.1b, 509.1c: one blocker at most; two blockers on the boar are refused, one is allowed
    @Test
    fun boarCannotBeBlockedByTwoCreatures() = scenario {
        alice.battlefield(boar)
        bob.battlefield(bear, ogre)
        turn(step = TurnStep.DeclareAttackers)
        alice.attacks(boar)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(bear to boar, ogre to boar) }
        bob.blocks(ogre to boar)
        expect { ogre.zone shouldBe Zone.Battlefield }
    }

    // CR 103.6a: the Leyline begins the game on the battlefield when it is in the opening hand
    @Test
    fun leylineBeginsTheGameOnTheBattlefield() = scenario(start = table(cards(listOf(sanctity), "Plains", "Elvish Seer"), cards(emptyList(), "Mountain", "Elvish Seer"))) {
        random(inOrder, inOrder)
        startGame(StartOptions(startingPlayer = alice.id))
        keep(alice)
        keep(bob)
        val offer = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, offer.player)
        answer(Answer.Objects(offer.options))
        expect { card(sanctity).zone shouldBe Zone.Battlefield }
    }

    // CR 702.16b-ish hexproof (702.11b): the opponent cannot target you, you can target yourself
    @Test
    fun sanctityGivesYouHexproof() = scenario {
        alice.battlefield(sanctity)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(drain)
        assertFails { bob.casts(drain, target = "alice") }
    }

    // CR 614.1a: a card that would go to an opponent's graveyard is exiled; your own goes to your graveyard
    @Test
    fun voidExilesOpponentsCardsOnly() = scenario {
        alice.battlefield("Mountain", "Mountain", void, bear)
        alice.hand(bolt)
        bob.battlefield(ogre)
        alice.casts(bolt, target = ogre)
        resolveAll()
        expect {
            bob.exile has ogre
            alice.graveyard has bolt
        }
    }

    // CR 106.12 (tapping for mana), 605.1a, 603.2: a creature tapped for mana adds an additional {G}
    @Test
    fun abundanceAddsAnExtraGreenForCreaturesTappedForMana() = scenario {
        alice.battlefield(abundance, elfMana)
        alice.activates(elfMana, ability = 0)
        expect { alice.pool.size shouldBe 2 }
    }

    // CR 122.1, 602.2: a +1/+1 counter on each creature you control, not the opponent's
    @Test
    fun abundanceCountersEachOfYourCreatures() = scenario {
        alice.battlefield(abundance, bear, ogre, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        bob.battlefield(greenOgre)
        alice.activates(abundance, ability = 0)
        resolveAll()
        expect {
            bear.power shouldBe 3
            ogre.power shouldBe 4
            greenOgre.power shouldBe 3
        }
    }

    // CR 601.3b (as though it had flash): a creature cast on the opponent's turn
    @Test
    fun anticipationLetsYouCastCreaturesAtInstantSpeed() = scenario {
        alice.battlefield(anticipation, "Plains")
        alice.hand(flashCreature)
        turn(active = bob)
        bob.passes()
        alice.casts(flashCreature)
        resolveAll()
        expect { flashCreature.zone shouldBe Zone.Battlefield }
    }

    // CR 601.3e (cast from the top of the library), 601.2: an artifact spell can be cast from the top, a creature cannot
    @Test
    fun forgeCastsArtifactsFromTheTopOfTheLibrary() = scenario {
        alice.battlefield(forge, "Swamp")
        alice.library(trinket, bear)
        alice.casts(trinket)
        resolveAll()
        expect { trinket.zone shouldBe Zone.Battlefield }
    }

    @Test
    fun forgeDoesNotCastCreaturesFromTheTop() = scenario {
        alice.battlefield(forge, "Forest", "Forest")
        alice.library(bear, trinket)
        assertFails { alice.casts(bear) }
    }

    // CR 119.4, 701.13 (exile), 602.2: pay 1 life, tap: the top card is exiled
    @Test
    fun forgeExilesTheTopCardForOneLife() = scenario {
        alice.battlefield(forge)
        alice.library(bear, trinket)
        alice.activates(forge, ability = 0)
        resolveAll()
        expect {
            alice.life shouldBe 19
            bear.zone shouldBe Zone.Exile
        }
    }

    // CR 613.4c, 611.3a: +2/+2 with three or more land cards in the graveyard, not with two
    @Test
    fun gleanerGetsBonusWithThreeLandsInTheGraveyard() = scenario {
        alice.battlefield(reclaimer)
        alice.graveyard("Forest", "Forest")
        expect { reclaimer.power shouldBe 1 }
        alice.graveyard("Forest")
        expect {
            reclaimer.power shouldBe 3
            reclaimer.toughness shouldBe 4
        }
    }

    // CR 613.4c, 702.9a: other creatures with flying you control, not itself, non-fliers or the opponent's
    @Test
    fun eagleBoostsOtherFliersYouControl() = scenario {
        alice.battlefield(eagle, sprite, bear)
        bob.battlefield(oppSprite)
        expect {
            eagle.power shouldBe 2
            sprite.power shouldBe 2
            sprite.toughness shouldBe 2
            bear.power shouldBe 2
            oppSprite.power shouldBe 1
        }
    }

    // CR 613.4c: other Wolves and Werewolves you control, not itself or other types
    @Test
    fun ambusherBoostsOtherWolvesAndWerewolves() = scenario {
        alice.battlefield(ambusher, wolf, werewolf, bear)
        bob.battlefield(Cards.invent("Hunting Wolf M20c12", "{1}{G}", "Creature — Wolf", "", "2/2"))
        expect {
            ambusher.power shouldBe 4
            wolf.power shouldBe 3
            werewolf.power shouldBe 3
            bear.power shouldBe 2
        }
    }

    // CR 603.2, 505.1 (end step), 701.7: no spell cast this turn: a 2/2 Wolf token
    @Test
    fun ambusherMakesAWolfTokenWhenNoSpellWasCast() = scenario {
        alice.battlefield(ambusher)
        advanceTo(TurnStep.End)
        resolveAll()
        expect { state.battlefield.count { nameOf(state.obj(it)!!)?.contains("Wolf") == true } shouldBe 1 }
    }

    // CR 613.4c: other Vampires you control get +1/+1
    @Test
    fun bloodlordBoostsOtherVampires() = scenario {
        alice.battlefield(bloodlord, vampire, bear)
        expect {
            bloodlord.power shouldBe 3
            vampire.power shouldBe 3
            vampire.toughness shouldBe 2
            bear.power shouldBe 2
        }
    }
}
