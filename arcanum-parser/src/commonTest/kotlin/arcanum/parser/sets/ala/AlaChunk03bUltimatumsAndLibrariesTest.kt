package arcanum.parser.sets.ala

import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Destination
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 03, second half: exiled lands that return tapped, one card of each of two kinds among the top four, creature cards revealed for
 * mana, two lists of verbs with one subject each, no searching of libraries, a pile of exiled cards played free. */
class AlaChunk03bUltimatumsAndLibrariesTest {
    private val seen = Objects.Bound("seen")
    private val first = Objects.Bound("revealed 1")
    private val second = Objects.Bound("revealed 2")
    private val revealed = Objects.Bound("revealed")
    private val opponent = Players.Target("opponent")

    // CR 607.2a (only the cards the first ability exiled), 110.2a (under their owners' control), 110.5b (tapped)
    @Test
    fun realmRazer() = card(
        name = "Steppeshear Colossus",
        cost = "{3}{R}{G}{W}",
        type = "Creature — Beast",
        pt = "4/2",
        text = """
            When this creature enters, exile all lands.
            When this creature leaves the battlefield, return the exiled cards to the battlefield tapped under their owners' control.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, move(Objects.Each(land), Zone.Exile, postBind = "exiled"), doing(Effect.Remember("exiled", Objects.Bound("exiled")))),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)),
            move(Objects.Remembered("exiled"), Zone.Battlefield, tapped = true, controller = Players.OwnerOf(Objects.Remembered("exiled")))),
    )

    // CR 701.20 (only the cards taken are revealed), 608.2c (one card of each kind, two different cards), 401.4 (the rest in the order you choose)
    @Test
    fun giftOfTheGargantuan() = card(
        name = "Bounty of the Old Grove",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Look at the top four cards of your library. You may reveal a creature card and/or a land card from among them and put the revealed cards into your hand. Put the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), players = Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, min = n(0), max = n(1), from = seen), bind = "revealed 1", chooser = Players.You),
            Step.Choose(Choice.Objects(land, min = n(0), max = n(1), from = Objects.Except(seen, Objects.Union(listOf(first)))), bind = "revealed 2",
                chooser = Players.You),
            Step.Bind(Objects.Union(listOf(first, second)), "revealed"),
            doing(Effect.Reveal(revealed)),
            move(revealed, Zone.Hand),
            doing(Effect.Move(Objects.Except(seen, revealed), Destination(Zone.Library, libraryPosition = -1)))),
    )

    // CR 605.1a (a mana ability), 107.1c (any number, none too), 701.20a, 106.1
    @Test
    fun sacellumGodspeaker() = card(
        name = "Tuskhall Invoker",
        cost = "{2}{G}",
        type = "Creature — Elf Druid",
        pt = "2/2",
        text = "{T}: Reveal any number of creature cards with power 5 or greater from your hand. Add {G} for each card revealed this way.",
    ) parsesTo abilities(
        activated(cost(tap),
            Step.Choose(Choice.Objects(and(creature, power(Comparison.AtLeast, 5), inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), null),
                bind = "revealed", chooser = Players.You),
            doing(Effect.Reveal(revealed)),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}")!!, times = Value.Count(revealed))), Players.You))),
    )

    // CR 608.2c: everything in the order written, the opponent's part first; only the opponent is a target (CR 115.1a), the creature card is chosen as it
    // resolves and must be when there is one
    @Test
    fun cruelUltimatum() = card(
        name = "Merciless Decree",
        cost = "{U}{U}{B}{B}{B}{R}{R}",
        type = "Sorcery",
        text = "Target opponent sacrifices a creature of their choice, discards three cards, then loses 5 life. You return a creature card from your graveyard to your hand, draw three cards, then gain 5 life.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(opponent))), n(1), n(1)), bind = "sacrificed", chooser = opponent),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            discard(3, opponent),
            loseLife(5, opponent),
            Step.Choose(Choice.Objects(inYourGraveyard(creature), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            draw(3),
            gainLife(5),
            targets = listOf(targetOpponent)),
    )

    // CR 701.23a, 101.2: every player, in any library, whoever controls the spell or ability
    @Test
    fun mindlockOrb() = card(
        name = "Veilglass Sphere",
        cost = "{3}{U}",
        type = "Artifact",
        text = "Players can't search libraries.",
    ) parsesTo abilities(
        playerStatic(Mechanic.CantSearchLibraries(), players = Players.Each(PlayerFilter.Any)),
    )

    // CR 701.23a, 101.2: only the opponents, in any library ("Your opponents" in the same wording)
    @Test
    fun opponentsCantSearch() = card(
        name = "Warden's Chokehold",
        cost = "{3}{R}",
        type = "Enchantment",
        text = "Your opponents can't search libraries.",
    ) parsesTo abilities(
        playerStatic(Mechanic.CantSearchLibraries(), players = Players.Each(PlayerFilter.Opponent)),
    )

    // CR 700.3 (an opponent you choose separates, you choose a pile), 608.2g (played as this resolves, in your order), 305.2a (a land is a land play)
    @Test
    fun brilliantUltimatum() = card(
        name = "Radiant Decree",
        cost = "{W}{W}{U}{U}{U}{B}{B}",
        type = "Sorcery",
        text = "Exile the top five cards of your library. An opponent separates those cards into two piles. You may play lands and cast spells from one of those piles. If you cast a spell this way, you cast it without paying its mana cost.",
    ) parsesTo abilities(
        spell(
            move(Objects.LibraryCards(Players.You, n(5), fromTop = true), Zone.Exile, postBind = "exiled"),
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            doing(Effect.SeparatePiles(Objects.Bound("exiled"), separator = Players.Bound("opponent"), chooser = Players.You,
                chosenBind = "chosen pile", otherBind = "other pile")),
            Step.ForEach(Each.Objects(Objects.Bound("chosen pile")), bind = "card", steps = listOf(
                Step.May(listOf(doing(Effect.Cast(Objects.Bound("card"), PlayKind.Play, withoutPaying = true, caster = Players.You))), player = Players.You)))),
    )
}
