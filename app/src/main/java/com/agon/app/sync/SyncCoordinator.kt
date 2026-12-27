package com.agon.app.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDateTime

data class SyncStatus(
    val running: Boolean = false,
    val finishedAt: LocalDateTime? = null,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val conflicts: List<String> = emptyList(),
)

/** Runs the engine after every change, for the app's own copy and the optional linked folder. */
class SyncCoordinator(
    private val engine: SyncEngine,
    private val local: FileStore,
    private val linked: () -> FileStore?,
    scope: CoroutineScope,
    private val onFailure: () -> Unit,
) {
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status

    init {
        scope.launch {
            for (r in requests) {
                delay(200) // gather quick successive edits into one pass
                syncNow()
                if (_status.value.errors.isNotEmpty()) onFailure()
            }
        }
    }

    fun request() { requests.trySend(Unit) }

    /** Returns the report for the app's own copy; linked-folder problems are in [status]. */
    suspend fun syncNow(): SyncReport {
        _status.value = _status.value.copy(running = true)
        val reports = mutableListOf<SyncReport>()
        try {
            reports += engine.sync(local)
            val external = runCatching { linked() }.getOrNull()
            if (external != null) {
                val r = engine.sync(external)
                r.errors.replaceAll { "Linked folder: $it" }
                reports += r
                if (r.pulled > 0) reports += engine.sync(local)
            }
        } finally {
            _status.value = SyncStatus(
                false, LocalDateTime.now(), reports.flatMap { it.errors }.distinct(),
                reports.flatMap { it.warnings }.distinct(), (_status.value.conflicts + reports.flatMap { it.conflicts }).distinct().takeLast(20),
            )
        }
        return reports.first()
    }
}
