package arcanum.parser.sets.m15

import arcanum.api.AbilityKind
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2015 chunk 04a: tokens with islandwalk, two groups destroyed at once, one more loyalty activation, an emblem's "attacks you", an "if it isn't a
 * mana ability" trigger, lands with one more type, a life total that becomes equal to the starting one, discarded cards by a list of what they aren't,
 * damage prevented by the source's colour, attackers put on the top or bottom of their owners' libraries. */
class M15Chunk04aUnreadCardsTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val islandwalk = Keyword.Landwalk(sub("Island"), "Islandwalk")
    private val squid = creatureToken("Squid", listOf(Color.Blue), 1, 1, abilities = listOf(islandwalk))
    private val notYours = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private val paid = "paid"
    private fun preventThisTurn(event: EventPattern) = doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(event)), null, Duration.EndOfTurn))

    // CR 702.14a (type + "walk"), 603.10a, 608.2h (its counters as it last existed)
    @Test
    fun chasmSkulker() = card(
        name = "Inkdeep Prowler",
        cost = "{2}{U}",
        type = "Creature — Squid Horror",
        pt = "1/1",
        text = """
            Whenever you draw a card, put a +1/+1 counter on this creature.
            When this creature dies, create X 1/1 blue Squid creature tokens with islandwalk, where X is the number of +1/+1 counters on this creature. (They can't be blocked as long as defending player controls an Island.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Draw(PlayerFilter.You)), counters(Objects.Self)),
        triggered(diesSelf, create(squid, Value.Of(NumericProperty.Counters(p1p1), Objects.EventObject(EventRole.Before), Combine.Single))),
    )

    // CR 702.14a, 111.4
    @Test
    fun coralBarrier() = card(
        name = "Reefguard Bulwark",
        cost = "{2}{U}",
        type = "Creature — Wall",
        pt = "1/3",
        text = """
            Defender (This creature can't attack.)
            When this creature enters, create a 1/1 blue Squid creature token with islandwalk. (It can't be blocked as long as defending player controls an Island.)
        """,
    ) parsesTo abilities(Keyword.Defender, triggered(entersSelf, create(squid)))

    // CR 608.2f, 701.8a: one event; a permanent that is both is destroyed once
    @Test
    fun inGarruksWake() = card(
        name = "Wake of the Huntmaster",
        cost = "{7}{B}{B}",
        type = "Sorcery",
        text = "Destroy all creatures you don't control and all planeswalkers you don't control.",
    ) parsesTo abilities(spell(destroy(Objects.Each(or(and(creature, notYours), and(planeswalker, notYours))))))

    // CR 603.4 (any planeswalker's, whatever became of it), 606.3, 611.2c (no characteristic changes: a planeswalker that comes later too)
    @Test
    fun theChainVeil() = card(
        name = "The Veilbound Links",
        cost = "{4}",
        type = "Legendary Artifact",
        text = """
            At the beginning of your end step, if you didn't activate a loyalty ability of a planeswalker this turn, you lose 2 life.
            {4}, {T}: For each planeswalker you control, you may activate one of its loyalty abilities once this turn as though none of its loyalty abilities have been activated this turn.
        """,
    ) parsesTo abilities(
        triggered(yourEndStep, loseLife(2), interveningIf = Condition.Not(Condition.HappenedThisTurn(
            EventPattern.Activate(planeswalker, PlayerFilter.You, kind = AbilityKind.Loyalty), atLeast = 1, measure = Measure.Events))),
        activated(cost(mana("{4}"), tap), doing(Effect.ApplyMechanics(listOf(Mechanic.AdditionalLoyaltyActivations(1)),
            Affected.Objects(Objects.Each(and(planeswalker, you))), Duration.EndOfTurn))),
    )

    // CR 114.2 (the emblem is that opponent's, so "you" is them), 508.3a (a creature attacking that player, not their planeswalker)
    @Test
    fun garrukApexPredator() = card(
        name = "Corvek, Wild Tyrant",
        cost = "{5}{B}{G}",
        type = "Legendary Planeswalker — Garruk",
        loyalty = "5",
        text = """
            [+1]: Destroy another target planeswalker.
            [+1]: Create a 3/3 black Beast creature token with deathtouch.
            [−3]: Destroy target creature. You gain life equal to its toughness.
            [−8]: Target opponent gets an emblem with "Whenever a creature attacks you, it gets +5/+5 and gains trample until end of turn."
        """,
    ) parsesTo abilities(
        loyalty(1, destroy(target("planeswalker")), targets = listOf(slot("planeswalker", and(another, planeswalker)))),
        loyalty(1, create(creatureToken("Beast", listOf(Color.Black), 3, 3, abilities = listOf(Keyword.Deathtouch)))),
        loyalty(-3, doing(Effect.Destroy(target("creature"), postBind = "destroyed")), doing(Effect.GainLife(Players.You, toughness(target("creature")))), targets = listOf(slot("creature", creature))),
        loyalty(-8, doing(Effect.CreateEmblem(listOf(triggered(on(EventPattern.Attack(creature, target = RecipientFilter(players = PlayerFilter.You))),
            pump(Objects.EventObject(EventRole.Object), 5, 5, has(Keyword.Trample)))), players = Players.Target("opponent"))), targets = listOf(targetOpponent)),
    )

    // CR 603.4, 605.1a (a mana ability doesn't trigger it), 118.12, 707.10, 707.10c
    @Test
    fun kurkeshOnakkeAncient() = card(
        name = "Orrum, Forge Elder",
        cost = "{2}{R}{R}",
        type = "Legendary Creature — Ogre Spirit",
        pt = "4/3",
        text = "Whenever you activate an ability of an artifact, if it isn't a mana ability, you may pay {R}. If you do, copy that ability. You may choose new targets for the copy.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Activate(and(artifact, permanentFilter), PlayerFilter.You)),
            Step.Pay(manaCost("{R}"), payer = Players.You, mandatory = false, bind = paid),
            ifThen(Condition.Did(paid), doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), controller = Players.You, newTargets = true)))),
    )

    // CR 305.7 ("in addition": the lands keep their types), 702.14a: only islandwalk, not another landwalk, lets a creature attack
    @Test
    fun stormtideLeviathan() = card(
        name = "Drowned World Titan",
        cost = "{5}{U}{U}{U}",
        type = "Creature — Leviathan",
        pt = "8/8",
        text = """
            Islandwalk (This creature can't be blocked as long as defending player controls an Island.)
            All lands are Islands in addition to their other types.
            Creatures without flying or islandwalk can't attack.
        """,
    ) parsesTo abilities(
        islandwalk,
        static(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Island")))), affects = Objects.Each(land)),
        static(Mechanic.CantAttack(), affects = Objects.Each(and(creature, not(kw(Keyword.Flying)),
            not(ObjectFilter.HasKeyword(Keyword.Landwalk.Kind, landwalk = sub("Island")))))),
    )

    // CR 603.4, 119.5, 103.4: "it" is the life total
    @Test
    fun resoluteArchangel() = card(
        name = "Unbowed Archseraph",
        cost = "{5}{W}{W}",
        type = "Creature — Angel",
        pt = "4/4",
        text = """
            Flying
            When this creature enters, if your life total is less than your starting life total, it becomes equal to your starting life total.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, doing(Effect.SetLife(Players.You, Value.StartingLife(Players.You))),
            interveningIf = Condition.Compare(Value.LifeOf(Players.You), Comparison.Less, Value.StartingLife(Players.You))),
    )

    // CR 701.9a, 603.2c (one trigger a card)
    @Test
    fun wasteNot() = card(
        name = "Squander Nothing",
        cost = "{1}{B}",
        type = "Enchantment",
        text = """
            Whenever an opponent discards a creature card, create a 2/2 black Zombie creature token.
            Whenever an opponent discards a land card, add {B}{B}.
            Whenever an opponent discards a noncreature, nonland card, draw a card.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Discard(creature, PlayerFilter.Opponent)), create(creatureToken("Zombie", listOf(Color.Black), 2, 2))),
        triggered(on(EventPattern.Discard(land, PlayerFilter.Opponent)),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{B}{B}")!!)), Players.You))),
        triggered(on(EventPattern.Discard(and(not(creature), not(land)), PlayerFilter.Opponent)), draw(1)),
    )

    // CR 608.2d (the colour is chosen as the ability resolves), 609.7b, 615.1a, 115.3 (another: not Avacyn)
    @Test
    fun avacynGuardianAngel() {
        val chooseColor = Step.Choose(Choice.Color(), bind = "color", chooser = Players.You)
        val ofColor = ObjectFilter.OfColor(ColorRef.Chosen("color"))
        val either = "player or planeswalker"
        card(
            name = "Serah, Warden Angel",
            cost = "{2}{W}{W}{W}",
            type = "Legendary Creature — Angel",
            pt = "5/4",
            text = """
                Flying, vigilance
                {1}{W}: Prevent all damage that would be dealt to another target creature this turn by sources of the color of your choice.
                {5}{W}{W}: Prevent all damage that would be dealt to target player or planeswalker this turn by sources of the color of your choice.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            Keyword.Vigilance,
            activated(manaCost("{1}{W}"), chooseColor, preventThisTurn(EventPattern.Damage(ofColor, RecipientFilter(objects = ObjectFilter.Is(target("creature"))))),
                targets = listOf(slot("creature", and(another, creature)))),
            activated(manaCost("{5}{W}{W}"), chooseColor, preventThisTurn(EventPattern.Damage(ofColor, RecipientFilter(
                objects = ObjectFilter.Is(target(either)), players = PlayerFilter.Is(Players.Target(either))))),
                targets = listOf(TargetSlot(either, TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1)))),
        )
    }

    // CR 615.1a, 609.7b (the colour as the damage would be dealt), 105.2c (a colorless creature is nongreen)
    @Test
    fun huntersAmbush() = card(
        name = "Thicket Stalkers' Trap",
        cost = "{2}{G}",
        type = "Instant",
        text = "Prevent all combat damage that would be dealt by nongreen creatures this turn.",
    ) parsesTo abilities(
        spell(preventThisTurn(EventPattern.Damage(and(not(ObjectFilter.OfColor(Color.Green)), creature), RecipientFilter(), combat = true))),
    )

    // CR 101.4 (each owner chooses in turn order), 401.4 (and arranges theirs), 608.2f (one event)
    @Test
    fun aetherspouts() {
        val theirs = and(attacking, creature, ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("player"))))
        val top = Objects.Bound("top")
        fun put(what: Objects, position: Int) = doing(Effect.Move(what, Destination(Zone.Library, libraryPosition = position)))
        card(
            name = "Skyward Waterspouts",
            cost = "{3}{U}{U}",
            type = "Instant",
            text = "For each attacking creature, its owner puts it on their choice of the top or bottom of their library.",
        ) parsesTo abilities(
            spell(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true, steps = listOf(
                Step.Choose(Choice.Objects(theirs, n(0), null), bind = "top", chooser = Players.Bound("player"),
                    text = "Choose which go on top of your library (the rest go on the bottom)"),
                Step.Simultaneously(listOf(put(top, 0), put(Objects.Except(Objects.Each(theirs), top), -1)))))),
        )
    }
}
