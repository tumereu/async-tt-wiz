package arcanum.parser.sets.m14

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.Combine
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Magic 2014 chunk 02: Equipment, islandwalk, mill and wordings new with this set. Haunted Plate Mail and Chandra, Pyromaster are read and played in
 * M15's chunk 03.
 */
class M14Chunk02EquipIslandwalkMillAndUnreadTest {
    private val islandwalk = Keyword.Landwalk(sub("Island"), "Islandwalk")
    private val instantOrSorcery = or(instant, sorcery)
    private fun handOf(player: Players) = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(player))))

    /** "You may cast [that card] without paying its mana cost" for each copy the step before made (CR 707.12a). */
    private val castEachCopyFree = Step.ForEach(Each.Objects(Objects.Bound("copies")), bind = "copy", steps = listOf(
        Step.May(listOf(doing(Effect.Cast(Objects.Bound("copy"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), player = Players.You)))

    // ---- Equipment (CR 301.5, 702.6)

    // CR 613.4c, 702.20
    @Test
    fun accordersShield() = card(
        name = "Tidewatch Buckler",
        cost = "{0}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +0/+3 and has vigilance. (Attacking doesn't cause it to tap.)
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(0, 3), has(Keyword.Vigilance), affects = enchanted),
        Keyword.Equip(manaCost("{3}")),
    )

    // CR 702.4
    @Test
    fun fireshrieker() = card(
        name = "Echoing Cleaver",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has double strike. (It deals both first-strike and regular combat damage.)
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(has(Keyword.DoubleStrike), affects = enchanted),
        Keyword.Equip(manaCost("{2}")),
    )

    // ---- Islandwalk (CR 702.14)

    // CR 701.20a: "that player" is the one dealt the damage; a random card of their hand
    @Test
    fun merfolkSpy() = card(
        name = "Cove Eavesdropper",
        cost = "{U}",
        type = "Creature — Merfolk Rogue",
        pt = "1/1",
        text = """
            Islandwalk (This creature can't be blocked as long as defending player controls an Island.)
            Whenever this creature deals combat damage to a player, that player reveals a card at random from their hand.
        """,
    ) parsesTo abilities(
        islandwalk,
        triggered(combatDamageToAPlayer, doing(Effect.Reveal(Objects.Random(handOf(Players.EventPlayer), n(1))))),
    )

    // CR 508.5 (the defending player of this attacker), 610.3 (until it leaves the battlefield)
    @Test
    fun colossalWhale() = card(
        name = "Gaping Reefmaw",
        cost = "{5}{U}{U}",
        type = "Creature — Whale",
        pt = "5/5",
        text = """
            Islandwalk (This creature can't be blocked as long as defending player controls an Island.)
            Whenever this creature attacks, you may exile target creature defending player controls until this creature leaves the battlefield. (That creature returns under its owner's control.)
        """,
    ) parsesTo abilities(
        islandwalk,
        triggered(attacksSelf, Step.May(listOf(doing(Effect.Move(target("creature"), arcanum.api.Destination(Zone.Exile), untilLeaves = Objects.Self))), player = Players.You),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))))),
    )

    // ---- Mill (CR 701.17)

    // CR 701.17c (the milled cards, wherever they went), 608.2g (cast as this resolves), 118.9
    @Test
    fun jacesMindseeker() = card(
        name = "Thoughtfin Shoal",
        cost = "{4}{U}{U}",
        type = "Creature — Fish Illusion",
        pt = "4/4",
        text = """
            Flying
            When this creature enters, target opponent mills five cards. You may cast an instant or sorcery spell from among them without paying its mana cost.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, mill(5, Players.Target("opponent"), postBind = "milled"),
            doing(Effect.Cast(Objects.Bound("milled"), PlayKind.Cast, withoutPaying = true, caster = Players.You, upTo = 1, resultingSpell = instantOrSorcery)),
            targets = listOf(targetOpponent)),
    )

    // CR 115.6: "any number of" may be none; "target players" may include you
    @Test
    fun jaceMemoryAdept() = card(
        name = "Veshan, Mind Tutor",
        cost = "{3}{U}{U}",
        type = "Legendary Planeswalker — Jace",
        loyalty = "4",
        text = """
            [+1]: Draw a card. Target player mills a card.
            [0]: Target player mills ten cards.
            [−7]: Any number of target players each draw twenty cards.
        """,
    ) parsesTo abilities(
        loyalty(1, draw(1), mill(1, Players.Target("player")), targets = listOf(targetPlayer)),
        loyalty(0, mill(10, Players.Target("player")), targets = listOf(targetPlayer)),
        loyalty(-7, draw(20, Players.Target("players")),
            targets = listOf(TargetSlot("players", TargetKind.Players(PlayerFilter.Any), min = n(0), max = null))),
    )

    // CR 107.1a
    @Test
    fun traumatize() = card(
        name = "Halve the Archive",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = "Target player mills half their library, rounded down.",
    ) parsesTo abilities(
        spell(doing(Effect.Mill(Players.Target("player"), Value.Half(Value.Count(Objects.Each(and(inZone(Zone.Library),
            ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player")))))), roundUp = false))), targets = listOf(targetPlayer)),
    )

    // ---- The other wordings new with this set

    // CR 608.2d, 701.3b: the entered enchantment, moved onto a token it can be attached to, if you choose one
    @Test
    fun ajanisChosen() {
        val entered = Objects.EventObject(EventRole.After)
        card(
            name = "Warden of Kindled Strays",
            cost = "{2}{W}{W}",
            type = "Creature — Cat Soldier",
            pt = "3/3",
            text = "Whenever an enchantment you control enters, create a 2/2 white Cat creature token. If that enchantment is an Aura, you may attach it to the token.",
        ) parsesTo abilities(
            triggered(enters(and(enchantment, you)),
                create(creatureToken("Cat", listOf(Color.White), 2, 2), bind = "token"),
                ifThen(Condition.ObjectMatches(entered, sub("Aura")),
                    Step.Choose(Choice.Objects(ObjectFilter.AttachableBy(entered), n(0), n(1), from = Objects.Bound("token")), bind = "host", chooser = Players.You),
                    doing(Effect.Attach(entered, Recipients(objects = Objects.Bound("host")))))),
        )
    }

    // CR 508.1d, 611.2c: every creature, whoever controls it, as the turn goes on
    @Test
    fun goblinDiplomats() = card(
        name = "Quarrelsome Envoys",
        cost = "{1}{R}",
        type = "Creature — Goblin",
        pt = "2/1",
        text = "{T}: Each creature attacks this turn if able.",
    ) parsesTo abilities(
        activated(cost(tap), untilEndOfTurn(Objects.Each(creature), Mechanic.MustAttack())),
    )

    // CR 115.1: only spells; not hexproof (CR 702.11)
    @Test
    fun fiendslayerPaladin() = card(
        name = "Duskbane Squire",
        cost = "{1}{W}{W}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = """
            First strike (This creature deals combat damage before creatures without first strike.)
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            This creature can't be the target of black or red spells your opponents control.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.Lifelink,
        static(Mechanic.CantBeTargeted(by = and(or(ObjectFilter.OfColor(ColorRef.Literal(Color.Black)), ObjectFilter.OfColor(ColorRef.Literal(Color.Red))),
            spellFilter, opponents))),
    )

    // CR 115.2, 400.7 (the card in the graveyard), 110.2a
    @Test
    fun grimReturn() = card(
        name = "Call Back the Fallen",
        cost = "{2}{B}",
        type = "Instant",
        text = "Choose target creature card in a graveyard that was put there from the battlefield this turn. Put that card onto the battlefield under your control.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Battlefield, controller = Players.You),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard),
                ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, from = Zone.Battlefield, to = Zone.Graveyard), role = EventRole.After))))),
    )

    // CR 115.7d (any of its targets may stay), 707.10c
    @Test
    fun wildRicochet() = card(
        name = "Skewed Echo",
        cost = "{2}{R}{R}",
        type = "Instant",
        text = "You may choose new targets for target instant or sorcery spell. Then copy that spell. You may choose new targets for the copy.",
    ) parsesTo abilities(
        spell(doing(Effect.ChangeTargets(target("spell"), Players.You, optional = true)),
            doing(Effect.CopySpell(target("spell"), controller = Players.You, newTargets = true)),
            targets = listOf(slot("spell", and(instantOrSorcery, spellFilter)))),
    )

    // CR 107.3c (the text defines the cost's X), 607.2a (the card exiled by the first ability, while in exile), 707.12
    @Test
    fun eliteArcanist() {
        val exiled = Objects.Remembered("exiled")
        card(
            name = "Stormscroll Savant",
            cost = "{3}{U}",
            type = "Creature — Human Wizard",
            pt = "1/1",
            text = """
                When this creature enters, you may exile an instant card from your hand.
                {X}, {T}: Copy the exiled card. You may cast the copy without paying its mana cost. X is the mana value of the exiled card.
            """,
        ) parsesTo abilities(
            triggered(entersSelf,
                Step.Choose(Choice.Objects(and(instant, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
                doing(Effect.Remember("exiled", Objects.Bound("exiled")))),
            activated(Cost(listOf(CostPart.Mana(ManaCost.parse("{X}")!!, x = Value.Of(NumericProperty.ManaValue, Objects.Where(exiled, inZone(Zone.Exile)), Combine.Total)), tap)),
                doing(Effect.CopyCard(exiled, owner = Players.You, bind = "copies")), castEachCopyFree),
        )
    }
}
