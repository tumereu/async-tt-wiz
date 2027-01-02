package arcanum.parser.sets.pcube

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** PCUBE chunk 02: Auras, Equipment and other permanents. Invented names, the real cards' oracle text. */
class PcubeChunk02AurasEquipmentTest {
    private val isEnchantedPlayer = PlayerFilter.Is(enchantedPlayer)
    private val returned = Objects.Bound("returned")

    // CR 301.5, 613.4c
    @Test
    fun woodcuttersMaul() = card(
        name = "Woodcutter's Maul",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0.
            Equip {1}
        """,
    ) parsesTo abilities(static(pt(2, 0), affects = equipped), equip("{1}"))

    // CR 613.1f, 613.4c: one ability with two effects
    @Test
    fun maulOfTheHerdKing() = card(
        name = "Maul of the Herd King",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +3/+0 and has trample and lifelink.
            Equip {3}
        """,
    ) parsesTo abilities(static(pt(3, 0), has(Keyword.Trample, Keyword.Lifelink), affects = equipped), equip("{3}"))

    // CR 603.10a, 608.2h: the creature types of the creature as it last existed on the battlefield, not "equipped creature" (nothing is equipped any
    // more) and not the card in the graveyard; CR 701.20a; "you may" covers the reveal and what is done with the cards
    @Test
    fun lineageSaber() = card(
        name = "Lineage Saber",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +3/+1.
            Whenever equipped creature dies, you may reveal cards from the top of your library until you reveal a creature card that shares a creature type with it. Put that card into your hand and the rest on the bottom of your library in a random order.
            Equip {1}
        """,
    ) parsesTo abilities(
        static(pt(3, 1), affects = equipped),
        triggered(dies(ObjectFilter.Is(equipped)), Step.May(listOf(
            doing(Effect.RevealUntil(and(creature, ObjectFilter.Shares(SharedQuality.CreatureType, Objects.EventObject(EventRole.Before))), Players.You, n(1),
                reveal = true, foundBind = "found", restBind = "rest")),
            move(Objects.Bound("found"), Zone.Hand),
            doing(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))), player = Players.You)),
        equip("{1}"),
    )

    // CR 118.12, 608.2d: drawing is optional (a Pay that isn't mandatory is "you may"), the discard follows only if you drew
    @Test
    fun diademOfRecollection() = card(
        name = "Diadem of Recollection",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Whenever equipped creature deals combat damage to a player, you may draw two cards. If you do, discard a card.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Is(equipped), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            Step.Pay(steps = listOf(draw(2)), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
        equip("{1}"),
    )

    // CR 613.1b, 303.4b
    @Test
    fun usurpTheWill() = card(
        name = "Usurp the Will",
        cost = "{2}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            You control enchanted creature.
        """,
    ) parsesTo abilities(enchant(creature), static(Mechanic.ControlledBy(Players.You), affects = enchanted))

