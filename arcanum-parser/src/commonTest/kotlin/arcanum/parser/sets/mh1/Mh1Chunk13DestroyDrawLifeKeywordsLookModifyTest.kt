package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 13: destroy, draw, life, keywords, look and modify power/toughness. Invented names, the real oracle text. */
class Mh1Chunk13DestroyDrawLifeKeywordsLookModifyTest {

    private val drewTwo = Condition.HappenedThisTurn(EventPattern.Draw(PlayerFilter.You), atLeast = 2, measure = Measure.Events)
    private fun lord(vararg group: ObjectFilter) = static(pt(1, 1), affects = Objects.Each(and(another, *group)))

    // CR 701.8a, 111.2: the token's creator is the destroyed permanent's controller, as it last existed (608.2h)
    @Test
    fun giftOfRuin() = card(name = "Gift of Ruin", cost = "{2}{W}", type = "Instant",
        text = "Destroy target permanent. Its controller creates a 3/3 green Elephant creature token.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")),
            Step.Do(Effect.CreateToken(creatureToken("Elephant", listOf(Color.Green), 3, 3), n(1), Players.ControllerOf(target("permanent")))),
            targets = listOf(slot("permanent", permanentFilter))),
    )

    // CR 701.8a, 701.23 (search), 701.20 (shuffle), 121.1
    @Test
    fun landLoosening() = card(name = "Land Loosening", cost = "{2}{R}", type = "Sorcery",
        text = """
            Destroy target land. Its controller may search their library for a basic land card, put it onto the battlefield, then shuffle.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(destroy(target("land")),
            Step.May(listOf(
                Step.Do(Effect.Search(Players.ControllerOf(target("land")), basicLand(), max = n(1), zones = listOf(Zone.Library), bind = "found",
                    searcher = Players.ControllerOf(target("land")))),
                move(Objects.Bound("found"), Zone.Battlefield, controller = Players.ControllerOf(target("land"))),
                Step.Do(Effect.Shuffle(Players.ControllerOf(target("land"))))), player = Players.ControllerOf(target("land"))),
            draw(1),
            targets = listOf(slot("land", land))),
    )

    // CR 701.8a, 701.19c (can't be regenerated)
    @Test
    fun razeTheField() = card(name = "Raze the Field", cost = "{1}{R}{R}", type = "Sorcery",
        text = "Destroy target artifact or land. It can't be regenerated.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(
            targets = listOf(slot("permanent", or(artifact, land))),
            steps = listOf(Step.Do(Effect.Destroy(Objects.Target("permanent"), noRegeneration = true))))),
    )

    // CR 604.2, 702.2 (deathtouch), 205.4 (snow)
    @Test
    fun frostbiteCoatl() = card(name = "Frostbite Coatl", cost = "{G}{U}", type = "Snow Creature — Snake", pt = "1/1",
        text = """
            Flash
            Flying
            When this creature enters, draw a card.
            This creature has deathtouch as long as you control at least three other snow permanents.
        """,
    ) parsesTo abilities(
        Keyword.Flash, Keyword.Flying,
        triggered(entersSelf, draw(1)),
        static(has(Keyword.Deathtouch), condition = Condition.Exists(and(another, ObjectFilter.Super(Supertype.Snow), permanentFilter, you), atLeast = 3)),
    )

    // CR 603.4 no; 613.1d, 613.1f, 613.4b (type, ability, base P/T), 611.2a (until end of turn)
    @Test
    fun hymnOfAnswers() = card(name = "Hymn of Answers", cost = "{1}{W}{W}", type = "Enchantment",
        text = "Whenever a creature you control enters, you gain 1 life. If this enchantment isn't a creature, it becomes a 3/3 Angel creature with flying in addition to its other types until end of turn.",
    ) parsesTo abilities(
        triggered(enters(and(creature, you)),
            gainLife(1),
            ifThen(Condition.Not(Condition.ObjectMatches(Objects.Self, creature)),
                doing(Effect.ApplyMechanics(listOf(
                    Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Angel")))),
                    Mechanic.SetPowerToughness(n(3), n(3)),
                    Mechanic.GainAbilities(listOf(Keyword.Flying)),
                ), Affected.Objects(Objects.Self), Duration.EndOfTurn)))),
    )

    // CR 701.37a (monstrosity), 107.4h (snow mana), 702.9 (flying)
    @Test
    fun glacialCrawler() = card(name = "Glacial Crawler", cost = "{3}{U}", type = "Snow Creature — Insect", pt = "3/3",
        text = """
            {4}{S}{S}: Monstrosity 2. (If this creature isn't monstrous, put two +1/+1 counters on it and it becomes monstrous. {S} can be paid with one mana from a snow source.)
            As long as this creature is monstrous, it has flying.
        """,
    ) parsesTo abilities(
        Ability.Activated(manaCost("{4}{S}{S}"), Instructions(steps = listOf(Step.Do(Effect.Action(KeywordAction.Monstrosity(Value.Fixed(2)))))), anyTime),
        Ability.Static(listOf(Mechanic.GainAbilities(listOf(Keyword.Flying))), Affected.Objects(Objects.Self),
            condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasStatus(Status.Marked(ObjectMark.Monstrous)))),
    )

    // CR 702.100a (evolve)
    @Test
    fun gluttonousSlugKin() = card(name = "Gorging Slug", cost = "{1}{B}", type = "Creature — Slug Horror", pt = "0/3",
        text = """
            Menace
            Evolve (Whenever a creature you control enters, if that creature has greater power or toughness than this creature, put a +1/+1 counter on this creature.)
        """,
    ) parsesTo abilities(Keyword.Menace, Keyword.Evolve)

    // CR 702.83a (exalted)
    @Test
    fun goblinStandard() = card(name = "Goblin Standard-Bearer", cost = "{R}", type = "Creature — Goblin Warrior", pt = "0/1",
        text = """
            Haste
            Exalted (Whenever a creature you control attacks alone, that creature gets +1/+1 until end of turn.)
        """,
    ) parsesTo abilities(Keyword.Haste, Keyword.Exalted)

    // CR 701.20 (look/reorder), 401.4, 121.1
    @Test
    fun ponderingSage() = card(name = "Pondering Sage", cost = "{3}{U}{U}", type = "Creature — Human Wizard", pt = "3/4",
        text = "When this creature enters, look at the top three cards of your library, then put them back in any order. You may shuffle. Draw a card.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, count = Value.Fixed(3), fromTop = true), bind = "seen", players = Players.You)),
            Step.Do(Effect.Reorder(Objects.Bound("seen"), chooser = Players.You)),
            Step.May(listOf(Step.Do(Effect.Shuffle(Players.You))), player = Players.You),
            draw(1)),
    )

    // CR 401.7 (revealed top card), 305.1 / 601.3 (play and cast from the library)
    @Test
    fun foresightEngine() = card(name = "Foresight Engine", cost = "{2}{U}{U}{U}", type = "Enchantment",
        text = """
            Play with the top card of your library revealed.
            You may play lands and cast spells from the top of your library.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), reveal = true)),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Play, topOnly = true, holder = PlayerFilter.You),
            affects = Objects.Each(and(land, inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Cast, topOnly = true, holder = PlayerFilter.You),
            affects = Objects.Each(and(nonland, inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
    )

    // CR 613.4c (modify P/T), 205.3m (Sliver)
    @Test
    fun cleavingKin() = card(name = "Cleaving Kin", cost = "{3}{R}", type = "Creature — Sliver", pt = "2/2",
        text = "Sliver creatures you control get +2/+0.",
    ) parsesTo abilities(static(pt(2, 0), affects = Objects.Each(and(sub("Sliver"), creature, you))))

    // CR 613.4c, 121.2 (cards drawn this turn)
    @Test
    fun skyKite() = card(name = "Sky Kite", cost = "{1}{U}", type = "Creature — Drake", pt = "1/2",
        text = """
            Flying
            This creature gets +2/+0 as long as you've drawn two or more cards this turn.
        """,
    ) parsesTo abilities(Keyword.Flying, static(pt(2, 0), condition = drewTwo))

    // CR 613.4c: only attacking creatures
    @Test
    fun goblinPennant() = card(name = "Goblin Pennant", cost = "{1}{R}", type = "Enchantment",
        text = "Attacking creatures you control get +1/+0.",
    ) parsesTo abilities(static(pt(1, 0), affects = Objects.Each(and(attacking, creature, you))))

    // CR 613.4c, 205.3m: other Cats only
    @Test
    fun queenOfTheLitter() = card(name = "Queen of the Litter", cost = "{2}{W}", type = "Creature — Cat", pt = "2/1",
        text = "Other Cats you control get +2/+1.",
    ) parsesTo abilities(static(Mechanic.ModifyPowerToughness(n(2), n(1)), affects = Objects.Each(and(another, sub("Cat"), you))))

    // CR 613.4c, 604.2 (graveyard condition)
    @Test
    fun graveRoamingBeast() = card(name = "Grave-Roaming Beast", cost = "{4}{G}{G}", type = "Creature — Beast", pt = "5/5",
        text = """
            Trample
            This creature gets +3/+3 as long as there is a land card in your graveyard.
        """,
    ) parsesTo abilities(Keyword.Trample, static(pt(3, 3), condition = Condition.Exists(inYourGraveyard(land), atLeast = 1)))

    // CR 613.4c, 603.4 (this turn): another creature entered under your control
    @Test
    fun frostpawElk() = card(name = "Frostpaw Elk", cost = "{1}{G}", type = "Snow Creature — Elk", pt = "2/2",
        text = "This creature gets +2/+2 as long as you had another creature enter the battlefield under your control this turn.",
    ) parsesTo abilities(
        static(pt(2, 2), condition = Condition.HappenedThisTurn(EventPattern.ZoneChange(and(another, creature, you), to = Zone.Battlefield),
            atLeast = 1, measure = Measure.Events)),
    )
}
