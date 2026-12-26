package arcanum.parser.sets.vcube

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.CopyException
import arcanum.api.Destination
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.TargetKind
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE, the fix step: a copy of what died, and cards that read before anyone had checked their model. */
class VcubeFixesTest {
    private val asItDied = Objects.EventObject(EventRole.Before)
    private val entered = Objects.EventObject(EventRole.After)
    private fun copy(vararg except: CopyException, count: Int = 1): Step =
        doing(Effect.CreateToken(TokenSpec.CopyOf(asItDied, except.toList()), n(count), Players.You))
    private fun echo(name: String, text: String, copies: Step) = card(
        name = name,
        cost = "{2}{U}",
        type = "Enchantment",
        text = text,
    ) parsesTo abilities(triggered(dies(and(another, creatureYouControl)), copies))

    // CR 603.10a, 608.2h, 707.2, 707.9b: the creature as it last existed on the battlefield, not the card it became
    @Test
    fun dwindlingEcho() = echo("Vcube Dwindling Echo",
        "Whenever another creature you control dies, create a token that's a copy of that creature, except it's 1/1.", copy(CopyException.PowerToughness(1, 1)))

    @Test
    fun humbleEcho() = echo("Vcube Humble Echo",
        "Whenever another creature you control dies, create a token that's a copy of it, except it isn't legendary.",
        copy(CopyException.Types(removeSupertypes = listOf(Supertype.Legendary))))

    @Test
    fun twofoldEcho() = echo("Vcube Twofold Echo",
        "Whenever another creature you control dies, create two tokens that are copies of it.", copy(count = 2))

    // CR 404.2, 608.2c: exiled from the graveyard first, then the topmost creature card there (its controller's)
    @Test
    fun fogmoonGryph() = card(
        name = "Vcube Fogmoon Gryph",
        cost = "{3}{W}",
        type = "Creature — Griffin",
        pt = "2/2",
        text = """
            Flying
            When this creature dies, exile it, then return the top creature card of your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf,
            move(entered, Zone.Exile, postBind = "exiled"),
            doing(Effect.Move(Objects.TopOfGraveyard(Players.You, creature), Destination(Zone.Battlefield), postBind = "returned"))),
    )

    private val player = Players.Bound("player")
    private val everyone = Players.Each(PlayerFilter.Any)
    private fun controlledBy(whose: Players) = ObjectFilter.ControlledBy(PlayerFilter.Is(whose))

    /** Every player keeps as many of [theirs] as the player with the fewest has ([count]); the rest go at once (CR 101.4). */
    private fun keepAsTheFewest(theirs: ObjectFilter, count: Value, question: String, rest: (Objects) -> Effect): Step {
        val fewest = Value.LeastFor(everyone, count)
        return Step.ForEach(Each.Players(everyone), "player", together = true, steps = listOf(
            Step.Choose(Choice.Objects(theirs, fewest, fewest), bind = "kept", chooser = player, text = question),
            Step.Do(rest(Objects.Except(Objects.Each(theirs), Objects.Bound("kept"))))))
    }
    private fun sacrificeToTheFewest(noun: ObjectFilter, question: String) = keepAsTheFewest(and(noun, controlledBy(player)),
        Value.Count(Objects.Each(and(noun, controlledBy(Players.Tested)))), question) { Effect.Sacrifice(it) }

    // CR 602.1a: the whole of the sorcery's effect behind a cost; CR 608.2c: lands, then cards in hand, then creatures
    @Test
    fun levelingSavant() = card(
        name = "Vcube Leveling Savant",
        cost = "{1}{W}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "{4}{W}, {T}, Sacrifice this creature: Each player chooses a number of lands they control equal to the number of lands controlled by the player who controls the fewest, then sacrifices the rest. Players discard cards and sacrifice creatures the same way.",
    ) parsesTo abilities(
        activated(cost(mana("{4}{W}"), tap, sacrificeSelf),
            sacrificeToTheFewest(land, "Choose the lands you keep."),
            keepAsTheFewest(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(player))), Value.HandSize(Players.Tested),
                "Choose the cards in your hand you keep.") { Effect.Discard(player, n(1), ObjectFilter.Any, objects = it) },
            sacrificeToTheFewest(creature, "Choose the creatures you keep.")),
    )

    private val shufflesTheGraveyardAway: Ability = triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Graveyard)),
        move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.OwnerOf(entered))))), Zone.Library),
        Step.Do(Effect.Shuffle(Players.OwnerOf(entered))))

    // CR 601.2i: a trigger on casting it, whatever becomes of the spell; CR 702.86a; its owner, whoever controlled it
    @Test
    fun khorzakButcherOfDoubt() = card(
        name = "Khorzak, Butcher of Doubt",
        cost = "{10}",
        type = "Legendary Creature — Eldrazi",
        pt = "12/12",
        text = """
            When you cast this spell, draw four cards.
            Annihilator 4 (Whenever this creature attacks, defending player sacrifices four permanents of their choice.)
            When Khorzak is put into a graveyard from anywhere, its owner shuffles their graveyard into their library.
        """,
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Is(Objects.Self)), draw(4)),
        Keyword.Annihilator(4),
        shufflesTheGraveyardAway,
    )

    // CR 601.2i, 603.3d
    @Test
    fun ulgrathTheUnendingCoil() = card(
        name = "Ulgrath, the Unending Coil",
        cost = "{11}",
        type = "Legendary Creature — Eldrazi",
        pt = "10/10",
        text = """
            When you cast this spell, destroy target permanent.
            Indestructible
            Annihilator 4 (Whenever this creature attacks, defending player sacrifices four permanents of their choice.)
            When Ulgrath is put into a graveyard from anywhere, its owner shuffles their graveyard into their library.
        """,
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Is(Objects.Self)), destroy(target("permanent")), targets = listOf(slot("permanent", permanentFilter))),
        Keyword.Indestructible,
        Keyword.Annihilator(4),
        shufflesTheGraveyardAway,
    )
}
