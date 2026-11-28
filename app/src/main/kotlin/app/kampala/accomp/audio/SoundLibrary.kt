package app.kampala.accomp.audio

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import java.io.File

/**
 * 악기 라이브러리 폴더(맥 Player.soundBankFolder). 음원 파일 이름 → 소리 엔진이 열 수 있는 경로.
 * - 앱 내부 폴더(기본): 파일 경로 그대로
 * - 사용자가 고른 폴더(안드로이드 폴더 선택): 복사하지 않고 그 자리의 파일을 열어 파일 번호로 넘김.
 *   소리 엔진은 "fd:N"을 받아 그 파일 번호를 다시 열지 않고 읽는다(/proc/self/fd/N로 다시 열면 큰 sf2가 무음).
 *   FluidSynth가 큰 sf2의 샘플을 나중에 다시 읽으므로 연 파일은 앱이 끝날 때까지 닫지 않는다
 */
interface SoundLibrary {
    /** 화면에 보일 위치 */
    val label: String
    fun has(fileName: String): Boolean
    /** 소리 엔진용 경로(없으면 null) */
    fun path(fileName: String): String?
    fun close() {}
}

class DirLibrary(val dir: File) : SoundLibrary {
    override val label: String get() = dir.path
    override fun has(fileName: String) = File(dir, fileName).exists()
    override fun path(fileName: String) = File(dir, fileName).takeIf { it.exists() }?.path
}

class TreeLibrary(private val context: Context, val tree: Uri) : SoundLibrary {
    private val files: Map<String, Uri> = list()
    private val open = HashMap<String, ParcelFileDescriptor>()

    override val label: String = DocumentsContract.getTreeDocumentId(tree).replace("primary:", "내장 저장공간/")

    private fun list(): Map<String, Uri> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val out = HashMap<String, Uri>()
        runCatching {
            context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                while (c.moveToNext()) out[c.getString(1)] = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        return out
    }

    /** 폴더에 든 sf2 수(화면 안내용) */
    val sf2Count: Int get() = files.keys.count { it.endsWith(".sf2", ignoreCase = true) }

    override fun has(fileName: String) = fileName in files

    @Synchronized
    override fun path(fileName: String): String? {
        open[fileName]?.let { return "fd:${it.fd}" }
        val uri = files[fileName] ?: return null
        val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
        open[fileName] = pfd
        return "fd:${pfd.fd}"
    }

    @Synchronized
    override fun close() { open.values.forEach { runCatching { it.close() } }; open.clear() }
}
