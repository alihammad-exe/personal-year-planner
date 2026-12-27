package com.agon.app

import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.agon.app.data.db.PlannerDb
import com.agon.app.domain.*
import com.agon.app.sync.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

/** A folder-backed provider, standing in for the system's storage provider. */
class FolderProvider : DocumentsProvider() {
    companion object { lateinit var root: File }
    private fun f(id: String) = if (id == "root") root else File(root, id.removePrefix("root/"))
    private fun row(c: MatrixCursor, id: String) = f(id).let { c.addRow(arrayOf(id, it.name, if (it.isDirectory) Document.MIME_TYPE_DIR else "text/markdown", it.lastModified(), it.length(), 0)) }
    private fun cursor() = MatrixCursor(arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE, Document.COLUMN_FLAGS))
    private fun project(c: MatrixCursor, p: Array<out String>?): Cursor { if (p == null) return c
        val o = MatrixCursor(p); while (c.moveToNext()) o.addRow(p.map { c.getString(c.getColumnIndexOrThrow(it)) }); return o }
    override fun onCreate() = true
    override fun queryRoots(p: Array<out String>?): Cursor = MatrixCursor(arrayOf("x"))
    override fun queryDocument(id: String, p: Array<out String>?) = project(cursor().also { row(it, id) }, p)
    override fun queryChildDocuments(id: String, p: Array<out String>?, s: String?) = project(cursor().also { c -> f(id).listFiles()!!.forEach { row(c, "$id/${it.name}") } }, p)
    override fun openDocument(id: String, mode: String, s: CancellationSignal?): ParcelFileDescriptor = ParcelFileDescriptor.open(f(id), ParcelFileDescriptor.parseMode(mode))
    override fun createDocument(parent: String, mime: String, name: String): String { val n = File(f(parent), name); if (mime == Document.MIME_TYPE_DIR) n.mkdir() else n.createNewFile(); return "$parent/$name" }
    override fun deleteDocument(id: String) { f(id).delete() }
    override fun renameDocument(id: String, name: String): String { f(id).renameTo(File(f(id).parentFile, name)); return id.substringBeforeLast('/') + "/" + name }
    override fun isChildDocument(p: String, d: String) = d.startsWith(p)
}

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [25])
class SafTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun linkedFolderWorksThroughTheStorageAccessFramework() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        FolderProvider.root = tmp.newFolder("picked")
        val info = ProviderInfo().apply { authority = "test.docs"; exported = true; grantUriPermissions = true; readPermission = "android.permission.MANAGE_DOCUMENTS"; writePermission = readPermission; name = FolderProvider::class.java.name; packageName = context.packageName; applicationInfo = context.applicationInfo }
        org.robolectric.Shadows.shadowOf(context as android.app.Application).grantPermissions("android.permission.MANAGE_DOCUMENTS")
        Robolectric.buildContentProvider(FolderProvider::class.java).create(info)
        val store = SafFileStore(context.contentResolver, DocumentsContract.buildTreeDocumentUri("test.docs", "root"))

        val db = Room.inMemoryDatabaseBuilder(context, PlannerDb::class.java).build(); var now = 1_800_000_000L
        val engine = SyncEngine(db, Maintenance(db, { DayOfWeek.MONDAY }, { LocalDate.of(2027, 1, 1) }, { now++ }))
        val ws = Workspace(name = "Plan", dirName = "Plan"); val t = Task(workspaceId = ws.id, file = "task-001", title = "Paint the hall, long title", date = LocalDate.of(2027, 1, 5))
        db.dao().insertBundle(Bundle(ws, tasks = listOf(t)))
        assertEquals(emptyList<String>(), engine.sync(store).errors)
        val file = File(FolderProvider.root, "Plan/Tasks/task-001.md"); assertTrue(file.isFile)
        file.writeText(file.readText().replace("- [ ] Done", "- [x] Done")); file.setLastModified(file.lastModified() + 5000)
        assertEquals(1, engine.sync(store).pulled); assertTrue(db.dao().task(t.id)!!.done); assertTrue(file.readText().contains("done: true"))
        db.dao().put(db.dao().task(t.id)!!.copy(title = "Short", archivedAt = 5)); db.dao().put(ws.copy(name = "New", dirName = "New"))
        assertEquals(emptyList<String>(), engine.sync(store).errors)
        assertFalse(file.exists()); assertFalse(File(FolderProvider.root, "Plan").exists())
        assertTrue(File(FolderProvider.root, "New/Archive/Tasks/task-001.md").readText().contains("title: \"Short\""))
        engine.sync(store).let { assertEquals(0, it.written); assertEquals(0, it.pulled) }
    }
}
