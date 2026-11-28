package app.kampala.accomp.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/** 곡 파일 하나: 글 읽기, 같은 폴더의 악보 그림 읽기, 템포·조옮김 저장(곡 파일에 다시 씀) */
interface SongSource {
    val name: String
    fun readText(): String
    fun image(fileName: String): Bitmap?
    fun write(text: String)
}

/** 시험용(adb): 앱이 읽을 수 있는 경로의 파일 */
class FileSong(private val file: File) : SongSource {
    override val name: String get() = file.name
    override fun readText() = file.readText()
    override fun image(fileName: String): Bitmap? = File(file.parentFile, fileName).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    override fun write(text: String) = file.writeText(text)
}

/**
 * 사용자가 고른 곡 폴더(안드로이드 폴더 선택, 권한은 앱을 다시 켜도 유지). 맥은 곡 파일 하나를 고르지만
 * 안드로이드는 파일 하나만 받으면 옆의 악보 그림을 못 읽어 폴더를 고른다.
 */
class SongFolder(private val context: Context, val tree: Uri) {
    data class Entry(val name: String, val uri: Uri)

    private val resolver get() = context.contentResolver

    /** 폴더 안의 파일들(하위 폴더 제외), 이름 순 */
    fun files(): List<Entry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val out = mutableListOf<Entry>()
        resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                out += Entry(c.getString(1), DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)))
            }
        }
        return out.sortedBy { it.name }
    }

    /** 곡 파일(.json) 목록 */
    fun songs() = files().filter { it.name.endsWith(".json", ignoreCase = true) }

    fun song(entry: Entry): SongSource = object : SongSource {
        override val name = entry.name
        override fun readText() = resolver.openInputStream(entry.uri)!!.bufferedReader().use { it.readText() }
        override fun image(fileName: String): Bitmap? =
            files().firstOrNull { it.name == fileName }?.let { e -> resolver.openInputStream(e.uri)?.use { BitmapFactory.decodeStream(it) } }
        override fun write(text: String) { resolver.openOutputStream(entry.uri, "wt")!!.bufferedWriter().use { it.write(text) } }
    }
}
