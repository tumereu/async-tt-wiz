package arcanum.parser.sets.xln

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectCategory
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN chunk 04: the chunk's new wordings (blocking or blocked by, "do the same for", piles of exiled cards, three Pirates' combat damage,
 * two target players' life totals, a third of their life, opponents' searches and payments, a cast trigger revealing X cards). */
class XlnChunk04EffectsTest {
    private val chosenType: ObjectFilter = ObjectFilter.Sub(SubtypeRef.Remembered("type"))
    private val chosenTypeAsEnters = Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", chooser = Players.You, remember = true)))))),
        affects = Affected.Objects(Objects.Self))

    // CR 509.1h ("blocking or blocked by it": either relation with this creature, the damage source), 702.20b (vigilance: it attacks untapped
    // and can still pay {T})
    @Test
    fun steadfastArmasaur() = card(
        name = "Stalwart Brontodon",
        cost = "{3}{W}",
        type = "Creature — Dinosaur",
        pt = "2/3",
        text = """
            Vigilance
            {1}{W}, {T}: This creature deals damage equal to its toughness to target creature blocking or blocked by it.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        activated(cost(mana("{1}{W}"), tap),
            damage(toughness(Objects.Self), toObjects(target("creature"))),
            targets = listOf(slot("creature", and(creature, or(ObjectFilter.Blocking(Objects.Self), ObjectFilter.BlockedBy(Objects.Self)))))),
    )

    // CR 606.4 (loyalty abilities), 107.3m (−X: X announced as it is activated), 601.2d (the damage divided as the targets are chosen),
    // 120.1 and 615.1a (only the creatures this damage was actually dealt to can't block), 509.1b
    @Test
    fun huatliWarriorPoet() = card(
        name = "Itzel, Sun Poet",
        cost = "{3}{R}{W}",
        type = "Legendary Planeswalker — Huatli",
        loyalty = "3",
        text = """
            [+2]: You gain life equal to the greatest power among creatures you control.
            [0]: Create a 3/3 green Dinosaur creature token with trample.
            [−X]: Itzel deals X damage divided as you choose among any number of target creatures. Creatures dealt damage this way can't block this turn.
        """,
    ) parsesTo abilities(
        loyalty(2, doing(Effect.GainLife(Players.You, Value.Of(NumericProperty.Power, Objects.Each(creatureYouControl), Combine.Greatest)))),
        loyalty(0, create(creatureToken("Dinosaur", listOf(Color.Green), 3, 3, abilities = listOf(Keyword.Trample)))),
        Ability.Activated(cost(CostPart.Loyalty(Value.Times(Value.Announced(name = "X"), -1))), Instructions(
            announced = listOf("X"),
            targets = listOf(slot("creatures", creature, min = 0, max = null).copy(divided = Value.Announced("X"))),
            steps = listOf(
                doing(Effect.DealDamage(toObjects(target("creatures")), Value.DividedShare, Objects.Self, postBind = "damaged")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.CantBlock(ObjectFilter.Any)),
                    Affected.Objects(Objects.Where(Objects.Bound("damaged"), creature)), Duration.EndOfTurn)))), anyTime),
    )

    // CR 608.2c (one return after the other, each card chosen as its part happens: a Pirate Vampire returned as the Pirate isn't there for the
    // Vampire), 609.3 (no such card: that part does nothing)
    @Test
    fun grimCaptainsCall() = card(
        name = "Dread Captain's Summons",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Return a Pirate card from your graveyard to your hand, then do the same for Vampire, Dinosaur, and Merfolk.",
    ) parsesTo abilities(
        spell(*listOf("Pirate", "Vampire", "Dinosaur", "Merfolk").flatMap { type ->
            listOf(
                Step.Choose(Choice.Objects(inYourGraveyard(sub(type)), n(1), n(1)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Hand))
        }.toTypedArray()),
    )

    // CR 115.1 (up to five targets, from any graveyards), 400.7 ("those cards" are the cards exiled), 700.3 (an opponent you choose separates
    // them; you choose a pile), 110.2a (under your control), 400.3 (the rest to their owners' graveyards)
    @Test
    fun boneyardParley() = card(
        name = "Ossuary Negotiation",
        cost = "{5}{B}{B}",
        type = "Sorcery",
        text = "Exile up to five target creature cards from graveyards. An opponent separates those cards into two piles. Put all cards from the pile of your choice onto the battlefield under your control and the rest into their owners' graveyards.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Move(target("cards"), Destination(Zone.Exile), postBind = "exiled")),
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            doing(Effect.SeparatePiles(Objects.Bound("exiled"), separator = Players.Bound("opponent"), chooser = Players.You,
                chosenBind = "chosen pile", otherBind = "other pile")),
            doing(Effect.Move(Objects.Bound("chosen pile"), Destination(Zone.Battlefield, controller = Players.You))),
            doing(Effect.Move(Objects.Bound("other pile"), Destination(Zone.Graveyard))),
            targets = listOf(slot("cards", and(creature, inZone(Zone.Graveyard)), min = 0, max = 5))),
    )

    // CR 120.1, 510.2 (combat damage dealt to that player this turn by three different Pirates, each counted once however often it dealt
    // damage, whoever controlled it), 613.1b (a control change with no end), 513.1 (your end step)
    @Test
    fun admiralBeckettBrass() {
        val dealtByThreePirates = PlayerFilter.Where(Condition.HappenedThisTurn(EventPattern.Damage(sub("Pirate"),
            RecipientFilter(players = PlayerFilter.Is(Players.Tested)), combat = true), atLeast = 3, measure = Measure.Sources))
        card(
            name = "Commodore Vane Halyard",
            cost = "{1}{U}{B}{R}",
            type = "Legendary Creature — Human Pirate",
            pt = "3/3",
            text = """
                Other Pirates you control get +1/+1.
                At the beginning of your end step, gain control of target nonland permanent controlled by a player who was dealt combat damage by three or more Pirates this turn.
            """,
        ) parsesTo abilities(
            static(pt(1, 1), affects = Objects.Each(and(another, sub("Pirate"), you))),
            triggered(yourEndStep,
                doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("permanent")), Duration.Indefinitely)),
                targets = listOf(slot("permanent", and(nonland, permanentFilter, ObjectFilter.ControlledBy(dealtByThreePirates))))),
        )
    }

    // CR 606.4; 115.1 (up to three targets), 613.1b (a control change with no end)
    @Test
    fun jaceIngeniousMindMage() = card(
        name = "Ondrej, Lucid Mind-Mage",
        cost = "{4}{U}{U}",
        type = "Legendary Planeswalker — Jace",
        loyalty = "5",
        text = """
            [+1]: Draw a card.
            [+1]: Untap all creatures you control.
            [−9]: Gain control of up to three target creatures.
        """,
    ) parsesTo abilities(
        loyalty(1, draw(1)),
        loyalty(1, untapIt(Objects.Each(creatureYouControl))),
        loyalty(-9, doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creatures")), Duration.Indefinitely)),
            targets = listOf(slot("creatures", creature, min = 0, max = 3))),
    )

    // CR 115.3 (one instance of "target": two different players), 701.12c (each gains or loses life to the other's previous total), 608.2d
    // (the "may" is chosen as it resolves)
    @Test
    fun axisOfMortality() = card(
        name = "Fulcrum of Fates",
        cost = "{4}{W}{W}",
        type = "Enchantment",
        text = "At the beginning of your upkeep, you may have two target players exchange life totals.",
    ) parsesTo abilities(
        triggered(yourUpkeep,
            Step.May(listOf(doing(Effect.ExchangeLife(Players.Target("player"), Players.Target("other player")))), Players.You),
            targets = listOf(targetPlayer, targetPlayer.copy(name = "other player", distinctFrom = listOf("player")))),
    )

    // CR 107.3 (X counters), 205.1b ("It's still a land": the creature type is added), 613.4b (a 0/0 base the counters raise), 122.1a
    @Test
    fun wakerOfTheWilds() = card(
        name = "Rouser of the Thicket",
        cost = "{2}{G}{G}",
        type = "Creature — Merfolk Shaman",
        pt = "3/3",
        text = "{X}{G}{G}: Put X +1/+1 counters on target land you control. That land becomes a 0/0 Elemental creature with haste. It's still a land.",
    ) parsesTo abilities(
        Ability.Activated(manaCost("{X}{G}{G}"), Instructions(
            announced = listOf("X"),
            targets = listOf(slot("land", and(land, you))),
            steps = listOf(
                counters(target("land"), Value.Announced("X")),
                doing(Effect.ApplyMechanics(listOf(
                    Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                    Mechanic.SetPowerToughness(n(0), n(0)), has(Keyword.Haste)), Affected.Objects(target("land")), Duration.Indefinitely)))), anyTime),
    )

    // CR 107.1a (rounded up), 101.4 and 608.2e (each player loses a third of their own life total, all at once)
    @Test
    fun direFleetRavager() = card(
        name = "Grim Fleet Despoiler",
        cost = "{3}{B}{B}",
        type = "Creature — Orc Pirate Wizard",
        pt = "4/4",
        text = """
            Menace, deathtouch
            When this creature enters, each player loses a third of their life, rounded up.
        """,
    ) parsesTo abilities(
        Keyword.Menace, Keyword.Deathtouch,
        triggered(entersSelf, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", listOf(
            doing(Effect.LoseLife(Players.Bound("player"), Value.Quotient(Value.LifeOf(Players.Bound("player")), 3, roundUp = true)))), together = true)),
    )

    // CR 115.3 (two instances of "target": the same Merfolk may be chosen for both and gets both counters), 115.1 (up to one)
    @Test
    fun riverHeraldsBoon() = card(
        name = "Stream Heralds' Gift",
        cost = "{1}{G}",
        type = "Instant",
        text = "Put a +1/+1 counter on target creature and a +1/+1 counter on up to one target Merfolk.",
    ) parsesTo abilities(
        spell(counters(target("creature")), counters(target("Merfolk")),
            targets = listOf(slot("creature", creature), slot("Merfolk", sub("Merfolk"), min = 0))),
    )

    // CR 101.4 (each opponent decides and searches in turn order, then the lands enter), 110.2a (each under the control of the player who put it
    // there), 701.23
    @Test
    fun oldGrowthDryads() {
        val opponent = Players.Bound("opponent")
        card(
            name = "Elder-Grove Dryads",
            cost = "{G}",
            type = "Creature — Dryad",
            pt = "3/3",
            text = "When this creature enters, each opponent may search their library for a basic land card, put it onto the battlefield tapped, then shuffle.",
        ) parsesTo abilities(
            triggered(entersSelf, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
                Step.May(player = opponent, steps = listOf(
                    doing(Effect.Search(opponent, basicLand(), max = n(1), bind = "found", searcher = opponent, zones = listOf(Zone.Library))),
                    doing(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield, tapped = true))),
                    doing(Effect.Shuffle(opponent))))))),
        )
    }

    // CR 701.23 (searching zones of your choice: shuffle only a library searched), 201.2 (a card of that name)
    @Test
    fun sunBlessedMount() = card(
        name = "Dawn-Blessed Steed",
        cost = "{3}{R}{W}",
        type = "Creature — Dinosaur",
        pt = "4/4",
        text = "When this creature enters, you may search your library and/or graveyard for a card named Itzel, Dinosaur Rider, reveal it, then put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Itzel, Dinosaur Rider"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
    )

    // CR 118.12a ("unless any opponent pays": each opponent in turn order may pay until one does, CR 101.4), 119.4 (paying life), 608.2c (card by
    // card, then the cards not put into your hand are exiled)
    @Test
    fun swordPointDiplomacy() = card(
        name = "Blade-Edge Parley",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Reveal the top three cards of your library. For each of those cards, put that card into your hand unless any opponent pays 3 life. Then exile the rest.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(3), fromTop = true), bind = "seen")),
            Step.ForEach(Each.Objects(Objects.Bound("seen")), "card", listOf(
                Step.Pay(cost(CostPart.PayLife(n(3))), payer = Players.Each(PlayerFilter.Opponent), bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Move(Objects.Bound("card"), Destination(Zone.Hand), preBind = "kept"))))),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Destination(Zone.Exile)))),
    )

    // CR 601.2a (a spell cast from your hand: xln fixes, a card you own, CR 400.3), 202.3 (that spell's mana value, on the stack), 601.3e (a spell with mana value X or less, judged
    // as the spell it would be), 608.2g (cast while this ability resolves), 305.9 (a land isn't cast), 401.4 (the rest in a random order)
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun sunbirdsInvocation() {
        val manaValue = Value.Of(NumericProperty.ManaValue, Objects.EventObject(EventRole.Object), Combine.Single)
        val x = Value.Bound("X")
        card(
            name = "Sunwing's Summoning",
            cost = "{5}{R}",
            type = "Enchantment",
            text = "Whenever you cast a spell from your hand, reveal the top X cards of your library, where X is that spell's mana value. You may cast a spell with mana value X or less from among cards revealed this way without paying its mana cost. Put the rest on the bottom of your library in a random order.",
        ) parsesTo abilities(
            triggered(on(EventPattern.Cast(ObjectFilter.OwnedBy(PlayerFilter.You), PlayerFilter.You, from = Zone.Hand)),
                Step.BindValue(manaValue, "X"),
                doing(Effect.Reveal(Objects.LibraryCards(Players.You, x, fromTop = true), bind = "seen")),
                doing(Effect.Cast(Objects.Bound("seen"), PlayKind.Cast, withoutPaying = true, caster = Players.You, upTo = 1,
                    resultingSpell = and(nonland, ObjectFilter.ManaValue(Comparison.AtMost, x)), bind = "cast")),
                doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("cast")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        )
    }

    // CR 205.3m and 614.12 (a creature type chosen as it enters), 613.4c, 601.2 and 603.2 (cast trigger: a creature spell with that subtype)
    @Test
    fun vanquishersBanner() = card(
        name = "Conqueror's Standard",
        cost = "{5}",
        type = "Artifact",
        text = """
            As this artifact enters, choose a creature type.
            Creatures you control of the chosen type get +1/+1.
            Whenever you cast a creature spell of the chosen type, draw a card.
        """,
    ) parsesTo abilities(
        chosenTypeAsEnters,
        static(pt(1, 1), affects = Objects.Each(and(creature, you, chosenType))),
        triggered(youCast(and(creature, ObjectFilter.Category(ObjectCategory.Spell), chosenType)), draw(1)),
    )
}
