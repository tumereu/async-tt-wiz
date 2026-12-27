package arcanum.parser.sets.hou

import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.Mechanic
import arcanum.api.Modification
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
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/**
 * HOU chunk 06, the Hours, counters and the last Deserts: the invented names carry the oracle text of Wall of Forgotten Pharaohs, Abandoned
 * Sarcophagus, Lethal Sting, Gilded Cerodon, Sand Strangler, Banewhip Punisher, Wretched Camel, Gideon's Defeat, Hazoret's Undying Fury, Hour of
 * Eternity, Solemnity, Hour of Devastation, Torment of Hailfire, Endless Sands and Majestic Myriarch.
 */
class HouChunk06HoursAndCountersTest {
    private val white: ObjectFilter = ObjectFilter.OfColor(ColorRef.Literal(Color.White))
    private val blocking: ObjectFilter = ObjectFilter.HasStatus(arcanum.api.Status.Blocking)
    private val cyclingKind: KeywordKind = Keyword.Cycling.Kind

    /** "… gains flying until end of turn if you control a creature with flying. The same is true for …": the keyword abilities of those kinds
     * the creatures you control have as it resolves, each as it is (CR 608.2h, 611.2c, 702.11d, 702.19c). */
    private fun sharedKeywords(affected: Objects, from: ObjectFilter, vararg kinds: KeywordKind): Step =
        doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilitiesOf(Objects.Each(from), onlyKeywords = kinds.toList(), asResolved = true)),
            Affected.Objects(affected), Duration.EndOfTurn))

    // CR 702.3b (defender), 602.5b (an activation restriction: either Desert counts, CR 109.2, 404.1), 115.4 (a player or planeswalker target)
    @Test
    fun wallOfBuriedKings() = card(
        name = "Wall of Buried Kings",
        cost = "{2}",
        type = "Artifact Creature — Wall",
        pt = "0/4",
        text = """
            Defender
            {T}: This creature deals 1 damage to target player or planeswalker. Activate only if you control a Desert or there is a Desert card in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(tap), damage(1, Recipients(target = "player or planeswalker")),
            targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1))),
            rules = anyTime.copy(condition = desertCondition)),
    )

    // CR 601.3e (the spell is judged with the abilities it has on the Stack; cycling exists in every zone, CR 702.29b), 614.1a (instead),
    // 702.29c + 702.29f (cycled: discarded to pay a cycling or typecycling cost), 111.1 (a token isn't a card)
    @Test
    fun forsakenReliquary() = card(
        name = "Forsaken Reliquary",
        cost = "{3}",
        type = "Artifact",
        text = """
            You may cast spells that have a cycling ability from your graveyard.
            If a card that has a cycling ability would be put into your graveyard from anywhere and it wasn't cycled, exile it instead.
        """,
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, resultingSpell = kw(cyclingKind), holder = PlayerFilter.You),
            affects = Objects.Each(inYourGraveyard())),
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(cardFilter, kw(cyclingKind), ObjectFilter.OwnedBy(PlayerFilter.You)), to = Zone.Graveyard,
            notCycled = true), modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
    )

    // CR 601.2b + 601.2h (an additional cost: a creature of the caster's chosen as it is paid), 118.3 (one that can't get the counter can't pay it),
    // 701.8a (destroy)
    @Test
    fun venomLance() = card(
        name = "Venom Lance",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, put a -1/-1 counter on a creature you control.
            Destroy target creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.PutCounters(m1m1, n(1), CostObjects.Choose(creature, count = n(1)))))),
        spell(destroy(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 603.4 (an intervening "if": checked as it triggers and as it resolves), 509.1b (can't block), 611.2a (this turn)
    @Test
    fun giltHornedBeast() = card(
        name = "Gilt Horned Beast",
        cost = "{4}{R}",
        type = "Creature — Beast",
        pt = "4/4",
        text = """
            Whenever this creature attacks, if you control a Desert or there is a Desert card in your graveyard, target creature can't block this turn.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(slot("creature", creature)),
            interveningIf = desertCondition),
    )

    // CR 603.4, 603.6a (enters), 608.2d ("you may have": the choice as it resolves), 120.3
    @Test
    fun duneThrottler() = card(
        name = "Dune Throttler",
        cost = "{3}{R}",
        type = "Creature — Beast",
        pt = "3/3",
        text = """
            When this creature enters, if you control a Desert or there is a Desert card in your graveyard, you may have this creature deal 3 damage to target creature.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(damage(3, toObjects(target("creature")))), player = Players.You), targets = listOf(slot("creature", creature)),
            interveningIf = desertCondition),
    )

    // CR 608.2d, 122.1 (a -1/-1 counter), 115.1 (a target with a -1/-1 counter on it, checked again as it resolves, CR 608.2b), 701.21a
    @Test
    fun scourgelashEnforcer() = card(
        name = "Scourgelash Enforcer",
        cost = "{2}{B}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            When this creature enters, you may put a -1/-1 counter on target creature.
            {B}, Sacrifice this creature: Destroy target creature that has a -1/-1 counter on it.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(counters(target("creature"), 1, m1m1)), player = Players.You), targets = listOf(slot("creature", creature))),
        activated(cost(mana("{B}"), sacrificeSelf), destroy(target("creature")),
            targets = listOf(slot("creature", and(creature, ObjectFilter.HasCounter(m1m1, atLeast = 1))))),
    )

    // CR 603.6c + 603.10a (dies), 603.4, 701.9b (the player chooses the card)
    @Test
    fun witheredDromedary() = card(
        name = "Withered Dromedary",
        cost = "{1}{B}",
        type = "Creature — Zombie Camel",
        pt = "2/1",
        text = """
            When this creature dies, if you control a Desert or there is a Desert card in your graveyard, target player discards a card.
        """,
    ) parsesTo abilities(
        triggered(diesSelf, discard(1, Players.Target("player")), targets = listOf(targetPlayer), interveningIf = desertCondition),
    )

    // CR 508.1k + 509.1g (an attacking or blocking creature), 400.7 + 608.2h (whether it was a Gideon planeswalker: as it last existed on the
    // battlefield, not the card in exile)
    @Test
    fun championsDownfall() = card(
        name = "Champion's Downfall",
        cost = "{W}",
        type = "Instant",
        text = """
            Exile target white creature that's attacking or blocking. If it was a Gideon planeswalker, you gain 5 life.
        """,
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile, postBind = "exiled"),
            ifThen(Condition.ObjectMatches(target("creature"), and(sub("Gideon"), planeswalker)), gainLife(5)),
            targets = listOf(slot("creature", and(or(attacking, blocking), white, creature)))),
    )

    // CR 701.24a (shuffle), 401.1 (the top cards of that library), 608.2g (cast while it resolves, each spell's mana value on its own, CR 601.3e),
    // 118.9 (without paying), 502.3 + 611.2c (the lands you control as your next untap step comes, those you begin to control later too)
    @Test
    fun furyOfTheUndyingFlame() = card(
        name = "Fury of the Undying Flame",
        cost = "{4}{R}{R}",
        type = "Sorcery",
        text = """
            Shuffle your library, then exile the top four cards. You may cast any number of spells with mana value 5 or less from among them without paying their mana costs. Lands you control don't untap during your next untap step.
        """,
    ) parsesTo abilities(
        spell(
            shuffle,
            doing(Effect.Move(Objects.LibraryCards(Players.You, n(4), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
            doing(Effect.Cast(Objects.Bound("exiled"), PlayKind.Cast, withoutPaying = true, caster = Players.You, anyNumber = true,
                resultingSpell = manaValue(Comparison.AtMost, 5))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.Each(and(land, you))),
                Duration.ThroughNextStep(TurnStep.Untap, Players.You))),
        ),
    )

    // CR 107.3a + 601.2c (exactly X targets), 400.7 (the cards exiled this way), 608.2c (one token for each such card, a copy of that card),
    // 707.9b (except a 4/4 black Zombie: its other creature types replaced, its mana cost kept), 111.1
    @Test
    fun hourOfEndlessRest() = card(
        name = "Hour of Endless Rest",
        cost = "{X}{X}{U}{U}{U}",
        type = "Sorcery",
        text = """
            Exile X target creature cards from your graveyard. For each card exiled this way, create a token that's a copy of that card, except it's a 4/4 black Zombie.
        """,
    ) parsesTo abilities(
        spell(
            move(target("cards"), Zone.Exile, postBind = "exiled").thisWay(),
            Step.ForEach(Each.Objects(Objects.Where(Objects.Bound("exiled"), cardFilter)), bind = "card", steps = listOf(
                doing(Effect.CreateToken(TokenSpec.CopyOf(Objects.Bound("card"), except = listOf(
                    CopyException.PowerToughness(4, 4),
                    CopyException.Colors(listOf(ColorRef.Literal(Color.Black))),
                    CopyException.Types(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Zombie"))), replaceSubtypes = true),
                )), n(1), Players.You)))),
            targets = listOf(TargetSlot("cards", TargetKind.Objects(inYourGraveyard(creature)), min = Value.Announced("X"), max = Value.Announced("X"))),
            announced = listOf("X")),
    )

    // CR 122.1 + 614.1a (no counters are put on a player, or on such a permanent, as it enters too, CR 122.6, 614.1c; cards elsewhere still get
    // them, CR 109.2), 118.3 (a cost that puts them there can't be paid)
    @Test
    fun graveStillness() = card(
        name = "Grave Stillness",
        cost = "{2}{W}",
        type = "Enchantment",
        text = """
            Players can't get counters.
            Counters can't be put on artifacts, creatures, enchantments, or lands.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.PlayerCountersPut(PlayerFilter.Any), modify = listOf(Modification.Skip))),
        static(Mechanic.Replacement(EventPattern.CountersPut(and(or(artifact, creature, enchantment, land), inZone(Zone.Battlefield))),
            modify = listOf(Modification.Skip))),
    )

    // CR 611.2c (the creatures on the battlefield as it resolves lose indestructible), 120.2 (one damage event to each creature and each
    // planeswalker that isn't a Bolas), 205.3j (Bolas is a planeswalker type)
    @Test
    fun hourOfCinders() = card(
        name = "Hour of Cinders",
        cost = "{3}{R}{R}",
        type = "Sorcery",
        text = """
            All creatures lose indestructible until end of turn. Hour of Cinders deals 5 damage to each creature and each non-Bolas planeswalker.
        """,
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(Objects.Each(creature), Mechanic.LoseAbilities(Keyword.Indestructible.kind)),
            damage(5, toObjects(Objects.Each(or(creature, and(not(sub("Bolas")), planeswalker))))),
        ),
    )

    // CR 107.3a (X), 608.2c (the process done X times, each time on its own), 101.4 (each opponent chooses in turn order, then the actions
    // happen together), 118.12 ("unless"), 701.21a, 701.9a
    @Test
    fun tormentOfSearingSleet() = card(
        name = "Torment of Searing Sleet",
        cost = "{X}{B}{B}",
        type = "Sorcery",
        text = """
            Repeat the following process X times. Each opponent loses 3 life unless that player sacrifices a nonland permanent of their choice or discards a card.
        """,
    ) parsesTo abilities(
        spell(
            Step.Repeat(Value.Announced("X"), listOf(
                Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
                    Step.Pay(
                        Cost(listOf(CostPart.OneOf(listOf(
                            cost(CostPart.Sacrifice(CostObjects.Choose(and(nonland, permanentFilter), count = n(1)))),
                            cost(CostPart.Discard(CostObjects.Choose(cardFilter, count = n(1)))),
                        )))),
                        payer = Players.Bound("opponent"),
                        bind = "paid",
                    ),
                    Step.If(Condition.Not(Condition.Did("paid")), listOf(loseLife(3, Players.Bound("opponent")))),
                ), together = true),
            )),
            announced = listOf("X"),
        ),
    )

    // CR 607.2a (the cards this land's exile ability exiled, linked), 110.2a (each under its owner's control), 400.7 (only those still in exile
    // that are creature cards there)
    @Test
    fun shiftingDunes() = card(
        name = "Shifting Dunes",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {2}, {T}: Exile target creature you control.
            {4}, {T}, Sacrifice this land: Return each creature card exiled with this land to the battlefield under its owner's control.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{2}"), tap), move(target("creature"), Zone.Exile, postBind = "exiled"), doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("creature", creatureYouControl))),
        activated(cost(mana("{4}"), tap, sacrificeSelf),
            Objects.Where(Objects.Remembered("exiled"), and(creature, inZone(Zone.Exile))).let { cards ->
                move(cards, Zone.Battlefield, controller = Players.OwnerOf(cards))
            }),
    )

    // CR 604.3 + 208.2a (a characteristic-defining ability, in every zone), 603.2 (each combat), 608.2h + 611.2c (the keyword abilities
    // creatures you control have as it resolves, kept until end of turn), 702.11d + 702.19c (a variant is gained as it is)
    @Test
    fun regalManifold() = card(
        name = "Regal Manifold",
        cost = "{4}{G}",
        type = "Creature — Chimera",
        pt = "*/*",
        text = """
            Regal Manifold's power and toughness are each equal to twice the number of creatures you control.
            At the beginning of each combat, this creature gains flying until end of turn if you control a creature with flying. The same is true for first strike, double strike, deathtouch, haste, hexproof, indestructible, lifelink, menace, reach, trample, and vigilance.
        """,
    ) parsesTo abilities(
        static(Mechanic.SetPowerToughness(Value.Times(count(creatureYouControl), 2), Value.Times(count(creatureYouControl), 2)), characteristicDefining = true),
        triggered(stepBegins(TurnStep.BeginningOfCombat, PlayerFilter.Any), sharedKeywords(Objects.Self, creatureYouControl,
            Keyword.Flying, Keyword.FirstStrike, Keyword.DoubleStrike, Keyword.Deathtouch, Keyword.Haste, Keyword.Hexproof, Keyword.Indestructible,
            Keyword.Lifelink, Keyword.Menace, Keyword.Reach, Keyword.Trample, Keyword.TrampleOverPlaneswalkers, Keyword.Vigilance)),
    )
}
