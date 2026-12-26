package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.DocumentEntity
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ShareUtils {

    fun mimeTypeOf(file: File): String = when (file.extension.lowercase(Locale.US)) {
        "pdf" -> "application/pdf"
        "zip" -> "application/zip"
        else -> "image/jpeg"
    }

    fun shareDocument(context: Context, doc: DocumentEntity) {
        val file = File(doc.filePath)
        if (!file.exists()) {
            Toast.makeText(context, "الملف غير موجود على الجهاز", Toast.LENGTH_SHORT).show()
            return
        }
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val mime = mimeTypeOf(file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, doc.title)
            putExtra(Intent.EXTRA_TITLE, doc.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة ${doc.title} (أو الرفع إلى Google Drive)"))
    }

    fun openDocumentExternally(context: Context, doc: DocumentEntity) {
        val file = File(doc.filePath)
        if (!file.exists()) {
            Toast.makeText(context, "الملف غير موجود", Toast.LENGTH_SHORT).show()
            return
        }
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val mime = mimeTypeOf(file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "فتح الملف باستخدام"))
        }.onFailure {
            Toast.makeText(context, "لا يوجد تطبيق متاح لفتح هذا الملف", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyFileToSafUri(context: Context, sourcePath: String, destinationUri: Uri): Boolean {
        return try {
            val src = File(sourcePath)
            if (!src.exists()) return false
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                FileInputStream(src).use { input ->
                    input.copyTo(out)
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun copyTextToClipboard(context: Context, text: String, label: String = "SnapDoc OCR") {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "تم نسخ النص بنجاح", Toast.LENGTH_SHORT).show()
    }

    fun formatArabicDate(timestamp: Long): String {
        val fmt = SimpleDateFormat("d MMM yyyy • HH:mm", Locale.forLanguageTag("ar"))
        return fmt.format(Date(timestamp))
    }
}
