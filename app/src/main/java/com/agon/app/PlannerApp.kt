package com.agon.app

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.room.Room
import com.agon.app.data.BackupService
import com.agon.app.data.PlannerRepository
import com.agon.app.data.Settings
import com.agon.app.data.db.PlannerDb
import com.agon.app.domain.nowSeconds
import com.agon.app.reminders.Reminders
import com.agon.app.sync.LocalFileStore
import com.agon.app.sync.Maintenance
import com.agon.app.sync.SafFileStore
import com.agon.app.sync.SyncCoordinator
import com.agon.app.sync.SyncEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

/** Hand-written dependency graph; small enough not to need a framework. */
class AppContainer(context: Context) {
    private val app = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> android.util.Log.e("Planner", "Background work failed", e) })
    val settings = Settings(app)
    val db = Room.databaseBuilder(app, PlannerDb::class.java, "planner.db").build()
    val local = LocalFileStore(File(app.filesDir, "planner"))
    private val maintenance = Maintenance(db, { settings.prefs.value.firstDay }, { LocalDate.now() }, ::nowSeconds)
    val engine = SyncEngine(db, maintenance)
    val sync = SyncCoordinator(engine, local, ::linkedStore, scope) { Reminders.retrySync(app) }
    val repository = PlannerRepository(db, maintenance, engine, settings, sync::request)
    val backup = BackupService(db, engine, sync, local, File(app.filesDir, "backups"), ::nowSeconds)
    val ready = CompletableDeferred<Unit>()

    fun linkedStore(): SafFileStore? = settings.prefs.value.linkedFolder.ifBlank { null }?.let { SafFileStore(app.contentResolver, Uri.parse(it)) }

    fun start() {
        scope.launch {
            // Without a database the Markdown copy on the device is enough to rebuild every workspace.
            if (db.dao().workspaces().isEmpty()) engine.sync(local)
            repository.prepare()
            ready.complete(Unit)
        }
        scope.launch { observeForReminders() }
        scope.launch {
            Reminders.createChannel(app)
            Reminders.scheduleSync(app)
            Reminders.scheduleDaily(app, settings.prefs.value, androidx.work.ExistingWorkPolicy.KEEP)
        }
    }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private suspend fun observeForReminders() {
        val tasks = repository.workspaces.flatMapLatest { all ->
            val open = all.filter { it.archivedAt == null }
            if (open.isEmpty()) kotlinx.coroutines.flow.flowOf(emptyList())
            else combine(open.map { db.dao().observeTasks(it.id) }) { it.toList().flatten() }
        }
        combine(tasks, settings.prefs) { t, p -> t to p }.debounce(1000).collect { (t, p) -> Reminders.scheduleTimed(app, p, t) }
    }
}

class PlannerApp : Application() {
    val container by lazy { AppContainer(this) }

    /** False until the first activity of this process exists; used to always start on the calendar. */
    var shown = false

    override fun onCreate() {
        super.onCreate()
        container.start()
    }
}
