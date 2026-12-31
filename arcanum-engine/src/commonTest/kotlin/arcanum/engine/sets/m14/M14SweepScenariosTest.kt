package arcanum.engine.sets.m14

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * M14 sweep: the siblings of the set's fixes. What a player may do isn't asked when it can't be done, and a choice doesn't offer what can't be done
 * (CR 608.2d); an attachment put onto the battlefield, or created, attached to several permanents goes to the one its controller chooses (CR 301.5c,
 * 303.4d); and what an effect says of the token it creates goes for each when a replacement makes more.
 */
class M14SweepScenariosTest {
    private val bear = Cards.invent("M14Sweep Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val draught = Cards.invent("M14Sweep Draught", "{W}", "Instant", "You gain 1 life.")
    private val litters = Cards.invent("M14Sweep Litters", "{4}{G}", "Enchantment",
        "If one or more tokens would be created under your control, twice that many of those tokens are created instead.")

    /** The ability of [name] is on the Stack: Alice has just gained life. */
    private fun Scenario.gainsLife(inHand: Boolean = false) {
        if (!inHand) alice.hand(draught)
        alice.castsWithoutCosts(draught)
        resolve()
        (pending as? Decision.OrderTriggers)?.let { d -> answer(Answer.Order(d.triggers.map { it.index })) }
    }
    private fun Scenario.enters(name: String, inHand: Boolean = false) {
        if (!inHand) alice.hand(name)
        alice.castsWithoutCosts(name)
        resolveAll()
    }
    private fun Scenario.asked() { assertIs<Decision.May>(pending) }
    /** Nothing was asked, and the Stack is empty. */
    private fun Scenario.notAsked() {
        assertNull(pending)
        expect { stack.isEmpty() }
    }
    private fun Scenario.offered(): Set<ObjectId> = decision<Decision.ChooseObjects>().options.toSet()
    private fun Scenario.attachedTo(id: ObjectId): TargetRef? = state.objOrThrow(id).attachedTo

    // ---- a. "You may" do what can't be done: not asked (CR 608.2d)

    private val grower = Cards.invent("M14Sweep Grower", "{G}", "Creature — Plant", "Whenever you gain life, you may put a +1/+1 counter on this creature.", "1/1")
    private val stillness = Cards.invent("M14Sweep Stillness", "{2}{W}", "Enchantment", "Counters can't be put on artifacts, creatures, enchantments, or lands.")

    // CR 608.2d, 400.7, 122.6: no counter goes on a creature that has left, nor on one that can't have any
    @Test
    fun counterThatCantBePutIsntAskedAbout() {
        scenario {
            alice.battlefield(grower)
            gainsLife()
            resolveAll()
            asked()
        }
        scenario {
            alice.battlefield(grower)
            gainsLife()
            move(grower, Zone.Exile)
            resolveAll()
            notAsked()
        }
        scenario {
            alice.battlefield(grower, stillness)
            gainsLife()
            resolveAll()
            notAsked()
        }
    }

    private val shifter = Cards.inventFaces("Transform",
        arcanum.engine.cards.face("M14Sweep Shifter", "{1}{R}", "Creature — Human", "Whenever you gain life, you may transform this creature.", "2/2", null, null),
        arcanum.engine.cards.face("M14Sweep Shifted", null, "Creature — Werewolf", "", "4/4", null, "R"))
    private val oneFaced = Cards.invent("M14Sweep Tryer", "{1}{R}", "Creature — Human", "Whenever you gain life, you may transform this creature.", "2/2")

    // CR 608.2d, 701.27a: only a double-faced permanent that is there transforms
    @Test
    fun aTransformationThatCantHappenIsntAskedAbout() {
        scenario {
            alice.battlefield(shifter)
            gainsLife()
            resolveAll()
            asked()
        }
        scenario {
            alice.battlefield(shifter)
            gainsLife()
            move(shifter, Zone.Exile)
            resolveAll()
            notAsked()
        }
        scenario {
            alice.battlefield(oneFaced)
            gainsLife()
            resolveAll()
            notAsked()
        }
    }

    private val hush = Cards.invent("M14Sweep Hushed Halls", "{1}{W}", "Enchantment", "Each player can't draw more than one card each turn.")
    private val scholar = Cards.invent("M14Sweep Scholar", "{1}{U}", "Creature — Human Wizard", "When this creature enters, you may draw a card.", "1/1")
    private val sage = Cards.invent("M14Sweep Sage", "{1}{U}", "Creature — Human Wizard", "When this creature enters, you may draw two cards.", "1/1")
    private val tutor = Cards.invent("M14Sweep Tutor", "{1}{U}", "Creature — Human Wizard", "Whenever you gain life, you may have target player draw a card.", "1/1")

    // CR 121.3, 121.2b: who can't draw (another) card can't choose to, nor to draw two when only one can be drawn; an empty library doesn't matter
    @Test
    fun aDrawThatCantBeMadeIsntAskedAbout() = scenario {
        libraries()
        alice.battlefield(hush)
        alice.hand(sage, scholar, scholar)
        enters(sage, inHand = true)
        notAsked()
        enters(scholar, inHand = true)
        asked()
        answer(Answer.YesNo(true))
        expect { alice.hand.size shouldBe 2 }
        enters(scholar, inHand = true)
        notAsked()
    }

    // CR 121.3a: the same when another player would draw it; each player has their own draws (3 players)
    @Test
    fun anotherPlayersDrawThatCantBeMadeIsntAskedAbout() = scenario(players = 3) {
        players.forEach { it.library("Island", "Island") }
        alice.battlefield(hush, tutor)
        alice.hand(draught, draught, draught)
        gainsLife(inHand = true)
        targets("bob")
        resolveAll()
        asked()
        answer(Answer.YesNo(true))
        gainsLife(inHand = true)
        targets("bob")
        resolveAll()
        notAsked()
        gainsLife(inHand = true)
        targets("carol")
        resolveAll()
        asked()
    }

    private val warden = Cards.invent("M14Sweep Warden", "{2}{B}", "Enchantment",
        "Spells and abilities your opponents control can't cause their controller to search their library.")
    private val seeker = Cards.invent("M14Sweep Seeker", "{1}{G}", "Creature — Elf",
        "When this creature enters, you may search your library for a basic land card, reveal it, put it into your hand, then shuffle.", "1/1")

    // CR 608.2d, 101.2: who can't search can't choose to, so doesn't shuffle either
    @Test
    fun aSearchThatCantBeMadeIsntAskedAbout() {
        scenario {
            libraries()
            enters(seeker)
            asked()
        }
        scenario {
            libraries()
            bob.battlefield(warden)
            enters(seeker)
            notAsked()
        }
    }

    private val eel = Cards.invent("M14Sweep Eel", "{1}{U}", "Creature — Fish", "Whenever you gain life, you may switch this creature's power and toughness until end of turn.", "1/3")

    // CR 608.2d, 400.7: nothing to change, nothing asked
    @Test
    fun aChangeOfACreatureThatLeftIsntAskedAbout() {
        scenario {
            alice.battlefield(eel)
            gainsLife()
            resolveAll()
            asked()
        }
        scenario {
            alice.battlefield(eel)
            gainsLife()
            move(eel, Zone.Exile)
            resolveAll()
            notAsked()
        }
    }

    private val trader = Cards.invent("M14Sweep Trader", "{2}{U}", "Enchantment", "Whenever you gain life, you may exchange control of target nonland permanent " +
        "you control and target permanent an opponent controls that shares a card type with it.")
    private val ox = Cards.invent("M14Sweep Ox", "{3}{G}", "Creature — Ox", "", "2/5")

    // CR 608.2d, 701.12a: an exchange that can't be completed isn't one to choose
    @Test
    fun anExchangeWithWhatLeftIsntAskedAbout() {
        listOf(false, true).forEach { gone ->
            scenario {
                alice.battlefield(trader, bear)
                bob.battlefield(ox)
                gainsLife()
                if (pending is Decision.Targets) targets(bear)
                if (pending is Decision.Targets) targets(ox)
                if (gone) move(ox, Zone.Exile)
                resolveAll()
                if (gone) notAsked() else asked()
            }
        }
    }

    private val tormentor = Cards.invent("M14Sweep Tormentor", "{1}{B}", "Creature — Imp", "Whenever you gain life, you may have target player discard a card.", "1/1")

    // CR 608.2d: a player without cards discards none
    @Test
    fun aDiscardFromAnEmptyHandIsntAskedAbout() {
        listOf(false, true).forEach { empty ->
            scenario {
                alice.battlefield(tormentor)
                if (!empty) bob.hand(bear)
                gainsLife()
                targets("bob")
                resolveAll()
                if (empty) notAsked() else asked()
            }
        }
    }

    private val waker = Cards.invent("M14Sweep Waker", "{1}{G}", "Creature — Elf", "{T}: You gain 1 life.\nWhenever you gain life, you may untap this creature.", "1/1")
    private val netter = Cards.invent("M14Sweep Netter", "{1}{W}", "Creature — Human", "When this creature enters, you may tap target creature.", "1/1")
    private val twister = Cards.invent("M14Sweep Twister", "{1}{U}", "Creature — Faerie", "When this creature enters, you may tap or untap target creature.", "1/1")

    // CR 608.2d, 701.26a, b: only an untapped permanent can be tapped, only a tapped one untapped
    @Test
    fun tappingATappedCreatureIsntAskedAbout() {
        listOf(false, true).forEach { tapped ->
            scenario {
                alice.battlefield(waker, tapped = tapped)
                gainsLife()
                resolveAll()
                if (tapped) asked() else notAsked()
            }
            scenario {
                bob.battlefield(ox, tapped = tapped)
                alice.hand(netter)
                alice.castsWithoutCosts(netter)
                resolveAll()
                targets(ox)
                resolveAll()
                if (tapped) notAsked() else asked()
            }
        }
    }

    // CR 608.2d, 701.26a, b: of "tap or untap" only what can be done is offered
    @Test
    fun ofTapOrUntapOnlyThePossibleIsOffered() {
        listOf(false, true).forEach { tapped ->
            scenario {
                bob.battlefield(ox, tapped = tapped)
                alice.hand(twister)
                alice.castsWithoutCosts(twister)
                resolveAll()
                targets(ox)
                resolveAll()
                asked()
                answer(Answer.YesNo(true))
                notAsked()
                assertEquals(!tapped, state.objOrThrow(card(ox)).tapped)
            }
        }
    }

    private val echoer = Cards.invent("M14Sweep Echoer", "{2}{R}", "Creature — Human Wizard",
        "Whenever you cast an instant or sorcery spell, you may copy that spell. You may choose new targets for the copy.", "2/2")
    private val singular = Cards.invent("M14Sweep Singularity", "{R}", "Sorcery", "This spell can't be copied.\nYou gain 3 life.")

    // CR 608.2d, 707.10: a spell that can't be copied isn't one to copy
    @Test
    fun aCopyThatCantBeMadeIsntAskedAbout() {
        scenario {
            alice.battlefield(echoer)
            alice.hand(draught)
            alice.castsWithoutCosts(draught)
            resolveAll()
            asked()
        }
        scenario {
            alice.battlefield(echoer)
            enters(singular)
            notAsked()
        }
    }

    private val spirit = Cards.invent("M14Sweep Spirit", "{1}{W}", "Creature — Spirit", "When this creature dies, you may shuffle it into its owner's library.", "1/1")

    private val slaying = Cards.invent("M14Sweep Slaying", "{1}{B}", "Instant", "Destroy target creature.")

    // CR 608.2d, 400.7: a card that has left the graveyard isn't shuffled in, and the shuffle alone is no choice
    @Test
    fun shufflingInACardThatLeftIsntAskedAbout() {
        listOf(false, true).forEach { gone ->
            scenario {
                libraries()
                alice.battlefield(spirit)
                alice.hand(slaying)
                alice.castsWithoutCosts(slaying, spirit)
                resolve()
                if (gone) move(spirit, Zone.Exile)
                resolveAll()
                if (gone) notAsked() else asked()
            }
        }
    }

    private val drought = Cards.invent("M14Sweep Drought", "{2}{B}", "Enchantment", "Players can't gain life.")
    private val healer = Cards.invent("M14Sweep Healer", "{W}", "Creature — Human Cleric", "When this creature enters, you may gain 1 life.", "1/1")

    // CR 608.2d, 119.7
    @Test
    fun aLifeGainThatCantHappenIsntAskedAbout() {
        listOf(false, true).forEach { none ->
            scenario {
                if (none) bob.battlefield(drought)
                enters(healer)
                if (none) notAsked() else asked()
            }
        }
    }

    private val gift = Cards.invent("M14Sweep Gift", "{4}{B}", "Sorcery",
        "You may choose a creature card in your graveyard. If you do, return it to the battlefield with an additional +1/+1 counter on it.")

    // CR 608.2d: no such card among the cards everyone sees
    @Test
    fun aChoiceFromAGraveyardWithoutOneIsntAskedAbout() {
        listOf(false, true).forEach { empty ->
            scenario {
                if (!empty) alice.graveyard(bear)
                enters(gift)
                if (empty) notAsked() else asked()
            }
        }
    }

    // ---- b. A choice doesn't offer what can't be done with it (CR 608.2d)

    private val usher = Cards.invent("M14Sweep Usher", "{3}{G}", "Creature — Elf", "When this creature enters, you may put a permanent card from your hand onto the battlefield.", "2/2")
    private val gravecaller = Cards.invent("M14Sweep Gravecaller", "{3}{B}", "Creature — Zombie", "When this creature enters, return a permanent card from your graveyard to the battlefield.", "2/2")
    private val plating = Cards.invent("M14Sweep Plating", "{1}{W}", "Enchantment — Aura", "Enchant artifact\nWhen this Aura enters, you gain 1 life.")
    private val veil = Cards.invent("M14Sweep Veil", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val cage = Cards.invent("M14Sweep Cage", "{1}", "Artifact", "Creature cards in graveyards and libraries can't enter the battlefield.")

    private fun Scenario.entersAndMay(name: String) {
        enters(name)
        if (pending is Decision.May) answer(Answer.YesNo(true))
    }

    // CR 303.4g, 608.2d: an Aura with nothing to enchant would stay where it is
    @Test
    fun anAuraWithNothingToEnchantIsntOffered() {
        scenario {
            alice.hand(plating, veil, ox)
            entersAndMay(usher)
            assertEquals(setOf(card(veil), card(ox)), offered())
        }
        scenario {
            alice.graveyard(plating, veil, ox)
            entersAndMay(gravecaller)
            assertEquals(setOf(card(veil), card(ox)), offered())
        }
    }

    private val pageant = Cards.invent("M14Sweep Pageant", "{1}{U}{U}", "Sorcery",
        "Each player may put an artifact, creature, enchantment, or land card from their hand onto the battlefield.")

    // CR 303.4g, 608.2d, 101.4: the same for each player choosing in turn (3 players)
    @Test
    fun noPlayerIsOfferedAnAuraWithNothingToEnchant() = scenario(players = 3) {
        alice.hand(ox)
        bob.hand(plating, bear)
        enters(pageant)
        while (pending is Decision.May) answer(Answer.YesNo(true))
        val seen = mutableListOf<Set<ObjectId>>()
        repeat(4) {
            val open = pending as? Decision.ChooseObjects
            if (open != null) { seen += open.options.toSet(); answer(Answer.Objects(listOf(open.options.last()))) }
            if (pending is Decision.May) answer(Answer.YesNo(true))
        }
        assertEquals(emptyList(), seen.filter { card(plating) in it })
        expect { plating.zone shouldBe Zone.Hand; bear.zone shouldBe Zone.Battlefield; ox.zone shouldBe Zone.Battlefield }
    }

    // CR 614.17d, 608.2d: nor is a card that can't enter the battlefield
    @Test
    fun aCardThatCantEnterIsntOffered() = scenario {
        bob.battlefield(cage)
        alice.graveyard(litters, stillness, ox)
        entersAndMay(gravecaller)
        assertEquals(setOf(card(litters), card(stillness)), offered())
    }

    private val girdle = Cards.invent("M14Sweep Girdle", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+1.\nEquip {2}")
    /** An Equipment that's also a creature equips nothing (CR 301.5c). */
    private val strider = Cards.invent("M14Sweep Strider", "{3}", "Artifact Creature — Equipment Construct", "Equipped creature gets +3/+3.\nEquip {2}", "2/2")
    private val blademaster = Cards.invent("M14Sweep Blademaster", "{3}{W}", "Creature — Angel",
        "When this creature enters, you may attach any number of Auras and Equipment you control to it.", "3/3")
    private val acres = Cards.invent("M14Sweep Acres", "{W}", "Enchantment — Aura", "Enchant land\nEnchanted land has \"{T}: You gain 1 life.\"")

    // CR 608.2d, 701.3a, b: Auras and Equipment together, only those that can be attached to it
    @Test
    fun ofAurasAndEquipmentOnlyThoseThatFitAreOffered() = scenario {
        alice.battlefield("Forest", bear, girdle, strider)
        alice.battlefield(acres, veil)
        attach(acres, "Forest")
        attach(veil, bear)
        entersAndMay(blademaster)
        assertEquals(setOf(card(girdle), card(veil)), offered())
    }

    private val gambit = Cards.invent("M14Sweep Gambit", "{3}{R}", "Sorcery", "Create two 2/2 red Rebel creature tokens. They gain haste until end of turn. " +
        "For each of those tokens, you may attach an Equipment you control to it.")

    // CR 608.2d, 701.3a: also where another sentence stands between the tokens and the attaching
    @Test
    fun forEachOfTheTokensOnlyEquipmentThatFitsIsOffered() = scenario {
        alice.battlefield(girdle, strider)
        enters(gambit)
        if (pending is Decision.May) answer(Answer.YesNo(true))
        assertEquals(setOf(card(girdle)), offered())
    }

    // ---- a2. An action on all of a group is carried out also when the group is empty: it can be chosen (CR 118.12, 608.2d, 701.24d)

    /** Those of [texts], cast as sorceries after [setUp], that don't ask "you may …", or once answered yes don't make Alice draw a card and [did]. */
    private fun notDone(texts: List<String>, did: Scenario.() -> Boolean = { true }, setUp: Scenario.() -> Unit = {}): List<String> = texts.filterNot { text ->
        var done = false
        scenario {
            libraries()
            setUp()
            enters(Cards.invent("M14Sweep Probe ${text.hashCode()}", "{1}{W}", "Sorcery", text))
            if (pending is Decision.May) {
                answer(Answer.YesNo(true))
                resolveAll()
                notAsked()
                done = state.cardsIn(Zone.Hand, alice.id).size == 1 && did()
            }
        }
        done
    }

    // CR 118.12, 701.9a: a hand without cards is discarded all the same
    @Test
    fun anEmptyHandMayBeDiscarded() {
        assertEquals(emptyList(), notDone(listOf(
            "You may discard your hand. If you do, draw a card.",
            "You may discard your hand and draw a card.",
            "You may exile your hand. If you do, draw a card.")))
    }

    // CR 118.12, 608.2f: and so with all of what isn't there
    @Test
    fun allOfNoneMayBeActedOn() {
        assertEquals(emptyList(), notDone(listOf(
            "You may sacrifice all artifacts you control. If you do, draw a card.",
            "You may destroy all artifacts. If you do, draw a card.",
            "You may exile all creatures. If you do, draw a card.",
            "You may return all artifacts you control to their owner's hand. If you do, draw a card.",
            "You may exile all cards from your graveyard. If you do, draw a card.",
            "You may put a +1/+1 counter on each creature you control. If you do, draw a card.",
            "You may untap all creatures you control. If you do, draw a card.",
            "You may tap all untapped creatures. If you do, draw a card.",
            "You may tap all untapped creatures. When you do, draw a card.")))
    }

    // CR 118.12, 701.26a, b: all are untapped, or tapped, as far as they aren't already
    @Test
    fun allMayBeUntappedWhateverIsUntappedAlready() {
        listOf(emptyList(), listOf(bear), listOf(bear, ox)).forEach { tapped ->
            listOf("untap" to false, "tap" to true).forEach { (word, after) ->
                assertEquals(emptyList(), notDone(listOf("You may $word all creatures. If you do, draw a card."),
                    did = { listOf(bear, ox).all { state.objOrThrow(card(it)).tapped == after } },
                    setUp = { listOf(bear, ox).forEach { alice.battlefield(it, tapped = it in tapped) } }), "$tapped tapped")
            }
        }
    }

    // CR 101.2, 608.2d: what an effect keeps from being done to each of them stays impossible
    @Test
    fun countersThatNoneOfThemCanHaveArentAskedAbout() = scenario {
        libraries()
        alice.battlefield(stillness, bear)
        enters(Cards.invent("M14Sweep Nurturing", "{1}{W}", "Sorcery", "You may put a +1/+1 counter on each creature you control. If you do, draw a card."))
        notAsked()
        expect { alice.hand.size shouldBe 0 }
    }

    // nothing is done and nothing reads the answer: not asked
    @Test
    fun doingNothingWithNothingAfterItIsntAskedAbout() = scenario {
        enters(Cards.invent("M14Sweep Breaking", "{1}{W}", "Sorcery", "You may destroy all artifacts."))
        notAsked()
    }

    // CR 118.3, 608.2d: a card, or a number of them, that isn't there can't be discarded or exiled
    @Test
    fun aNumberOfCardsThatArentThereIsntAskedAbout() {
        listOf("You may discard a card. If you do, you gain 3 life.", "You may discard two cards. If you do, you gain 3 life.",
            "You may exile the top card of your library. If you do, you gain 3 life.",
            "You may exile a card from your graveyard. If you do, you gain 3 life.").forEachIndexed { i, text ->
            scenario {
                enters(Cards.invent("M14Sweep Number $i", "{1}{W}", "Sorcery", text))
                notAsked()
                expect { alice.life shouldBe 20 }
            }
        }
    }

    private val reset = Cards.invent("M14Sweep Reset", "{2}{U}", "Sorcery",
        "Each player may shuffle their hand and graveyard into their library, then each player who does draws seven cards.")

    // CR 701.24d, 101.4: each player may, whatever they have (3 players)
    @Test
    fun eachPlayerMayShuffleInNothing() = scenario(players = 3) {
        players.forEach { p -> p.library("Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island") }
        bob.hand(bear)
        enters(reset)
        listOf(true, false, true).forEach { yes -> asked(); answer(Answer.YesNo(yes)) }
        expect { alice.hand.size shouldBe 7; bob.hand.size shouldBe 1; carol.hand.size shouldBe 7 }
    }

    /** "Choose one: [first], or draw a card." chosen as it resolves. */
    private fun eitherOr(name: String, first: Effect) = sorcery(name, Instructions(steps = listOf(
        Step.Choose(Choice.Option(listOf("first", "draw")), bind = "chosen", chooser = Players.You),
        Step.If(Condition.Chose("chosen", "first"), then = listOf(Step.Do(first)),
            otherwise = listOf(Step.Do(Effect.Draw(Players.You, Value.Fixed(1))))))))
    private val artifacts = Objects.Each(ObjectFilter.And(listOf(ObjectFilter.Type(arcanum.api.CardTypeRef.Literal(CardType.Artifact)),
        ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent))))
    private val cardsIn = { zone: Zone -> Objects.Each(ObjectFilter.And(listOf(ObjectFilter.InZone(zone), ObjectFilter.OwnedBy(arcanum.api.PlayerFilter.You)))) }

    // CR 608.2d: of options too, one done to all of a group is offered whatever is in it; one done to a card there isn't, or two, isn't
    @Test
    fun anOptionDoneToAllOfNoneIsOffered() {
        listOf(Effect.Destroy(artifacts), Effect.Sacrifice(artifacts, by = Players.You), Effect.Tap(artifacts), Effect.Untap(artifacts),
            Effect.Move(cardsIn(Zone.Graveyard), Destination(Zone.Exile)),
            Effect.Discard(Players.You, Value.Fixed(1), ObjectFilter.Any, objects = cardsIn(Zone.Hand)),
            Effect.PutCounters(artifacts, arcanum.api.CounterKind.PowerToughness(1, 1), Value.Fixed(1)),
            Effect.RemoveCounters(artifacts, null, Value.Fixed(1)),
            Effect.DealDamage(Recipients(objects = artifacts), Value.Fixed(1), Objects.Self),
        ).forEachIndexed { i, effect ->
            scenario {
                libraries()
                enters(eitherOr("M14Sweep Either $i", effect))
                assertEquals(listOf("first", "draw"), (pending as? Decision.ChooseOption)?.options, "$effect")
                answer(Answer.Option("first"))
                notAsked()
                expect { alice.hand.size shouldBe 0 }
            }
        }
        listOf(Effect.Discard(Players.You, Value.Fixed(1), ObjectFilter.Any), Effect.Tap(Objects.Self)).forEachIndexed { i, effect ->
            scenario {
                libraries()
                enters(eitherOr("M14Sweep Or $i", effect))
                notAsked()
                expect { alice.hand.size shouldBe 1 }
            }
        }
    }

    // ---- c. Attached to one of several, as it enters or is created (CR 301.5c, 303.4d)

    private val soldier = FaceDefinition("Soldier Token", types = listOf(CardType.Creature), subtypes = listOf(Subtype("Soldier")),
        power = arcanum.api.PrintedNumber.Fixed(1), toughness = arcanum.api.PrintedNumber.Fixed(1))
    private val makesSoldier = Step.Do(Effect.CreateToken(TokenSpec.Defined(soldier), Value.Fixed(1), Players.You, bind = "soldier"))
    private val toSoldier = Recipients(objects = Objects.Bound("soldier"))
    private fun sorcery(name: String, instructions: Instructions): String = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name,
        ManaCost.parse("{W}"), types = listOf(CardType.Sorcery), abilities = listOf(Ability.Spell(instructions))))))
    /** "Create a 1/1 Soldier creature token, then create a Monster Role token attached to it." */
    private val casting = sorcery("M14Sweep Casting", Instructions(steps = listOf(makesSoldier,
        Step.Do(Effect.CreateToken(TokenSpec.Predefined("Monster Role"), Value.Fixed(1), Players.You, attachedTo = toSoldier)))))
    /** "Create a 1/1 Soldier creature token, then return target Aura or Equipment card from your graveyard to the battlefield attached to it." */
    private val outfitting = sorcery("M14Sweep Outfitting", Instructions(
        targets = listOf(TargetSlot("card", TargetKind.Objects(arcanum.api.ObjectFilter.InZone(Zone.Graveyard)), Value.Fixed(1), Value.Fixed(1))),
        steps = listOf(makesSoldier, Step.Do(Effect.Move(Objects.Target("card"), Destination(Zone.Battlefield, attachedTo = toSoldier))))))

    // CR 303.4d: two Soldiers and two Roles: each Role's controller chooses which Soldier it goes to
    @Test
    fun aTokenCreatedAttachedToOneOfTwoGoesToTheOneChosen() = scenario {
        alice.battlefield(litters)
        enters(casting)
        val soldiers = tokens("Soldier Token")
        assertEquals(2, soldiers.size)
        assertEquals(soldiers.toSet(), offered())
        answer(Answer.Objects(listOf(soldiers.last())))
        assertEquals(soldiers.toSet(), offered())
        answer(Answer.Objects(listOf(soldiers.first())))
        notAsked()
        assertEquals(setOf<TargetRef?>(TargetRef.Object(soldiers.first()), TargetRef.Object(soldiers.last())), tokens("Monster").map { attachedTo(it) }.toSet())
    }

    // CR 303.4d, 301.5c: likewise a card put onto the battlefield attached; one Soldier: nothing to choose
    @Test
    fun aCardPutThereAttachedToOneOfTwoGoesToTheOneChosen() {
        listOf(veil, girdle).forEach { attachment ->
            scenario {
                alice.battlefield(litters)
                alice.graveyard(attachment)
                alice.hand(outfitting)
                alice.castsWithoutCosts(outfitting, attachment)
                resolveAll()
                val soldiers = tokens("Soldier Token")
                assertEquals(soldiers.toSet(), offered())
                answer(Answer.Objects(listOf(soldiers.last())))
                assertEquals(TargetRef.Object(soldiers.last()), attachedTo(card(attachment, zone = Zone.Battlefield)))
            }
            scenario {
                alice.graveyard(attachment)
                alice.hand(outfitting)
                alice.castsWithoutCosts(outfitting, attachment)
                resolveAll()
                notAsked()
                assertEquals(TargetRef.Object(tokens("Soldier Token").single()), attachedTo(card(attachment, zone = Zone.Battlefield)))
            }
        }
    }

    // CR 303.4i, 301.5e: attached to none of them: the Aura stays in the graveyard, the Equipment creature enters unattached
    @Test
    fun aCardThatFitsNoneOfTwoIsntAskedAbout() {
        listOf(acres to Zone.Graveyard, strider to Zone.Battlefield).forEach { (attachment, there) ->
            scenario {
                alice.battlefield(litters, "Forest")
                alice.graveyard(attachment)
                alice.hand(outfitting)
                alice.castsWithoutCosts(outfitting, attachment)
                resolveAll()
                notAsked()
                expect { attachment.zone shouldBe there }
                assertNull(attachedTo(card(attachment)))
            }
        }
    }

    // ---- d. What an effect says of the token goes for each of two

    private val nightmare = Cards.invent("M14Sweep Nightmare", "{3}{B}", "Sorcery",
        "Create an X/X black Nightmare Horror creature token, where X is half your life total, rounded up. It deals X damage to you.")
    private val firecracker = Cards.invent("M14Sweep Firecracker", "{1}{R}", "Sorcery", "Create a 1/1 red Goblin creature token. It deals 1 damage to each opponent.")

    // CR 614.1a, 608.2c, 120.1: "it" is each of the tokens made: each deals its damage, as one event
    @Test
    fun eachOfTwoTokensDealsTheDamage() {
        scenario(players = 3) {
            alice.battlefield(litters)
            enters(firecracker)
            assertEquals(2, tokens("Goblin Token").size)
            expect { alice.life shouldBe 20; bob.life shouldBe 18; carol.life shouldBe 18 }
        }
        scenario {
            enters(nightmare)
            expect { alice.life shouldBe 10 }
        }
    }
}
