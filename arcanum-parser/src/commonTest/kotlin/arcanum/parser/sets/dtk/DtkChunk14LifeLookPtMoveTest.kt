package arcanum.parser.sets.dtk

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Mode
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 14: life, looking at face-down creatures, power and toughness, and cards moved between zones. */
class DtkChunk14LifeLookPtMoveTest {
    private val dragon: ObjectFilter = sub("Dragon")

    private fun returnFromGraveyard(to: Zone, vararg filters: ObjectFilter): Mode =
        mode(move(target("card"), to), targets = listOf(slot("card", inYourGraveyard(*filters))))

    // CR 119.3
    @Test
    fun reliefSupplies() = card(
        name = "Relief Supplies",
        cost = "{5}{W}",
        type = "Instant",
        text = """
            You gain 6 life.
            Draw a card.
        """,
    ) parsesTo abilities(spell(gainLife(6), draw(1)))

    // CR 603.2
    @Test
    fun studentOfOjuran() = card(
        name = "Student of Ojuran",
        cost = "{3}{W}",
        type = "Creature — Human Monk",
        pt = "2/4",
        text = "Whenever you cast a noncreature spell, you gain 2 life.",
    ) parsesTo abilities(triggered(youCast(noncreatureSpell), gainLife(2)))

    // CR 608.2h (the sacrificed creature's power as it last existed)
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun bloodTuskFanatic() = card(
        name = "Blood-Tusk Fanatic",
        cost = "{1}{B}{B}",
        type = "Creature — Orc Warrior",
        pt = "3/3",
        text = "{1}{B}, Sacrifice another Warrior creature: Target player loses X life and you gain X life, where X is the sacrificed creature's power.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), sacrificeA(and(another, sub("Warrior"), creature), preBind = "sacrificed")),
            Step.BindValue(power(Objects.Bound("sacrificed")), "X"),
            doing(Effect.LoseLife(Players.Target("player"), Value.Bound("X"))),
            doing(Effect.GainLife(Players.You, Value.Bound("X"))),
            targets = listOf(targetPlayer)),
    )

    // CR 708.5
    @Test
    fun keeperOfTheLantern() = card(
        name = "Keeper of the Lantern",
        cost = "{1}",
        type = "Artifact Creature — Golem",
        pt = "1/2",
        text = "You may look at face-down creatures you don't control any time.",
    ) parsesTo abilities(
        playerStatic(Mechanic.MayLookAt(Objects.Each(and(ObjectFilter.HasStatus(Status.FaceDown), creature,
            ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
    )

    // CR 611.3a
    @Test
    fun dragonroostIdol() = card(
        name = "Dragonroost Idol",
        cost = "{4}",
        type = "Artifact Creature — Gargoyle",
        pt = "3/3",
        text = "As long as you control a Dragon, this creature gets +1/+1 and has flying and trample.",
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Flying, Keyword.Trample), condition = Condition.Exists(and(dragon, you), atLeast = 1)),
    )

    // CR 613.4c
    @Test
    fun bladegraceArtisan() = card(
        name = "Bladegrace Artisan",
        cost = "{2}{W}",
        type = "Creature — Human Monk",
        pt = "2/3",
        text = "This creature gets +2/+2 for each Aura attached to it.",
    ) parsesTo run {
        val twice = Value.Times(Value.Count(Objects.AttachmentsOf(Objects.Self, sub("Aura"))), 2)
        abilities(static(Mechanic.ModifyPowerToughness(twice, twice)))
    }

    // CR 111.1, 613.4c: every player's creature tokens
    @Test
    fun virulentBlight() = card(
        name = "Virulent Blight",
        cost = "{2}{B}",
        type = "Enchantment",
        text = "Creature tokens get -2/-2.",
    ) parsesTo abilities(static(pt(-2, -2), affects = Objects.Each(and(creature, token))))

    // CR 608.2d: chosen on resolution, itself too
    @Test
    fun ancestralColossus() = card(
        name = "Ancestral Colossus",
        cost = "{4}",
        type = "Artifact Creature — Golem",
        pt = "3/4",
        text = "When this creature enters, return a nonland permanent you control to its owner's hand.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(nonland, permanentFilter, you), min = n(1), max = n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 107.3a, 611.2a
    @Test
    fun communeWithMagma() = card(
        name = "Commune with Magma",
        cost = "{X}{R}{R}",
        type = "Instant",
        text = "Exile the top X cards of your library. Until the end of your next turn, you may play those cards.",
    ) parsesTo abilities(
        spell(
            move(Objects.LibraryCards(Players.You, Value.Announced("X"), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("exiled")), Duration.UntilEndOfYourNextTurn)),
            announced = listOf("X"),
        ),
    )

    // CR 603.10a, 400.7: "another" is the card this creature became
    @Test
    fun dutifulServant() = card(
        name = "Dutiful Servant",
        cost = "{2}{B}",
        type = "Creature — Human Warrior",
        pt = "1/2",
        text = "When this creature dies, return another target creature card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(diesSelf, move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(not(ObjectFilter.Is(Objects.SelfAfter)), creature)))),
    )

    // CR 601.2c
    @Test
    fun gravecall() = card(
        name = "Gravecall",
        cost = "{2}{B}",
        type = "Instant",
        text = """
            Put any number of target creature cards from your graveyard on top of your library.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(move(target("cards"), Zone.Library, position = 0), draw(1),
            targets = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = null))),
    )

    // CR 700.2d
    @Test
    fun vharkasCommand() = card(
        name = "Vharka's Command",
        cost = "{1}{B}{R}",
        type = "Instant",
        text = """
            Choose two —
            • Return target creature card from your graveyard to your hand.
            • Target player discards a card.
            • Destroy target artifact.
            • Vharka's Command deals 2 damage to any target.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            returnFromGraveyard(Zone.Hand, creature),
            mode(discard(1, Players.Target("player")), targets = listOf(targetPlayer)),
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(damage(2, toAny), targets = listOf(anyTarget)),
            min = 2, max = 2,
        ))),
    )

    // CR 701.24a
    @Test
    fun learnFromTheLost() = card(
        name = "Learn from the Lost",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Target player shuffles their graveyard into their library.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Library),
            doing(Effect.Shuffle(Players.Target("player"))),
            draw(1),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 700.2d, 202.3
    @Test
    fun ojuransCommand() = card(
        name = "Ojuran's Command",
        cost = "{2}{W}{U}",
        type = "Instant",
        text = """
            Choose two —
            • Return target creature card with mana value 2 or less from your graveyard to the battlefield.
            • You gain 4 life.
            • Counter target creature spell.
            • Draw a card.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            returnFromGraveyard(Zone.Battlefield, creature, manaValue(Comparison.AtMost, 2)),
            mode(gainLife(4)),
            mode(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(creature, spellFilter)))),
            mode(draw(1)),
            min = 2, max = 2,
        ))),
    )

    // CR 105.2b
    @Test
    fun radiantCleansing() = card(
        name = "Radiant Cleansing",
        cost = "{1}{W}",
        type = "Instant",
        text = "Exile target multicolored creature or multicolored enchantment.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent",
            or(and(ObjectFilter.Multicolored, creature), and(ObjectFilter.Multicolored, enchantment))))),
    )

    // CR 610.3
    @Test
    fun silkbind() = card(
        name = "Silkbind",
        cost = "{1}{W}",
        type = "Enchantment",
        text = "When this enchantment enters, exile target creature with mana value 3 or less an opponent controls until this enchantment leaves the battlefield. (That creature returns under its owner's control.)",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("creature", and(creature, manaValue(Comparison.AtMost, 3), opponents)))),
    )
}
