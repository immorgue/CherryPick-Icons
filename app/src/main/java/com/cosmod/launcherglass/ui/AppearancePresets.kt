package com.cosmod.launcherglass.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal class AppearancePresets(private val directory: File) {
    data class Entry(val id: String, val name: String, val modified: Long, val preview: Bitmap?)
    private data class Archive(val name: String, val settings: String, val preview: ByteArray? = null)

    fun save(name: String, settings: String, preview: Bitmap) {
        SettingsTransfer.parse(settings)
        val image = ByteArrayOutputStream()
        check(preview.compress(Bitmap.CompressFormat.JPEG, 88, image))
        store(Archive(name, settings, image.toByteArray()))
    }

    fun import(input: InputStream, fallbackName: String) {
        val stream = input.buffered()
        stream.mark(2)
        val zip = stream.read() == 0x50 && stream.read() == 0x4b
        stream.reset()
        val archive = if (zip) readArchive(stream, fallbackName)
            else Archive(fallbackName, stream.readBounded(SETTINGS_LIMIT).toString(Charsets.UTF_8))
        SettingsTransfer.parse(archive.settings)
        archive.preview?.let {
            val bitmap = decodePreview(it, sampleSize = 2)
            require(bitmap != null) { "Invalid preset preview" }
            bitmap.recycle()
        }
        store(archive)
    }

    fun entries(): List<Entry> =
        directory.listFiles { file -> file.name.endsWith(".zip") && file.isFile }.orEmpty()
            .sortedByDescending(File::lastModified).mapNotNull { file ->
                runCatching {
                    val archive = file.inputStream().buffered().use { readArchive(it, file.nameWithoutExtension) }
                    Entry(file.nameWithoutExtension, archive.name, file.lastModified(),
                        archive.preview?.let { decodePreview(it, sampleSize = 2) })
                }.getOrNull()
            }

    fun settings(id: String): Map<String, Any> = file(id).inputStream().buffered().use {
        SettingsTransfer.parse(readArchive(it, id).settings)
    }

    fun export(id: String, output: OutputStream) {
        file(id).inputStream().use { it.copyTo(output) }
    }

    fun delete(id:String) {
        val target=file(id)
        check(target.delete() || !target.exists()) { "Could not delete preset" }
    }

    private fun file(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(directory, "$id.zip")
    }

    private fun store(archive: Archive) {
        check(directory.isDirectory || directory.mkdirs()) { "Could not open preset storage" }
        val target = AtomicFile(file(UUID.randomUUID().toString()))
        val output = target.startWrite()
        val encoded = ByteArrayOutputStream()
        try {
            ZipOutputStream(encoded).use { zip ->
                zip.writeEntry(NAME, archive.name.take(NAME_LENGTH).toByteArray())
                zip.writeEntry(SETTINGS, archive.settings.toByteArray())
                archive.preview?.let { zip.writeEntry(PREVIEW, it) }
            }
            encoded.writeTo(output)
            target.finishWrite(output)
        } catch (failure: Exception) {
            target.failWrite(output)
            throw failure
        }
    }

    private fun readArchive(input: InputStream, fallbackName: String): Archive {
        var name: String? = null
        var settings: String? = null
        var preview: ByteArray? = null
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                // Archive names are identifiers. They are never used as paths.
                when {
                    entry.name == NAME && name == null -> name = zip.readBounded(NAME_LENGTH * 4).toString(Charsets.UTF_8)
                    entry.name == SETTINGS && settings == null -> settings = zip.readBounded(SETTINGS_LIMIT).toString(Charsets.UTF_8)
                    entry.name == PREVIEW && preview == null -> preview = zip.readBounded(PREVIEW_LIMIT)
                    else -> error("Unsupported preset archive")
                }
                zip.closeEntry()
            }
        }
        return Archive(name?.trim()?.take(NAME_LENGTH)?.takeIf { it.isNotEmpty() } ?: fallbackName.take(NAME_LENGTH),
            requireNotNull(settings) { "Preset settings missing" }, preview)
    }

    private fun decodePreview(bytes: ByteArray, sampleSize: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth !in 1..640 || options.outHeight !in 1..1280 || options.outMimeType != "image/jpeg") return null
        options.inJustDecodeBounds = false
        options.inSampleSize = sampleSize
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun InputStream.readBounded(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(output.size() + count <= limit) { "Preset entry exceeds its size limit" }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun ZipOutputStream.writeEntry(name: String, content: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(content)
        closeEntry()
    }

    companion object {
        const val NAME_LENGTH = 64
        private const val NAME = "name.txt"
        private const val SETTINGS = "settings.json"
        private const val PREVIEW = "preview.jpg"
        private const val SETTINGS_LIMIT = 64 * 1024
        private const val PREVIEW_LIMIT = 1024 * 1024
    }
}
