package arcanum.parser.sets.rna

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 14: discard, draw, granted abilities, life, looking at the library, at most one blocker and power/toughness
 * bonuses for groups and under a condition. */
class RnaChunk14DrawLookModifyPtTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val nontoken = ObjectFilter.Not(token)
    private val eachOpponentPlayer = Players.Each(PlayerFilter.Opponent)
    private val seen = Objects.Bound("seen")
    private val chosen = Objects.Bound("chosen")
    private fun lookAtTop(count: Int) = doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(count), fromTop = true), Players.You, bind = "seen"))
    private val restOnBottomRandomly = doing(Effect.Move(Objects.Except(seen, chosen), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))
    private val otherFliersYouControl = Objects.Each(and(another, creature, you, kw(Keyword.Flying.kind)))
    private fun ifYouControlA(planeswalkerType: String) = Condition.Exists(and(sub(planeswalkerType), planeswalker, you), atLeast = 1)

    // CR 603.6a, 701.9a: each opponent discards; you gain life
    @Test
    fun cathedralTollWraith() = card(
        name = "Cathedral Toll-Wraith",
        cost = "{W}{W}{B}{B}",
        type = "Creature — Spirit",
        pt = "3/4",
        text = "When this creature enters, each opponent discards a card and you gain 3 life.",
    ) parsesTo abilities(
        triggered(entersSelf, discard(1, eachOpponentPlayer), gainLife(3)),
    )

    // CR 602.5d (activate only as a sorcery), 115.1 ("target opponent or planeswalker" is one target)
    @Test
    fun covenGuildmage() = card(
        name = "Coven Guildmage",
        cost = "{B}{R}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = """
            {3}{B}, {T}: Target player discards a card. Activate only as a sorcery.
            {R}, {T}: This creature deals 1 damage to target opponent or planeswalker.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{3}{B}"), tap), discard(1, Players.Target("player")), targets = listOf(targetPlayer), rules = asSorcery),
        activated(cost(mana("{R}"), tap), damage(1, Recipients(target = "opponent or planeswalker")),
            targets = listOf(TargetSlot("opponent or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Opponent), min = n(1), max = n(1)))),
    )

    // CR 508.5 (the defending player), 404.1 (a card goes to its owner's graveyard; tokens aren't cards, CR 111.8)
    @Test
    fun theSpecterOfLowspire() = card(
        name = "The Specter of Lowspire",
        cost = "{4}{B}{B}",
        type = "Legendary Creature — Vampire",
        pt = "3/3",
        text = """
            Flying, lifelink
            Whenever The Specter of Lowspire attacks, defending player discards a card.
            Whenever a card is put into an opponent's graveyard from anywhere, put a +1/+1 counter on The Specter of Lowspire.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        triggered(attacksSelf, discard(1, Players.DefendingPlayerOf(Objects.Self))),
        triggered(on(EventPattern.ZoneChange(and(cardFilter, ObjectFilter.OwnedBy(PlayerFilter.Opponent)), to = Zone.Graveyard)), counters(Objects.Self)),
    )

    // CR 305.4: putting a land onto the battlefield isn't playing it
    @Test
    fun verdantCoil() = card(
        name = "Verdant Coil",
        cost = "{G}{U}",
        type = "Instant",
        text = "Draw a card. You may put a land card from your hand onto the battlefield.",
    ) parsesTo abilities(
        spell(
            draw(1),
            Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(chosen, Zone.Battlefield),
        ),
    )

    // CR 105.2b (multicolored), 601.2i (a cast trigger)
    @Test
    fun codexOfTheGuildpact() = card(
        name = "Codex of the Guildpact",
        cost = "{5}",
        type = "Artifact — Book",
        text = """
            Whenever you cast a multicolored spell, draw a card.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Multicolored), draw(1)),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
    )

    // CR 702.2b, 702.2c: deathtouch on a spell destroys a creature it deals damage to
    @Test
    fun plaguewindSpirit() = card(
        name = "Plaguewind Spirit",
        cost = "{2}{B}",
        type = "Creature — Spirit",
        pt = "3/2",
        text = """
            Menace, deathtouch
            Instant and sorcery spells you control have deathtouch. (Any amount of damage they deal to a creature is enough to destroy it.)
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        Keyword.Deathtouch,
        static(has(Keyword.Deathtouch), affects = Objects.Each(and(or(instant, sorcery), spellFilter, you))),
    )

    // CR 602.2b: both abilities tap this creature
    @Test
    fun tribunalGuildmage() = card(
        name = "Tribunal Guildmage",
        cost = "{W}{U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = """
            {W}, {T}: You gain 2 life.
            {U}, {T}: Draw a card, then discard a card.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{W}"), tap), gainLife(2)),
        activated(cost(mana("{U}"), tap), draw(1), discard(1)),
    )

    // CR 709.1 (split card), 701.20a (reveal), 401.4 (the rest in a random order); CR 608.2h: the exiled creature's controller as it
    // last existed creates the token
    @Test
    fun gestationDiscordance() = cardFaces(
        Layout.Split,
        card(
            name = "Gestation",
            cost = "{G/U}",
            type = "Sorcery",
            text = "Look at the top five cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.",
        ) to abilities(
            spell(
                lookAtTop(5),
                Step.Choose(Choice.Objects(creature, n(0), n(1), from = seen), bind = "chosen", chooser = Players.You),
                doing(Effect.Reveal(chosen)),
                move(chosen, Zone.Hand),
                restOnBottomRandomly,
            ),
        ),
        card(
            name = "Discordance",
            cost = "{1}{G}{U}",
            type = "Instant",
            text = "Exile target creature. That creature's controller creates a 3/3 green Frog Lizard creature token.",
        ) to abilities(
            spell(
                move(target("creature"), Zone.Exile),
                Step.Do(Effect.CreateToken(creatureToken("Frog Lizard", listOf(Color.Green), 3, 3), n(1), Players.ControllerOf(target("creature")))),
                targets = listOf(slot("creature", creature)),
            ),
        ),
    )

    // CR 401.4: one card kept, the rest to the bottom in a random order
    @Test
    fun glimmerOfProspects() = card(
        name = "Glimmer of Prospects",
        cost = "{1}{U}",
        type = "Sorcery",
        text = "Look at the top four cards of your library. Put one of them into your hand and the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        spell(
            lookAtTop(4),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = seen), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            doing(Effect.Move(Objects.Except(seen, Objects.Bound("kept")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        ),
    )

    // CR 401.4, 701.20a: the revealed card goes on top, the rest under it all
    @Test
    fun thornwoodPathseeker() = card(
        name = "Thornwood Pathseeker",
        cost = "{1}{G}",
        type = "Creature — Elf Scout",
        pt = "2/1",
        text = "When this creature enters, look at the top four cards of your library. You may reveal a creature or land card from among them and put it on top of your library. Put the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        triggered(entersSelf,
            lookAtTop(4),
            Step.Choose(Choice.Objects(or(creature, land), n(0), n(1), from = seen), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(chosen)),
            move(chosen, Zone.Library, position = 0),
            restOnBottomRandomly,
        ),
    )

    // CR 509.1b (a blocking restriction), 510.1 ("that player" is the player dealt damage)
    @Test
    fun rendingShaman() = card(
        name = "Rending Shaman",
        cost = "{R}{R}{G}{G}",
        type = "Creature — Giant Shaman",
        pt = "5/5",
        text = """
            This creature can't be blocked by more than one creature.
            Whenever this creature deals combat damage to a player, destroy target artifact or enchantment that player controls.
        """,
    ) parsesTo abilities(
        static(Mechanic.MaximumBlockers(1)),
        triggered(combatDamageToAPlayer, destroy(target("permanent")),
            targets = listOf(slot("permanent", and(or(artifact, enchantment), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer)))))),
    )

    // CR 613.4c: each opponent's creatures
    @Test
    fun senateSkywarden() = card(
        name = "Senate Skywarden",
        cost = "{4}{W}{U}",
        type = "Creature — Human Knight",
        pt = "3/3",
        text = """
            Flying, first strike
            Creatures your opponents control get -1/-0.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.FirstStrike,
        static(pt(-1, 0), affects = Objects.Each(creatureOpponentControls)),
    )

    // CR 611.3a, 613.4c, 613.1f: a static condition on a planeswalker type
    @Test
    fun tramplingWarHog() = card(
        name = "Trampling War Hog",
        cost = "{1}{R}{G}",
        type = "Creature — Boar",
        pt = "3/1",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            As long as you control a Domri planeswalker, this creature gets +1/+1 and has trample. (It can deal excess damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        static(pt(1, 1), has(Keyword.Trample), condition = ifYouControlA("Domri")),
    )

    // CR 611.3a, 613.4c, 613.1f
    @Test
    fun dovinsClockwork() = card(
        name = "Dovin's Clockwork",
        cost = "{4}",
        type = "Artifact Creature — Homunculus",
        pt = "3/3",
        text = "As long as you control a Dovin planeswalker, this creature gets +2/+2 and has vigilance. (Attacking doesn't cause it to tap.)",
    ) parsesTo abilities(
        static(pt(2, 2), has(Keyword.Vigilance), condition = ifYouControlA("Dovin")),
    )

    // CR 613.4c; CR 608.2h: "it" is the exiled card as it was in the graveyard
    @Test
    fun spectralExoneration() = card(
        name = "Spectral Exoneration",
        cost = "{4}{W}{B}",
        type = "Enchantment",
        text = """
            Creatures you control get +1/+1.
            Creatures your opponents control get -1/-1.
            {2}{W}{B}: Exile target card from an opponent's graveyard. If it was a creature card, you create a 1/1 white and black Spirit creature token with flying.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(creatureYouControl)),
        static(pt(-1, -1), affects = Objects.Each(creatureOpponentControls)),
        activated(cost(mana("{2}{W}{B}")),
            move(target("card"), Zone.Exile),
            ifThen(Condition.ObjectMatches(target("card"), creature),
                create(creatureToken("Spirit", listOf(Color.White, Color.Black), 1, 1, listOf(Keyword.Flying)))),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))))),
    )

    // CR 613.4c (a bonus counted continuously), 611.3a, 613.1f; Gate is a land subtype (CR 205.3i)
    @Test
    fun gatecrasherEwe() = card(
        name = "Gatecrasher Ewe",
        cost = "{2}{G}",
        type = "Creature — Sheep",
        pt = "2/2",
        text = """
            This creature gets +1/+1 for each Gate you control.
            As long as you control two or more Gates, this creature has vigilance and trample.
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(sub("Gate"), you)), count(and(sub("Gate"), you)))),
        static(has(Keyword.Vigilance, Keyword.Trample), condition = Condition.Exists(and(sub("Gate"), you), atLeast = 2)),
    )

    // CR 105.2b, 613.4c
    @Test
    fun prismOfTheGuildpact() = card(
        name = "Prism of the Guildpact",
        cost = "{2}",
        type = "Artifact",
        text = "Multicolored creatures you control get +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(ObjectFilter.Multicolored, creature, you))),
    )

    // CR 613.4c; CR 603.6c, 603.10a (a dies trigger looks back), 111.1 (tokens don't count)
    @Test
    fun jessaTheScourgeDancer() = card(
        name = "Jessa, the Scourge Dancer",
        cost = "{1}{B}{R}",
        type = "Legendary Creature — Human Shaman",
        pt = "2/2",
        text = """
            Other creatures you control get +1/+0.
            Whenever a nontoken creature you control dies, Jessa deals 1 damage to any target.
        """,
    ) parsesTo abilities(
        static(pt(1, 0), affects = Objects.Each(and(another, creature, you))),
        triggered(on(EventPattern.ZoneChange(and(nontoken, creature, you), from = Zone.Battlefield, to = Zone.Graveyard)), damage(1, toAny),
            targets = listOf(anyTarget)),
    )

    // CR 613.4c, 702.9a: the group is picked by a keyword
    @Test
    fun spiritOfTheSteeples() = card(
        name = "Spirit of the Steeples",
        cost = "{3}{W}",
        type = "Creature — Spirit",
        pt = "2/4",
        text = """
            Flying
            Other creatures you control with flying get +0/+1.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(pt(0, 1), affects = otherFliersYouControl),
    )

    // CR 613.4c, 702.9a
    @Test
    fun galeforceDrake() = card(
        name = "Galeforce Drake",
        cost = "{4}{U}",
        type = "Creature — Drake",
        pt = "3/3",
        text = """
            Flying
            Other creatures you control with flying get +1/+0.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(pt(1, 0), affects = otherFliersYouControl),
    )
}
