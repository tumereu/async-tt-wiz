package arcanum.engine.query

import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Zone
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.faceParts
import arcanum.engine.state.fixedCopies
import arcanum.engine.state.meldedWith
import arcanum.engine.state.mergedAbove

/** The mana value of objects that show a back face (CR 202.3b-c). */
internal object FrontFaces {
    /** The mana cost the mana value of [o] comes from when that isn't its own characteristics' mana cost, else null. CR 712.6b, d: a nonmodal
     * double-faced permanent or spell with its back face up has its front face's mana value; one copying something (a back face included)
     * has the copy's (0 for a back face, which has no mana cost). */
    fun cost(state: GameState, o: GameObject): ManaCost? {
        val definition = o.definition
        // cr 55, CR 707.2: a static ability can make it a copy too ("Enchanted creature is a copy of the chosen creature"): [arcanum.engine.view.StaticCopies]
        val copying by lazy { state.effects.values.any { e -> e.locked?.contains(o.id) == true && e.mechanics.any { it is Mechanic.CopyOf && !arcanum.engine.view.Copiable.isForm(it) } } ||
            o.fixedCopies.any { state.obj(it.source)?.zone == Zone.Battlefield } }
        // cr 45, CR 731.2a: with another card merged on top of it, it has that one's mana cost
        if (o.zone == Zone.Battlefield && !o.faceDown) o.mergedAbove.firstOrNull()?.let { top ->
            return if (top.definition.layout != Layout.Transform || top.face == 0 || copying) null else top.definition.faces.first().manaCost ?: ManaCost(emptyList())
        }
        // fin: CR 202.3c, 713.5c: a melded permanent's mana value is the total of its two front faces' (cr 45: not of a card merged under it)
        // cr 04: unless it is a copy of something, whose mana cost it has then (0 for a melded permanent's, CR 202.3c)
        if (definition.layout is Layout.Meld && o.face == 1 && o.zone == Zone.Battlefield) return if (copying) null else ManaCost((definition.faces.first().manaCost?.symbols ?: emptyList()) +
            o.meldedWith?.definition?.faces?.firstOrNull()?.manaCost?.symbols.orEmpty())
        if (definition.layout != Layout.Transform || o.face == 0 || o.faceDown) return null
        if (o.zone != Zone.Battlefield && o.zone != Zone.Stack) return null
        if (copying) return null
        // CR 707.8a, 709.5: a double-faced token whose front face is a Room: that Room's mana cost, of the halves it has unlocked
        o.faceParts.firstOrNull()?.takeIf { it.layout == Layout.Split }?.let { front ->
            return ManaCost(front.faces.filterIndexed { i, _ -> arcanum.engine.room.Rooms.unlocked(o, arcanum.engine.room.Rooms.door(i)) }
                .flatMap { it.manaCost?.symbols.orEmpty() })
        }
        return definition.faces.first().manaCost ?: ManaCost(emptyList())
    }
}
