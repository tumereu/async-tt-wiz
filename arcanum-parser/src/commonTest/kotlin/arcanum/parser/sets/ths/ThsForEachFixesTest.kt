package arcanum.parser.sets.ths

import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Destination
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS fixes: "For each <object> ..., its controller <does something>" is done once for each object, by that object's controller (CR 608.2c, 608.2h), never once
 * with its number multiplied by how many objects there are. */
class ThsForEachFixesTest {
    private val whiteCreature = and(ObjectFilter.OfColor(ColorRef.Literal(Color.White)), creature)
    private val each = Objects.Bound("each")
    private val itsController = Players.ControllerOf(each)

    private fun sorcery(name: String, text: String, vararg steps: Step) =
        card(name = name, cost = "{W}{W}", type = "Sorcery", text = text) parsesTo abilities(spell(*steps))

    private fun exile(filter: ObjectFilter) = Step.Do(Effect.Move(Objects.Each(filter), Destination(Zone.Exile), preBind = "permanent", arrivedOnly = true))
    private fun forEach(objects: Objects, step: Step) = Step.ForEach(Each.Objects(objects), bind = "each", steps = listOf(step), together = true)
    private val creaturesExiled = Objects.Where(Objects.Bound("permanent"), creature)

    @Test
    fun itsControllerDraws() = sorcery("Purge of the Pale Host", "Exile all white creatures. For each creature exiled this way, its controller draws a card.",
        exile(whiteCreature), forEach(creaturesExiled, draw(1, itsController)))

    @Test
    fun itsControllerLosesLife() = sorcery("Toll of the Pale Host", "Exile all white creatures. For each creature exiled this way, its controller loses 1 life.",
        exile(whiteCreature), forEach(creaturesExiled, loseLife(1, itsController)))

    @Test
    fun itsControllerMayDraw() = sorcery("Mercy of the Pale Host", "Exile all white creatures. For each creature exiled this way, its controller may draw a card.",
        exile(whiteCreature), forEach(creaturesExiled, Step.May(listOf(draw(1, itsController)), player = itsController)))

    // CR 608.2c: not for the artifacts exiled with them
    @Test
    fun itsControllerCreatesOnlyForTheCreatures() = sorcery("Muster of the Pale Host",
        "Exile all artifacts and creatures. For each creature exiled this way, its controller creates a 1/1 white Soldier creature token.",
        exile(or(artifact, creature)),
        forEach(creaturesExiled, Step.Do(Effect.CreateToken(soldier, n(1), itsController))))

    // CR 108.3: its owner, after a destruction
    @Test
    fun itsOwnerGainsLife() = sorcery("Tithe of the Pale Host", "Destroy all creatures. For each creature destroyed this way, its owner gains 2 life.",
        Step.Do(Effect.Destroy(Objects.Each(creature), preBind = "destroyed")),
        forEach(Objects.Bound("destroyed"), gainLife(2, Players.OwnerOf(each))))

    // not "this way": the objects counted are there
    @Test
    fun eachOnTheBattlefield() = sorcery("Census of the Living", "For each creature, its controller loses 1 life.",
        forEach(Objects.Each(creature), loseLife(1, itsController)))

    // CR 707.2: each token's controller, a copy of that one
    @Test
    fun itsControllerCopiesIt() = sorcery("Echoing Broods", "For each creature token on the battlefield, its controller creates a token that's a copy of that creature.",
        forEach(Objects.Each(and(creature, token)), Step.Do(Effect.CreateToken(TokenSpec.CopyOf(each), n(1), itsController))))

    // "it" is each of them, not something named before
    @Test
    fun aCounterOnEach() = sorcery("Rallying Muster of Akros", "For each creature you control, put a +1/+1 counter on it.",
        Step.ForEach(Each.Objects(Objects.Each(creatureYouControl)), bind = "each", steps = listOf(counters(each))))

    // not about the object: once, with the number of them
    @Test
    fun youDrawForEach() = sorcery("Levy on the Dead", "Exile all white creatures. For each creature exiled this way, you gain 2 life.",
        Step.Do(Effect.Move(Objects.Each(whiteCreature), Destination(Zone.Exile), postBind = "exiled", arrivedOnly = true)),
        Step.Do(Effect.GainLife(Players.You, Value.Times(Value.Count(Objects.Where(Objects.Bound("exiled"), creature)), 2))))
}
