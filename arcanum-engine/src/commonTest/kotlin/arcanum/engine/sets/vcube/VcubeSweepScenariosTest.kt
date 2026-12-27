package arcanum.engine.sets.vcube

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CardTypeRef
import arcanum.api.Color
import arcanum.api.Designation
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** VCUBE, the sweep: siblings of the set's fixes and new mechanisms. */
class VcubeSweepScenariosTest {
    private val ox = Cards.invent("Vcube Swept Ox", "{2}{G}", "Creature — Ox", "", "4/4")
    private val bear = Cards.invent("Vcube Swept Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val runner = Cards.invent("Vcube Swept Runner", "{1}{R}", "Creature — Human Scout", "Haste", "2/2")
    private val golem = Cards.invent("Vcube Swept Golem", "{1}", "Artifact Creature — Golem", "", "2/2")
    private val slay = Cards.invent("Vcube Swept Slay", "{B}", "Instant", "Destroy target creature.")
    private val fork = Cards.invent("Vcube Swept Fork", "{R}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val tally = Cards.invent("Vcube Swept Tally", "{W}", "Enchantment", "Whenever one or more creatures enter, you gain 1 life.")

    private fun Scenario.holders(designation: Designation): List<ScenarioPlayer> = players.filter { designation in state.player(it.id).designations }
    private fun Scenario.monarch() = holders(Designation.Monarch)
    private fun Scenario.give(player: ScenarioPlayer, designation: Designation = Designation.Monarch) = change(Changes.designation(player.id, designation, true))
    private fun Scenario.stock() = players.forEach { it.library(*Array(8) { "Island" }) }
    private fun Scenario.names(zone: Zone, player: ScenarioPlayer) = state.zone(zone, player.id).map { nameOf(state.objOrThrow(it)) }

    // ---- The monarch, and "until an opponent becomes the monarch"

    private val crown = Cards.invent("Vcube Swept Crowning", "{W}", "Instant", "You become the monarch.")
    private val warden = Cards.invent("Vcube Swept Warden", "{W}", "Enchantment",
        "{0}: Exile target creature an opponent controls until an opponent becomes the monarch.")
    private val arrest = Cards.invent("Vcube Swept Arrest", "{W}", "Instant", "Exile target creature an opponent controls until an opponent becomes the monarch.")

    // CR 610.3a: an activated ability, an opponent the monarch since it was put on the Stack: the creature stays; before it: exiled, until the next one
    @Test
    fun anActivatedAbilityExilesUntilAnOpponentIsTheMonarch() = scenario(players = 3) {
        alice.battlefield(warden)
        bob.battlefield(ox)
        bob.hand(crown)
        carol.hand(crown)
        alice.activatesWithoutCosts(warden, target = ox)
        bob.castsWithoutCosts(crown)
        playOut()
        assertEquals(listOf(bob), monarch())
        expect { bob.battlefield has ox }
        alice.activatesWithoutCosts(warden, target = ox)
        playOut()
        expect { bob.exile has ox }
        carol.castsWithoutCosts(crown)
        playOut()
        expect { bob.battlefield has ox }
    }

    // CR 610.3a, 707.10: a copy counts from when it was put on the Stack, not the spell it copies
    @Test
    fun aCopyOfTheSpellCountsFromItsOwnStart() = scenario(players = 3) {
        bob.battlefield(ox)
        carol.battlefield(bear)
        alice.hand(arrest, fork)
        bob.hand(crown)
        alice.castsWithoutCosts(arrest, target = ox)
        bob.castsWithoutCosts(crown)
        allPass()
        assertEquals(listOf(bob), monarch())
        alice.castsWithoutCosts(fork, target = arrest)
        playOut(bear)
        expect {
            carol.exile has bear
            bob.battlefield has ox
        }
    }

    // CR 610.3d: what several of them took returns in one event
    @Test
    fun whatSeveralTookReturnsAtOnce() = scenario(players = 3) {
        alice.battlefield(warden)
        bob.battlefield(ox, bear, tally)
        bob.hand(crown)
        for (name in listOf(ox, bear)) { alice.activatesWithoutCosts(warden, target = name); playOut() }
        expect { bob.exile has ox; bob.exile has bear }
        bob.castsWithoutCosts(crown)
        playOut()
        expect { bob.battlefield has ox; bob.battlefield has bear; bob.life shouldBe 21 }
    }

    private val ring = Cards.invent("Vcube Swept Ring", "{W}", "Enchantment", "When this enchantment enters, exile target creature an opponent controls until this enchantment leaves the battlefield.")
    private val sentry = Cards.invent("Vcube Swept Counter", "{G}", "Creature — Beast", "Whenever one or more creatures enter, you gain 1 life.", "1/1")
    private val clear = Cards.invent("Vcube Swept Clearing", "{W}", "Sorcery", "Destroy all enchantments.")

    // CR 610.3d: the same for "until this leaves the battlefield"
    @Test
    fun whatSeveralLeavingTogetherTookReturnsAtOnce() = scenario(players = 3) {
        bob.battlefield(ox, bear, sentry)
        alice.hand(ring, ring, clear)
        for (name in listOf(ox, bear)) { alice.castsWithoutCosts(ring); playOut(name) }
        expect { bob.exile has ox; bob.exile has bear }
        alice.castsWithoutCosts(clear)
        playOut()
        expect { bob.battlefield has ox; bob.battlefield has bear; bob.life shouldBe 21 }
    }

    // CR 610.3, 800.4a: the effect outlasts its controller's leaving the game; the first opponent of theirs to become the monarch still ends it
    @Test
    fun theExileOutlastsItsControllerLeaving() = scenario(players = 3) {
        alice.battlefield(warden)
        bob.battlefield(ox)
        carol.hand(crown)
        alice.activatesWithoutCosts(warden, target = ox)
        playOut()
        perform(Input.Concede(alice.id))
        expect { bob.exile has ox }
        carol.castsWithoutCosts(crown)
        playOut()
        expect { bob.battlefield has ox }
    }

    // CR 726.2, 727.2, 800.4a: the creature's controller left the game with the ability on the Stack: nobody else becomes it
    @Test
    fun aControllerWhoLeftTheGameTakesNothing() {
        for (designation in listOf(Designation.Monarch, Designation.Initiative)) scenario(players = 3) {
            stock()
            alice.battlefield(runner)
            give(bob, designation)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(runner, defender = "bob")
            advanceTo(TurnStep.CombatDamage)
            assertEquals(1, state.stack.size)
            perform(Input.Concede(alice.id))
            playOut()
            assertEquals(listOf(bob), holders(designation), "$designation")
        }
    }

    private val drain = Cards.invent("Vcube Swept Drain", "{B}", "Sorcery", "Each player loses 1 life.")

    // CR 726.4, 727.4: the active player leaves at the same time as the monarch: the next player in turn order still in the game
    @Test
    fun theMonarchAndTheActivePlayerLeaveTogether() {
        for (designation in listOf(Designation.Monarch, Designation.Initiative)) scenario(players = 4) {
            stock()
            alice.life = 1
            dave.life = 1
            bob.life = 5
            alice.hand(drain)
            give(dave, designation)
            alice.castsWithoutCosts(drain)
            allPass()
            assertEquals(listOf(bob), holders(designation), "$designation")
        }
    }

    // ---- Auras that enchant a card in a graveyard

    private val rouse = Cards.invent("Vcube Swept Rousing", "{1}{B}", "Enchantment — Aura", """
        Enchant creature card in a graveyard
        When this Aura enters, if it's on the battlefield, it loses "enchant creature card in a graveyard" and gains "enchant creature put onto the battlefield with this Aura." Return enchanted creature card to the battlefield under your control and attach this Aura to it. When this Aura leaves the battlefield, that creature's controller sacrifices it.
        Enchanted creature gets -1/-0.
    """)
    private val echo = Cards.invent("Vcube Swept Mirror", "{U}", "Sorcery", "Create a token that's a copy of target enchantment.")
    private val twin = Cards.invent("Vcube Swept Twin", "{U}", "Instant", "Copy target spell you control. You may choose new targets for the copy.")

    private fun Scenario.hosts(aura: String): Set<String> = state.battlefield.filter { nameOf(state.objOrThrow(it)) == aura }
        .mapNotNull { (state.objOrThrow(it).attachedTo as? TargetRef.Object)?.let { h -> nameOf(state.objOrThrow(h.id)) } }.toSet()

    // CR 303.4f, 707.2: a token copy has the printed enchant ability again: its controller chooses a creature card in any graveyard for it
    @Test
    fun aTokenCopyOfTheAuraEnchantsAnotherCard() = scenario(players = 3) {
        carol.graveyard(ox, bear)
        alice.hand(rouse, echo)
        alice.castsWithoutCosts(rouse, target = ox)
        playOut()
        assertEquals(setOf(ox), hosts(rouse))
        alice.castsWithoutCosts(echo, target = rouse)
        playOut(bear)
        assertEquals(setOf(ox, bear), hosts(rouse))
        expect { card(bear).controller shouldBe alice.id; card(bear).power shouldBe 1 }
    }

    // CR 303.4g: a token copy with no creature card in a graveyard to enchant isn't created
    @Test
    fun aTokenCopyWithNothingToEnchantIsNotCreated() = scenario {
        bob.graveyard(ox)
        alice.hand(rouse, echo)
        alice.castsWithoutCosts(rouse, target = ox)
        playOut()
        alice.castsWithoutCosts(echo, target = rouse)
        playOut()
        assertEquals(1, state.battlefield.count { nameOf(state.objOrThrow(it)) == rouse })
    }

    // CR 608.3f, 707.10f: a copy of the Aura spell, its target another card, becomes a token attached to that card
    @Test
    fun aCopyOfTheAuraSpellReturnsAnotherCard() = scenario(players = 3) {
        carol.graveyard(ox)
        bob.graveyard(bear)
        alice.hand(rouse, twin)
        alice.castsWithoutCosts(rouse, target = ox)
        alice.castsWithoutCosts(twin, target = rouse)
        playOut(bear)
        assertEquals(setOf(ox, bear), hosts(rouse))
        expect { card(ox).controller shouldBe alice.id; card(bear).controller shouldBe alice.id }
    }

    // CR 704.5m, 800.4a: the enchanted card leaves the game with its owner
    @Test
    fun theAuraFallsOffWhenTheCardsOwnerLeavesTheGame() = scenario(players = 3) {
        carol.graveyard(ox)
        alice.hand(rouse)
        alice.castsWithoutCosts(rouse, target = ox)
        allPass()
        assertEquals(setOf(ox), hosts(rouse))
        perform(Input.Concede(carol.id))
        playOut()
        expect { alice.graveyard has rouse }
    }

    // ---- Cards arranged together

    private val refuse = Cards.invent("Vcube Swept Refusal", "{U}", "Instant", "Counter all other spells.")
    private val sift = Cards.invent("Vcube Swept Sifting", "{U}", "Sorcery", "Look at the top four cards of your library. Put one of them into your hand and the rest into your graveyard.")
    private val pay = Cards.invent("Vcube Swept Payment", "{U}", "Sorcery", "As an additional cost to cast this spell, discard two cards.\nDraw a card.")
    /** "If a creature would die, put it on the bottom of its owner's library instead." */
    private val wheel = model("Vcube Swept Wheel", CardType.Enchantment, ability = Ability.Static(listOf(Mechanic.Replacement(
        EventPattern.ZoneChange(ObjectFilter.Type(CardTypeRef.Literal(CardType.Creature)), from = Zone.Battlefield, to = Zone.Graveyard),
        modify = listOf(Modification.ChangeDestination(Destination(Zone.Library, libraryPosition = -1))))), Affected.Objects(Objects.Self)))
    private val wipe = Cards.invent("Vcube Swept Wipe", "{W}", "Sorcery", "Destroy all creatures.")

    private fun Scenario.asksOrder(player: ScenarioPlayer, vararg cards: String) {
        val d = decision<Decision.ChooseObjects>()
        assertEquals(Decision.ChooseObjects.ORDER_INTO_GRAVEYARD, d.text)
        assertEquals(player.id, d.player)
        assertEquals(cards.toSet(), d.options.map { nameOf(state.objOrThrow(it)) }.toSet())
        player.chooses(*cards)
        assertEquals(cards.toList(), names(Zone.Graveyard, player).reversed().filter { it in cards })
    }

    // CR 404.3: the rest of the cards looked at
    @Test
    fun theRestOfTheLookedAtCardsAreArranged() = scenario(players = 3) {
        state._arrangesGraveyards = true
        alice.library(ox, bear, golem, runner, "Island")
        alice.hand(sift)
        alice.castsWithoutCosts(sift)
        allPass()
        alice.chooses(bear)
        asksOrder(alice, golem, ox, runner)
    }

    // CR 404.3, 601.2h: cards discarded together to pay a cost
    @Test
    fun cardsDiscardedToPayACostAreArranged() = scenario {
        state._arrangesGraveyards = true
        alice.battlefield("Island")
        alice.hand(pay, ox, bear)
        alice.casts(pay)
        asksOrder(alice, ox, bear)
    }

    // CR 404.3, 514.1: cards discarded together down to the maximum hand size
    @Test
    fun cardsDiscardedInTheCleanupStepAreArranged() = scenario {
        stock()
        state._arrangesGraveyards = true
        alice.hand(ox, bear, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        advanceTo(TurnStep.End)
        allPass()
        alice.chooses(ox, bear)
        asksOrder(alice, bear, ox)
    }

    // CR 401.4, 614.6: several cards a replacement effect puts on the bottom of a library in one event: their owner's order
    @Test
    fun cardsReplacedOntoTheBottomTogetherAreArranged() = scenario(players = 3) {
        alice.battlefield(wheel)
        bob.battlefield(ox, bear, golem)
        bob.library("Plains")
        alice.hand(wipe)
        alice.castsWithoutCosts(wipe)
        allPass()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, d.player)
        assertTrue(d.orders)
        bob.chooses(golem, ox, bear)
        assertEquals(listOf("Plains", golem, ox, bear), names(Zone.Library, bob))
    }

    // ---- Votes

    private val moot = Cards.invent("Vcube Swept Moot", "{W}", "Sorcery",
        "Starting with you, each player votes for a nonland permanent you don't control. Exile each permanent with the most votes or tied for most votes.")

    // CR 701.38a, 707.10: a copy another player controls: its controller is "you", voting first, among what they don't control
    @Test
    fun aCopysControllerIsItsYou() = scenario(players = 3) {
        alice.battlefield(golem)
        bob.battlefield(ox)
        carol.battlefield(bear)
        alice.hand(moot)
        bob.hand(fork)
        alice.castsWithoutCosts(moot)
        bob.castsWithoutCosts(fork, target = moot)
        allPass()
        allPass()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, d.player)
        assertEquals(setOf(card(golem), card(bear)), d.options.toSet())
        assertEquals(listOf(bob.id, carol.id, alice.id), state.pending!!.voting!!.voters)
        repeat(3) { val asked = decision<Decision.ChooseObjects>(); answer(Answer.Objects(listOf(card(golem)))); assertTrue(asked.options.size == 2) }
        expect { alice.exile has golem; carol.battlefield has bear }
    }

    // CR 701.38a, 800.4: a player who has left the game doesn't vote
    @Test
    fun aPlayerWhoLeftDoesntVote() = scenario(players = 4) {
        bob.battlefield(ox)
        carol.battlefield(bear)
        alice.hand(moot)
        alice.castsWithoutCosts(moot)
        perform(Input.Concede(dave.id))
        allPass()
        assertEquals(listOf(alice.id, bob.id, carol.id), state.pending!!.voting!!.voters)
    }

    // ---- A color added to every card

    private val everything = "All cards that aren't on the battlefield, spells, and permanents are the chosen color in addition to their other colors."
    private val tinter = Cards.invent("Vcube Swept Tinter", "{2}", "Artifact Creature — Scarecrow", "As this creature enters, choose a color.\n$everything", "1/3")

    private fun Scenario.tint(color: Color) {
        alice.hand(tinter)
        alice.castsWithoutCosts(tinter)
        allPass()
        assertIs<Decision.ChooseColor>(pending)
        alice.answers(Answer.ColorChoice(color))
        assertNull(pending)
    }

    /** Whether [player] can cast [name] with the mana they have. */
    private fun Scenario.canCast(player: ScenarioPlayer, name: String): Boolean =
        runCatching { player.casts(name) }.isSuccess && pending == null && nameOf(state.objOrThrow(card(name))) == name && card(name) in state.stack

    private val rebate = Cards.invent("Vcube Swept Rebate", "{U}", "Enchantment", "Blue spells you cast cost {1} less to cast.")
    private val drabRebate = Cards.invent("Vcube Swept Drab Rebate", "{U}", "Enchantment", "Colorless spells you cast cost {1} less to cast.")

    // CR 601.2f, 105.3: cost changes for spells of a color, and for colorless ones
    @Test
    fun costChangesSeeTheAddedColor() {
        for ((engine, tinted, free) in listOf(Triple(rebate, true, true), Triple(rebate, false, false), Triple(drabRebate, false, true), Triple(drabRebate, true, false))) scenario {
            alice.battlefield(engine)
            alice.hand(golem)
            if (tinted) tint(Color.Blue)
            assertEquals(free, canCast(alice, golem), "$engine $tinted")
        }
    }

    private val filterStone = Cards.invent("Vcube Swept Stone", "{1}", "Artifact", "{T}: Add {C}. Spend this mana only to cast colorless spells.")

    // CR 106.6: mana only for colorless spells pays for none of them
    @Test
    fun manaForColorlessSpellsPaysForNone() {
        for (tinted in listOf(true, false)) scenario {
            alice.battlefield(filterStone)
            alice.hand(golem)
            if (tinted) tint(Color.Red)
            assertEquals(!tinted, canCast(alice, golem))
        }
    }

    private val chill = Cards.invent("Vcube Swept Chill", "{U}", "Enchantment", "Blue creatures enter tapped.")
    private val pyre = Cards.invent("Vcube Swept Pyre", "{U}", "Enchantment", "Whenever a blue creature dies, you gain 1 life.")
    private val lore = Cards.invent("Vcube Swept Lore", "{U}", "Enchantment", "Whenever a player casts a blue spell, you gain 1 life.")

    // CR 614.12, 603.10a: a permanent entering, one that died, a spell cast
    @Test
    fun entersDiesAndCastSeeTheAddedColor() = scenario(players = 3) {
        alice.battlefield(chill, pyre, lore)
        bob.hand(golem)
        carol.battlefield(bear)
        carol.hand(slay)
        tint(Color.Blue)
        val before = alice.life
        carol.castsWithoutCosts(slay, target = bear)
        playOut()
        assertEquals(before + 2, alice.life)
        bob.castsWithoutCosts(golem)
        playOut()
        assertEquals(before + 3, alice.life)
        assertTrue(state.objOrThrow(card(golem)).tapped)
    }

    private val warded = Cards.invent("Vcube Swept Knight", "{W}", "Creature — Human Knight", "Protection from blue", "2/2")
    private val dart = Cards.invent("Vcube Swept Dart", "{1}", "Artifact", "{T}, Sacrifice this artifact: It deals 1 damage to any target.")

    // CR 702.16b, 113.7a: an artifact sacrificed for its ability was a blue source
    @Test
    fun protectionSeesASacrificedSourcesAddedColor() {
        for (tinted in listOf(true, false)) scenario {
            alice.battlefield(dart)
            bob.battlefield(warded)
            if (tinted) tint(Color.Blue)
            if (tinted) { runCatching { alice.activates(dart, target = warded) }; assertTrue(pending !is Decision.Targets || target(warded) !in decision<Decision.Targets>().options); assertTrue(state.stack.isEmpty() || pending != null) }
            else { alice.activates(dart, target = warded); allPass(); assertEquals(1, state.objOrThrow(card(warded)).damage) }
        }
    }

    private val convoker = Cards.invent("Vcube Swept Convoker", "{U}", "Creature — Merfolk", "Convoke", "1/1")

    // CR 702.51a: a creature of the added color pays for that color of mana
    @Test
    fun aTintedCreatureConvokesForTheColor() {
        for (tinted in listOf(true, false)) scenario {
            alice.battlefield(golem)
            alice.hand(convoker)
            if (tinted) tint(Color.Blue)
            if (tinted) { alice.casts(convoker, paying = listOf(golem)); playOut(); expect { alice.battlefield has convoker } }
            else assertFails { alice.casts(convoker, paying = listOf(golem)) }
        }
    }

    private val herald = Cards.invent("Vcube Swept Herald", "{1}", "Enchantment", "As this enchantment enters, choose a creature type.\n" +
        "Creatures you control are the chosen type in addition to their other types. The same is true for creature spells you control and creature cards you own that aren't on the battlefield.")
    private val goblinEye = Cards.invent("Vcube Swept Goblin Eye", "{1}", "Enchantment", "You may cast Goblin spells from the top of your library.")
    private val adventurer = Cards.inventFaces("Adventure", face("Vcube Swept Wanderer", "{0}", "Creature — Human", "", "2/2", null, null),
        face("Vcube Swept Errand", "{0}", "Sorcery — Adventure", "You gain 1 life.", null, null, null))

    // CR 601.3e, 613.1d: a card of several parts is judged as the spell it would be with the type an effect adds, not by its printed part
    @Test
    fun anAddedTypeCountsForACardOfTwoParts() {
        for (type in listOf("Goblin", "Elf")) scenario {
            alice.library(adventurer, "Island")
            alice.battlefield(goblinEye)
            alice.hand(herald)
            alice.castsWithoutCosts(herald)
            allPass()
            alice.answers(Answer.SubtypeChoice(arcanum.api.Subtype(type)))
            if (type == "Goblin") { alice.casts(adventurer); playOut(); expect { alice.battlefield has adventurer } } else assertFails { alice.casts(adventurer) }
        }
    }

    // ---- Moves within a zone

    private fun model(name: String, vararg types: CardType, ability: Ability, pt: Int? = null) = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{1}"), types = types.toList(),
        power = pt?.let { PrintedNumber.Fixed(it) }, toughness = pt?.let { PrintedNumber.Fixed(it) }, abilities = listOf(ability)))))

    /** "Whenever one or more cards are put into exile from anywhere, you gain 1 life." */
    private val exileTally = model("Vcube Swept Void Tally", CardType.Enchantment, ability = Ability.Triggered(
        Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Any, to = Zone.Exile)), oneOrMore = true),
        Instructions(steps = listOf(Step.Do(Effect.GainLife(Players.You, Value.Fixed(1)))))))
    /** "Exile all cards in exile." */
    private val reExile = model("Vcube Swept Reburial", CardType.Sorcery, ability = Ability.Spell(
        Instructions(steps = listOf(Step.Do(Effect.Move(Objects.Each(ObjectFilter.InZone(Zone.Exile)), Destination(Zone.Exile)))))))
    private val purge = Cards.invent("Vcube Swept Purge", "{G}", "Instant", "Exile target card from a graveyard.")

    // CR 400.8: a card in exile that is exiled changes no zone, so nothing is put into exile
    @Test
    fun exilingACardInExileIsNoZoneChange() = scenario(players = 3) {
        alice.battlefield(exileTally)
        bob.graveyard(ox)
        alice.hand(purge, reExile)
        alice.castsWithoutCosts(purge, target = ox)
        playOut()
        expect { alice.life shouldBe 21 }
        alice.castsWithoutCosts(reExile)
        playOut()
        expect { alice.life shouldBe 21; bob.exile has ox }
    }

    // ---- What a spell targeted, and copies of what is gone

    private val heroics = Cards.invent("Vcube Swept Heroics", "{G}", "Enchantment",
        "Whenever you cast a spell that targets a creature you control, put a +1/+1 counter on that creature.")
    private val refuser = Cards.invent("Vcube Swept Denial", "{U}", "Instant", "Counter target spell.")

    // CR 608.2h: the creature the spell targeted, though the spell was countered
    @Test
    fun thatCreatureIsTheOneTargetedThoughTheSpellIsCountered() = scenario(players = 3) {
        alice.battlefield(heroics, ox)
        bob.battlefield(bear)
        alice.hand(slay)
        bob.hand(refuser)
        alice.castsWithoutCosts(slay, target = ox)
        assertEquals(2, state.stack.size)
        bob.castsWithoutCosts(refuser, target = slay)
        playOut()
        expect { card(ox).power shouldBe 5; alice.battlefield has ox }
    }

    private val prodder = Cards.invent("Vcube Swept Prodder", "{1}", "Artifact", "{T}: Tap target creature.")
    private val attendant = Cards.invent("Vcube Swept Attendant", "{G}", "Enchantment", "Whenever you activate an ability that targets a creature, put a +1/+1 counter on that creature.")
    private val hushed = Cards.invent("Vcube Swept Hush", "{U}", "Instant", "Counter target activated ability.")

    // CR 602.2b, 608.2h: the same for an activated ability, on the Stack or countered
    @Test
    fun thatCreatureIsTheOneTheAbilityTargeted() {
        for (countered in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(attendant, prodder, ox)
            bob.battlefield(bear)
            bob.hand(hushed)
            alice.activates(prodder, target = bear)
            assertEquals(2, state.stack.size)
            if (countered) {
                bob.castsWithoutCosts(hushed)
                val below = TargetRef.Object(state.stack.first { it in state.stackItems && state.stackItems.getValue(it).kind == StackItemKind.Activated })
                (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(below))) }
            }
            playOut()
            expect { card(bear).power shouldBe 3; card(ox).power shouldBe 4 }
        }
    }

    private val clone = Cards.invent("Vcube Swept Mimic", "{2}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val banish = Cards.invent("Vcube Swept Banishing", "{W}", "Instant", "Exile target creature an opponent controls.")

    /** Bob has a copy of [copied], whose original is gone; then [then]. How many creatures named [copied] he has after it all. */
    private fun copiesLeft(copied: String, vararg own: String, hand: List<String> = emptyList(), then: Scenario.() -> Unit): Int {
        var left = -1
        scenario(players = 3) {
            alice.battlefield(copied)
            bob.battlefield("Island", "Island", *own)
            bob.hand(clone, banish, slay, *hand.toTypedArray())
            turn(number = 2, active = bob)
            bob.castsWithoutCosts(clone)
            playOut(copied)
            bob.castsWithoutCosts(banish, target = copied)
            playOut()
            then()
            playOut(clone)
            left = state.battlefield.count { id -> state.obj(id)!!.controller == bob.id && view()[id]!!.characteristics!!.name == copied }
        }
        return left
    }

    // CR 603.10a, 608.2h, 707.2: what died as a copy is copied as it last existed, whichever ability makes the copy and whatever was done to the card since
    @Test
    fun whatDiedIsCopiedAsItWasByEveryTrigger() {
        val dies = "Whenever a nontoken creature you control dies,"
        listOf(
            "Whenever another nontoken creature you control dies, you may pay {2}. If you do, create a token that's a copy of that creature." to 1,
            "Whenever another creature you control dies, create a tapped and attacking token that's a copy of that creature." to 1,
            "Whenever one or more other creatures you control die, for each of them, create a token that's a copy of it." to 1,
            "Whenever a creature you control leaves the battlefield, create a token that's a copy of it." to 1,
            "$dies exile it. Create a token that's a copy of that creature." to 1,
            "$dies you may exile it. If you do, create a token that's a copy of that creature." to 1,
            // "That card" is the card it became (CR 400.7), a Mimic with nothing left to copy
            "$dies create a token that's a copy of that card." to 0,
            "$dies exile it. Create a token that's a copy of that card." to 0,
        ).forEachIndexed { i, (text, copies) ->
            val echo = Cards.invent("Vcube Swept Echo ${'A' + i}", "{U}", "Enchantment", text)
            assertEquals(copies, copiesLeft(ox, echo) { bob.castsWithoutCosts(slay, target = clone) }, text)
        }
    }

    // CR 603.7c, 608.2h, 707.2: a spell that destroys or exiles it, one that waits for its death, and an Aura on it
    @Test
    fun whatLeftIsCopiedAsItWasBySpellsAndAuras() {
        listOf(
            "Destroy target creature. Create a token that's a copy of that creature.", "Exile target creature. Create a token that's a copy of it.",
            "Choose target creature. When that creature dies this turn, create a token that's a copy of it.",
        ).forEachIndexed { i, text ->
            val spell = Cards.invent("Vcube Swept Remaking ${'A' + i}", "{U}", "Sorcery", text)
            assertEquals(1, copiesLeft(ox, hand = listOf(spell)) {
                bob.castsWithoutCosts(spell, target = clone)
                playOut()
                if (i == 2) bob.castsWithoutCosts(slay, target = clone)
            }, text)
        }
        listOf("When enchanted creature dies, create a token that's a copy of that creature.", "When enchanted creature dies, create a token that's a copy of enchanted creature.")
            .forEachIndexed { i, text ->
                val aura = Cards.invent("Vcube Swept Legacy ${'A' + i}", "{U}", "Enchantment — Aura", "Enchant creature\n$text")
                assertEquals(1, copiesLeft(ox, hand = listOf(aura)) {
                    bob.castsWithoutCosts(aura, target = clone)
                    playOut()
                    bob.castsWithoutCosts(slay, target = clone)
                }, text)
            }
    }

    // CR 603.10a, 707.2: a copy that dies with an ability copying "it"
    @Test
    fun whatDiedCopiesItselfAsItWas() {
        val splitter = Cards.invent("Vcube Swept Splitter", "{1}", "Creature — Ooze", "When this creature dies, create two tokens that are copies of it.", "1/1")
        assertEquals(2, copiesLeft(splitter) { bob.castsWithoutCosts(slay, target = clone) })
    }

    // CR 608.2h, 707.2: a permanent that becomes a copy of what died
    @Test
    fun aPermanentBecomesACopyOfWhatDiedAsItWas() {
        listOf(
            "Whenever another nontoken creature you control dies, you may have this creature become a copy of that creature.",
            "Whenever another creature dies, this creature becomes a copy of that creature until end of turn.",
        ).forEachIndexed { i, text ->
            val heir = Cards.invent("Vcube Swept Heir ${'A' + i}", "{1}", "Creature — Shapeshifter", text, "1/1")
            assertEquals(1, copiesLeft(ox, heir) { bob.castsWithoutCosts(slay, target = clone) }, text)
        }
    }

    // ---- What an effect gives a player who has left the game

    /** "Whenever this creature deals combat damage to a player, that player gains control of it." */
    private val gift = model("Vcube Swept Gift", CardType.Creature, ability = Ability.Triggered(
        Trigger.On(listOf(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Any), combat = true))),
        Instructions(steps = listOf(Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.EventPlayer)), Affected.Objects(Objects.Self), Duration.Indefinitely))))), pt = 1)
    private val pest = Cards.invent("Vcube Swept Pest", "{1}", "Creature — Goblin", "Haste\nWhenever this creature deals combat damage to a player, that player creates a 1/1 white Soldier creature token.", "1/1")

    // CR 800.4b: an object that would come under the control of a player who left the game doesn't; no token is created for them
    @Test
    fun aPlayerWhoLeftGetsNoPermanents() {
        // While he is in the game he gets it, or a token
        for (left in listOf(true, false)) for (creature in listOf(gift, pest)) scenario(players = 3) {
            stock()
            alice.battlefield(creature)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(creature, defender = "bob")
            advanceTo(TurnStep.CombatDamage)
            assertEquals(1, state.stack.size)
            if (left) perform(Input.Concede(bob.id))
            playOut()
            if (!left) { assertEquals(1, state.battlefield.count { state.obj(it)!!.controller == bob.id || view()[it]!!.controller == bob.id }); return@scenario }
            assertEquals(listOf(creature), state.battlefield.map { nameOf(state.objOrThrow(it)) })
            expect { card(creature).controller shouldBe alice.id }
        }
    }

    // ---- Several cards a fixed number from the top

    /** "Put any number of target creatures into their owners' libraries third from the top." */
    private val thirds = model("Vcube Swept Thirds", CardType.Sorcery, ability = Ability.Spell(Instructions(
        targets = listOf(TargetSlot("creatures", TargetKind.Objects(ObjectFilter.Type(CardTypeRef.Literal(CardType.Creature))), Value.Fixed(0), null)),
        steps = listOf(Step.Do(Effect.Move(Objects.Target("creatures"), Destination(Zone.Library, libraryPosition = 2)))))))

    // CR 401.4, 401.7: the same for a position named by its number, in a library with fewer cards too
    @Test
    fun severalCardsGoThirdFromTheTopInTheirOwnersOrder() {
        for ((library, expected) in listOf(
            listOf("Plains", "Swamp", "Island") to listOf("Plains", "Swamp", bear, ox, "Island"),
            listOf("Plains", "Swamp") to listOf("Plains", "Swamp", bear, ox), listOf("Plains") to listOf("Plains", bear, ox), emptyList<String>() to listOf(bear, ox),
        )) scenario(players = 3) {
            bob.battlefield(ox, bear)
            bob.library(*library.toTypedArray())
            alice.hand(thirds)
            alice.castsWithoutCosts(thirds, targets = listOf(ox, bear))
            allPass()
            bob.chooses(bear, ox)
            assertEquals(expected, names(Zone.Library, bob), "$library")
        }
    }
}
