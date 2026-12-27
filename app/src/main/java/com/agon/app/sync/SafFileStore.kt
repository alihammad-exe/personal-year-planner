package com.agon.app.sync

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileNotFoundException
import java.io.IOException

/** A folder the user picked through the Storage Access Framework. */
class SafFileStore(private val resolver: ContentResolver, private val tree: Uri) : FileStore {
    override val id = "linked:$tree"
    private data class Node(val docId: String, val isDir: Boolean, val stamp: String)

    private val nodes = HashMap<String, Node>()
    private val rootId = DocumentsContract.getTreeDocumentId(tree)

    private fun uri(docId: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, docId)

    private fun children(docId: String): Map<String, Node> {
        val out = LinkedHashMap<String, Node>()
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)
        val cursor = resolver.query(uri, columns, null, null, null) ?: throw IOException("The linked folder is not available")
        cursor.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                out[name] = Node(c.getString(0), c.getString(2) == Document.MIME_TYPE_DIR, "${c.getLong(3)}:${c.getLong(4)}")
            }
        }
        return out
    }

    override fun list(): Map<String, String> {
        nodes.clear()
        fun walk(docId: String, prefix: String, depth: Int) {
            children(docId).forEach { (name, node) ->
                if (name.startsWith(".")) return@forEach
                nodes[prefix + name] = node
                if (node.isDir && depth < 8) walk(node.docId, "$prefix$name/", depth + 1)
            }
        }
        walk(rootId, "", 0)
        return nodes.filter { !it.value.isDir && it.key.endsWith(".md") }.mapValues { it.value.stamp }
    }

    private fun find(path: String): Node? {
        nodes[path]?.let { return it }
        val parent = if ('/' in path) find(path.substringBeforeLast('/'))?.docId ?: return null else rootId
        val prefix = path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        children(parent).forEach { (n, node) -> nodes[prefix + n] = node }
        return nodes[path]
    }

    private fun ensureDir(path: String): String {
        if (path.isEmpty()) return rootId
        find(path)?.let { if (it.isDir) return it.docId else throw IOException("$path is a file, not a folder") }
        val parent = ensureDir(path.substringBeforeLast('/', ""))
        val made = DocumentsContract.createDocument(resolver, uri(parent), Document.MIME_TYPE_DIR, path.substringAfterLast('/'))
            ?: throw IOException("Could not create folder $path")
        return DocumentsContract.getDocumentId(made).also { nodes[path] = Node(it, true, "") }
    }

    override fun read(path: String): String? {
        val node = find(path) ?: return null
        return try {
            resolver.openInputStream(uri(node.docId))?.use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (e: FileNotFoundException) {
            nodes.remove(path); null
        }
    }

    override fun write(path: String, text: String): String {
        val existing = find(path)?.docId
        val docId = existing ?: DocumentsContract.createDocument(
            // A neutral type stops providers from appending their own extension.
            resolver, uri(ensureDir(path.substringBeforeLast('/', ""))), "application/octet-stream", path.substringAfterLast('/'),
        )?.let(DocumentsContract::getDocumentId) ?: throw IOException("Could not create $path")
        (resolver.openOutputStream(uri(docId), "wt") ?: throw IOException("Could not open $path")).use { it.write(text.toByteArray()); it.flush() }
        nodes[path] = Node(docId, false, "")
        if (read(path) != text) throw IOException("$path did not save completely")
        val columns = arrayOf(Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)
        val stamp = resolver.query(uri(docId), columns, null, null, null)?.use { if (it.moveToFirst()) "${it.getLong(0)}:${it.getLong(1)}" else "" }.orEmpty()
        nodes[path] = Node(docId, false, stamp)
        return stamp
    }

    override fun delete(path: String) {
        val node = find(path) ?: return
        if (!DocumentsContract.deleteDocument(resolver, uri(node.docId))) throw IOException("Could not delete $path")
        nodes.remove(path)
    }

    override fun renameDir(from: String, to: String): Boolean = runCatching {
        if (find(to) != null) return false
        val node = find(from) ?: return false
        DocumentsContract.renameDocument(resolver, uri(node.docId), to)
        nodes.clear()
        find(to) != null
    }.getOrDefault(false)
}