    // CR 303.4a, 603.4, 603.7c: as the older Aura that returns a creature, but the creature enters tapped; CR 118.12: "If the player does" is about the
    // payer, the creature's controller, and "that creature" is the enchanted creature, not this Aura
    @Test
    fun waltzOfTheBuried() = card(
        name = "Waltz of the Buried",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature card in a graveyard
            When this Aura enters, if it's on the battlefield, it loses "enchant creature card in a graveyard" and gains "enchant creature put onto the battlefield with this Aura." Put enchanted creature card onto the battlefield tapped under your control and attach this Aura to it. When this Aura leaves the battlefield, that creature's controller sacrifices it.
            Enchanted creature gets +1/+1 and doesn't untap during its controller's untap step.
            At the beginning of the upkeep of enchanted creature's controller, that player may pay {1}{B}. If the player does, untap that creature.
        """,
    ) parsesTo abilities(
        enchant(and(creature, inZone(Zone.Graveyard))),
        triggered(entersSelf,
            doing(Effect.ApplyMechanics(listOf(Mechanic.LoseAbilities(Keyword.Enchant.Kind),
                has(enchant(and(creature, ObjectFilter.Is(Objects.Remembered("put onto the battlefield")))))), Affected.Objects(Objects.Self), Duration.Indefinitely)),
            doing(Effect.Move(enchanted, Destination(Zone.Battlefield, tapped = true, controller = Players.You), postBind = "returned")),
            doing(Effect.Remember("put onto the battlefield", returned)),
            doing(Effect.Attach(Objects.Self, toObjects(returned))),
            delayed(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)),
                doing(Effect.Sacrifice(returned, by = Players.ControllerOf(returned)))),
            interveningIf = Condition.ObjectMatches(Objects.Self, inZone(Zone.Battlefield)), functionsIn = listOf(Zone.Battlefield)),
        static(pt(1, 1), Mechanic.DoesntUntap, affects = enchanted),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Is(Players.ControllerOf(enchanted))),
            Step.Pay(manaCost("{1}{B}"), payer = Players.EventPlayer, bind = "paid"),
            ifThen(Condition.Did("paid"), untapIt(enchanted))),
    )

    /** Your opponents attacking the player the trigger is about (CR 508.6): each controls a creature that is attacking that player. */
    private val opponentsAttackingThem = Players.Each(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Exists(
        and(creature, attacking, ObjectFilter.Where(Condition.PlayerMatches(Players.AttackedBy(Objects.Tested), PlayerFilter.Is(Players.EventPlayer))),
            ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested))), atLeast = 1)))))
    private val enchantedPlayerIsAttacked = Trigger.On(EventPattern.Attack(ObjectFilter.Any, target = RecipientFilter(players = isEnchantedPlayer)), oneOrMore = true)

    // CR 508.3b: once however many creatures attack; 508.6; 111.2: each creates their own
    @Test
    fun curseOfUnrest() {
        val zombie = creatureToken("Zombie", listOf(Color.Black), 2, 2)
        card(
            name = "Curse of Unrest",
            cost = "{2}{B}",
            type = "Enchantment — Aura Curse",
            text = """
                Enchant player
                Whenever enchanted player is attacked, create a 2/2 black Zombie creature token. Each opponent attacking that player does the same.
            """,
        ) parsesTo abilities(enchantPlayer, triggered(enchantedPlayerIsAttacked, create(zombie), doing(Effect.CreateToken(zombie, n(1), opponentsAttackingThem))))
    }

    // CR 608.2c: "the same" is whatever the sentence before it said you do
    @Test
    fun curseOfLooseLips() = card(
        name = "Curse of Loose Lips",
        cost = "{2}{U}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            Whenever enchanted player is attacked, you draw a card. Each opponent attacking that player does the same.
        """,
    ) parsesTo abilities(enchantPlayer, triggered(enchantedPlayerIsAttacked, draw(1), draw(1, opponentsAttackingThem)))

    // CR 608.2c
    @Test
    fun curseOfFadingVigor() = card(
        name = "Curse of Fading Vigor",
        cost = "{2}{W}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            Whenever enchanted player is attacked, you gain 2 life. Each opponent attacking that player does the same.
        """,
    ) parsesTo abilities(enchantPlayer, triggered(enchantedPlayerIsAttacked, gainLife(2), gainLife(2, opponentsAttackingThem)))

    // CR 508.3a: once for each creature declared attacking that player, whoever controls it
    @Test
    fun curseOfTheHunted() = card(
        name = "Curse of the Hunted",
        cost = "{2}{G}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            Whenever a creature attacks enchanted player, put a +1/+1 counter on it.
        """,
    ) parsesTo abilities(enchantPlayer,
        triggered(on(EventPattern.Attack(creature, target = RecipientFilter(players = isEnchantedPlayer))), counters(Objects.EventObject(EventRole.Object))))

