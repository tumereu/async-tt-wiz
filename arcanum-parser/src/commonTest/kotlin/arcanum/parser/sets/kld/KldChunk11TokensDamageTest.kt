package arcanum.parser.sets.kld

import arcanum.api.ActivationRules
import arcanum.api.CardType
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Ability
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.Timing
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaladesh chunk 11: created tokens (Servos, Thopters, X/X Constructs, copies) and damage. */
class KldChunk11TokensDamageTest {
    private val artifactCreature: List<CardType> = listOf(CardType.Artifact, CardType.Creature)
    private val servo = creatureToken("Servo", emptyList(), 1, 1, types = artifactCreature)
    private val thopter = creatureToken("Thopter", emptyList(), 1, 1, abilities = listOf(Keyword.Flying), types = artifactCreature)
    private val flyer = and(creature, kw(Keyword.Flying.kind))

    /** "an X/X colorless Construct artifact creature token, where X is [x]" (CR 608.2h: X is worked out once, as the token is created) */
    private fun construct(x: Value) = TokenSpec.Defined(FaceDefinition("Construct Token", colorIndicator = emptyList(), types = artifactCreature,
        subtypes = listOf(Subtype("Construct")), power = PrintedNumber.X, toughness = PrintedNumber.X), power = x, toughness = x)

