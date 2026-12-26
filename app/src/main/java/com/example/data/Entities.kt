package com.example.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val isDefault: Boolean = false
)

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val filePath: String,
    val thumbnailPath: String,
    val format: String, // "PDF" or "JPG"
    val pageCount: Int,
    val fileSizeBytes: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
    val folderId: String? = null,
    val isPasswordProtected: Boolean = false,
    val ocrTextCombined: String = ""
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("documentId")]
)
data class PageEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val pageOrder: Int,
    val originalPath: String,
    val displayPath: String,
    val filterName: String,
    val rotationDegrees: Int = 0,
    val ocrText: String = "",
    @ColumnInfo(defaultValue = "''") val croppedPath: String = "",
    @ColumnInfo(defaultValue = "'MEDIUM'") val strengthName: String = "MEDIUM",
    @ColumnInfo(defaultValue = "''") val corners: String = "",
    @ColumnInfo(defaultValue = "0") val cropRotation: Int = 0,
    @ColumnInfo(defaultValue = "0") val hasSignature: Boolean = false
)
