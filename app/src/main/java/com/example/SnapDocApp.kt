package com.example

import android.app.Application
import android.util.Log
import com.example.data.AppDatabase
import com.example.data.DocumentRepository
import com.example.data.DraftStore
import com.example.data.PreferencesRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.opencv.android.OpenCVLoader

class SnapDocApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val preferences: PreferencesRepository by lazy { PreferencesRepository(this) }
    val repository: DocumentRepository by lazy {
        DocumentRepository(
            documentDao = database.documentDao(),
            folderDao = database.folderDao(),
            context = this
        )
    }

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        isOpenCvInitialized = try {
            OpenCVLoader.initLocal().also { ok ->
                Log.i("SnapDocApp", "OpenCV local init: $ok")
            }
        } catch (t: Throwable) {
            Log.w("SnapDocApp", "OpenCV native init failed; pure-Kotlin fallback active", t)
            false
        }
        // Clean stale temporary scan files left over from prior sessions in the background
        // Decided before any screen starts, so a restored draft keeps its images
        val hasDraft = DraftStore(this).exists()
        appScope.launch {
            if (!hasDraft) repository.clearWorkingCache()
        }
    }

    companion object {
        @Volatile
        var isOpenCvInitialized: Boolean = false
            private set
    }
}
