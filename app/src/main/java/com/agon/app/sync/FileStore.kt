package com.agon.app.sync

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** A tree of text files. Paths use `/` and are relative to the store. Calls block; use an IO dispatcher. */
interface FileStore {
    val id: String

    /** Every Markdown file with a stamp that changes when the file does. */
    fun list(): Map<String, String>
    fun read(path: String): String?

    /** Writes the whole file or fails, and returns its new stamp. */
    fun write(path: String, text: String): String
    fun delete(path: String)
    fun renameDir(from: String, to: String): Boolean
    fun pruneEmptyDirs() {}
}

/** App-controlled copy. Writes go to a temporary file, are flushed to disk, then renamed over the target. */
class LocalFileStore(val root: File, override val id: String = "local") : FileStore {
    init { root.mkdirs() }

    fun file(path: String): File {
        val f = File(root, path)
        if (!f.canonicalPath.startsWith(root.canonicalPath + File.separator)) throw IOException("Path leaves the planner folder: $path")
        return f
    }

    private fun stamp(f: File) = "${f.lastModified()}:${f.length()}"

    override fun list(): Map<String, String> = root.walkTopDown().filter { it.isFile && it.name.endsWith(".md") }
        .associate { it.relativeTo(root).invariantSeparatorsPath to stamp(it) }

    override fun read(path: String): String? = file(path).takeIf { it.isFile }?.readText()

    override fun write(path: String, text: String): String {
        val target = file(path)
        val dir = target.parentFile!!
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Could not create ${dir.name}")
        val tmp = File(dir, ".${target.name}.tmp")
        try {
            FileOutputStream(tmp).use { it.write(text.toByteArray()); it.flush(); it.fd.sync() }
            if (!tmp.renameTo(target)) throw IOException("Could not replace ${target.name}")
        } finally {
            tmp.delete()
        }
        return stamp(target)
    }

    override fun delete(path: String) {
        val f = file(path)
        if (f.exists() && !f.delete()) throw IOException("Could not delete ${f.name}")
    }

    override fun renameDir(from: String, to: String): Boolean = !file(to).exists() && file(from).renameTo(file(to))

    override fun pruneEmptyDirs() {
        root.walkBottomUp().filter { it != root && it.isDirectory && it.list()?.isEmpty() == true }.forEach { it.delete() }
        root.walkTopDown().filter { it.isFile && it.name.startsWith(".") && it.name.endsWith(".md.tmp") }.forEach { it.delete() }
    }
}
