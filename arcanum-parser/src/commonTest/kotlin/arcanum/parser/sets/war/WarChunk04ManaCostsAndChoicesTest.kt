package arcanum.parser.sets.war

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.drawCards
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import arcanum.parser.cube.thisWayAsItWas
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/**
 * War of the Spark chunk 04: mana of different colours (CR 106.1a) and a planeswalker-only rider (CR 106.6); a look at the top card kept or
 * put on the bottom (CR 401.4); a card exiled face down that may be cast as a creature spell (CR 406.3, 601.3); a land that becomes a
 * legendary creature with a new name (CR 205.1b, 205.4, 612.8); spells that cost more (CR 601.2f); damage prevented to and by a permanent
 * (CR 615.1) or redirected to a chosen one (CR 614.9); targets chosen in graveyards and a choice an opponent makes (CR 115.1, 608.2d); a copy
 * with new targets of a spell then returned (CR 707.10c); counters as it enters and when loyalty counters are put (CR 614.1c, 122.6).
 */
class WarChunk04ManaCostsAndChoicesTest {
    private val pw: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val differentColors: ManaKind = ManaKind.Choose(n(2), combination = true, different = true)

    // CR 401.4 (the bottom of the library), 701.20a (reveal), 608.2c ("If you don't put the card into your hand" after the optional put)
    @Test
    fun thornwoodGrizzly() = card(
        name = "Thornwood Grizzly",
        cost = "{2}{G}",
        type = "Creature — Bear Spirit",
        pt = "2/3",
        text = "{3}{G}: Look at the top card of your library. If it's a creature or planeswalker card, you may reveal it and put it into your hand. " +
            "If you don't put the card into your hand, put it on the bottom of your library.",
    ) parsesTo abilities(
        activated(manaCost("{3}{G}"),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You, bind = "top")),
            ifThen(Condition.ObjectMatches(Objects.Bound("top"), or(creature, pw)),
                Step.Pay(steps = listOf(doing(Effect.Reveal(Objects.Bound("top"))), move(Objects.Bound("top"), Zone.Hand).thisWayAsItWas("put into hand this way")), payer = Players.You, bind = "kept")),
            ifThen(Condition.Not(Condition.NonEmpty("put into hand this way")), move(Objects.Bound("top"), Zone.Library, position = -1))),
    )

    // CR 702.8a (as though they had flash); CR 611.2b (until your next turn); CR 406.3 (a face-down exiled card the player who
    // exiled it may look at), 601.3 (cast only as a creature spell), 400.7 (for as long as it stays in exile), 401.4 (the rest in any order)
    @Test
    fun sylviWardenOfTheWilds() {
        val exiled = Objects.Bound("exiled")
        card(
            name = "Sylvi, Warden of the Wilds",
            cost = "{2}{G}",
            type = "Legendary Planeswalker — Vivien",
            loyalty = "4",
            text = """
                You may cast creature spells as though they had flash.
                [+1]: Until your next turn, up to one target creature gains reach and vigilance.
                [−2]: Look at the top three cards of your library. Exile one face down and put the rest on the bottom of your library in any order. For as long as it remains exiled, you may cast it if it's a creature spell.
            """,
        ) parsesTo abilities(
            Ability.Static(listOf(Mechanic.CastAsThoughFlash(and(creature, spellFilter))), affects = Affected.Players(Players.You)),
            loyalty(1, doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Reach, Keyword.Vigilance))),
                Affected.Objects(target("creature")), Duration.UntilYourNextTurn)),
                targets = listOf(slot("creature", creature, min = 0))),
            loyalty(-2,
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
                doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayLookAt(exiled)), Affected.Players(Players.You), Duration.Indefinitely)),
                move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, resultingSpell = creature, holder = PlayerFilter.You)),
                    Affected.Objects(whileExiled()), Duration.Indefinitely))),
        )
    }

    // CR 613.1f (a granted ability), 605.1a (a mana ability), 122.1 (+1/+1 counters)
    @Test
    fun lanQiuWildgrower() = card(
        name = "Lan Qiu, Wildgrower",
        cost = "{2}{G}",
        type = "Legendary Planeswalker — Yanggu",
        loyalty = "3",
        text = """
            Each creature you control with a +1/+1 counter on it has "{T}: Add one mana of any color."
            [−1]: Put a +1/+1 counter on target creature.
        """,
    ) parsesTo abilities(
        static(has(activated(cost(tap), add(ManaKind.Choose(n(1))))), affects = Objects.Each(and(creature, you, ObjectFilter.HasCounter(p1p1, 1)))),
        loyalty(-1, counters(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 106.1a: two mana, no two of the same colour; CR 614.1c (enters tapped)
    @Test
    fun mindfireUrn() = card(
        name = "Mindfire Urn",
        cost = "{4}",
        type = "Artifact",
        text = """
            This artifact enters tapped.
            {T}: Add two mana of different colors.
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), add(differentColors)),
    )

    // CR 106.1a, 605.1a (a mana ability with a sacrifice cost), 603.6a
    @Test
    fun guildpactOrb() = card(
        name = "Guildpact Orb",
        cost = "{2}",
        type = "Artifact",
        text = """
            When this artifact enters, draw a card.
            {2}, {T}, Sacrifice this artifact: Add two mana of different colors.
        """,
    ) parsesTo abilities(
        whenThisEnters(drawCards(1)),
        activated(cost(mana("{2}"), tap, sacrificeSelf), add(differentColors)),
    )

    // CR 106.1a, 106.6 (mana spendable only on planeswalker spells), 601.2 (a cast trigger)
    @Test
    fun planarLighthouse() = card(
        name = "Planar Lighthouse",
        cost = null,
        type = "Land",
        text = """
            Whenever you cast a planeswalker spell, you gain 1 life.
            {T}: Add {C}.
            {1}, {T}: Add two mana of different colors. Spend this mana only to cast planeswalker spells.
        """,
    ) parsesTo abilities(
        triggered(youCast(pw), gainLife(1)),
        tapForColorless,
        activated(cost(mana("{1}"), tap), doing(Effect.AddMana(ManaProduction(differentColors, restriction = and(spellFilter, pw)), Players.You))),
    )

    // CR 205.1b (still a land: it keeps its types), 205.4 (legendary), 612.8 (it has that name only), 611.2a (for good), 122.1
    @Test
    fun awakeningOfTheCityroot() = card(
        name = "Awakening of the Cityroot",
        cost = "{3}{G}{G}",
        type = "Instant",
        text = "Put nine +1/+1 counters on target land you control. It becomes a legendary 0/0 Elemental creature with haste named Vitu-Ghazi. " +
            "It's still a land.",
    ) parsesTo abilities(
        spell(
            counters(target("land"), 9),
            doing(Effect.ApplyMechanics(listOf(
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental"))),
                    addSupertypes = listOf(Supertype.Legendary)),
                Mechanic.SetPowerToughness(n(0), n(0)),
                has(Keyword.Haste),
                Mechanic.SetName("Vitu-Ghazi"),
            ), Affected.Objects(target("land")), Duration.Indefinitely)),
            targets = listOf(slot("land", and(land, you))),
        ),
    )

    // CR 601.2f (spells of any of three types cost more), 615.1 (damage to it and by it prevented), 611.2b (until your next turn)
    @Test
    fun dalvoHandOfOrder() {
        val it = ObjectFilter.Is(target("permanent"))
        card(
            name = "Dalvo, Hand of Order",
            cost = "{2}{W/U}",
            type = "Legendary Planeswalker — Dovin",
            loyalty = "5",
            text = """
                Artifact, instant, and sorcery spells your opponents cast cost {1} more to cast.
                [−1]: Until your next turn, prevent all damage that would be dealt to and dealt by target permanent an opponent controls.
            """,
        ) parsesTo abilities(
            static(Mechanic.CostChange(and(or(artifact, instant, sorcery), spellFilter, opponents), CostChange.More(ManaCost.parse("{1}")!!, n(1)))),
            loyalty(-1, doing(Effect.ApplyMechanics(listOf(
                Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = it))),
                Mechanic.Prevention(EventPattern.Damage(it, RecipientFilter(objects = ObjectFilter.Any, players = PlayerFilter.Any))),
            ), null, Duration.UntilYourNextTurn)), targets = listOf(slot("permanent", and(permanentFilter, opponents)))),
        )
    }

    // CR 601.2f, 115.1 (a spell that targets any of them costs more); CR 111.1, 701.9a (draw, then discard)
    @Test
    fun kesmiraVeiledMentor() = card(
        name = "Kesmira, Veiled Mentor",
        cost = "{3}{U}",
        type = "Legendary Planeswalker — Kasmina",
        loyalty = "5",
        text = """
            Spells your opponents cast that target a creature or planeswalker you control cost {2} more to cast.
            [−2]: Create a 2/2 blue Wizard creature token. Draw a card, then discard a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.And(listOf(spellFilter, opponents,
            ObjectFilter.Targets(objects = Objects.Each(and(or(creature, pw), you))))), CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
        loyalty(-2, create(creatureToken("Wizard", listOf(Color.Blue), 2, 2)), draw(1), discard(1)),
    )

    // CR 115.1 (targets in any graveyard, any number), 120.3 (damage to you), 202.3 (mana value), 608.2b (only the legal targets)
    @Test
    fun summonTheDeathlessHost() {
        val cards = target("cards")
        card(
            name = "Summon the Deathless Host",
            cost = "{4}{B}{B}",
            type = "Sorcery",
            text = "Choose any number of target creature and/or planeswalker cards in graveyards. Summon the Deathless Host deals damage to you equal " +
                "to the total mana value of those cards. Put them onto the battlefield under your control.",
        ) parsesTo abilities(
            spell(
                damage(Value.Of(NumericProperty.ManaValue, cards, Combine.Total), Recipients(players = Players.You)),
                move(cards, Zone.Battlefield, controller = Players.You),
                targets = listOf(slot("cards", and(or(creature, pw), inZone(Zone.Graveyard)), min = 0, max = null)),
            ),
        )
    }

    // CR 115.1, 608.2d (an opponent chooses; with several opponents, the caster picks which), 608.2b, 608.2m (exiled as it resolves, it
    // still resolves fully and isn't put into the graveyard, 608.2n)
    @Test
    fun surrenderToDarkness() {
        val cards = target("cards")
        card(
            name = "Surrender to Darkness",
            cost = "{2}{B}",
            type = "Sorcery",
            text = """
                Choose up to four target cards in your graveyard. If you control a Bolas planeswalker, return those cards to your hand. Otherwise, an opponent chooses two of them. Leave the chosen cards in your graveyard and put the rest into your hand.
                Exile Surrender to Darkness.
            """,
        ) parsesTo abilities(
            spell(
                ifThen(Condition.Exists(and(sub("Bolas"), pw, you), 1), move(cards, Zone.Hand), otherwise = listOf(
                    Step.Choose(Choice.Objects(ObjectFilter.Any, n(2), n(2), from = cards), bind = "chosen", chooser = Players.Each(PlayerFilter.Opponent)),
                    move(Objects.Except(cards, Objects.Bound("chosen")), Zone.Hand))),
                move(Objects.Self, Zone.Exile),
                targets = listOf(slot("cards", inYourGraveyard(cardFilter), min = 0, max = 4)),
            ),
        )
    }

    // CR 707.10c (new targets for the copy, chosen as it is made), 608.2c (then the spell returns to its owner's hand)
    @Test
    fun spellturnReversal() = card(
        name = "Spellturn Reversal",
        cost = "{U}{U}",
        type = "Instant",
        text = "Copy target instant or sorcery spell, then return it to its owner's hand. You may choose new targets for the copy.",
    ) parsesTo abilities(
        spell(
            doing(Effect.CopySpell(target("spell"), controller = Players.You, newTargets = true)),
            move(target("spell"), Zone.Hand),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter))),
        ),
    )

    // CR 614.1c, 614.12 (counters as it enters, counted then), 122.6 (loyalty counters put, a planeswalker entering with them too), 603.2c
    // (one or more on planeswalkers you control: one occurrence for the whole event)
    @Test
    fun lifeweaveHydra() = card(
        name = "Lifeweave Hydra",
        cost = "{3}{G}{U}",
        type = "Creature — Hydra Mutant",
        pt = "4/4",
        text = """
            Trample
            This creature enters with a +1/+1 counter on it for each loyalty counter on planeswalkers you control.
            Whenever one or more loyalty counters are put on planeswalkers you control, put that many +1/+1 counters on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        entersWith(p1p1, Value.Of(NumericProperty.Counters(CounterKind.Loyalty), Objects.Each(and(pw, you)), Combine.Total)),
        Ability.Triggered(Trigger.On(listOf(EventPattern.CountersPut(and(pw, you), CounterKind.Loyalty)), oneOrMore = true, acrossHolders = true),
            Instructions(steps = listOf(counters(Objects.Self, Value.EventAmount)))),
    )

    // CR 508.1m, 603.2 (an attack trigger), 608.2c (the power counted after the counter is put), 111.1
    @Test
    fun grenkoBackAlleyBoss() = card(
        name = "Grenko, Back Alley Boss",
        cost = "{2}{R}",
        type = "Legendary Creature — Goblin",
        pt = "1/2",
        text = "Whenever Grenko attacks, put a +1/+1 counter on it, then create a number of 1/1 red Goblin creature tokens equal to Grenko's power.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            counters(Objects.Self),
            create(creatureToken("Goblin", listOf(Color.Red), 1, 1), Value.Of(NumericProperty.Power, Objects.Self, Combine.Single))),
    )

    // CR 614.9 (damage redirected, to you as well), 608.2d (chosen as it resolves), 611.2a (this turn); the "(if it's still on the battlefield)"
    // is reminder text: damage can only be dealt to a permanent on the battlefield (CR 120.1)
    @Test
    fun guardiansSacrifice() = card(
        name = "Guardian's Sacrifice",
        cost = "{W}",
        type = "Instant",
        text = "Choose a creature or planeswalker you control. All damage that would be dealt this turn to you and permanents you control is dealt " +
            "to the chosen permanent instead (if it's still on the battlefield).",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(or(creature, pw), you), n(1), n(1)), bind = "chosen", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(permanentFilter, you), players = PlayerFilter.You)),
                modify = listOf(Modification.ChangeRecipient(Recipients(objects = Objects.Bound("chosen")))))), null, Duration.EndOfTurn)),
        ),
    )

    // The same redirection made by an Aura's enters trigger (Saving Grace, read since this chunk): CR 614.9 (to you as well), 608.2h (the
    // creature enchanted as the ability resolves, fixed then: still after the Aura has left or moved), 611.2a (this turn)
    @Test
    fun shelteringMercy() = card(
        name = "Sheltering Mercy",
        cost = "{W}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature you control
            When this Aura enters, all damage that would be dealt this turn to you and permanents you control is dealt to enchanted creature instead.
            Enchanted creature gets +0/+3.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(and(creature, you)),
        triggered(entersSelf,
            Step.Bind(enchanted, "redirectedTo"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(permanentFilter, you), players = PlayerFilter.You)),
                modify = listOf(Modification.ChangeRecipient(Recipients(objects = Objects.Bound("redirectedTo")))))), null, Duration.EndOfTurn))),
        static(pt(0, 3), affects = enchanted),
    )
}
