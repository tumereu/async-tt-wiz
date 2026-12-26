package arcanum.engine.sets.vcube

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CardTypeRef
import arcanum.api.Choice
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** VCUBE, the fix step: copies of what died, cards put deep into a library, and cards of the list no scenario had played. */
class VcubeFixesScenariosTest {
    private val slay = Cards.invent("Vcube Mended Slay", "{B}", "Instant", "Destroy target creature.")
    private val ox = Cards.invent("Vcube Mended Ox", "{2}{G}", "Creature — Ox", "", "4/4")
    private val bear = Cards.invent("Vcube Mended Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val hero = Cards.invent("Vcube Mended Hero", "{1}{W}", "Legendary Creature — Human", "", "3/3")
    private val rock = Cards.invent("Vcube Mended Rock", "{1}", "Artifact")
    private val wipe = Cards.invent("Vcube Mended Banishing", "{W}", "Instant", "Exile target creature an opponent controls.")
    private val purge = Cards.invent("Vcube Mended Purge", "{G}", "Instant", "Exile target card from a graveyard.")
    private val clone = Cards.invent("Vcube Mended Mimic", "{2}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")

    private fun Scenario.namesIn(zone: Zone, player: ScenarioPlayer) = state.zone(zone, player.id).map { nameOf(state.objOrThrow(it)) }

    // ---- "a copy of it", "a copy of that creature" once it died

    private val shrinkingEcho = Cards.invent("Vcube Dwindling Echo", "{2}{U}", "Enchantment",
        "Whenever another creature you control dies, create a token that's a copy of that creature, except it's 1/1.")
    private val commonEcho = Cards.invent("Vcube Humble Echo", "{2}{U}", "Enchantment",
        "Whenever another creature you control dies, create a token that's a copy of it, except it isn't legendary.")
    private val twinEcho = Cards.invent("Vcube Twofold Echo", "{2}{U}", "Enchantment",
        "Whenever another creature you control dies, create two tokens that are copies of it.")

    // CR 603.10a, 608.2h, 707.2: a creature that died as a copy is copied as it last existed on the battlefield, not as the card in the graveyard (a
    // token that copied the card would be a 0/0 or 1/1 Shapeshifter)
    @Test
    fun aCreatureThatDiedAsACopyIsCopiedAsItWas() {
        for ((echo, copied, sizes) in listOf(Triple(shrinkingEcho, ox, listOf(1)), Triple(commonEcho, hero, listOf(3)), Triple(twinEcho, ox, listOf(4, 4)))) scenario(players = 3) {
            alice.battlefield(copied)
            bob.battlefield(echo)
            bob.hand(clone, slay, wipe)
            turn(number = 2, active = bob)
            bob.castsWithoutCosts(clone)
            playOut(copied)
            // The original gone, a copy of the card itself would find nothing to enter as
            bob.castsWithoutCosts(wipe, target = copied)
            playOut()
            bob.castsWithoutCosts(slay, target = clone)
            playOut()
            val tokens = state.battlefield.filter { state.obj(it)!!.controller == bob.id && it != card(echo) }.map { view()[it]!!.characteristics!! }
            assertEquals(sizes, tokens.map { it.power }, echo)
            assertEquals(sizes.map { copied }, tokens.map { it.name }, echo)
            expect { bob.graveyard has clone }
        }
    }

    // ---- Several cards beneath the top X cards of a library

    private fun model(name: String, instructions: Instructions) = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{X}{W}"), types = listOf(CardType.Sorcery), abilities = listOf(Ability.Spell(instructions))))))

    /** "Put any number of target creatures into their owners' libraries just beneath the top X cards of those libraries." */
    private val sweepAway = model("Vcube Deep Sweep", Instructions(
        targets = listOf(TargetSlot("creatures", TargetKind.Objects(ObjectFilter.Type(CardTypeRef.Literal(CardType.Creature))), Value.Fixed(0), null)),
        steps = listOf(Step.Do(Effect.Move(Objects.Target("creatures"), Destination(Zone.Library, beneathTop = Value.Announced("X")))))))

    /** "Choose two creature cards in your library. Put them just beneath the top X cards of your library." */
    private val sinkDown = model("Vcube Deep Sinking", Instructions(steps = listOf(
        Step.Choose(Choice.Objects(ObjectFilter.And(listOf(ObjectFilter.Type(CardTypeRef.Literal(CardType.Creature)), ObjectFilter.InZone(Zone.Library),
            ObjectFilter.OwnedBy(PlayerFilter.You))), Value.Fixed(2), Value.Fixed(2)), bind = "chosen", chooser = Players.You),
        Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Library, beneathTop = Value.Announced("X")))))))

    // CR 401.4, 401.7: each owner arranges their own, first on top; in a library with X or fewer cards they are its bottom cards, still in that order
    @Test
    fun severalCardsGoBeneathTheTopInTheirOwnersOrder() {
        for ((x, expected) in listOf(
            0 to listOf(bear, ox, "Plains", "Swamp"), 1 to listOf("Plains", bear, ox, "Swamp"),
            2 to listOf("Plains", "Swamp", bear, ox), 3 to listOf("Plains", "Swamp", bear, ox), 5 to listOf("Plains", "Swamp", bear, ox),
        )) scenario(players = 3) {
            bob.battlefield(ox, bear)
            carol.battlefield(hero)
            bob.library("Plains", "Swamp")
            carol.library("Island", "Island", "Island", "Island")
            alice.hand(sweepAway)
            alice.castsWithoutCosts(sweepAway, targets = listOf(ox, hero, bear), x = x)
            allPass()
            assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
            bob.chooses(bear, ox)
            assertEquals(null, pending)
            assertEquals(expected, namesIn(Zone.Library, bob), "X = $x")
            assertEquals(minOf(x, 4), namesIn(Zone.Library, carol).indexOf(hero), "X = $x")
        }
    }

    // CR 401.7: cards already in the library don't count among those they are put beneath
    @Test
    fun cardsOfTheLibraryItselfAreNotCountedAmongTheTopCards() {
        for ((library, x, expected) in listOf(
            Triple(listOf(ox, "Plains", bear, "Swamp"), 1, listOf("Plains", bear, ox, "Swamp")),
            Triple(listOf(ox, "Plains", bear, "Swamp"), 2, listOf("Plains", "Swamp", bear, ox)),
            Triple(listOf(ox, "Plains", bear, "Swamp"), 3, listOf("Plains", "Swamp", bear, ox)),
            Triple(listOf(bear, ox, "Plains", "Swamp", "Island"), 2, listOf("Plains", "Swamp", bear, ox, "Island")),
        )) scenario {
            alice.library(*library.toTypedArray())
            alice.hand(sinkDown)
            alice.castsWithoutCosts(sinkDown, x = x)
            allPass()
            if (decision<Decision.ChooseObjects>().orders.not()) alice.chooses(ox, bear)
            alice.chooses(bear, ox)
            assertEquals(expected, namesIn(Zone.Library, alice), "X = $x of $library")
        }
    }

    // ---- Myr Battlesphere

    private val siegeglobe = Cards.invent("Myr Wrecking Globe", "{7}", "Artifact Creature — Myr Construct", """
        When this creature enters, create four 1/1 colorless Myr artifact creature tokens.
        Whenever this creature attacks, you may tap X untapped Myr you control. If you do, this creature gets +X/+0 until end of turn and deals X damage to the player or planeswalker it's attacking.
    """, "4/7")
    private val drone = Cards.invent("Myr Drone", "{2}", "Artifact Creature — Myr", "", "1/1")
    private val cog = Cards.invent("Myr Cogling", "{2}", "Artifact Creature — Myr", "", "1/1")

    // CR 608.2h, 113.7a: killed before its attack trigger resolves, it still deals the damage to the player it was attacking
    @Test
    fun theKilledGlobeStillDealsItsDamage() = scenario(players = 3) {
        alice.battlefield(siegeglobe, drone, cog)
        bob.hand(slay)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(siegeglobe, defender = "carol")
        bob.castsWithoutCosts(slay, target = siegeglobe)
        resolve()
        assertEquals(Zone.Graveyard, state.objOrThrow(card(siegeglobe)).zone)
        playOut(drone, cog)
        expect { carol.life shouldBe 18; bob.life shouldBe 20; drone.tapped shouldBe true; cog.tapped shouldBe true }
    }

    // ---- Recurring Nightmare

    private val rite = Cards.invent("Rite of the Recurring Dream", "{2}{B}", "Enchantment",
        "Sacrifice a creature, Return this enchantment to its owner's hand: Return target creature card from your graveyard to the battlefield. Activate only as a sorcery.")

    // CR 601.2c, 601.2h, 602.2b: the target is chosen before the creature is sacrificed, so it can't be that one; the
    // enchantment goes to its owner's hand, whoever controls it; CR 113.7a: the ability resolves without it
    @Test
    fun theRiteGoesToItsOwnersHandAndStillReturnsTheCard() = scenario(players = 3) {
        carol.battlefield(rite)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(rite))
        alice.battlefield(bear)
        alice.graveyard(ox, hero, rock)
        carol.graveyard(clone)
        alice.activates(rite)
        assertEquals(setOf(ox, hero), decision<Decision.Targets>().options.map { nameOf(state.objOrThrow((it as arcanum.engine.state.TargetRef.Object).id)) }.toSet())
        answer(arcanum.engine.decision.Answer.Targets(listOf(target(ox))))
        expect {
            carol.hand has rite
            alice.graveyard has bear
            card(ox).zone shouldBe Zone.Graveyard
        }
        assertEquals(1, state.stack.size)
        allPass()
        expect { card(ox).zone shouldBe Zone.Battlefield; card(ox).controller shouldBe alice.id; card(bear).zone shouldBe Zone.Graveyard }
    }

    // CR 602.5d, 307.1: only in your main phase with an empty Stack; CR 601.2c: not with no creature card in the graveyard yet
    @Test
    fun theRiteIsActivatedOnlyAsASorceryWithATarget() {
        fun refused(graveyard: String = ox, given: Scenario.() -> Unit) = scenario {
            alice.battlefield(rite, bear)
            alice.graveyard(graveyard)
            alice.hand(purge)
            bob.graveyard(rock)
            given()
            assertFails { alice.activates(rite, target = graveyard) }
            expect { alice.battlefield has rite; alice.battlefield has bear }
        }
        refused { turn(number = 2, active = bob, priority = alice) }
        refused { turn(number = 3, step = TurnStep.Upkeep) }
        refused { alice.castsWithoutCosts(purge, target = rock) }
        refused(graveyard = rock) {}
    }

    // CR 608.2b: the target gone, nothing returns; the costs stay paid
    @Test
    fun theRiteReturnsNothingOnceItsTargetIsGone() = scenario {
        alice.battlefield(rite, bear)
        alice.graveyard(ox)
        bob.hand(purge)
        alice.activates(rite, target = ox)
        bob.castsWithoutCosts(purge, target = ox)
        playOut()
        expect {
            card(ox).zone shouldBe Zone.Exile
            card(bear).zone shouldBe Zone.Graveyard
            alice.hand has rite
        }
    }

    // ---- Mistmoon Griffin

    private val gryph = Cards.invent("Vcube Fogmoon Gryph", "{3}{W}", "Creature — Griffin",
        "Flying\nWhen this creature dies, exile it, then return the top creature card of your graveyard to the battlefield.", "2/2")
    private val taking = Cards.invent("Vcube Mended Taking", "{U}", "Sorcery", "Gain control of target creature.")

    // CR 608.2c, 404.2: exiled first, so it isn't the top creature card itself; then the topmost creature card below it, past the other cards
    @Test
    fun theGryphIsExiledAndTheNextCreatureReturns() = scenario {
        alice.battlefield(gryph)
        alice.graveyard(bear, ox, rock)
        bob.hand(slay)
        bob.castsWithoutCosts(slay, target = gryph)
        playOut()
        expect {
            card(gryph).zone shouldBe Zone.Exile
            card(ox).zone shouldBe Zone.Battlefield
            card(ox).controller shouldBe alice.id
            card(bear).zone shouldBe Zone.Graveyard
        }
    }

    // CR 603.3a, 109.5: "your" graveyard is that of the player who controlled it as it died; it is exiled from its owner's. With no creature card
    // there, nothing returns
    @Test
    fun aStolenGryphReturnsItsControllersCreature() {
        for (withCreature in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(gryph)
            alice.graveyard(bear)
            carol.graveyard(if (withCreature) ox else rock)
            carol.hand(taking, slay)
            turn(number = 3, active = carol)
            carol.castsWithoutCosts(taking, target = gryph)
            playOut()
            carol.castsWithoutCosts(slay, target = gryph)
            playOut()
            expect {
                card(gryph).zone shouldBe Zone.Exile
                card(bear).zone shouldBe Zone.Graveyard
            }
            if (withCreature) expect { card(ox).controller shouldBe carol.id; card(ox).zone shouldBe Zone.Battlefield }
            else expect { card(rock).zone shouldBe Zone.Graveyard }
        }
    }

    // ---- Magus of the Balance

    private val leveler = Cards.invent("Vcube Leveling Savant", "{1}{W}", "Creature — Human Wizard",
        "{4}{W}, {T}, Sacrifice this creature: Each player chooses a number of lands they control equal to the number of lands controlled by the player who controls the fewest, then sacrifices the rest. Players discard cards and sacrifice creatures the same way.",
        "2/2")

    // CR 602.2b, 608.2c: sacrificed as a cost, it isn't one of the creatures counted: Bob's none is the fewest; lands, then hands, then creatures
    @Test
    fun theSavantLevelsAfterItsOwnSacrifice() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", leveler, ox)
        alice.hand(rock, purge)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(slay)
        carol.battlefield("Island", "Island", "Swamp", bear)
        carol.hand(hero)
        alice.activates(leveler)
        expect { card(leveler).zone shouldBe Zone.Graveyard; alice.battlefield.size shouldBe 6 }
        allPass()
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        alice.chooses("Plains", "Plains")
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses("Island", "Swamp")
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        alice.chooses(purge)
        playOut()
        expect {
            alice.battlefield.names shouldBe listOf("Plains", "Plains")
            carol.battlefield.names shouldBe listOf("Island", "Swamp")
            bob.battlefield.size shouldBe 2
            alice.hand.names shouldBe listOf(purge)
            bob.hand.names shouldBe listOf(slay)
            carol.hand.names shouldBe listOf(hero)
            card(ox).zone shouldBe Zone.Graveyard
            card(bear).zone shouldBe Zone.Graveyard
        }
    }

    // ---- Doomsday

    private val winnow = Cards.invent("Winnow to Five", "{B}{B}{B}", "Sorcery", "Search your library and graveyard for five cards and exile the rest. " +
        "Put the chosen cards on top of your library in any order. You lose half your life, rounded up.")
    private fun beast(name: String) = Cards.invent("Vcube Winnowed $name", "{G}", "Creature — Beast", "", "1/1")
    private val beasts = listOf("Ant", "Bat", "Cat", "Dog", "Eel", "Fox", "Gnu").map(::beast)

    // CR 701.23d, 401.4: with an empty library all five come from the graveyard and become the library; the rest of it is exiled
    @Test
    fun anEmptyLibraryLeavesTheGraveyardToChooseFrom() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(winnow)
        alice.graveyard(*beasts.toTypedArray())
        alice.casts(winnow)
        allPass()
        assertEquals(beasts.toSet(), decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet())
        val five = beasts.drop(2).toTypedArray()
        alice.chooses(*five)
        assertEquals(Decision.ChooseObjects.ORDER_FOUND_ONTO_LIBRARY, decision<Decision.ChooseObjects>().text)
        alice.chooses(*five)
        assertEquals(five.toList(), namesIn(Zone.Library, alice))
        assertEquals(beasts.take(2).toSet(), state.exile.map { nameOf(state.objOrThrow(it)) }.toSet())
        assertEquals(listOf<String?>(winnow), namesIn(Zone.Graveyard, alice))
        assertEquals(10, alice.life)
    }

    // CR 101.2, 609.3 (rulings register, VCUBE): a library that can't be searched: the five come from the graveyard alone, and the rest of both zones,
    // the whole library too, is exiled
    @Test
    fun aForbiddenLibrarySearchFindsInTheGraveyardOnly() = scenario(players = 3) {
        val lock = Cards.invent("Vcube Sealed Stacks", "{2}", "Enchantment", "Spells and abilities your opponents control can't cause their controller to search their library.")
        bob.battlefield(lock)
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(winnow)
        alice.library("Island", "Forest")
        alice.graveyard(*beasts.toTypedArray())
        alice.casts(winnow)
        allPass()
        assertEquals(beasts.toSet(), decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet())
        val five = beasts.take(5).toTypedArray()
        alice.chooses(*five)
        assertEquals(true, decision<Decision.ChooseObjects>().orders)
        assertEquals((beasts.drop(5) + listOf("Island", "Forest")).toSet(), state.exile.map { nameOf(state.objOrThrow(it)) }.toSet())
        alice.chooses(*five)
        assertEquals(five.toList(), namesIn(Zone.Library, alice))
        assertEquals(10, alice.life)
    }
}
