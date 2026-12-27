package arcanum.parser.sets.rix

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/** The RIX Auras, Equipment, fight and raid cards (chunk 02). The invented names carry the oracle text of the real cards. */
class RixChunk02EnchantEquipFightRaidTest {
    private val endStepUnlessAttacked = triggered(yourEndStep, sacrificeThis, interveningIf = Condition.Not(raid))
    private val dying = Objects.EventObject(EventRole.Before)

    // ---- Auras

    // CR 613.4c; 510.3a, 603.2 (the granted trigger is the enchanted creature's: its controller may draw); 603.4 (the intervening "if" is
    // checked as the end step begins and again on resolution), 508.1 (you attacked: you declared an attacking creature), 701.21a
    @Test
    fun pryingFascination() = card(
        name = "Prying Fascination",
        cost = "{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 and has "Whenever this creature deals combat damage to a player, you may draw a card."
            At the beginning of your end step, if you didn't attack with a creature this turn, sacrifice this Aura.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(triggered(combatDamageToAPlayer, Step.May(listOf(draw(1)), Players.You))), affects = enchanted),
        endStepUnlessAttacked,
    )

    // CR 613.4c, 702.7b; 603.4, 508.1, 701.21a
    @Test
    fun seeingCrimson() = card(
        name = "Seeing Crimson",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+1 and has first strike.
            At the beginning of your end step, if you didn't attack with a creature this turn, sacrifice this Aura.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 1), has(Keyword.FirstStrike), affects = enchanted),
        endStepUnlessAttacked,
    )

