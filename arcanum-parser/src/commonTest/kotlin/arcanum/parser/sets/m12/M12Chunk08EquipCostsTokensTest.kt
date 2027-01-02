package arcanum.parser.sets.m12

import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.manaCost
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Magic 2012 chunk 08: Equipment (CR 301.5, 702.6), additional costs, countering and tokens. Swiftfoot Boots is tested with FDN (FdnChunk03), Harbor
 * Serpent, Tormented Soul, Redirect and Garruk, Primal Hunter with M13 (M13Chunk02a, 06, 07), Fling with M19 (M19Chunk09), Skywinder Drake with M15
 * (M15Chunk08), Grand Abolisher with BRO (BroChunk06).
 */
class M12Chunk08EquipCostsTokensTest {
    private fun equipment(name: String, cost: String, text: String) = card(name = name, cost = cost, type = "Artifact — Equipment", text = text)

    // CR 613.4c, 702.6a
    @Test
    fun equipmentThatOnlyChangesPowerOrToughness() {
        equipment("Heavy Broadblade", "{3}", """
            Equipped creature gets +3/+0.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """) parsesTo abilities(static(pt(3, 0), affects = equipped), equip("{3}"))
        equipment("Teardrop Buckler", "{0}", """
            Equipped creature gets +0/+3.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """) parsesTo abilities(static(pt(0, 3), affects = equipped), equip("{3}"))
    }

    // CR 510.2, 701.8a: everything else, whoever controls it, the equipped creature and lands included
    @Test
    fun bladeOfLastDays() = equipment("Blade of Last Days", "{5}", """
        Whenever equipped creature deals combat damage to a player, destroy all permanents other than this Equipment.
        Equip {5} ({5}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Is(equipped), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            destroy(Objects.Each(and(permanentFilter, another)))),
        equip("{5}"),
    )

    // CR 602.1a, 115.1: the land is sacrificed as a cost; only artifact cards of your own graveyard
    @Test
    fun sunkenVault() = card(
        name = "Sunken Vault",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {2}, {T}, Sacrifice this land: Return target artifact card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{2}"), tap, sacrificeSelf), move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(artifact)))),
    )

    // CR 118.8, 205.3m: any Goblin permanent, not only a creature
    @Test
    fun goblinPetard() = card(
        name = "Goblin Petard",
        cost = "{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a Goblin.
            Goblin Petard deals 5 damage to any target.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(sub("Goblin"))))),
        spell(damage(5, toAny), targets = listOf(anyTarget)),
    )

    // CR 603.2e, 118.12a (the spell's or ability's controller pays); 502.3, 611.2c ("its controller" is the tapped permanent's)
    @Test
    fun glacialColossus() = card(
        name = "Glacial Colossus",
        cost = "{4}{U}{U}",
        type = "Creature — Giant",
        pt = "6/6",
        text = """
            Whenever this creature becomes the target of a spell or ability an opponent controls, counter that spell or ability unless its controller pays {2}.
            Whenever this creature enters or attacks, tap target permanent. It doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = opponents)),
            Step.Pay(manaCost("{2}"), payer = Players.ControllerOf(Objects.EventObject(EventRole.Source)), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(Objects.EventObject(EventRole.Source))))),
        triggered(entersOrAttacksSelf,
            tapIt(target("permanent")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("permanent")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("permanent"))))),
            targets = listOf(slot("permanent", permanentFilter))),
    )

    // CR 603.2, 111.2
    @Test
    fun charnelColossus() = card(
        name = "Charnel Colossus",
        cost = "{4}{B}{B}",
        type = "Creature — Giant",
        pt = "6/6",
        text = """
            Deathtouch
            Whenever this creature enters or attacks, create two 2/2 black Zombie creature tokens.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(entersOrAttacksSelf, create(creatureToken("Zombie", listOf(Color.Black), 2, 2), n(2))),
    )

    // CR 602.1a, 111.3
    @Test
    fun verdigrisMage() = card(
        name = "Verdigris Mage",
        cost = "{1}{G}",
        type = "Creature — Human Shaman",
        pt = "2/1",
        text = "{2}{G}: Create a 1/1 green Saproling creature token.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{G}")), create(creatureToken("Saproling", listOf(Color.Green), 1, 1))),
    )

    // CR 700.4, 111.3: the token has flying, not the Egg
    @Test
    fun greatClutchEgg() = card(
        name = "Great Clutch Egg",
        cost = "{2}{W}",
        type = "Creature — Bird Egg",
        pt = "0/3",
        text = """
            Defender (This creature can't attack.)
            When this creature dies, create a 3/3 white Bird creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(diesSelf, create(creatureToken("Bird", listOf(Color.White), 3, 3, abilities = listOf(Keyword.Flying)))),
    )
}
