package arcanum.parser.sets.war

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.AttackTarget
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/**
 * War of the Spark chunk 03: Vehicles that become creatures (CR 301.7b) and make attacking tokens (CR 508.4); fight (CR 701.14a) and mill
 * (CR 701.17a) on planeswalkers; a search an opponent's own spells and abilities can't make (CR 701.23, 101.2); spells cast for life from the
 * top of the library (CR 118.9); counter, damage and entering replacements (CR 614.1a, 614.1c, 614.12, 615.5); a spell exiled as it resolves
 * and returned at the next end step (CR 603.7a).
 */
class WarChunk03CrewFightMillTest {
    // CR 301.7b, 205.1b: it becomes an artifact creature (keeping its types) and gets +1/+1, both until end of turn (CR 611.2a, 613.1d,
    // 613.4c); CR 702.122a (crew)
    @Test
    fun coilshellTank() = card(
        name = "Coilshell Tank",
        cost = "{1}{R}{R}",
        type = "Artifact — Vehicle",
        pt = "3/2",
        text = """
            Trample
            Whenever you cast a noncreature spell, this Vehicle becomes an artifact creature and gets +1/+1 until end of turn.
            Crew 1 ${crewReminder(1)}
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(youCast(noncreatureSpell), untilEndOfTurn(Objects.Self, Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)), pt(1, 1))),
        Keyword.Crew(1),
    )

    // CR 508.4: the tokens enter attacking and untapped, their controller choosing what each attacks; they were never declared as attackers
    @Test
    fun sunspireDreadnought() = card(
        name = "Sunspire Dreadnought",
        cost = "{6}{W}{W}",
        type = "Legendary Artifact — Vehicle",
        pt = "5/5",
        text = """
            Flying, first strike, vigilance
            Whenever Sunspire Dreadnought attacks, create two 4/4 white Angel creature tokens with flying and vigilance that are attacking.
            Crew 4 ${crewReminder(4)}
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.FirstStrike,
        Keyword.Vigilance,
        triggered(attacksSelf, doing(Effect.CreateToken(creatureToken("Angel", listOf(Color.White), 4, 4, abilities = listOf(Keyword.Flying, Keyword.Vigilance)),
            n(2), Players.You, attacking = AttackTarget.Chosen))),
        Keyword.Crew(4),
    )

