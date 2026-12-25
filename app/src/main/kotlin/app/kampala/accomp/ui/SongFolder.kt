package app.kampala.accomp.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.InputStream
import java.text.Normalizer

/** 곡 파일 하나: 글 읽기, 같은 폴더의 악보 그림 읽기, 템포·조옮김 저장(곡 파일에 다시 씀) */
interface SongSource {
    val name: String
    fun readText(): String
    fun image(fileName: String): Bitmap?
    /** 악보 그림을 열 수 있는지(점검용, 그림 전체를 읽지는 않음) */
    fun hasImage(fileName: String): Boolean
    fun write(text: String)
}

/** 시험용(adb): 앱이 읽을 수 있는 경로의 파일 */
class FileSong(private val file: File) : SongSource {
    override val name: String get() = file.name
    override fun readText() = file.readText()
    override fun image(fileName: String): Bitmap? =
        file.parentFile?.listFiles()?.firstOrNull { sameName(it.name, fileName) }?.let { f -> decodeScore { f.inputStream() } }
    override fun hasImage(fileName: String) =
        file.parentFile?.listFiles()?.firstOrNull { sameName(it.name, fileName) }?.let { f -> readable { f.inputStream() } } ?: false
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

    /** @param all 폴더의 파일들을 이미 읽었으면 넘김(점검처럼 여러 곡을 볼 때 폴더를 곡마다 다시 읽지 않게) */
    fun song(entry: Entry, all: List<Entry>? = null): SongSource = object : SongSource {
        override val name = entry.name
        override fun readText() = resolver.openInputStream(entry.uri)!!.bufferedReader().use { it.readText() }
        override fun image(fileName: String): Bitmap? =
            (all ?: files()).firstOrNull { sameName(it.name, fileName) }?.let { e -> decodeScore { resolver.openInputStream(e.uri)!! } }
        override fun hasImage(fileName: String) =
            (all ?: files()).firstOrNull { sameName(it.name, fileName) }?.let { e -> readable { resolver.openInputStream(e.uri)!! } } ?: false
        override fun write(text: String) { resolver.openOutputStream(entry.uri, "wt")!!.bufferedWriter().use { it.write(text) } }
    }
}

/**
 * 파일 이름 비교: 한글을 완성형(NFC)으로 맞춘 뒤 비교. 맥에서 만든 이름은 자모 분리형(NFD)일 수 있고
 * 곡 파일 source는 완성형이라 글자 그대로 비교하면 악보 그림을 못 찾음(12/1 사용자: "악보가 백그라운드에서 로딩되지 않아")
 */
internal fun sameName(a: String, b: String) =
    Normalizer.normalize(a, Normalizer.Form.NFC) == Normalizer.normalize(b, Normalizer.Form.NFC)

private fun readable(open: () -> InputStream): Boolean {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, bounds) }
    return bounds.outWidth > 0
}

/** 악보 그림 최대 크기(긴 변). 화면 너비보다 넉넉히 크고, 두 손가락 4배 확대에도 충분 */
private const val MAX_SIDE = 4096

/**
 * 악보 그림 읽기. 너무 큰 그림(예: 3874×7038, ARGB로 약 109MB)은 안드로이드가 화면에 그리지 못해(한도 약 100MB)
 * 긴 변이 MAX_SIDE 이하가 되게 2배씩 줄여 읽는다. 마디 칸은 그림 크기 대비 비율이라 줄여도 위치가 같음
 */
private fun decodeScore(open: () -> InputStream): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
    return open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
}
