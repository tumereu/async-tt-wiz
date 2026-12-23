package arcanum.parser.sets.war

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * WAR chunk 10: activation, attack, block, counter and target restrictions, life gain, sorcery timing, cost changes, tokens and
 * damage. The cards are invented, with the real cards' oracle text and the names replaced.
 */
class WarChunk10RestrictionsCostsTokensDamageTest {

    private val spellsInGraveyard = count(and(or(instant, sorcery), inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)))
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1))

    // ---- Restrictions

    // CR 602.5: activated abilities (mana abilities too) of opponents' artifacts can't be activated; CR 611.2b: until your next turn;
    // CR 613.4b: power and toughness each its mana value; CR 400.11b: a card from outside the game
    @Test
    fun varnTheGrandShaper() = card(
        name = "Varn, the Grand Shaper",
        cost = "{4}",
        type = "Legendary Planeswalker — Karn",
        loyalty = "5",
        text = """
            Activated abilities of artifacts your opponents control can't be activated.
            [+1]: Until your next turn, up to one target noncreature artifact becomes an artifact creature with power and toughness each equal to its mana value.
            [−2]: You may reveal an artifact card you own from outside the game or choose a face-up artifact card you own in exile. Put that card into your hand.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.CantActivate(ObjectFilter.AbilityOf(source = and(or(and(artifact, opponents)), permanentFilter)))),
            affects = Affected.Players(Players.Each(PlayerFilter.Any))),
        loyalty(1,
            doing(Effect.ApplyMechanics(listOf(
                Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)),
                Mechanic.SetPowerToughness(Value.Of(NumericProperty.ManaValue, target("artifact"), Combine.Single),
                    Value.Of(NumericProperty.ManaValue, target("artifact"), Combine.Single)),
            ), Affected.Objects(target("artifact")), Duration.UntilYourNextTurn)),
            targets = listOf(slot("artifact", and(not(creature), artifact), min = 0)),
        ),
        loyalty(-2,
            Step.Choose(Choice.Objects(artifact, n(0), n(1), from = Objects.Each(or(
                and(inZone(Zone.Outside), ObjectFilter.OwnedBy(PlayerFilter.You)),
                and(inZone(Zone.Exile), not(ObjectFilter.HasStatus(Status.FaceDown)), ObjectFilter.OwnedBy(PlayerFilter.You))))), bind = "chosen", chooser = Players.You),
            ifThen(Condition.ObjectMatches(Objects.Bound("chosen"), inZone(Zone.Outside)), doing(Effect.Reveal(Objects.Bound("chosen")))),
            move(Objects.Bound("chosen"), Zone.Hand),
        ),
    )

    // CR 506.5: it can attack only beside another attacker
    @Test
    fun bellowingKrond() = card(
        name = "Bellowing Krond",
        cost = "{2}{R}",
        type = "Creature — Beast",
        pt = "4/3",
        text = "This creature can't attack alone.",
    ) parsesTo abilities(
        static(Mechanic.CantAttackAlone),
    )

    // CR 509.1b: a restriction on which creatures may block it
    @Test
    fun moonpackWolf() = card(
        name = "Moonpack Wolf",
        cost = "{2}{G}",
        type = "Creature — Wolf",
        pt = "3/2",
        text = "This creature can't be blocked by creatures with power 2 or less.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
    )

    // CR 509.1b
    @Test
    fun duskveilOperative() = card(
        name = "Duskveil Operative",
        cost = "{1}{B}",
        type = "Creature — Human Rogue",
        pt = "2/2",
        text = "This creature can't be blocked by creatures with power 4 or greater.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtLeast, 4)))),
    )

    // CR 101.2: "can't be countered" beats "counter target spell"; CR 701.6a: any spell that isn't a creature spell
    @Test
    fun senatesRefusal() = card(
        name = "Senate's Refusal",
        cost = "{W}{U}",
        type = "Instant",
        text = """
            This spell can't be countered.
            Counter target noncreature spell.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(noncreatureSpell, spellFilter)))),
    )

    // CR 702.11b: a player with hexproof can't be the target of spells or abilities an opponent controls; CR 111.1: a defender Wall token
    @Test
    fun teyvoTheWardmage() = card(
        name = "Teyvo, the Wardmage",
        cost = "{2}{W}",
        type = "Legendary Planeswalker — Teyo",
        loyalty = "5",
        text = """
            You have hexproof. (You can't be the target of spells or abilities your opponents control.)
            [−2]: Create a 0/3 white Wall creature token with defender.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantBeTargeted(by = opponents, hexproof = true)),
        loyalty(-2, create(creatureToken("Wall", listOf(Color.White), 0, 3, listOf(Keyword.Defender)))),
    )

    // CR 115.4: lands on the battlefield and land cards in graveyards can't be targeted by opponents; CR 305.1: playing a land
    @Test
    fun dravikMeasuredAdvokist() = card(
        name = "Dravik, Measured Advokist",
        cost = "{W}{W}",
        type = "Legendary Creature — Human Advisor",
        pt = "2/3",
        text = """
            Flying
            Lands on the battlefield and land cards in graveyards can't be the targets of spells or abilities your opponents control.
            Your opponents can't play land cards from graveyards.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantBeTargeted(by = opponents),
            affects = Objects.Each(or(and(land, inZone(Zone.Battlefield)), and(land, inZone(Zone.Graveyard))))),
        playerStatic(Mechanic.CantPlayLands(and(land, inZone(Zone.Graveyard))), players = Players.Each(PlayerFilter.Opponent)),
    )

    // CR 119.7: a player who can't gain life; CR 603.10a: the Devil token's dies trigger
    @Test
    fun tibrelSlyInstigator() = card(
        name = "Tibrel, Sly Instigator",
        cost = "{2}{R}",
        type = "Legendary Planeswalker — Tibalt",
        loyalty = "5",
        text = """
            Your opponents can't gain life.
            [−2]: Create a 1/1 red Devil creature token with "When this token dies, it deals 1 damage to any target."
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantGainLife, players = Players.Each(PlayerFilter.Opponent)),
        loyalty(-2, create(creatureToken("Devil", listOf(Color.Red), 1, 1, listOf(triggered(diesSelf, damage(1, toAny), targets = listOf(anyTarget)))))),
    )

    // CR 307.5: sorcery timing for each opponent's spells; CR 702.8a: as though they had flash; CR 611.2b: until your next turn
    @Test
    fun teyrinHourWeaver() = card(
        name = "Teyrin, Hour Weaver",
        cost = "{1}{W}{U}",
        type = "Legendary Planeswalker — Teferi",
        loyalty = "4",
        text = """
            Each opponent can cast spells only any time they could cast a sorcery.
            [+1]: Until your next turn, you may cast sorcery spells as though they had flash.
            [−3]: Return up to one target artifact, creature, or enchantment to its owner's hand. Draw a card.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CastOnlyAsSorcery(spellFilter), players = Players.Each(PlayerFilter.Opponent)),
        loyalty(1, doing(Effect.ApplyMechanics(listOf(Mechanic.CastAsThoughFlash(and(sorcery, spellFilter))), Affected.Players(Players.You),
            Duration.UntilYourNextTurn))),
        loyalty(-3, move(target("permanent"), Zone.Hand), draw(1),
            targets = listOf(slot("permanent", or(artifact, creature, enchantment), min = 0))),
    )

    // ---- Costs

    // CR 601.2f: a reduction while you control a creature with power 4 or greater; CR 115.7a: one new target for a single-target spell or ability
    @Test
    fun sparkSwerve() = card(
        name = "Spark Swerve",
        cost = "{3}{R}",
        type = "Instant",
        text = """
            This spell costs {3} less to cast if you control a creature with power 4 or greater.
            Change the target of target spell or ability with a single target.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{3}")!!, n(1))),
            condition = Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), atLeast = 1)),
        spell(
            Step.Do(Effect.ChangeTargets(target("spell"), chooser = Players.You, optional = false)),
            targets = listOf(slot("spell", and(or(spellFilter, ObjectFilter.Category(ObjectCategory.StackAbility)), ObjectFilter.SingleTarget()))),
        ),
    )

    // CR 601.2f: an increase on every spell an opponent casts; CR 603.2, 119.3: each opponent loses 1 life at your end step
    @Test
    fun sunTyrantsEffigy() = card(
        name = "Sun-Tyrant's Effigy",
        cost = "{6}",
        type = "Legendary Artifact",
        text = """
            Spells your opponents cast cost {2} more to cast.
            At the beginning of your end step, each opponent loses 1 life.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(spellFilter, opponents), CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), loseLife(1, Players.Each(PlayerFilter.Opponent))),
    )

    // ---- Tokens

    // CR 107.3a: X announced as it is cast; CR 608.2c: the Angels only if X is 10 or more
    @Test
    fun crescendoOfValor() = card(
        name = "Crescendo of Valor",
        cost = "{X}{W}{W}",
        type = "Sorcery",
        text = "Create X 2/2 white Soldier creature tokens with vigilance. If X is 10 or more, also create X 4/4 white Angel creature tokens with flying and vigilance.",
    ) parsesTo abilities(
        spell(
            create(creatureToken("Soldier", listOf(Color.White), 2, 2, listOf(Keyword.Vigilance)), count = Value.Announced("X")),
            ifThen(Condition.Compare(Value.Announced("X"), Comparison.AtLeast, n(10)),
                create(creatureToken("Angel", listOf(Color.White), 4, 4, listOf(Keyword.Flying, Keyword.Vigilance)), count = Value.Announced("X"))),
            announced = listOf("X"),
        ),
    )

    // CR 601.2i: a cast trigger; CR 603.6c, 603.10a: dies or exiled from the battlefield; CR 401.1: "third from the top" is position 2
    // counting the top card as 0 (audit unsure: right, the Grummok scenario in RVR chunk 05 and WAR chunk 10's scenario show it)
    @Test
    fun godEternalOkhemet() = card(
        name = "God-Eternal Okhemet",
        cost = "{3}{W}{W}",
        type = "Legendary Creature — Zombie God",
        pt = "3/6",
        text = """
            Double strike
            Whenever you cast a creature spell, create a 4/4 black Zombie Warrior creature token with vigilance.
            When God-Eternal Okhemet dies or is put into exile from the battlefield, you may put it into its owner's library third from the top.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        triggered(youCast(creature), create(creatureToken("Zombie Warrior", listOf(Color.Black), 4, 4, listOf(Keyword.Vigilance)))),
        triggered(Trigger.On(listOf(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Exile))),
            Step.May(listOf(move(Objects.EventObject(EventRole.After), Zone.Library, position = 2)), player = Players.You)),
    )

    // ---- Damage

    // CR 120.3, 509.1a: the damaged creature can't block this turn; CR 608.2c: then draw
    @Test
    fun glarebolt() = card(
        name = "Glarebolt",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Glarebolt deals 1 damage to target creature. That creature can't block this turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            damage(1, toObjects(target("creature"))),
            untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)),
            draw(1),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 107.3e, 608.2h: X counted as the trigger resolves
    @Test
    fun cyclopsStormcaller() = card(
        name = "Cyclops Stormcaller",
        cost = "{4}{R}",
        type = "Creature — Cyclops Wizard",
        pt = "4/2",
        text = "When this creature enters, it deals X damage to target creature an opponent controls, where X is the number of instant and sorcery cards in your graveyard.",
    ) parsesTo abilities(
        triggered(entersSelf, damage(spellsInGraveyard, toObjects(target("creature"))), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 603.4: checked as the upkeep begins and as it resolves; "them" is the upkeep's player (CR 603.2)
    @Test
    fun davrinSlyShadowmage() = card(
        name = "Davrin, Sly Shadowmage",
        cost = "{2}{B}",
        type = "Legendary Planeswalker — Davriel",
        loyalty = "3",
        text = """
            At the beginning of each opponent's upkeep, if that player has one or fewer cards in hand, Davrin deals 2 damage to them.
            [−1]: Target player discards a card.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Opponent), damage(2, Recipients(players = Players.EventPlayer)),
            interveningIf = Condition.Compare(Value.HandSize(Players.EventPlayer), Comparison.AtMost, n(1))),
        loyalty(-1, discard(1, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 601.2h, 602.2b: a land card discarded as a cost; CR 608.2d: the tapped land chosen as it resolves
    @Test
    fun livingCyclone() = card(
        name = "Living Cyclone",
        cost = "{R}{R}{G}",
        type = "Creature — Elemental",
        pt = "2/5",
        text = """
            {1}{R}, Discard a land card: This creature deals 2 damage to any target.
            {G}: Return a tapped land you control to its owner's hand.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{R}"), CostPart.Discard(CostObjects.Choose(land, count = n(1)))), damage(2, toAny), targets = listOf(anyTarget)),
        activated(cost(mana("{G}")),
            Step.Choose(Choice.Objects(and(tapped, land, you), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 121.2: one trigger per card drawn; CR 608.2h: "its controller" is the destroyed creature's last controller
    @Test
    fun obVexilisTheSpiteTwisted() = card(
        name = "Ob Vexilis, the Spite-Twisted",
        cost = "{3}{B}{B}",
        type = "Legendary Planeswalker — Nixilis",
        loyalty = "5",
        text = """
            Whenever an opponent draws a card, Ob Vexilis deals 1 damage to that player.
            [−2]: Destroy target creature. Its controller draws two cards.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Draw(PlayerFilter.Opponent)), damage(1, Recipients(players = Players.EventPlayer))),
        loyalty(-2, destroy(target("creature")), draw(2, Players.ControllerOf(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 120.3; CR 401.5: look at the top two, one to hand and the other to the graveyard
    @Test
    fun rionsOutburst() = card(
        name = "Rion's Outburst",
        cost = "{2}{U}{R}",
        type = "Instant",
        text = "Rion's Outburst deals 3 damage to any target. Look at the top two cards of your library. Put one of them into your hand and the other into your graveyard.",
    ) parsesTo abilities(
        spell(
            damage(3, toAny),
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(2), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("looked"), Objects.Bound("chosen")), Zone.Graveyard),
            targets = listOf(anyTarget),
        ),
    )

    // CR 115.4: a player or planeswalker target; CR 120.3
    @Test
    fun sarvansCatharsis() = card(
        name = "Sarvan's Catharsis",
        cost = "{4}{R}",
        type = "Instant",
        text = "Sarvan's Catharsis deals 5 damage to target player or planeswalker.",
    ) parsesTo abilities(
        spell(damage(5, Recipients(target = "player or planeswalker")), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 120.3: each creature is the source of the damage to itself, all at once (CR 608.2f)
    @Test
    fun solarScorch() = card(
        name = "Solar Scorch",
        cost = "{2}{R}{W}",
        type = "Sorcery",
        text = "Each creature deals damage to itself equal to its power.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Objects(Objects.Each(creature)), bind = "source", together = true, steps = listOf(
            damage(power(Objects.Bound("source")), toObjects(Objects.Bound("source")), source = Objects.Bound("source"))))),
    )

    // CR 120.3, 119.1
    @Test
    fun sorvinsThirst() = card(
        name = "Sorvin's Thirst",
        cost = "{B}{B}",
        type = "Instant",
        text = "Sorvin's Thirst deals 2 damage to target creature and you gain 2 life.",
    ) parsesTo abilities(
        spell(damage(2, toObjects(target("creature"))), gainLife(2), targets = listOf(slot("creature", creature))),
    )

}
