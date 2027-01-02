package arcanum.tools

import java.io.File

/**
 * The cards other set plans are working on, so that no card is done twice: those in the chunks of each plan beside this one
 * without a `DONE` file, and the names of a card list its plan doesn't judge yet. A card another plan left to this one is in
 * none of its chunks, so each card stays with one plan.
 */
internal class PlansInFlight(private val byCard: Map<String, String>, private val byListedName: Map<String, String>) {
    /** Which plan [card] comes with, and where there (`M12, chunk 03`); null when no other plan has it. */
    fun of(card: String): String? = byCard[card] ?: byListedName[card] ?: byListedName[card.substringBefore(" // ")]

    companion object {
        val NONE = PlansInFlight(emptyMap(), emptyMap())
        /** A set's or card list's code; a folder of another name is a kept copy. */
        private val PLAN = Regex("[A-Z0-9]+")
        /** `03.md`, a split chunk's `03a.md`, a rest's `03r.md`; not the notes beside them (`03-prep.md`). */
        private val CHUNK = Regex("""(\d+[a-z]?)\.md""")

        /** The plans in [plans] (the folder `set-plans`) other than [code]'s. */
        fun read(plans: File, code: String): PlansInFlight {
            val cards = LinkedHashMap<String, String>()
            val names = LinkedHashMap<String, String>()
            val open = plans.listFiles().orEmpty().filter { it.isDirectory && PLAN.matches(it.name) && it.name != code && !File(it, "DONE").exists() }
            for (plan in open.sortedBy { it.name }) {
                for (file in File(plan, "chunks").listFiles().orEmpty().sortedBy { it.name }) {
                    val chunk = CHUNK.matchEntire(file.name)?.groupValues?.get(1) ?: continue
                    file.readLines().filter { it.startsWith("## ") }.forEach { cards.putIfAbsent(it.removePrefix("## ").trim(), "${plan.name}, chunk $chunk") }
                }
                val listed = CardList.file(plan).takeIf { it.isFile }?.let { CardList.parse(plan.name, it.readLines()).names } ?: continue
                val judged = File(plan, "plan.tsv").takeIf { it.isFile }?.readLines().orEmpty().map { it.substringBefore('\t') }
                    .flatMap { listOf(it, it.substringBefore(" // ")) }.toSet()
                listed.filter { it !in judged }.forEach { names.putIfAbsent(it, "${plan.name}, a card list not planned yet") }
            }
            return PlansInFlight(cards, names)
        }
    }
}
