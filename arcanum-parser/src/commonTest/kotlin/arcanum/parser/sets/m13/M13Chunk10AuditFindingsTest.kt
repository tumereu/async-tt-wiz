package arcanum.parser.sets.m13

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2013 chunk 10: the cards the audit doubted, each model right (all false alarms). */
class M13Chunk10AuditFindingsTest {
    // CR 608.2h: the sacrificed creature's power as it last existed on the battlefield (played in LciFixesScenariosTest); CR 107.3i: one X
    @Test
    fun adeptOfTheDarkPact() = card(
        name = "Adept of the Dark Pact", cost = "{3}{B}", type = "Creature — Human Wizard", pt = "2/1",
        text = "When this creature enters, sacrifice another creature. You gain X life and draw X cards, where X is that creature's power.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(another, creature, you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            Step.BindValue(power(Objects.Bound("sacrificed")), "X"),
            doing(Effect.GainLife(Players.You, Value.Bound("X"))),
            doing(Effect.Draw(Players.You, Value.Bound("X")))),
    )

    // CR 615.1a, 510.2: a recipient filter with neither objects nor players is any recipient (played in RnaChunk16AuditFindingsScenariosTest)
    @Test
    fun blanketingHaze() = card(
        name = "Blanketing Haze", cost = "{G}", type = "Instant",
        text = "Prevent all combat damage that would be dealt this turn.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(), combat = true))),
            affects = null, duration = Duration.EndOfTurn))),
    )

    // CR 605.1a, 106.1a: three mana of one chosen colour (played in FdnChunk28AuditManaAndGraveyardScenariosTest)
    @Test
    fun aureateLotus() = card(
        name = "Aureate Lotus", cost = "{5}", type = "Artifact",
        text = "{T}: Add three mana of any one color.",
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(3), colors = null, combination = false)), Players.You))),
    )

    // CR 608.2c, 608.2h: "that player" controlled the destroyed creature as it last existed, whoever owns it (played in WarFixes2ScenariosTest)
    @Test
    fun exemplarySentence() = card(
        name = "Exemplary Sentence", cost = "{5}{B}", type = "Instant",
        text = "Destroy target creature an opponent controls. Each other creature that player controls gets -2/-0 until end of turn.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            pump(Objects.Each(and(not(ObjectFilter.Is(target("creature"))), creature,
                ObjectFilter.ControlledBy(PlayerFilter.Is(Players.ControllerOf(target("creature")))))), -2, 0),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 707.10c: the copy's controller may choose new targets or leave them (asked, in GrnSweepScenariosTest)
    @Test
    fun redoubledEcho() = card(
        name = "Redoubled Echo", cost = "{R}{R}", type = "Instant",
        text = "Copy target instant or sorcery spell. You may choose new targets for the copy.",
    ) parsesTo abilities(
        spell(doing(Effect.CopySpell(target("spell"), controller = Players.You, newTargets = true)),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter)))),
    )

    // CR 110.2a, 205.1b, 105.3: Zombie is added to its creature types, black to its colors (played in SoiChunk07MovesAndPilesScenariosTest)
    @Test
    fun claimedFromTheCrypt() = card(
        name = "Claimed from the Crypt", cost = "{4}{B}", type = "Sorcery",
        text = "Put target creature card from a graveyard onto the battlefield under your control. That creature is a black Zombie in addition to its other colors and types.",
    ) parsesTo abilities(
        spell(doing(Effect.Move(target("card"), Destination(Zone.Battlefield, controller = Players.You, entersAs = listOf(
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Black)), add = true),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Zombie")))))))),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )
}
