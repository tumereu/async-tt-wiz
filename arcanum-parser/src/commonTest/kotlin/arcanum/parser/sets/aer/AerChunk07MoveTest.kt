package arcanum.parser.sets.aer

import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AER chunk 07: moving permanents and cards: returns to hand (CR 400.3), an exile until the enchantment leaves (CR 610.3), exile and return
 * (CR 400.7), the bottom of the library (CR 401.4) and cards back from the graveyard. */
class AerChunk07MoveTest {
    /** "You may cast a spell with mana value [most] or less from your hand without paying its mana cost." (CR 601.3e, 608.2g; rulings register) */
    private fun mayCastFromHand(most: Int): Step = doing(Effect.Cast(
        Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))),
        PlayKind.Cast,
        withoutPaying = true,
        caster = Players.You,
        resultingSpell = and(nonland, manaValue(Comparison.AtMost, most)),
        upTo = 1,
    ))

    // CR 602.1, 115.1c, 400.3
    @Test
    fun gatewardenAutomaton() = card(
        name = "Gatewarden Automaton",
        cost = "{2}",
        type = "Artifact Creature — Construct",
        text = "{4}{W}: Return another target creature you control to its owner's hand.",
        pt = "0/3",
    ) parsesTo abilities(
        activated(manaCost("{4}{W}"), move(target("creature"), Zone.Hand), targets = listOf(slot("creature", and(another, creature, you)))),
    )

    // CR 115.1a ("up to three", each an artifact, a creature or both), 400.3, 608.2g
    @Test
    fun magistrateOrsasExpertise() = card(
        name = "Magistrate Orsa's Expertise",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = """
            Return up to three target artifacts and/or creatures to their owners' hands.
            You may cast a spell with mana value 4 or less from your hand without paying its mana cost.
        """,
    ) parsesTo abilities(
        spell(
            move(target("creatures"), Zone.Hand),
            mayCastFromHand(4),
            targets = listOf(slot("creatures", or(artifact, creature), min = 0, max = 3)),
        ),
    )

    // CR 610.3: no target, every artifact an opponent controls
    @Test
    fun prefectureSeizure() = card(
        name = "Prefecture Seizure",
        cost = "{3}{W}{W}",
        type = "Enchantment",
        text = "When this enchantment enters, exile all artifacts your opponents control until this enchantment leaves the battlefield.",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Move(Objects.Each(and(artifact, opponents)), Destination(Zone.Exile), untilLeaves = Objects.Self,
            postBind = "exiled"))),
    )

    // CR 603.5 (the target is chosen as it goes on the Stack, "you may" as it resolves)
    @Test
    fun outflowTechnician() = card(
        name = "Outflow Technician",
        cost = "{4}{U}",
        type = "Creature — Vedalken Artificer",
        text = "When this creature enters, you may return target artifact to its owner's hand.",
        pt = "3/2",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("artifact"), Zone.Hand)), Players.You), targets = listOf(slot("artifact", artifact))),
    )

    // CR 603.5, 400.7 ("that card" is the exiled card), 110.2a
    @Test
    fun cloudstepOcelot() = card(
        name = "Cloudstep Ocelot",
        cost = "{3}{W}",
        type = "Creature — Cat Beast",
        text = "When this creature enters, you may exile another target permanent you control, then return that card to the battlefield under its owner's control.",
        pt = "1/4",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.May(listOf(
                move(target("permanent"), Zone.Exile, postBind = "exiled"),
                move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            ), Players.You),
            targets = listOf(slot("permanent", and(another, permanentFilter, you)))),
    )

    // CR 608.2c, 400.3
    @Test
    fun sweptFromTheQuay() = card(
        name = "Swept from the Quay",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Return target nonland permanent to its owner's hand.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), draw(1), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 400.3, 401.4
    @Test
    fun rustToLoam() = card(
        name = "Rust to Loam",
        cost = "{1}{G}",
        type = "Instant",
        text = "Put target artifact on the bottom of its owner's library.",
    ) parsesTo abilities(
        spell(move(target("artifact"), Zone.Library, position = -1), targets = listOf(slot("artifact", artifact))),
    )

    // CR 608.2c, 109.2 ("an artifact" you control is a permanent: the card just returned doesn't count)
    @Test
    fun thriftyExhumation() = card(
        name = "Thrifty Exhumation",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Return target creature card from your graveyard to your hand. If you control an artifact, draw a card.",
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Hand),
            ifThen(youControl(artifact, 1), draw(1)),
            targets = listOf(slot("card", inYourGraveyard(creature))),
        ),
    )

    // CR 115.3 (two instances of "target", with no "other": one card may be both), 602.2b; both are returned at once
    @Test
    fun reclamationArtisan() = card(
        name = "Reclamation Artisan",
        cost = "{1}{W}",
        type = "Creature — Dwarf Artificer",
        text = "{W}, Sacrifice this creature: Return up to one target artifact card and up to one target enchantment card from your graveyard to your hand.",
        pt = "2/1",
    ) parsesTo abilities(
        activated(cost(mana("{W}"), sacrificeSelf),
            move(Objects.Union(listOf(target("artifact card"), target("enchantment card"))), Zone.Hand),
            targets = listOf(
                slot("artifact card", inYourGraveyard(artifact), min = 0),
                slot("enchantment card", inYourGraveyard(enchantment), min = 0),
            )),
    )

    // CR 608.2d (no target: chosen as it resolves), 508.1m
    @Test
    fun tinplateScuttler() = card(
        name = "Tinplate Scuttler",
        cost = "{4}{U}",
        type = "Creature — Crab",
        text = "Whenever this creature attacks, return an artifact you control to its owner's hand.",
        pt = "4/4",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Choose(Choice.Objects(and(artifact, you), min = n(1), max = n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )
}
