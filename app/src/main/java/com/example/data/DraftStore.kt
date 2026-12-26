package com.example.data

import android.content.Context
import com.example.model.EditablePage
import com.example.model.EnhanceStrength
import com.example.model.QuadCorners
import com.example.model.ScanFilter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The unsaved document being edited, kept on disk so it survives the app being closed. */
data class Draft(
    val pages: List<EditablePage>,
    val title: String,
    val folderId: String?,
    val editingDocId: String?,
    val wasProtected: Boolean,
    val wasJpg: Boolean
)

class DraftStore(context: Context) {
    private val file = File(context.filesDir, "draft.json")

    fun exists() = file.exists()

    fun clear() {
        file.delete()
    }

    fun save(draft: Draft) {
        val pages = JSONArray()
        draft.pages.forEach { p ->
            pages.put(
                JSONObject()
                    .put("id", p.id)
                    .put("original", p.originalPath)
                    .put("cropped", p.croppedPath)
                    .put("display", p.displayPath)
                    .put("filter", p.filter.name)
                    .put("strength", p.enhanceStrength.name)
                    .put("rotation", p.rotationDegrees)
                    .put("corners", p.corners.encode())
                    .put("cropRotation", p.cropRotation)
                    .put("ocr", p.ocrText)
                    .put("signed", p.hasSignature)
            )
        }
        val root = JSONObject()
            .put("pages", pages)
            .put("title", draft.title)
            .put("folderId", draft.folderId ?: "")
            .put("docId", draft.editingDocId ?: "")
            .put("protected", draft.wasProtected)
            .put("jpg", draft.wasJpg)
        // Write then rename so a crash never leaves half a file
        val temp = File(file.path + ".tmp")
        temp.writeText(root.toString())
        temp.renameTo(file)
    }

    fun load(): Draft? = runCatching {
        if (!file.exists()) return@runCatching null
        val root = JSONObject(file.readText())
        val array = root.getJSONArray("pages")
        val pages = (0 until array.length()).map { i ->
            val p = array.getJSONObject(i)
            EditablePage(
                id = p.getString("id"),
                originalPath = p.getString("original"),
                croppedPath = p.getString("cropped"),
                displayPath = p.getString("display"),
                filter = ScanFilter.valueOf(p.getString("filter")),
                enhanceStrength = EnhanceStrength.valueOf(p.getString("strength")),
                rotationDegrees = p.getInt("rotation"),
                corners = QuadCorners.decode(p.getString("corners")) ?: QuadCorners.FullFrame,
                cropRotation = p.getInt("cropRotation"),
                ocrText = p.getString("ocr"),
                hasSignature = p.getBoolean("signed")
            )
        }.filter { File(it.displayPath).exists() }
        if (pages.isEmpty()) return@runCatching null
        Draft(
            pages = pages,
            title = root.getString("title"),
            folderId = root.getString("folderId").ifEmpty { null },
            editingDocId = root.getString("docId").ifEmpty { null },
            wasProtected = root.getBoolean("protected"),
            wasJpg = root.getBoolean("jpg")
        )
    }.getOrNull()
}
