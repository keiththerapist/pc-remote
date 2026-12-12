package ru.home.pcremote.net

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

/** Передача файлов между телефоном и ПК с докачкой. */
class FileTransfer(private val context: Context, private val client: FileClient) {

    /** Отправляет файл на ПК. Возвращает путь сохранённого файла. */
    fun upload(uri: Uri, serverDir: String, onProgress: (String, Long, Long) -> Unit): String {
        val resolver = context.contentResolver
        val (baseName, size) = queryFileInfo(uri)
        if (size <= 0) throw IOException("Не удалось определить размер файла")

        var name = baseName
        var attempt = 1
        while (true) {
            val target = joinPath(serverDir, name)
            val (offset, exists) = client.uploadOffset(target)
            if (!exists) {
                val input = resolver.openInputStream(uri) ?: throw IOException("Не удалось прочитать файл")
                input.use {
                    skipFully(it, offset)
                    onProgress(name, offset, size)
                    client.uploadStream(target, offset, it, size) { written ->
                        onProgress(name, written, size)
                    }
                }
                return target
            }
            name = addSuffix(baseName, attempt)
            attempt++
        }
    }

    /** Скачивает файл с ПК в «Загрузки». Возвращает место сохранения. */
    fun download(serverPath: String, name: String, onProgress: (Long, Long) -> Unit): String {
        val cacheDir = File(context.cacheDir, "pc_remote_downloads").apply { mkdirs() }
        val part = File(cacheDir, name + ".part")
        val offset = if (part.exists()) part.length() else 0L
        FileOutputStream(part, true).use { output ->
            client.download(serverPath, offset, output, onProgress)
        }
        val location = publish(part, name)
        part.delete()
        return location
    }

    private fun publish(source: File, name: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PC Remote")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Не удалось создать файл в Загрузках")
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } ?: throw IOException("Не удалось записать файл")
            return "Загрузки/PC Remote/$name"
        }
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val target = File(dir, name)
        source.copyTo(target, overwrite = true)
        return target.absolutePath
    }

    private fun queryFileInfo(uri: Uri): Pair<String, Long> {
        var name = "file"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0) size = cursor.getLong(sizeIndex)
            }
        }
        return name to size
    }

    private fun skipFully(input: InputStream, count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped <= 0) {
                if (input.read() == -1) throw IOException("Файл короче уже загруженной части")
                remaining -= 1
            } else {
                remaining -= skipped
            }
        }
    }

    private fun joinPath(dir: String, name: String): String =
        if (dir.endsWith("\\")) dir + name else "$dir\\$name"

    private fun addSuffix(name: String, attempt: Int): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) {
            name.substring(0, dot) + " ($attempt)" + name.substring(dot)
        } else {
            "$name ($attempt)"
        }
    }
}