    // CR 603.6a, 602.1a, 111.1
    @Test
    fun gearwrightsRiddleknot() = card(
        name = "Gearwright's Riddleknot",
        cost = "{2}",
        type = "Artifact",
        text = """
            When this artifact enters, create a 1/1 colorless Servo artifact creature token.
            {1}{W}, Sacrifice this artifact: Create a 1/1 colorless Servo artifact creature token.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(servo)),
        activated(cost(mana("{1}{W}"), sacrificeSelf), create(servo)),
    )

    // CR 603.6a, 111.1
    @Test
    fun trialSkywright() = card(
        name = "Trial Skywright",
        cost = "{3}{U}{U}",
        type = "Creature — Human Artificer",
        pt = "0/3",
        text = """
            Flying
            When this creature enters, create two 1/1 colorless Thopter artifact creature tokens with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, create(thopter, count = n(2))),
    )

    // CR 603.2, 202.3: "that spell" is the one cast; CR 602.5b: the activation condition
    @Test
    fun foundryCallings() = card(
        name = "Foundry Callings",
        cost = "{3}{U}{U}",
        type = "Enchantment",
        text = """
            Whenever you cast an instant or sorcery spell, create an X/X colorless Construct artifact creature token, where X is that spell's mana value.
            {3}{U}{U}, Exile this enchantment: Return all instant and sorcery cards from your graveyard to your hand. Activate only if you control six or more artifacts.
        """,
    ) parsesTo abilities(
        triggered(youCast(or(instant, sorcery)),
            create(construct(Value.Of(NumericProperty.ManaValue, Objects.EventObject(EventRole.Object), Combine.Single)))),
        activated(cost(mana("{3}{U}{U}"), CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)),
            move(Objects.Each(inYourGraveyard(or(instant, sorcery))), Zone.Hand),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = Condition.Exists(and(artifact, you), atLeast = 6))),
    )

    // CR 602.1a, 608.2h
    @Test
    fun taviraDreshan() = card(
        name = "Tavira Dreshan, Sage Tinkerer",
        cost = "{G}",
        type = "Legendary Creature — Human Artificer",
        pt = "1/2",
        text = """
            {2}{G}, {T}: Create a 1/1 colorless Servo artifact creature token.
            {4}{G}, {T}: Create an X/X colorless Construct artifact creature token, where X is the number of creatures you control.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{2}{G}"), tap), create(servo)),
        activated(cost(mana("{4}{G}"), tap), create(construct(count(creatureYouControl)))),
    )

    // CR 603.6a, 602.1a, 509.1b
    @Test
    fun neriaVoss() = card(
        name = "Neria Voss",
        cost = "{2}{R}",
        type = "Legendary Creature — Human Artificer",
        pt = "2/2",
        text = """
            When Neria Voss enters, create a 1/1 colorless Thopter artifact creature token with flying.
            {1}{R}: Target artifact creature gets +1/+0 until end of turn.
            {1}, Sacrifice an artifact: Target creature can't block this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(thopter)),
        activated(manaCost("{1}{R}"), pump(target("creature"), 1, 0), targets = listOf(slot("creature", and(artifact, creature)))),
        activated(cost(mana("{1}"), sacrificeA(artifact)), untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 700.2d, 707.2, 707.9b: "in addition to its other types" adds to the copied types and replaces none (Types.add)
    @Test
    fun mirellesMasterwork() = card(
        name = "Mirelle's Masterwork",
        cost = "{4}{U}{U}",
        type = "Sorcery",
        text = """
            Choose one or both —
            • Create a token that's a copy of target artifact.
            • Create a token that's a copy of target creature, except it's an artifact in addition to its other types.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(create(TokenSpec.CopyOf(target("artifact"))), targets = listOf(slot("artifact", artifact))),
            mode(create(TokenSpec.CopyOf(target("creature"), except = listOf(CopyException.Types(add = listOf(CardType.Artifact))))),
                targets = listOf(slot("creature", creature))),
            min = 1, max = 2))),
    )

    @Test
    fun servoPageant() = card(
        name = "Servo Pageant",
        cost = "{1}{W}",
        type = "Sorcery",
        text = "Create two 1/1 colorless Servo artifact creature tokens.",
    ) parsesTo abilities(
        spell(create(servo, count = n(2))),
    )

    @Test
    fun spinbladeAssembler() = card(
        name = "Spinblade Assembler",
        cost = "{3}",
        type = "Artifact",
        text = "{4}, {T}: Create a 1/1 colorless Thopter artifact creature token with flying.",
    ) parsesTo abilities(
        activated(cost(mana("{4}"), tap), create(thopter)),
    )

    // CR 120.3, 119.3
    @Test
    fun vitalSiphoning() = card(
        name = "Vital Siphoning",
        cost = "{1}{B}{B}",
        type = "Instant",
        text = "Vital Siphoning deals 3 damage to target creature and you gain 3 life.",
    ) parsesTo abilities(
        spell(damage(3, toObjects(target("creature"))), gainLife(3), targets = listOf(slot("creature", creature))),
    )

    // CR 701.9a, 608.2c: every card in your hand is discarded (`objects` names them all; the count isn't read then), and "that many" are those
    @Test
    fun reckoningAtNoon() = card(
        name = "Reckoning at Noon",
        cost = "{2}{R}{R}",
        type = "Instant",
        text = "Reckoning at Noon deals damage to any target equal to the number of cards in your hand. Discard all the cards in your hand, then draw that many cards.",
    ) parsesTo abilities(
        spell(
            damage(count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), toAny),
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(and(inZone(Zone.Hand),
                ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You)))), postBind = "discarded")),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("discarded")))),
            targets = listOf(anyTarget)),
    )

    // CR 120.1: "it" is this artifact, in the activated ability too
    @Test
    fun cinderwrightsRiddleknot() = card(
        name = "Cinderwright's Riddleknot",
        cost = "{2}",
        type = "Artifact",
        text = """
            When this artifact enters, it deals 1 damage to any target.
            {2}{R}, Sacrifice this artifact: It deals 1 damage to any target.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(1, toAny), targets = listOf(anyTarget)),
        activated(cost(mana("{2}{R}"), sacrificeSelf), damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 701.23a, 701.24a: shuffle only if the library was searched
    @Test
    fun unshackledBlaze() = card(
        name = "Unshackled Blaze",
        cost = "{4}{R}",
        type = "Sorcery",
        text = "Unshackled Blaze deals 6 damage to target creature. You may search your library and/or graveyard for a card named Kessa, Pyre Adept, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            damage(6, toObjects(target("creature"))),
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Kessa, Pyre Adept"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), player = Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.6a
    @Test
    fun heedlessSparkweaver() = card(
        name = "Heedless Sparkweaver",
        cost = "{1}{R}",
        type = "Creature — Human Artificer",
        pt = "1/3",
        text = "Whenever an artifact you control enters, this creature deals 1 damage to each opponent.",
    ) parsesTo abilities(
        triggered(enters(and(artifact, you)), damage(1, eachOpponent)),
    )

    // CR 603.2e
    @Test
    fun gantryProwler() = card(
        name = "Gantry Prowler",
        cost = "{2}{R}",
        type = "Creature — Human Rogue",
        pt = "3/2",
        text = "Whenever this creature becomes tapped, it deals 1 damage to each opponent.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(isSelf)), damage(1, eachOpponent)),
    )

    // CR 700.2a
    @Test
    fun bringToGround() = card(
        name = "Bring to Ground",
        cost = "{G}",
        type = "Sorcery",
        text = """
            Choose one —
            • Bring to Ground deals 4 damage to target creature with flying.
            • Bring to Ground deals 1 damage to each creature with flying.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", flyer))),
            mode(damage(1, toObjects(Objects.Each(flyer))))))),
    )

    // CR 608.2h
    @Test
    fun solderBurst() = card(
        name = "Solder Burst",
        cost = "{2}{R}",
        type = "Instant",
        text = "Solder Burst deals X damage to target creature, where X is 3 plus the number of artifacts you control.",
    ) parsesTo abilities(
        spell(damage(Value.Sum(listOf(n(3), count(and(artifact, you)))), toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )
}