    // CR 510.2, 603.2: combat damage to a player or to a planeswalker; CR 702.122a
    @Test
    fun quietkeelSubmarine() = card(
        name = "Quietkeel Submarine",
        cost = "{U}{U}",
        type = "Artifact — Vehicle",
        pt = "2/3",
        text = """
            Whenever this Vehicle deals combat damage to a player or planeswalker, draw a card.
            Crew 2 ${crewReminder(2)}
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(source = ObjectFilter.Is(Objects.Self), to = RecipientFilter(objects = planeswalker, players = PlayerFilter.Any), combat = true)),
            draw(1)),
        Keyword.Crew(2),
    )

    // CR 605.1a: a loyalty ability that adds mana is no mana ability; CR 101.2, 611.2c: creature spells cast later this turn can't be countered
    // either (a rule for the turn); CR 701.14a (fight)
    @Test
    fun vorraAnarchOfThorns() = card(
        name = "Vorra, Anarch of Thorns",
        cost = "{1}{R}{G}",
        type = "Legendary Planeswalker — Domri",
        loyalty = "3",
        text = """
            Creatures you control get +1/+0.
            [+1]: Add {R} or {G}. Creature spells you cast this turn can't be countered.
            [−2]: Target creature you control fights target creature you don't control.
        """,
    ) parsesTo abilities(
        static(pt(1, 0), affects = Objects.Each(creatureYouControl)),
        loyalty(1, add(ManaKind.Choose(n(1), colors = listOf(ColorRef.Literal(Color.Red), ColorRef.Literal(Color.Green)))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CantBeCountered), Affected.Objects(Objects.Each(and(creature, spellFilter, ObjectFilter.WasCast(by = PlayerFilter.You)))), Duration.EndOfTurn))),
        loyalty(-2, doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours)))),
    )

    // CR 111.4: a token named by the text, legendary; CR 603.2: any Wolf you control entering, the token too; "that creature" is the Wolf that
    // entered (CR 608.2c), fighting up to one target (CR 701.14a, 115.6)
    @Test
    fun kelvarFriendToHounds() = card(
        name = "Kelvar, Friend to Hounds",
        cost = "{2}{G}{G}{W}",
        type = "Legendary Creature — Elf Scout",
        pt = "3/3",
        text = """
            When Kelvar enters, create Oska, Friend to Elves, a legendary 3/3 green and white Wolf creature token.
            Whenever a Wolf you control enters, you gain 3 life and that creature fights up to one target creature you don't control.
        """,
    ) parsesTo abilities(
        whenThisEnters(create(TokenSpec.Defined(FaceDefinition("Oska, Friend to Elves", colorIndicator = listOf(Color.Green, Color.White),
            supertypes = listOf(Supertype.Legendary), types = listOf(CardType.Creature), subtypes = listOf(Subtype("Wolf")),
            power = PrintedNumber.Fixed(3), toughness = PrintedNumber.Fixed(3))))),
        triggered(enters(and(sub("Wolf"), you)), gainLife(3), doing(Effect.Fight(Objects.EventObject(EventRole.After), target("creature"))),
            targets = listOf(slot("creature", and(creature, notYours), min = 0))),
    )

    // CR 701.23, 101.2: each opponent can't search their own library for a spell or ability they control; CR 701.17a, 608.2c ("Then")
    @Test
    fun mirrekDreamRender() = card(
        name = "Mirrek, Dream Render",
        cost = "{1}{U/B}{U/B}",
        type = "Legendary Planeswalker — Ashiok",
        loyalty = "5",
        text = """
            Spells and abilities your opponents control can't cause their controller to search their library.
            [−1]: Target player mills four cards. Then exile each opponent's graveyard.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantSearchLibraries(ownLibraryOnly = true, onlyCausedByThemselves = true), players = Players.Each(PlayerFilter.Opponent)),
        loyalty(-1, mill(4, Players.Target("player")), move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))), Zone.Exile),
            targets = listOf(targetPlayer)),
    )

    // CR 701.17a, 101.4: every player mills; the cards returned are chosen as it resolves, none or up to two (no targets, CR 608.2d); the spell
    // exiles itself instead of going to the graveyard (CR 608.2n)
    @Test
    fun pactOfHindsight() = card(
        name = "Pact of Hindsight",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Each player mills four cards. Return up to two instant and/or sorcery cards from your graveyard to your hand. Exile Pact of Hindsight.",
    ) parsesTo abilities(
        spell(mill(4, Players.Each(PlayerFilter.Any)),
            Step.Choose(Choice.Objects(inYourGraveyard(or(instant, sorcery)), n(0), n(2)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Self, Zone.Exile)),
    )

    // CR 614.1a, 614.11: a draw from an empty library becomes a win; CR 608.2c: after drawing seven, an empty library wins too; CR 701.17a
    @Test
    fun varoWielderOfRiddles() = card(
        name = "Varo, Wielder of Riddles",
        cost = "{1}{U}{U}{U}",
        type = "Legendary Planeswalker — Jace",
        loyalty = "4",
        text = """
            If you would draw a card while your library has no cards in it, you win the game instead.
            [+1]: Target player mills two cards. Draw a card.
            [−8]: Draw seven cards. Then if your library has no cards in it, you win the game.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.Draw(PlayerFilter.You), instead = Instructions(steps = listOf(doing(Effect.WinGame(Players.You))))),
            condition = yourLibraryEmpty),
        loyalty(1, mill(2, Players.Target("player")), draw(1), targets = listOf(targetPlayer)),
        loyalty(-8, draw(7), ifThen(yourLibraryEmpty, doing(Effect.WinGame(Players.You)))),
    )

    // CR 118.9: the permission's alternative cost for spells is life equal to the mana value; CR 305.1: a land is played, never paid for;
    // CR 701.21a (ten permanents sacrificed as a cost)
    @Test
    fun tyrantsBastion() = card(
        name = "Tyrant's Bastion",
        cost = "{3}{B}{B}{B}",
        type = "Legendary Artifact",
        text = """
            You may look at the top card of your library any time.
            You may play lands and cast spells from the top of your library. If you cast a spell this way, pay life equal to its mana value rather than pay its mana cost.
            {T}, Sacrifice ten nonland permanents: Each opponent loses 10 life.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true))),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Land, topOnly = true, holder = PlayerFilter.You), affects = Objects.Each(and(inZone(Zone.Library), yours))),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Cast, topOnly = true, holder = PlayerFilter.You, cost = payLifeEqualToManaValue),
            affects = Objects.Each(and(inZone(Zone.Library), yours))),
        activated(cost(tap, CostPart.Sacrifice(CostObjects.Choose(and(nonland, permanentFilter), count = n(10)))), loseLife(10, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 614.1a: one more +1/+1 counter than would be put on it
    @Test
    fun pellLoyalHound() = card(
        name = "Pell, Loyal Hound",
        cost = "{3}{G}",
        type = "Legendary Creature — Dog",
        pt = "3/3",
        text = """
            Vigilance, trample
            If one or more +1/+1 counters would be put on Pell, that many plus one +1/+1 counters are put on it instead.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Trample,
        static(Mechanic.Replacement(EventPattern.CountersPut(ObjectFilter.Is(Objects.Self), p1p1), modify = listOf(Modification.AddAmount(n(1))))),
    )

    // CR 107.3m, 614.1c: X as it was cast; CR 615.1a, 615.5: the damage is prevented and that many counters removed, only while it has one
    @Test
    fun hollowformConjurant() = card(
        name = "Hollowform Conjurant",
        cost = "{X}",
        type = "Creature — Spirit Monk",
        pt = "0/0",
        text = """
            This creature enters with X +1/+1 counters on it.
            If damage would be dealt to this creature while it has a +1/+1 counter on it, prevent that damage and remove that many +1/+1 counters from this creature.
        """,
    ) parsesTo abilities(
        entersWith(p1p1, Value.CastX(of = Objects.Self)),
        Ability.Static(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self))),
            additional = Instructions(steps = listOf(Step.Do(Effect.RemoveCounters(Objects.Self, p1p1, Value.EventAmount)))))),
            condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 1)), affects = Affected.Objects(Objects.Self)),
    )

    // CR 614.1a, 609.7: another red source you control (a spell or a permanent, not this planeswalker) to any permanent or player (CR 120.1)
    @Test
    fun ressaVeneratedFlamecaller() = card(
        name = "Ressa, Venerated Flamecaller",
        cost = "{4}{R}",
        type = "Legendary Planeswalker — Jaya",
        loyalty = "5",
        text = """
            If another red source you control would deal damage to a permanent or player, it deals that much damage plus 1 to that permanent or player instead.
            [−2]: Ressa deals 2 damage to any target.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.Damage(and(another, ObjectFilter.OfColor(ColorRef.Literal(Color.Red)), you), RecipientFilter()),
            modify = listOf(Modification.AddAmount(n(1))))), affects = Affected.Objects(Objects.Self)),
        loyalty(-2, damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 614.6, 603.7a: the card is exiled instead as the spell resolves, and only then is the return at the next end step set up (as rebound,
    // CR 702.88a); CR 115.1: a spell with any target that's a creature you control
    @Test
    fun plumeTheRestored() = card(
        name = "Plume, the Restored",
        cost = "{R}{W}{W}",
        type = "Legendary Creature — Angel",
        pt = "3/4",
        text = """
            Flying
            Whenever you cast an instant or sorcery spell that targets a creature you control, exile that card instead of putting it into your graveyard as it resolves. If you do, return it to your hand at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(and(or(instant, sorcery), spellFilter, ObjectFilter.Targets(Objects.Each(creatureYouControl)))),
            doing(Effect.SpellGets(Objects.EventObject(EventRole.Object), listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Affected), from = Zone.Stack, to = Zone.Graveyard, resolving = true),
                instead = Instructions(steps = listOf(
                    move(Objects.EventObject(EventRole.Before), Zone.Exile, postBind = "exiled"),
                    doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                        move(Objects.Bound("exiled"), Zone.Hand)))))))))))),
    )

    // CR 611.3a: both abilities only during your turn; CR 601.2f, 602.2b (equip costs {1} less); CR 107.3k, 606.4 (−X)
    @Test
    fun torvaStormOfIron() = card(
        name = "Torva, Storm of Iron",
        cost = "{2}{R/W}{R/W}",
        type = "Legendary Planeswalker — Nahiri",
        loyalty = "6",
        text = """
            During your turn, creatures you control have first strike and equip abilities you activate cost {1} less to activate.
            [−X]: Torva deals X damage to target tapped creature.
        """,
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), affects = Objects.Each(creatureYouControl), condition = Condition.YourTurn),
        static(Mechanic.CostChange(and(ObjectFilter.AbilityOf(keyword = Keyword.Equip.Kind), you), arcanum.api.CostChange.Less(arcanum.api.ManaCost.parse("{1}")!!, n(1))),
            condition = Condition.YourTurn),
        Ability.Activated(cost(CostPart.Loyalty(Value.Times(Value.Announced(name = "X"), -1))), Instructions(
            targets = listOf(slot("creature", and(tapped, creature))),
            steps = listOf(damage(Value.Announced(name = "X"), toObjects(target("creature")))), announced = listOf("X")), anyTime),
    )

    // CR 614.1c, 614.12, 614.15: the counter only if it would enter as a creature, judged as it would enter; CR 603.7a, 610.3 (the return)
    @Test
    fun chronalSidestep() = card(
        name = "Chronal Sidestep",
        cost = "{1}{U}",
        type = "Instant",
        text = "Exile target permanent you control. Return that card to the battlefield under its owner's control at the beginning of the next end step. If it enters as a creature, it enters with an additional +1/+1 counter on it.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile, postBind = "exiled"),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(
                steps = listOf(move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled")), postBind = "returned")),
                replacements = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound("exiled")), to = Zone.Battlefield),
                    modify = listOf(Modification.EntersWithCounters(p1p1, n(1), ifEntersAs = creature))))))),
            targets = listOf(slot("permanent", and(permanentFilter, you)))),
    )
}