    // CR 508.1c; 111.2: the player whose upkeep it is creates it; 111.3, 111.4: the keywords, the quoted ability and the name are part of the token
    @Test
    fun riteOfTheHowlingGale() = card(
        name = "Rite of the Howling Gale",
        cost = "{3}{R}{R}",
        type = "Enchantment",
        text = """
            Creatures named Gale Runner can't attack you or planeswalkers you control.
            At the beginning of each player's upkeep, that player creates a 5/1 red Elemental creature token named Gale Runner. It has trample, haste, and "At the beginning of the end step, sacrifice this token."
        """,
    ) parsesTo abilities(
        static(Mechanic.CantAttack(target = Recipients(objects = Objects.Each(and(ObjectFilter.Type(CardType.Planeswalker), you)), players = Players.You)),
            affects = Objects.Each(and(creature, ObjectFilter.Named("Gale Runner")))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), doing(Effect.CreateToken(creatureToken("Elemental", listOf(Color.Red), 5, 1,
            listOf(Keyword.Trample, Keyword.Haste, triggered(nextEndStep, sacrificeIt)), name = "Gale Runner"), n(1), Players.EventPlayer, bind = "created"))),
    )

    // CR 207.2d: a flavor word has no rules meaning; 702.122a
    @Test
    fun tombSkiff() = card(
        name = "Tomb Skiff",
        cost = "{3}",
        type = "Artifact — Vehicle",
        pt = "3/1",
        text = """
            Flying
            Invasion Beams — When this Vehicle enters, create a 2/2 black Necron Warrior artifact creature token.
            Crew 2 (Tap any number of creatures you control with total power 2 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, create(creatureToken("Necron Warrior", listOf(Color.Black), 2, 2, types = listOf(CardType.Artifact, CardType.Creature))),
            abilityWord = "Invasion Beams"),
        Keyword.Crew(2),
    )

    // CR 602.1a, 105.2b, 111.4
    @Test
    fun goblinDitches() = card(
        name = "Goblin Ditches",
        cost = "{1}{R}{W}",
        type = "Enchantment",
        text = "{2}, Sacrifice a land: Create two 1/1 red and white Goblin Soldier creature tokens.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), sacrificeA(land)), create(creatureToken("Goblin Soldier", listOf(Color.Red, Color.White), 1, 1), n(2))),
    )

    // CR 602.2b, 115.1
    @Test
    fun recurringAgony() = card(
        name = "Recurring Agony",
        cost = "{B}",
        type = "Enchantment",
        text = "{B}, Discard a creature card: Return target creature card from your graveyard to your hand.",
    ) parsesTo abilities(
        activated(cost(mana("{B}"), CostPart.Discard(arcanum.api.CostObjects.Choose(creature, count = n(1)))), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 614.1c, 602.5d, 122.1; "another Thopter": any other permanent of that type you control (CR 205.3m)
    @Test
    fun gyrocopterFlock() = card(
        name = "Gyrocopter Flock",
        cost = "{5}",
        type = "Artifact Creature — Thopter",
        pt = "0/0",
        text = """
            Flying
            This creature enters with three +1/+1 counters on it.
            {1}, Remove a +1/+1 counter from this creature: Create a 1/1 colorless Thopter artifact creature token with flying. Activate only as a sorcery.
            {1}, Sacrifice another Thopter: Put a +1/+1 counter on this creature. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.EntersWithCounters(p1p1, n(3))))),
        activated(cost(mana("{1}"), CostPart.RemoveCounters(p1p1, n(1), arcanum.api.CostObjects.Self)), create(creatureToken("Thopter", emptyList(), 1, 1, listOf(Keyword.Flying),
            types = listOf(CardType.Artifact, CardType.Creature))), rules = asSorcery),
        activated(cost(mana("{1}"), sacrificeA(and(another, sub("Thopter")))), counters(Objects.Self), rules = asSorcery),
    )
}
