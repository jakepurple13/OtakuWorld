package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

data class WorkerDisplay(
    val key: String,
    val title: String,
    val description: String,
    val icon: WorkerIcon,
    val allowRunNow: Boolean = false,
)

class WorkerDisplayRegistry(private val entries: List<WorkerDisplay>) {
    private val byKey = entries.associateBy { it.key }

    /** First entry whose key is in [tags]. */
    fun find(tags: Set<String>): WorkerDisplay? = entries.firstOrNull { it.key in tags }

    fun forKey(key: String): WorkerDisplay? = byKey[key]
}

/** Registry match, else the class-name tag (contains '.'), else first tag, else "Worker". */
fun workerKeyOf(tags: Set<String>, registry: WorkerDisplayRegistry): String =
    registry.find(tags)?.key
        ?: tags.firstOrNull { '.' in it }
        ?: tags.firstOrNull()
        ?: "Worker"
