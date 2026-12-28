package com.example.data

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

@IgnoreExtraProperties
data class VaultSettings(
    @DocumentId val id: String = "settings",
    val pinHash: String = "",
    val salt: String = "",
    val recoveryKeyHash: String = "",
    val autoLockMinutes: Int = 5,
    val calculatorEnabled: Boolean = true,
    @ServerTimestamp val updatedAt: Date? = null
)

@IgnoreExtraProperties
data class PhotoItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val albumId: String = "default",
    val storagePath: String = "",
    val size: Long = 0L,
    val mimeType: String = "image/jpeg",
    @ServerTimestamp val createdAt: Date? = null
)

@IgnoreExtraProperties
data class VideoItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val albumId: String = "default",
    val storagePath: String = "",
    val size: Long = 0L,
    val mimeType: String = "video/mp4",
    val duration: Long = 0L,
    @ServerTimestamp val createdAt: Date? = null
)

@IgnoreExtraProperties
data class Album(
    @DocumentId val id: String = "",
    val name: String = "",
    val coverPhotoId: String = "",
    @ServerTimestamp val createdAt: Date? = null
)
