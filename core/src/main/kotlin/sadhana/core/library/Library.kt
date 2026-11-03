package sadhana.core.library

import sadhana.core.model.Asana
import sadhana.core.model.Style

object Library {
    val all: List<Asana> = HATHA_POSES + YIN_POSES
    private val byId = all.associateBy { it.id }

    operator fun get(id: String): Asana? = byId[id]
    fun require(id: String): Asana = byId[id] ?: error("Unknown pose $id")
    fun forStyle(style: Style) = all.filter { it.style == style }
}