    // CR 603.6a; 120.1, 609.7 ("it" is this Aura, the damage's source); 613.4c, 702.19b
    @Test
    fun sunforgersDiadem() = card(
        name = "Sunforger's Diadem",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, it deals 1 damage to enchanted creature.
            Enchanted creature gets +3/+0 and has trample.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, damage(1, toObjects(enchanted))),
        static(pt(3, 0), has(Keyword.Trample), affects = enchanted),
    )

    // CR 603.10a, 608.2h: the dead creature's power as it last existed, its owner's library (CR 108.3); 401.5 (from the top), 601.2a, 611.2a
    // (spells from among them, for as long as each stays exiled: a new object once it leaves, CR 400.7), 601.2h (mana of any type)
    @Test
    fun drownedMansCoffer() = card(
        name = "Drowned Man's Coffer",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature an opponent controls
            When enchanted creature dies, exile cards equal to its power from the top of its owner's library. You may cast spells from among those cards for as long as they remain exiled, and mana of any type can be spent to cast them.
        """,
    ) parsesTo abilities(
        enchant(creatureOpponentControls),
        triggered(enchantedDies,
            move(Objects.LibraryCards(Players.OwnerOf(dying), power(dying), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, manaAsAnyColor = true, holder = PlayerFilter.You)),
                Affected.Objects(whileExiled()), Duration.Indefinitely))),
    )

    // CR 603.10a: "it" is the creature card that died (CR 400.7); 400.7f: "this card" is the Aura in its owner's graveyard, put there for being
    // attached to nothing (CR 704.5m); 712.14a (returned transformed: the back face up), 110.2 (under your control). Back: CR 106.1b, 605.1a; 115.1
    @Test
    fun pilgrimagePastDeath() = cardFaces(Layout.Transform,
        card(
            name = "Pilgrimage Past Death",
            cost = "{1}{B}{G}",
            type = "Legendary Enchantment — Aura",
            text = """
                Enchant creature you control
                When enchanted creature dies, return it to the battlefield under your control, then return this card to the battlefield transformed under your control.
            """,
        ) to abilities(
            enchant(creatureYouControl),
            triggered(enchantedDies,
                doing(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield, controller = Players.You))),
                doing(Effect.Move(Objects.SelfAfter, Destination(Zone.Battlefield, transformed = true, controller = Players.You)))),
        ),
        card(
            name = "Vault of the Undying",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Pilgrimage Past Death.)
                {T}: Add one mana of any color.
                {3}{B}{G}, {T}: Return target creature card from your graveyard to the battlefield.
            """,
        ) to abilities(
            activated(cost(tap), add(anyOneColor(1))),
            activated(cost(mana("{3}{B}{G}"), tap), move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(creature)))),
        ),
    )

    // CR 508.1c, 509.1c
    @Test
    fun gleamingShackles() = card(
        name = "Gleaming Shackles",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack or block.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
    )

    // CR 702.8a; 611.3a: one bonus while the enchanted creature is a Pirate, the other while it isn't (CR 205.3m)
    @Test
    fun brineFooting() = card(
        name = "Brine Footing",
        cost = "{U}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            Enchanted creature gets +0/+2 as long as it's a Pirate. Otherwise, it gets -2/-0.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        static(pt(0, 2), affects = enchanted, condition = Condition.ObjectMatches(enchanted, sub("Pirate"))),
        static(pt(-2, 0), affects = enchanted, condition = Condition.Not(Condition.ObjectMatches(enchanted, sub("Pirate")))),
    )

    // CR 613.4c, 702.15a; 603.6a, 111.1
    @Test
    fun pagesFealty() = card(
        name = "Page's Fealty",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 and has lifelink.
            When this Aura enters, create a 1/1 white Vampire creature token with lifelink.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(Keyword.Lifelink), affects = enchanted),
        triggered(entersSelf, create(creatureToken("Vampire", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Lifelink)))),
    )

    // CR 603.6a, 701.26a; 502.3
    @Test
    fun tidelockSnare() = card(
        name = "Tidelock Snare",
        cost = "{1}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // ---- Equipment

    // CR 613.4c, 702.111a, 205.1b ("in addition to its other creature types": it keeps its creature types and gains Pirate, CR 205.3d);
    // 701.3d, 603.10a ("that permanent" is the one it was attached to, also when this Equipment leaves the battlefield), 701.8a; 702.6a
    @Test
    fun corsairsGaff() = card(
        name = "Corsair's Gaff",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0, has menace, and is a Pirate in addition to its other creature types.
            Whenever this Equipment becomes unattached from a permanent, destroy that permanent.
            Equip {1}
        """,
    ) parsesTo abilities(
        static(pt(2, 0), has(Keyword.Menace), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Pirate")))), affects = equippedCreature),
        triggered(on(EventPattern.Unattach(objects = ObjectFilter.Is(Objects.Self), from = ObjectFilter.Category(ObjectCategory.Permanent))),
            destroy(Objects.EventObject(EventRole.From))),
        equip("{1}"),
    )

    // CR 613.4c, 702.10a; 702.6a
    @Test
    fun runnersTack() = card(
        name = "Runner's Tack",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1 and has haste.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Haste), affects = equippedCreature),
        equip("{1}"),
    )

    // ---- Fight

    // CR 603.10a (a dies trigger); 702.8a, 611.2a: the flash permission is yours until end of turn; 603.7b, 603.7c: a delayed trigger each time
    // you cast a Dinosaur spell this turn, its spell (CR 603.2) gaining the ability, kept by the permanent it becomes (CR 400.7a); granted:
    // 603.6a, 701.14a, 115.3 ("another": not that creature), 608.2d
    @Test
    fun belovedBroodling() = card(
        name = "Beloved Broodling",
        cost = "{1}{G}",
        type = "Creature — Dinosaur",
        pt = "2/1",
        text = """When this creature dies, you may cast Dinosaur spells this turn as though they had flash, and whenever you cast a Dinosaur spell this turn, it gains "When this creature enters, you may have it fight another target creature."""",
    ) parsesTo abilities(
        triggered(diesSelf,
            doing(Effect.ApplyMechanics(listOf(Mechanic.CastAsThoughFlash(and(sub("Dinosaur"), spellFilter))), Affected.Players(Players.You), Duration.EndOfTurn)),
            doing(Effect.CreateDelayedTrigger(youCast(sub("Dinosaur")), Instructions(steps = listOf(
                doing(Effect.SpellGets(Objects.EventObject(EventRole.Object), listOf(Mechanic.GainAbilities(listOf(
                    triggered(entersSelf, Step.May(listOf(doing(Effect.Fight(Objects.Self, target("creature")))), Players.You),
                        targets = listOf(slot("creature", and(another, creature))))))))))),
                duration = Duration.EndOfTurn, repeats = true))),
    )

    // CR 702.3b; 701.14a, 115.3 ("another target creature you control": not this one); 603.7a, 603.7c: a delayed trigger, made as the ability
    // resolves, on this permanent dying this turn; "it" is the card in the graveyard (CR 400.7), returned transformed (CR 712.14a) under your
    // control (CR 110.2). Back: CR 106.1b (two mana of one colour), 111.1
    @Test
    fun giltSentinel() = cardFaces(Layout.Transform,
        card(
            name = "Gilt Sentinel",
            cost = "{4}",
            type = "Artifact Creature — Golem",
            pt = "4/4",
            text = """
                Defender
                {2}: This creature fights another target creature you control. When this creature dies this turn, return it to the battlefield transformed under your control.
            """,
        ) to abilities(
            Keyword.Defender,
            activated(manaCost("{2}"),
                doing(Effect.Fight(Objects.Self, target("creature"))),
                doing(Effect.CreateDelayedTrigger(diesSelf, Instructions(steps = listOf(
                    doing(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield, transformed = true, controller = Players.You))))),
                    duration = Duration.EndOfTurn)),
                targets = listOf(slot("creature", and(another, creature, you)))),
        ),
        card(
            name = "Giltforge Bastion",
            cost = null,
            type = "Land",
            text = """
                (Transforms from Gilt Sentinel.)
                {T}: Add two mana of any one color.
                {4}, {T}: Create a 4/4 colorless Golem artifact creature token.
            """,
        ) to abilities(
            activated(cost(tap), add(anyOneColor(2))),
            activated(cost(mana("{4}"), tap), create(creatureToken("Golem", emptyList(), 4, 4, types = listOf(CardType.Artifact, CardType.Creature)))),
        ),
    )

    // CR 122.1, 701.14a, 608.2c ("that creature" is the first target), 115.1
    @Test
    fun stalkTheFrail() = card(
        name = "Stalk the Frail",
        cost = "{3}{G}",
        type = "Sorcery",
        text = "Put a +1/+1 counter on target creature you control. Then that creature fights target creature you don't control. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        spell(counters(target("creature")), doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours)))),
    )

    // ---- Raid

    // CR 207.2c (raid, an ability word), 614.1c, 614.12 (a replacement as it enters, applied only if you attacked this turn), 707.9 (it enters
    // as a copy), 508.1
    @Test
    fun mimicReaver() = card(
        name = "Mimic Reaver",
        cost = "{1}{U}{R}",
        type = "Creature — Shapeshifter Pirate",
        pt = "2/2",
        text = "Raid — If you attacked this turn, you may have this creature enter as a copy of any creature on the battlefield.",
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersAsCopy(of = creature, optional = true)))),
            affects = Affected.Objects(Objects.Self), condition = raid, abilityWord = "Raid"),
    )

    // CR 207.2c, 118.9 (an alternative cost, only if you attacked this turn), 601.2b; 701.6a
    @Test
    fun commodoresDecree() = card(
        name = "Commodore's Decree",
        cost = "{1}{U}{U}",
        type = "Instant",
        text = """
            Raid — If you attacked this turn, you may pay {U} rather than pay this spell's mana cost.
            Counter target spell.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.AlternativeCost(cost = manaCost("{U}"))), affects = Affected.Objects(Objects.Self), condition = raid, abilityWord = "Raid"),
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", spellFilter))),
    )

    // CR 207.2c, 603.4 (checked as it enters and on resolution), 608.2d
    @Test
    fun keenEyeRiggers() = card(
        name = "Keen-Eye Riggers",
        cost = "{3}{U}",
        type = "Creature — Human Pirate",
        pt = "3/2",
        text = "Raid — When this creature enters, if you attacked this turn, you may return target creature to its owner's hand.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("creature"), Zone.Hand)), Players.You), targets = listOf(slot("creature", creature)),
            interveningIf = raid, abilityWord = "Raid"),
    )

    // CR 207.2c, 601.2f (a cost reduction while you've attacked this turn); 702.9a
    @Test
    fun sirenPlunderer() = card(
        name = "Siren Plunderer",
        cost = "{3}{U}",
        type = "Creature — Siren Pirate",
        pt = "3/2",
        text = """
            Raid — This spell costs {1} less to cast if you attacked this turn.
            Flying
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
            affects = Affected.Objects(Objects.Self), condition = raid, abilityWord = "Raid"),
        Keyword.Flying,
    )

    // CR 207.2c, 614.1c (it enters with the counter), 122.1
    @Test
    fun struttingBuccaneer() = card(
        name = "Strutting Buccaneer",
        cost = "{2}{R}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = "Raid — This creature enters with a +1/+1 counter on it if you attacked this turn.",
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(1))))),
            affects = Affected.Objects(Objects.Self), condition = raid, abilityWord = "Raid"),
    )
}
