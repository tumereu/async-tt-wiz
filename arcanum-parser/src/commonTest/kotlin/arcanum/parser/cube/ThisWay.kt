package arcanum.parser.cube

import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Each
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value

// What "this way" about an earlier step's damage or mill reads as: about what the damage was actually dealt to, after prevention and redirection (CR
// 614.9, 615.1a), and about any of the milled cards (CR 701.17d).

/** The objects of that [kind] the damage bound as "damaged" was dealt to. */
private fun dealtDamage(kind: ObjectFilter): Objects = Objects.Where(Objects.Bound("damaged"), kind)

/** Each object dealt damage this way, in the [steps] of [eachDealtDamage]. */
internal val theDamagedOne: Objects = Objects.Bound("dealt damage")

/** "If a [kind] is dealt damage this way, …", what happens not being about it. */
internal fun ifDealtDamage(kind: ObjectFilter, vararg then: Step): Step =
    Step.If(Condition.Compare(Value.Count(dealtDamage(kind)), Comparison.AtLeast, Value.Fixed(1)), then = then.toList())

/** "If a [kind] is dealt damage this way, …", what happens being about [theDamagedOne]. */
internal fun eachDealtDamage(kind: ObjectFilter, vararg steps: Step): Step =
    Step.ForEach(Each.Objects(dealtDamage(kind)), bind = "dealt damage", steps = steps.toList())

/** "If a player is dealt damage this way, …": they are [Players.Bound] "damaged". */
internal fun ifPlayerDealtDamage(vararg then: Step): Step =
    Step.If(Condition.PlayerMatches(Players.Bound("damaged"), PlayerFilter.Any), then = then.toList())

/** "If a [kind] card was milled this way" after a mill that bound them as "milled". */
internal fun anyMilled(kind: ObjectFilter): Condition =
    Condition.Compare(Value.Count(Objects.Where(Objects.Bound("milled"), kind)), Comparison.AtLeast, Value.Fixed(1))
