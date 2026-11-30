package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KHM chunk 05: Changeling (CR 702.73), and what those creatures do with creature types. Invented names, the real oracle text. */
class KhmChunk05ChangelingTest {
    private val creatureType = SharedQuality.CreatureType

    // CR 702.73a (changeling), 205.3m: three or more creatures with a creature type in common, checked as it enters (CR 603.4)
    @Test
    fun kinseekers() = card(
        name = "Khm05 Tidewatch Kinfolk",
        cost = "{3}{U}",
        type = "Creature — Shapeshifter",
        pt = "2/4",
        text = """
            Changeling (This card is every creature type.)
            When this creature enters, if you control three or more creatures that share a creature type, put a +1/+1 counter on this creature, then scry 1.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        triggered(entersSelf, counters(Objects.Self, 1), scry(1),
            interveningIf = Condition.Compare(Value.MostSharing(Objects.Each(creatureYouControl), creatureType), Comparison.AtLeast, n(3))),
    )

    // CR 707.9b, 614.1c: enters as a copy except it is also legendary and snow; only as a creature does it enter with two more counters and have changeling
    @Test
    fun moritteLike() = card(
        name = "Ilmyr of the Thaw",
        cost = "{2}{G}{U}{U}",
        type = "Legendary Snow Creature — Shapeshifter",
        pt = "0/0",
        text = """
            Changeling (This card is every creature type.)
            You may have Ilmyr enter as a copy of a permanent you control, except it's legendary and snow in addition to its other types and, if it's a creature, it enters with two additional +1/+1 counters on it and has changeling.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(
            Modification.EntersAsCopy(and(permanentFilter, you),
                listOf(CopyException.Types(addSupertypes = listOf(Supertype.Legendary, Supertype.Snow)),
                    CopyException.IfType(CardType.Creature, listOf(CopyException.AddAbilities(listOf(Keyword.Changeling))))),
                optional = true,
                withCounters = listOf(Modification.EntersWithCounters(p1p1, n(2), ifEntersAs = creature)))))),
    )

    // CR 603.4 (intervening if), 115.1 (what a spell targets), 707.2 (token copy of one chosen as it resolves)
    // CR 701.9, 113.6: the discard trigger works from the hand, caused by an opponent's spell or ability only
    @Test
    fun orvarLike() = card(
        name = "Khm05 Orlin the Shapeless",
        cost = "{3}{U}",
        type = "Legendary Creature — Shapeshifter",
        pt = "3/3",
        text = """
            Changeling
            Whenever you cast an instant or sorcery spell, if it targets one or more other permanents you control, create a token that's a copy of one of those permanents.
            When a spell or ability an opponent controls causes you to discard this card, create a token that's a copy of target permanent.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        triggered(youCast(or(instant, sorcery)),
            Step.Choose(Choice.Objects(and(inZone(Zone.Battlefield), you, not(ObjectFilter.Is(Objects.Self)), ObjectFilter.TargetedBy(Objects.EventObject(EventRole.Object))),
                n(1), n(1)), bind = "copied", chooser = Players.You),
            doing(Effect.CreateToken(TokenSpec.CopyOf(Objects.Bound("copied")), n(1), Players.You, bind = "token")),
            interveningIf = Condition.Exists(and(permanentFilter, you, not(ObjectFilter.Is(Objects.Self)),
                ObjectFilter.TargetedBy(Objects.EventObject(EventRole.Object))), 1)),
        triggered(on(EventPattern.Discard(ObjectFilter.Is(Objects.Self), PlayerFilter.You, causedBy = ObjectFilter.ControlledBy(PlayerFilter.Opponent))),
            doing(Effect.CreateToken(TokenSpec.CopyOf(target("permanent")), n(1), Players.You)),
            targets = listOf(slot("permanent", permanentFilter))),
    )

    // CR 702.73a, 607.2d: choose a type as it enters; later creatures of that type
    @Test
    fun bloodlinePretenderLike() = card(
        name = "Khm05 Kindred Pretender",
        cost = "{3}",
        type = "Artifact Creature — Shapeshifter",
        pt = "2/2",
        text = """
            Changeling (This card is every creature type.)
            As this creature enters, choose a creature type.
            Whenever another creature you control of the chosen type enters, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(
            Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", remember = true, chooser = Players.You)))))),
        triggered(enters(and(another, creature, you, ObjectFilter.Sub(SubtypeRef.Remembered("type")))), counters(Objects.Self, 1)),
    )

    // CR 702.73a: "another creature you control named X" counts a changeling too, being a creature with that name
    @Test
    fun gladewalkerRitualistLike() = card(
        name = "Khm05 Glade Ritualist",
        cost = "{2}{G}",
        type = "Creature — Shapeshifter",
        pt = "3/3",
        text = """
            Changeling (This card is every creature type.)
            Whenever another creature you control named Khm05 Glade Ritualist enters, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        triggered(enters(and(another, creatureYouControl, ObjectFilter.Named("Khm05 Glade Ritualist"))), draw(1)),
    )

    @Test
    fun guardianGladewalkerLike() = card(
        name = "Khm05 Glade Guardian",
        cost = "{1}{G}",
        type = "Creature — Shapeshifter",
        pt = "1/1",
        text = """
            Changeling (This card is every creature type.)
            When this creature enters, put a +1/+1 counter on target creature.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        triggered(entersSelf, counters(target("creature"), 1), targets = listOf(slot("creature", creature))),
    )

    @Test
    fun gladeWardenLike() = card(
        name = "Khm05 Glade Warden",
        cost = "{3}{G}",
        type = "Creature — Shapeshifter",
        pt = "3/3",
        text = """
            Changeling (This card is every creature type.)
            {2}{G}, {T}, Exile a creature card from your graveyard: Put two +1/+1 counters on target creature. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        activated(Cost(listOf(CostPart.Mana(ManaCost.parse("{2}{G}")!!), CostPart.TapSelf,
            CostPart.Exile(CostObjects.Choose(creature, n(1)), from = Zone.Graveyard))),
            counters(target("creature"), 2), targets = listOf(slot("creature", creature)), rules = asSorcery),
    )

    @Test
    fun maskedVandalLike() = card(
        name = "Khm05 Masked Brigand",
        cost = "{1}{G}",
        type = "Creature — Shapeshifter",
        pt = "1/3",
        text = """
            Changeling (This card is every creature type.)
            When this creature enters, you may exile a creature card from your graveyard. If you do, exile target artifact or enchantment an opponent controls.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        triggered(entersSelf,
            Step.Pay(Cost(listOf(CostPart.Exile(CostObjects.Choose(creature, n(1)), from = Zone.Graveyard))), emptyList(), Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), move(target("permanent"), Zone.Exile)),
            targets = listOf(slot("permanent", and(or(artifact, enchantment), opponents)))),
    )

    @Test
    fun mistwalkerLike() = card(
        name = "Khm05 Mist Strider",
        cost = "{2}{U}",
        type = "Creature — Shapeshifter",
        pt = "1/4",
        text = """
            Changeling (This card is every creature type.)
            Flying
            {1}{U}: This creature gets +1/-1 until end of turn.
        """,
    ) parsesTo abilities(Keyword.Changeling, Keyword.Flying, activated(manaCost("{1}{U}"), pump(Objects.Self, 1, -1)))

    @Test
    fun realmwalkerLike() = card(
        name = "Khm05 Realm Strider",
        cost = "{2}{G}",
        type = "Creature — Shapeshifter",
        pt = "2/3",
        text = """
            Changeling (This card is every creature type.)
            As this creature enters, choose a creature type.
            You may look at the top card of your library any time.
            You may cast creature spells of the chosen type from the top of your library.
        """,
    ) parsesTo abilities(
        Keyword.Changeling,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(
            Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", remember = true, chooser = Players.You)))))),
        playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true))),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Cast, topOnly = true, holder = PlayerFilter.You),
            affects = Objects.Each(and(creature, ObjectFilter.Category(ObjectCategory.Card), ObjectFilter.Sub(SubtypeRef.Remembered("type")), inZone(Zone.Library),
                ObjectFilter.OwnedBy(PlayerFilter.You)))),
    )
}
