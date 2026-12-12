package ru.home.pcremote

data class FileRoot(val name: String, val path: String)

data class FileEntry(val name: String, val path: String, val isDir: Boolean, val size: Long)

data class FilesState(
    val roots: List<FileRoot> = emptyList(),
    val path: String = "",
    val parent: String = "",
    val items: List<FileEntry> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<FileEntry> = emptyList(),
)

data class ClipboardEntry(val text: String, val time: String)

data class ClipboardState(val text: String = "", val history: List<ClipboardEntry> = emptyList())

data class TransferState(
    val name: String,
    val direction: String,
    val progress: Long,
    val total: Long,
    val done: Boolean = false,
    val error: String? = null,
    val location: String = "",
)
