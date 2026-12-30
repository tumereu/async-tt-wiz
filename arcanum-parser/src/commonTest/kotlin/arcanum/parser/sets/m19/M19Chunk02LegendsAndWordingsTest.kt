package arcanum.parser.sets.m19

import arcanum.api.ActivationRules
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Timing
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/**
 * M19 chunk 02: legends and the chunk's wordings read for the first time: counters a permanent or a player can't get, a target for each
 * player, reflexive triggers after paying or after putting a creature onto the battlefield, playing a card without paying its mana cost,
 * halves rounded up, an ability of a creature or land, a spell that targets this creature, and "that player's next untap step".
 */
class M19Chunk02LegendsAndWordingsTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val defender = ObjectFilter.HasKeyword(Keyword.Defender)
    private val wish = CounterKind.Named("wish")
    private val phylactery = CounterKind.Named("phylactery")
    private val player = Players.Bound("player")
    private fun controlledBy(players: Players) = ObjectFilter.ControlledBy(PlayerFilter.Is(players))
    /** "… for as long as this creature remains on the battlefield" (CR 611.2b) */
    private fun whileThisRemains(vararg mechanics: Mechanic) =
        doing(Effect.ApplyMechanics(mechanics.toList(), affects = null, duration = Duration.AsLongAs(arcanum.api.Condition.ObjectMatches(Objects.Self, arcanum.api.ObjectFilter.InZone(arcanum.api.Zone.Battlefield)))))
    private fun youMayPay(manaText: String) = Step.Pay(cost(mana(manaText)), payer = Players.You, bind = "paid")

    // CR 118.9 (cast without paying its mana cost, as the ability resolves), 608.2c (the cards not cast, the found one left in exile among
    // them, go to the bottom of the library they came from)
    @Test
    fun wandOfWildChances() = card(
        name = "Wand of Wild Chances", cost = "{3}", type = "Artifact",
        text = "{4}, {T}: Target opponent exiles cards from the top of their library until they exile an instant or sorcery card. You may cast that card without paying its mana cost. Then put the exiled cards that weren't cast this way on the bottom of that library in a random order.",
    ) parsesTo abilities(
        activated(cost(mana("{4}"), tap),
            doing(Effect.RevealUntil(or(instant, sorcery), Players.Target("opponent"), n(1), reveal = false, into = Zone.Exile, foundBind = "found",
                restBind = "rest")),
            Step.May(listOf(doing(Effect.Cast(Objects.Bound("found"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), Players.You),
            doing(Effect.Move(Objects.Where(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("rest"))), inZone(Zone.Exile)),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            targets = listOf(targetOpponent)),
    )

    // CR 700.2 (one mode, chosen as the trigger goes on the Stack), 122.1 (counters on a permanent and on a player), 611.2b (for as long as
    // this creature remains on the battlefield)
    @Test
    fun dawnscourCleric() = card(
        name = "Dawnscour Cleric", cost = "{1}{W}", type = "Creature — Human Cleric",
        text = """
            When this creature enters, choose one —
            • Remove all counters from target creature. It can't have counters put on it for as long as this creature remains on the battlefield.
            • Target opponent loses all counters. That player can't get counters for as long as this creature remains on the battlefield.
        """,
        pt = "1/4",
    ) parsesTo abilities(
        modalEnters(
            mode(doing(Effect.RemoveCounters(target("creature"), null, Value.Of(NumericProperty.Counters(null), target("creature"), Combine.Single))),
                whileThisRemains(Mechanic.Replacement(EventPattern.CountersPut(ObjectFilter.Is(target("creature"))), modify = listOf(Modification.Skip))),
                targets = listOf(slot("creature", creature))),
            mode(doing(Effect.RemoveCounters(Objects.Union(emptyList()), null, Value.AllPlayerCounters(Players.Target("opponent")),
                    players = Players.Target("opponent"))),
                whileThisRemains(Mechanic.Replacement(EventPattern.PlayerCountersPut(PlayerFilter.Is(Players.Target("opponent"))),
                    modify = listOf(Modification.Skip))),
                targets = listOf(targetOpponent)),
        ),
    )

    // CR 601.2c, 603.3d (a target for each player who controls a permanent), 701.21a (each player sacrifices the one they control), 608.2h
    // (the players who sacrificed one, as the permanents last existed), 101.4 (all reveal, then all put)
    @Test
    fun vaelothAshmaneTheGrim() = card(
        name = "Vaeloth Ashmane, the Grim", cost = "{3}{B}{R}{G}", type = "Legendary Creature — Elder Dragon",
        text = """
            Flying
            Whenever Vaeloth Ashmane attacks, for each player, choose target permanent that player controls. Those players sacrifice those permanents. Each player who sacrificed a permanent this way reveals the top card of their library, then puts it onto the battlefield if it's a permanent card.
        """,
        pt = "6/6",
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf,
            // CR 608.2h, 701.21a: who last controlled the permanent, not the card's owner
            doing(Effect.Sacrifice(target("permanent"), preBind = "sacrificed")),
            Step.ForEach(Each.Players(Players.ControllerOf(Objects.Bound("sacrificed"))), "player", listOf(
                doing(Effect.Reveal(Objects.LibraryCards(player, n(1), fromTop = true), bind = "revealed")),
                ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), permanentCard), move(Objects.Bound("revealed"), Zone.Battlefield))),
                together = true),
            targets = listOf(TargetSlot("permanent", TargetKind.Objects(and(permanentFilter, controlledBy(Players.SlotPlayer))), min = n(1), max = n(1),
                perPlayer = PlayerFilter.Any))),
    )

    // CR 510.1a (combat damage equal to its toughness rather than its power), 702.3b (attacking as though it didn't have defender)
    @Test
    fun orvaneTheTactician() = card(
        name = "Orvane, the Tactician", cost = "{1}{G}{W}{U}", type = "Legendary Creature — Elder Dragon",
        text = """
            Flying, vigilance
            Whenever a creature you control with defender enters, draw a card.
            Each creature you control with defender assigns combat damage equal to its toughness rather than its power and can attack as though it didn't have defender.
        """,
        pt = "3/5",
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Vigilance,
        triggered(enters(and(creature, you, defender)), draw(1)),
        static(Mechanic.AssignsDamageByToughness, Mechanic.CanAttackDespiteDefender, affects = Objects.Each(and(creature, you, defender))),
    )

    // CR 614.1c, 614.12 (as it enters: the counter goes on an artifact you control, none if you control none), 603.8 (a state trigger),
    // 702.12b (sacrificed though indestructible)
    @Test
    fun reliquaryLich() = card(
        name = "Reliquary Lich", cost = "{B}{B}{B}", type = "Creature — Zombie",
        text = """
            Indestructible
            As this creature enters, put a phylactery counter on an artifact you control.
            When you control no permanents with phylactery counters on them, sacrifice this creature.
        """,
        pt = "5/5",
    ) parsesTo abilities(
        Keyword.Indestructible,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.Objects(and(artifact, you), n(1), n(1)), bind = "chosen", chooser = Players.You),
            counters(Objects.Bound("chosen"), 1, phylactery)))))),
        triggered(Trigger.State(Condition.Not(Condition.Exists(and(permanentFilter, ObjectFilter.HasCounter(phylactery, 1), you), atLeast = 1))),
            doing(Effect.Sacrifice(Objects.Self, by = Players.You))),
    )

    // CR 701.27 (exiled, then returned transformed, under its owner's control), 606.3 (loyalty abilities), 401.1 (all of the library but its
    // bottom card)
    @Test
    fun vorgathTheRavager() = cardFaces(Layout.Transform,
        card(name = "Vorgath, the Ravager", cost = "{1}{U}{B}{R}", type = "Legendary Creature — Elder Dragon", pt = "4/4", text = """
            Flying
            When Vorgath enters, each opponent discards a card.
            {4}{U}{B}{R}: Exile Vorgath, then return him to the battlefield transformed under his owner's control. Activate only as a sorcery.
        """) to abilities(
            Keyword.Flying,
            triggered(entersSelf, discard(1, Players.Each(PlayerFilter.Opponent))),
            activated(cost(mana("{4}{U}{B}{R}")),
                move(Objects.Self, Zone.Exile, postBind = "exiled"),
                doing(Effect.Move(Objects.Bound("exiled"), Destination(Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled")), transformed = true))),
                rules = asSorcery),
        ),
        card(name = "Vorgath, the Arisen", cost = null, type = "Legendary Planeswalker — Bolas", loyalty = "7", colorIndicator = "UBR", text = """
            [+2]: Draw two cards.
            [−3]: Vorgath deals 10 damage to target creature or planeswalker.
            [−4]: Put target creature or planeswalker card from a graveyard onto the battlefield under your control.
            [−12]: Exile all but the bottom card of target player's library.
        """) to abilities(
            loyalty(2, draw(2)),
            loyalty(-3, damage(10, toObjects(target("permanent"))), targets = listOf(slot("permanent", or(creature, planeswalker)))),
            loyalty(-4, move(target("card"), Zone.Battlefield, controller = Players.You),
                targets = listOf(slot("card", and(or(creature, planeswalker), inZone(Zone.Graveyard))))),
            loyalty(-12, doing(Effect.Move(Objects.Except(Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))),
                Objects.LibraryCards(Players.Target("player"), n(1), fromTop = false)), Destination(Zone.Exile))), targets = listOf(targetPlayer)),
        ),
    )

    // CR 608.2h (her power as she last existed: she was sacrificed to pay the cost), 611.2c (the creatures with less power as it resolves)
    @Test
    fun miraSelflessCaptain() = card(
        name = "Mira, Selfless Captain", cost = "{4}{W}{W}", type = "Legendary Creature — Human Knight",
        text = """
            When Mira enters, create a 1/1 white Soldier creature token for each nontoken creature you control.
            Sacrifice Mira: Creatures you control with power less than Mira's power gain indestructible until end of turn.
        """,
        pt = "3/3",
    ) parsesTo abilities(
        triggered(entersSelf, create(soldier, count(and(not(token), creature, you)))),
        activated(cost(sacrificeSelf), gains(Objects.Each(and(creature, you, ObjectFilter.Power(Comparison.Less, power(Objects.Self)))), Keyword.Indestructible)),
    )

    // CR 205.1a (the new creature types replace its creature types), 613.4c, 602.5b (once each turn)
    @Test
    fun bearskinChampion() = card(
        name = "Bearskin Champion", cost = "{1}{G}", type = "Creature — Human Berserker",
        text = "{5}{G}: This creature gets +3/+3 and becomes a Bear Berserker until end of turn. Activate only once each turn.",
        pt = "2/2",
    ) parsesTo abilities(
        activated(cost(mana("{5}{G}")),
            pump(Objects.Self, 3, 3, Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Bear")), SubtypeRef.Literal(Subtype("Berserker"))),
                replaceSubtypes = true)),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, perTurn = 1)),
    )

    // CR 107.1a (rounded up each time), 101.4 (each player in turn, together), 701.21a (the creatures of their choice)
    @Test
    fun unravelingDominion() {
        val theirHalf = Value.Half(Value.Count(Objects.Each(and(creature, controlledBy(player)))), roundUp = true)
        card(
            name = "Unraveling Dominion", cost = "{3}{B}{B}", type = "Sorcery",
            text = "Each player loses half their life, then discards half the cards in their hand, then sacrifices half the creatures they control of their choice. Round up each time.",
        ) parsesTo abilities(
            spell(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", listOf(
                doing(Effect.LoseLife(player, Value.Half(Value.LifeOf(player), roundUp = true))),
                doing(Effect.Discard(player, Value.Half(Value.HandSize(player), roundUp = true), ObjectFilter.Any)),
                Step.Choose(Choice.Objects(and(creature, controlledBy(player)), theirHalf, theirHalf), bind = "sacrificed", chooser = player),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true)),
        )
    }

    // CR 107.3 (X chosen as it's paid), 603.12 (when you do), 122.6 (returned with a corpse counter), 614.1a, 400.7 (exiled instead of
    // leaving any other way, while it's that object)
    @Test
    fun isoldeTheReviver() = card(
        name = "Isolde the Reviver", cost = "{1}{B}{B}", type = "Legendary Creature — Human Wizard",
        text = """
            Deathtouch
            Whenever Isolde attacks, you may pay {X}. When you do, return target creature card with mana value X from your graveyard to the battlefield with a corpse counter on it. If that creature would leave the battlefield, exile it instead of putting it anywhere else.
        """,
        pt = "3/3",
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(attacksSelf,
            Step.Choose(Choice.Number(min = n(0)), bind = "X", chooser = Players.You),
            Step.Pay(cost(CostPart.Mana(ManaCost.parse("{X}")!!, x = Value.Bound("X"))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), reflexive(
                doing(Effect.Move(target("card"), Destination(Zone.Battlefield, counters = listOf(CountersToPut(CounterKind.Named("corpse"), n(1)))),
                    postBind = "moved-card")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                    EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound("moved-card")), from = Zone.Battlefield, notTo = Zone.Exile),
                    modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), affects = null, duration = Duration.Indefinitely)),
                targets = listOf(slot("card", inYourGraveyard(creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Bound("X")))))))),
    )

    // Whip of Erebos's wording, read along with Isareth's: CR 603.7c (the delayed trigger exiles the returned creature), 614.1a, 400.7 ("If it
    // would leave the battlefield, exile it instead …" is the returned creature, not the card the delayed trigger exiles later)
    @Test
    fun lashOfTheBuriedHost() {
        val returned = Objects.Bound("returned")
        card(
            name = "Lash of the Buried Host", cost = "{2}{B}{B}", type = "Legendary Enchantment Artifact",
            text = """
                Creatures you control have lifelink.
                {2}{B}{B}, {T}: Return target creature card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step. If it would leave the battlefield, exile it instead of putting it anywhere else. Activate only as a sorcery.
            """,
        ) parsesTo abilities(
            static(Mechanic.GainAbilities(listOf(Keyword.Lifelink)), affects = Objects.Each(and(creature, you))),
            activated(cost(mana("{2}{B}{B}"), tap),
                doing(Effect.Move(target("card"), Destination(Zone.Battlefield), postBind = "returned")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Haste))), Affected.Objects(returned), Duration.Indefinitely)),
                doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                    arcanum.api.Instructions(steps = listOf(doing(Effect.Move(returned, Destination(Zone.Exile), postBind = "exiled")))))),
                doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                    EventPattern.ZoneChange(ObjectFilter.Is(returned), from = Zone.Battlefield, notTo = Zone.Exile),
                    modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), affects = null, duration = Duration.Indefinitely)),
                targets = listOf(slot("card", inYourGraveyard(creature))), rules = asSorcery),
        )
    }

    // Conqueror's Galleon's wording, read right along the way: CR 603.7 (both at end of combat, the return after the exile), 400.7 (it returns
    // as the exiled card), 701.27 (transformed)
    @Test
    fun plunderersDreadhull() {
        val exiled = Objects.Bound("exiled")
        cardFaces(Layout.Transform,
            card(name = "Plunderer's Dreadhull", cost = "{4}", type = "Artifact — Vehicle", pt = "2/10", text = """
                When this Vehicle attacks, exile it at end of combat, then return it to the battlefield transformed under your control.
                Crew 4
            """) to abilities(
                triggered(attacksSelf, doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any), arcanum.api.Instructions(steps = listOf(
                    doing(Effect.Move(Objects.Self, Destination(Zone.Exile), postBind = "exiled")),
                    doing(Effect.Move(exiled, Destination(Zone.Battlefield, controller = Players.You, transformed = true)))))))),
                Keyword.Crew(4),
            ),
            card(name = "Plunderer's Anchorage", cost = null, type = "Land", text = """
                {T}: Add {C}.
            """) to abilities(tapForColorless),
        )
    }

    // CR 603.12 (when you do: its target chosen then), 608.2c ("that creature" is the target)
    @Test
    fun canopySkypatrol() = card(
        name = "Canopy Skypatrol", cost = "{2}{G}{U}", type = "Creature — Elf Scout",
        text = """
            Flying
            At the beginning of combat on your turn, you may pay {G}{U}. When you do, put a +1/+1 counter on another target creature you control, and that creature gains flying until end of turn.
        """,
        pt = "2/3",
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(beginningOfCombatOnYourTurn,
            youMayPay("{G}{U}"),
            ifThen(Condition.Did("paid"), reflexive(counters(target("creature")), gains(target("creature"), Keyword.Flying),
                targets = listOf(slot("creature", and(another, creature, you)))))),
    )

    // CR 614.1c (enters with three wish counters), 118.9 (played without paying its mana cost), 608.2c (exiled if it wasn't played)
    @Test
    fun wishgranterDjinn() = card(
        name = "Wishgranter Djinn", cost = "{3}{U}{U}", type = "Creature — Djinn",
        text = """
            Flying
            This creature enters with three wish counters on it.
            {2}{U}{U}, Remove a wish counter from this creature: Reveal the top card of your library. You may play that card without paying its mana cost. If you don't, exile it.
        """,
        pt = "4/4",
    ) parsesTo abilities(
        Keyword.Flying,
        entersWith(wish, n(3)),
        activated(cost(mana("{2}{U}{U}"), CostPart.RemoveCounters(wish, n(1), CostObjects.Self)),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            Step.Pay(steps = listOf(doing(Effect.Cast(Objects.Bound("revealed"), PlayKind.Play, withoutPaying = true, caster = Players.You))),
                payer = Players.You, bind = "cast"),
            ifThen(Condition.Not(Condition.Did("cast")), move(Objects.Bound("revealed"), Zone.Exile, postBind = "exiled"))),
    )

    // CR 606.3 (loyalty abilities), 601.2c (up to two targets), 608.2c (the creatures just destroyed can be put back)
    @Test
    fun morwenTheNecromancer() = card(
        name = "Morwen, the Necromancer", cost = "{3}{B}{B}", type = "Legendary Planeswalker — Liliana",
        text = """
            [+1]: Target player loses 2 life.
            [−1]: Return target creature card from your graveyard to your hand.
            [−7]: Destroy up to two target creatures. Put up to two creature cards from graveyards onto the battlefield under your control.
        """,
        loyalty = "4",
    ) parsesTo abilities(
        loyalty(1, loseLife(2, Players.Target("player")), targets = listOf(targetPlayer)),
        loyalty(-1, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature)))),
        loyalty(-7, destroy(target("creatures")),
            Step.Choose(Choice.Objects(and(creature, inZone(Zone.Graveyard)), n(0), n(2)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, controller = Players.You),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 603.12 (a reflexive trigger, only when a creature was put onto the battlefield), 608.2h (that creature deals damage equal to its power)
    @Test
    fun wildcallersSummons() = card(
        name = "Wildcaller's Summons", cost = "{5}{G}{G}", type = "Sorcery",
        text = "Look at the top seven cards of your library. You may put a creature card from among them onto the battlefield. Put the rest on the bottom of your library in a random order. When a creature is put onto the battlefield this way, it deals damage equal to its power to target creature an opponent controls.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(7), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, postBind = "put").thisWay(),
            doing(Effect.Move(Objects.Except(Objects.Bound("looked"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            ifThen(Condition.And(listOf(Condition.NonEmpty("put"), Condition.ObjectMatches(Objects.Bound("put"), creature))),
                reflexive(damage(power(Objects.Bound("put")), toObjects(target("creature")), source = Objects.Bound("put")),
                    targets = listOf(slot("creature", creatureOpponentControls))))),
    )

    // CR 603.4 (an intervening "if", checked as it triggers and as it resolves), 508.1a, 509.1a (declared as an attacker or a blocker this turn)
    @Test
    fun cinderstormHellion() = card(
        name = "Cinderstorm Hellion", cost = "{3}{R}", type = "Creature — Hellion",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            At the beginning of each end step, if this creature attacked or blocked this turn, its owner shuffles it into their library.
        """,
        pt = "7/3",
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), move(Objects.Self, Zone.Library), doing(Effect.Shuffle(Players.OwnerOf(Objects.Self))),
            interveningIf = Condition.ObjectMatches(Objects.Self, or(ObjectFilter.ThisTurn(EventPattern.Attack(ObjectFilter.Is(Objects.Self))),
                ObjectFilter.ThisTurn(EventPattern.Block(ObjectFilter.Is(Objects.Self), ObjectFilter.Any), role = EventRole.Object)))),
    )

    // CR 502.3 (only the active player's permanents untap: those creatures the target player still controls in their untap step), 611.2c
    // (the creatures that player controls as it resolves, tapped already or not)
    @Test
    fun slumberfall() = card(
        name = "Slumberfall", cost = "{2}{U}{U}", type = "Sorcery",
        text = "Tap all creatures target player controls. Those creatures don't untap during that player's next untap step.",
    ) parsesTo abilities(
        spell(Step.Bind(Objects.Each(and(creature, controlledBy(Players.Target("player")))), "tapped"),
            tapIt(Objects.Bound("tapped")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap),
                Affected.Objects(Objects.Where(Objects.Bound("tapped"), controlledBy(Players.Target("player")))),
                Duration.ThroughNextStep(TurnStep.Untap, Players.Target("player")))),
            targets = listOf(targetPlayer)),
    )

    // CR 109.2 (an ability of a creature or land: of such a permanent), 605.1a (not a mana ability)
    @Test
    fun glyphbackArmasaur() = card(
        name = "Glyphback Armasaur", cost = "{1}{G}{G}", type = "Creature — Dinosaur",
        text = "Whenever an opponent activates an ability of a creature or land that isn't a mana ability, you may draw a card.",
        pt = "2/5",
    ) parsesTo abilities(
        triggered(on(EventPattern.Activate(and(or(creature, land), permanentFilter), PlayerFilter.Opponent)), Step.May(listOf(draw(1)), Players.You)),
    )

    // CR 115.1 (you become a target), 118.12 (countered unless its controller pays {1}), 613.4c
    @Test
    fun charmOfSafekeeping() = card(
        name = "Charm of Safekeeping", cost = "{2}", type = "Artifact",
        text = """
            Whenever you become the target of a spell or ability an opponent controls, counter that spell or ability unless its controller pays {1}.
            Creature tokens get -1/-0.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Not(ObjectFilter.Any), opponents, players = PlayerFilter.You)),
            Step.Pay(cost(mana("{1}")), payer = Players.ControllerOf(Objects.EventObject(EventRole.Source)), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(Objects.EventObject(EventRole.Source))))),
        static(pt(-1, 0), affects = Objects.Each(and(creature, token))),
    )

    // CR 303.4a (an Aura spell targets what it will enchant), 601.2i (it triggers as the spell becomes cast)
    @Test
    fun druidOfAntlers() = card(
        name = "Druid of Antlers", cost = "{3}{G}", type = "Creature — Human Druid",
        text = "Whenever you cast an Aura spell that targets this creature, create a 3/3 green Beast creature token.",
        pt = "2/3",
    ) parsesTo abilities(
        triggered(youCast(and(sub("Aura"), spellFilter, ObjectFilter.Targets(objects = Objects.Self))), create(creatureToken("Beast", listOf(Color.Green), 3, 3))),
    )

    // CR 601.2i (the creature spell's power as it's cast), 120.3
    @Test
    fun dragonlordsUnsealing() = card(
        name = "Dragonlord's Unsealing", cost = "{3}{R}", type = "Enchantment",
        text = """
            Whenever you cast a creature spell with power 4, 5, or 6, this enchantment deals 4 damage to any target.
            Whenever you cast a creature spell with power 7 or greater, this enchantment deals 4 damage to each opponent and each creature and planeswalker they control.
        """,
    ) parsesTo abilities(
        triggered(youCast(and(creature, or(power(Comparison.Equal, 4), power(Comparison.Equal, 5), power(Comparison.Equal, 6)))), damage(4, toAny),
            targets = listOf(anyTarget)),
        triggered(youCast(and(creature, power(Comparison.AtLeast, 7))),
            damage(4, Recipients(objects = Objects.Each(and(or(creature, planeswalker), opponents)), players = Players.Each(PlayerFilter.Opponent)))),
    )
}
