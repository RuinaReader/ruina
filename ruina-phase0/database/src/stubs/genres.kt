@file:Suppress("unused", "UNUSED_PARAMETER")
package org.eu.nl.syu.genrescollection
/** A small tree instead of the app's resource: genre 100 with two children, others alone. */
class GenresCollection private constructor() {
    fun byId(id: Int): GenreRecord? = when (id) {
        100 -> GenreRecord(100, "sf", "Science fiction", 0).also {
            it.childs.add(GenreRecord(101, "sf_a", "A", 1)); it.childs.add(GenreRecord(102, "sf_b", "B", 1))
        }
        in 1..199 -> GenreRecord(id, "g$id", "Genre $id", 1)
        else -> null
    }
    companion object {
        private val instance = GenresCollection()
        fun getInstance(context: android.content.Context) = instance
    }
}
