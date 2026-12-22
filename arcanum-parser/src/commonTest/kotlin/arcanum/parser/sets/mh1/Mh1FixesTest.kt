package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The MH1 fix step's parser tests: misreads found after the chunks (the ELD sweep's open item and its siblings in other sets' cards). */
class Mh1FixesTest {
    private val vehicle = sub("Vehicle")
    private val blocking = ObjectFilter.HasStatus(Status.Blocking)

    // ---- a leading status before an or-list describes every alternative (the ELD sweep read it so before card types only); also when an
    // alternative is a subtype ("creature or Vehicle"), when the subtypes share a card-type noun ("Merfolk or Kithkin creature") and when
    // they are plural ("Cats and/or Zombies")

    // CR 115.1, 506.3, 508.1k: an attacking creature or an attacking Vehicle, never a Vehicle that isn't attacking
    @Test
    fun anAttackingCreatureOrVehicleIsAttacking() = card(name = "Ambush the Convoy", cost = "{1}{W}", type = "Instant",
        text = "Destroy target attacking creature or Vehicle.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", and(or(creature, vehicle), attacking)))),
    )

    // CR 115.1, 508.1k, 509.1g: attacking or blocking, a creature or a Vehicle alike
    @Test
    fun anAttackingOrBlockingCreatureOrVehicle() = card(name = "Sidelong Ambush", cost = "{W}", type = "Instant",
        text = "Target attacking or blocking creature or Vehicle gets +2/+2 until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("permanent"), 2, 2), targets = listOf(slot("permanent", and(or(attacking, blocking), or(creature, vehicle))))),
    )

    // CR 115.1, 110.5, 205.3m: a tapped Merfolk creature or a tapped Kithkin creature, never an untapped Kithkin (Wellgabber Apothecary's wording)
    @Test
    fun aTappedMerfolkOrKithkinCreature() = card(name = "Tidepool Herbalist", cost = "{4}{W}", type = "Creature — Merfolk Cleric", pt = "2/3",
        text = "{1}{W}: Prevent all damage that would be dealt to target tapped Merfolk or Kithkin creature this turn.",
    ) parsesTo abilities(
        activated(manaCost("{1}{W}"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(target("permanent")))))),
                affects = null, Duration.EndOfTurn)),
            targets = listOf(slot("permanent", and(or(sub("Merfolk"), sub("Kithkin")), creature, tapped)))),
    )

    // CR 110.5, 205.3m: each tapped Cat and each tapped Zombie you control, never an untapped Zombie (Olag and Miau's wording)
    @Test
    fun theNumberOfTappedCatsAndOrZombies() = card(name = "Drowsy Den Matron", cost = "{W}{B}{G}", type = "Creature — Zombie Cat", pt = "3/3",
        text = "At the beginning of your end step, each opponent loses life equal to the number of tapped Cats and/or Zombies you control.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), count(and(or(sub("Cat"), sub("Zombie")), tapped, you))))),
    )

    // CR 110.5, 301.7: three or more tapped permanents that are Pirates or Vehicles, never untapped Vehicles (The Indomitable's wording)
    @Test
    fun threeOrMoreTappedPiratesAndOrVehicles() = card(name = "The Unsinkable", cost = "{2}{U}{U}", type = "Legendary Artifact — Vehicle", pt = "6/6",
        text = "You may cast this card from your graveyard as long as you control three or more tapped Pirates and/or Vehicles.",
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You),
            condition = Condition.Exists(and(or(sub("Pirate"), vehicle), tapped, you), atLeast = 3)),
    )
}
