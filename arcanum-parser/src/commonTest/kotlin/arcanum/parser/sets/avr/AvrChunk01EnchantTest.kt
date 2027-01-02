package arcanum.parser.sets.avr

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Avacyn Restored chunk 01: the Auras (enchant, CR 303.4, 702.5). */
class AvrChunk01EnchantTest {
    private fun aura(name: String, cost: String, text: String) = card(name = name, cost = cost, type = "Enchantment — Aura", text = text)

    // ---- Wordings new with this set

    // CR 615.1, 615.1a: combat and noncombat damage alike, to anything
    @Test
    fun drawnFangs() = aura("Drawn Fangs", "{1}{W}", """
        Enchant creature
        Prevent all damage that would be dealt by enchanted creature.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(enchanted), RecipientFilter(objects = ObjectFilter.Any, players = PlayerFilter.Any), combat = null))),
    )

    // CR 613.1f: it loses flying, and may gain it again later (not "can't have")
    @Test
    fun leadenWings() = aura("Leaden Wings", "{1}{G}", """
        Enchant creature
        Enchanted creature loses flying.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.LoseAbilities(Keyword.Flying.kind), affects = enchanted),
    )

    // CR 303.4e: "its controller" is the enchanted creature's; "other" is other than that creature; 611.3a; 702.13a
    @Test
    fun lonersWager() = aura("Loner's Wager", "{B}", """
        Enchant creature
        Enchanted creature gets +2/+1.
        Enchanted creature has intimidate as long as its controller controls no other creatures. (It can't be blocked except by artifact creatures and/or creatures that share a color with it.)
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 1), affects = enchanted),
        static(has(Keyword.Intimidate), affects = enchanted, condition = Condition.Not(Condition.Exists(
            and(not(ObjectFilter.Is(enchanted)), creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.ControllerOf(enchanted)))), atLeast = 1))),
    )

    // CR 303.4a, 603.6a: what it entered attached to, wherever the Aura is as the ability resolves (608.2h); 611.2a (for good), 707.2;
    // 614.1c, 614.12: not optional
    @Test
    fun galleryOfLikenesses() = aura("Gallery of Likenesses", "{5}{U}", """
        Enchant creature
        When this Aura enters attached to a creature, each other nontoken creature you control becomes a copy of that creature.
        Nontoken creatures you control enter as a copy of enchanted creature.
    """) parsesTo abilities(
        enchant(creature),
        triggered(enters(and(ObjectFilter.Is(Objects.Self), ObjectFilter.Attached(to = Objects.Each(creature)))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CopyOf(enteredOnto)),
                Affected.Objects(Objects.Each(and(not(ObjectFilter.Is(enteredOnto)), not(token), creature, you))), Duration.Indefinitely))),
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(not(token), creature, you), to = Zone.Battlefield),
            modify = listOf(Modification.EntersAsCopy(ObjectFilter.Is(enchanted), optional = false)))),
    )

    /** What the Aura entered attached to. */
    private val enteredOnto = Objects.EventObject(EventRole.To)

    // ---- What the enchanted creature gets

    // CR 205.1b: its other types stay; 704.5m: a creature that becomes black can't stay enchanted
    @Test
    fun summonedToTheHost() = aura("Summoned to the Host", "{1}{W}", """
        Enchant nonblack creature
        Enchanted creature gets +1/+2, has flying, and is an Angel in addition to its other types.
    """) parsesTo abilities(
        enchant(and(not(ObjectFilter.OfColor(ColorRef.Literal(Color.Black))), creature)),
        static(pt(1, 2), has(Keyword.Flying), alsoA("Angel"), affects = enchanted),
    )

    // CR 105.3, 205.1b: black and a Zombie besides what it was
    @Test
    fun graveRotSkin() = aura("Grave-Rot Skin", "{B}", """
        Enchant creature
        Enchanted creature gets -1/-1 and is a black Zombie in addition to its other colors and types.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(-1, -1), alsoA("Zombie"), Mechanic.SetColors(listOf(ColorRef.Literal(Color.Black)), add = true), affects = enchanted),
    )

    private fun alsoA(subtype: String) = Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype(subtype))))

    // CR 508.1d
    @Test
    fun cloakOfCinders() = aura("Cloak of Cinders", "{R}", """
        Enchant creature
        Enchanted creature gets +1/-1 and attacks each combat if able.
    """) parsesTo abilities(
        enchant(creature),
        static(pt(1, -1), Mechanic.MustAttack(), affects = enchanted),
    )

    // CR 613.1b, 613.1f, 613.4c
    @Test
    fun borneAloftByGhosts() = aura("Borne Aloft by Ghosts", "{5}{U}{U}", """
        Enchant creature
        You control enchanted creature.
        Enchanted creature gets +2/+2 and has flying.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.ControlledBy(Players.You), affects = enchanted),
        static(pt(2, 2), has(Keyword.Flying), affects = enchanted),
    )

    // ---- Abilities the enchanted permanent has: "you" is its controller (CR 109.5)

    @Test
    fun teemingMeadow() = aura("Teeming Meadow", "{G}", """
        Enchant land
        When this Aura enters, draw a card.
        Enchanted land has "{T}: Add one mana of any color."
    """) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, draw(1)),
        static(has(activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You)))), affects = enchanted),
    )

    @Test
    fun marshalsMandate() = aura("Marshal's Mandate", "{4}{W}", """
        Enchant creature
        Enchanted creature has "At the beginning of your upkeep, create a 1/1 white Human creature token."
    """) parsesTo abilities(
        enchant(creature),
        static(has(triggered(yourUpkeep, create(creatureToken("Human", listOf(Color.White), 1, 1)))), affects = enchanted),
    )

    // CR 707.10, 707.10c
    @Test
    fun twinnedIncantation() = aura("Twinned Incantation", "{1}{R}", """
        Enchant creature
        Enchanted creature has "{R}, {T}: Copy target instant or sorcery spell you control. You may choose new targets for the copy."
    """) parsesTo abilities(
        enchant(creature),
        static(has(activated(cost(mana("{R}"), tap), doing(Effect.CopySpell(target("spell"), Players.You, newTargets = true)),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter, you))))), affects = enchanted),
    )

    // CR 608.2d: tap or untap, chosen as it resolves
    @Test
    fun phantomCaress() = aura("Phantom Caress", "{1}{U}", """
        Enchant creature
        Enchanted creature has "Whenever this creature attacks, you may tap or untap target permanent."
    """) parsesTo abilities(
        enchant(creature),
        static(has(triggered(attacksSelf,
            Step.May(listOf(
                Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                ifThen(Condition.Chose("tapOrUntap", "tap"), tapIt(target("permanent")), otherwise = listOf(untapIt(target("permanent"))))), Players.You),
            targets = listOf(slot("permanent", permanentFilter)))), affects = enchanted),
    )

    @Test
    fun stormTouchedGift() = aura("Storm-Touched Gift", "{2}{R}", """
        Enchant creature
        Enchanted creature has haste and "{T}: This creature deals 1 damage to any target."
    """) parsesTo abilities(
        enchant(creature),
        static(has(Keyword.Haste, activated(cost(tap), damage(1, toAny), targets = listOf(anyTarget))), affects = enchanted),
    )

    // CR 509.1b
    @Test
    fun spitefulGlare() = aura("Spiteful Glare", "{1}{R}", """
        Enchant creature
        Enchanted creature has "{T}: Target creature can't block this turn."
    """) parsesTo abilities(
        enchant(creature),
        static(has(activated(cost(tap), untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature)))), affects = enchanted),
    )

    // ---- Abilities of the Aura itself

    // CR 502.3; 603.2: a spell, not an ability, whoever casts it
    @Test
    fun gheistCage() = aura("Gheist Cage", "{1}{U}", """
        Enchant creature
        Enchanted creature doesn't untap during its controller's untap step.
        When enchanted creature becomes the target of a spell, sacrifice this Aura.
    """) parsesTo abilities(
        enchant(creature),
        static(Mechanic.DoesntUntap, affects = enchanted),
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(enchanted), by = spellFilter)), sacrificeIt),
    )

    // CR 303.4, 400.7, 603.6c: the card the creature became; "your" is the Aura's controller
    @Test
    fun graveyardCompact() = aura("Graveyard Compact", "{2}{B}", """
        Enchant creature
        When enchanted creature dies, return that card to the battlefield under your control.
    """) parsesTo abilities(
        enchant(creature),
        triggered(dies(ObjectFilter.Is(enchanted)), move(Objects.EventObject(EventRole.After), Zone.Battlefield, controller = Players.You)),
    )
}
