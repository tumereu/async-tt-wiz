package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 10: persist, proliferate, protection, rebound, scry, storm, suspend and threshold. Invented names, the real oracle text. */
class Mh1Chunk10PersistProliferateProtectionReboundScryStormSuspendThresholdTest {

    // CR 711.2, 711.7: level counters, not a Class's level
    private fun levelCounters(n: Int) = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(CounterKind.Level, atLeast = n))
    private val levels3to7 = Condition.And(listOf(levelCounters(3), Condition.Not(levelCounters(8))))
    private val sevenInGraveyard = Condition.Exists(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 7)

    // CR 601.2b (additional cost), 702.79a (persist)
    @Test
    fun lesserMantichore() = card(
        name = "Lesser Mantichore", cost = "{2}", type = "Artifact Creature — Masticore", pt = "2/2",
        text = """
            As an additional cost to cast this spell, discard a card.
            {4}: This creature deals 1 damage to target creature.
            Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        activated(cost(mana("{4}")), damage(1, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        Keyword.Persist,
    )

    // CR 702.79a
    @Test
    fun rottingGoblinZombie() = card(
        name = "Rotting Goblin Zombie", cost = "{1}{B}", type = "Creature — Zombie Goblin", pt = "2/2",
        text = "Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)",
    ) parsesTo abilities(Keyword.Persist)

    // CR 702.16a, 701.34a (proliferate)
    @Test
    fun yaldrathThranPhysician() = card(
        name = "Yaldrath, Thran Physician", cost = "{2}{B}{B}", type = "Legendary Creature — Human Cleric", pt = "2/4",
        text = """
            Protection from Humans
            Pay 1 life, Sacrifice another creature: Put a -1/-1 counter on up to one target creature and draw a card.
            {B}{B}, Discard a card: Proliferate. (Choose any number of permanents and/or players, then give each another counter of each kind already there.)
        """,
    ) parsesTo abilities(
        Keyword.Protection(sub("Human")),
        activated(cost(CostPart.PayLife(n(1)), sacrificeA(and(another, creature))),
            counters(target("creature"), 1, CounterKind.PowerToughness(-1, -1)), draw(1),
            targets = listOf(slot("creature", creature, min = 0))),
        activated(cost(mana("{B}{B}"), discardACard), doing(Effect.Action(KeywordAction.Proliferate))),
    )

    // CR 711.2a, 711.2b (level bands), 702.16a (protection from instants), 702.16j (protection from everything)
    @Test
    fun hexwarden() = card(
        name = "Hexwarden", cost = "{G}", type = "Creature — Snake", pt = "2/1",
        text = """
            Level up {1} ({1}: Put a level counter on this. Level up only as a sorcery.)
            LEVEL 3-7
            4/4
            Protection from instants
            LEVEL 8+
            6/6
            Protection from everything
        """,
    ) parsesTo abilities(
        Keyword.LevelUp(manaCost("{1}")),
        Ability.Static(
            mechanics = listOf(Mechanic.SetPowerToughness(n(4), n(4)), Mechanic.GainAbilities(listOf(Keyword.Protection(instant)))),
            condition = levels3to7, affects = Affected.Objects(Objects.Self)),
        Ability.Static(
            mechanics = listOf(Mechanic.SetPowerToughness(n(6), n(6)), Mechanic.GainAbilities(listOf(Keyword.Protection(ObjectFilter.Any)))),
            condition = levelCounters(8), affects = Affected.Objects(Objects.Self)),
    )

    // CR 702.88a (rebound), 400.7 (the returned creature is a new object)
    @Test
    fun ephemeralTether() = card(
        name = "Ephemeral Tether", cost = "{W}", type = "Instant",
        text = """
            Exile target creature you control, then return it to the battlefield under its owner's control.
            Rebound (If you cast this spell from your hand, exile it as it resolves. At the beginning of your next upkeep, you may cast this card from exile without paying its mana cost.)
        """,
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            targets = listOf(slot("creature", and(creature, you)))),
        Keyword.Rebound,
    )

    // CR 702.88a
    @Test
    fun trumpetingThrong() = card(
        name = "Trumpeting Throng", cost = "{2}{G}{G}", type = "Sorcery",
        text = """
            Create a 3/3 green Elephant creature token.
            Rebound (If you cast this spell from your hand, exile it as it resolves. At the beginning of your next upkeep, you may cast this card from exile without paying its mana cost.)
        """,
    ) parsesTo abilities(spell(create(creatureToken("Elephant", listOf(Color.Green), 3, 3))), Keyword.Rebound)

    // CR 701.22a (scry), 205.4g (snow), 603.4 (intervening if), 701.21a (sacrifice)
    @Test
    fun mirrorLakesSlumber() = card(
        name = "Mirror Lake's Slumber", cost = "{1}{U}", type = "Legendary Snow Enchantment",
        text = """
            Whenever Mirror Lake's Slumber or another snow permanent you control enters, scry 1.
            At the beginning of your upkeep, if you control ten or more snow permanents, sacrifice Mirror Lake's Slumber. If you do, create Lake Tyrant, a legendary 20/20 black Avatar creature token with flying and indestructible.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(or(ObjectFilter.Is(Objects.Self), and(another, ObjectFilter.Super(Supertype.Snow), permanentFilter, you)), to = Zone.Battlefield)), scry(1)),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Pay(cost(sacrificeSelf), payer = Players.You, mandatory = true, bind = "sacrificed"),
            Step.If(Condition.Did("sacrificed"), then = listOf(create(TokenSpec.Defined(FaceDefinition("Lake Tyrant", colorIndicator = listOf(Color.Black),
                supertypes = listOf(Supertype.Legendary), types = listOf(CardType.Creature), subtypes = listOf(Subtype("Avatar")),
                power = PrintedNumber.Fixed(20), toughness = PrintedNumber.Fixed(20), abilities = listOf(Keyword.Flying, Keyword.Indestructible)))))),
            interveningIf = Condition.Exists(and(ObjectFilter.Super(Supertype.Snow), permanentFilter, you), atLeast = 10)),
    )

    // CR 701.22a, 700.4 (dies)
    @Test
    fun warteyeWitch() = card(
        name = "Marwen Witch", cost = "{2}{B}", type = "Creature — Goblin Shaman", pt = "3/2",
        text = "Whenever this creature or another creature you control dies, scry 1.",
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(or(ObjectFilter.Is(Objects.Self), and(another, creature, you)), from = Zone.Battlefield, to = Zone.Graveyard)), scry(1)),
    )

    // CR 702.40a, 701.6 (counter unless its controller pays)
    @Test
    fun flusterwind() = card(
        name = "Flusterwind", cost = "{U}", type = "Instant",
        text = """
            Counter target instant or sorcery spell unless its controller pays {1}.
            Storm (When you cast this spell, copy it for each spell cast before it this turn. You may choose new targets for the copies.)
        """,
    ) parsesTo abilities(
        spell(
            Step.Pay(manaCost("{1}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(doing(Effect.Counter(target("spell"))))),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter)))),
        Keyword.Storm,
    )

    // CR 702.40a: the copies gain life too
    @Test
    fun weatherTheSquall() = card(
        name = "Weather the Squall", cost = "{1}{G}", type = "Instant",
        text = """
            You gain 3 life.
            Storm (When you cast this spell, copy it for each spell cast before it this turn.)
        """,
    ) parsesTo abilities(spell(gainLife(3)), Keyword.Storm)

    // CR 702.40a, 701.21a (the player chooses which creature to sacrifice)
    @Test
    fun wingSplinters() = card(
        name = "Wing Splinters", cost = "{1}{W}{W}", type = "Instant",
        text = """
            Target player sacrifices an attacking creature of their choice.
            Storm (When you cast this spell, copy it for each spell cast before it this turn. You may choose new targets for the copies.)
        """,
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(attacking, creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Target("player")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetPlayer)),
        Keyword.Storm,
    )

    // CR 702.62a (suspend), 702.40
    @Test
    fun crashingFootsteps() = card(
        name = "Crashing Footsteps", cost = null, type = "Sorcery",
        text = """
            Suspend 4—{G} (Rather than cast this card from your hand, pay {G} and exile it with four time counters on it. At the beginning of your upkeep, remove a time counter. When the last is removed, you may cast it without paying its mana cost.)
            Create two 4/4 green Rhino creature tokens with trample.
        """,
    ) parsesTo abilities(
        Keyword.Suspend(4, manaCost("{G}")),
        spell(create(creatureToken("Rhino", listOf(Color.Green), 4, 4, listOf(Keyword.Trample)), n(2))),
    )

    // CR 702.62a, 702.62b (the suspended card has haste when cast)
    @Test
    fun knightOfOldBenson() = card(
        name = "Knight of Old Benson", cost = "{3}{W}{W}", type = "Creature — Human Knight", pt = "3/3",
        text = """
            Suspend 5—{W} (Rather than cast this card from your hand, you may pay {W} and exile it with five time counters on it. At the beginning of your upkeep, remove a time counter. When the last is removed, you may cast it without paying its mana cost. It has haste.)
            When this creature enters, other creatures you control get +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Suspend(5, manaCost("{W}")),
        triggered(entersSelf, untilEndOfTurn(Objects.Each(and(another, creature, you)), pt(1, 1))),
    )

    // CR 702.62a with a cost of {0}
    @Test
    fun moxTantalum() = card(
        name = "Mox Tantalum", cost = null, type = "Artifact",
        text = """
            Suspend 3—{0} (Rather than cast this card from your hand, pay {0} and exile it with three time counters on it. At the beginning of your upkeep, remove a time counter. When the last is removed, you may cast it without paying its mana cost.)
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        Keyword.Suspend(3, manaCost("{0}")),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))),
    )

    // CR 701.21a (sacrifice a land as the effect, "if you do"), 207.2c (threshold), 604.1
    @Test
    fun excavatingAnuran() = card(
        name = "Excavating Anuran", cost = "{4}{G}", type = "Creature — Frog Beast", pt = "4/4",
        text = """
            When this creature enters, you may sacrifice a land. If you do, draw a card.
            Threshold — As long as there are seven or more cards in your graveyard, this creature gets +1/+1 and has vigilance.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.Pay(cost(sacrificeA(land)), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(draw(1)))),
        Ability.Static(mechanics = listOf(pt(1, 1), has(Keyword.Vigilance)), condition = sevenInGraveyard,
            affects = Affected.Objects(Objects.Self), abilityWord = "Threshold"),
    )

    // CR 702.18a (shroud), 207.2c
    @Test
    fun nimbleMongrel() = card(
        name = "Nimble Mongrel", cost = "{G}", type = "Creature — Mongoose", pt = "1/1",
        text = """
            Shroud (This creature can't be the target of spells or abilities.)
            Threshold — This creature gets +2/+2 as long as there are seven or more cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Shroud,
        static(pt(2, 2), condition = sevenInGraveyard).copy(abilityWord = "Threshold"),
    )
}
