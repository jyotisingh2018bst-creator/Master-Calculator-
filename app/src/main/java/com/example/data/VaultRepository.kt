package com.example.data

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

class VaultRepository(context: Context, private val userId: String) {
    private val dbId = context.getString(com.example.R.string.firestore_database_id)
    private val firestore = FirebaseFirestore.getInstance(dbId)
    private val userRef = firestore.collection("users").document(userId)

    suspend fun getVaultSettings(): VaultSettings? {
        val snapshot = userRef.collection("vault").document("settings").get().await()
        return snapshot.toObject(VaultSettings::class.java)
    }

    suspend fun saveVaultSettings(settings: VaultSettings): Result<Unit> {
        return try {
            userRef.collection("vault").document("settings").set(settings, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observePhotos(): Flow<List<PhotoItem>> = callbackFlow {
        val listener = userRef.collection("photos")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val photos = snapshot?.documents?.mapNotNull { it.toObject(PhotoItem::class.java) } ?: emptyList()
                trySend(photos)
            }
        awaitClose { listener.remove() }
    }

    suspend fun addPhoto(photo: PhotoItem): Result<String> {
        return try {
            val id = if (photo.id.isBlank()) UUID.randomUUID().toString() else photo.id
            val docRef = userRef.collection("photos").document(id)
            val finalPhoto = photo.copy(id = id)
            docRef.set(finalPhoto).await()
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deletePhoto(photoId: String): Result<Unit> {
        return try {
            userRef.collection("photos").document(photoId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeVideos(): Flow<List<VideoItem>> = callbackFlow {
        val listener = userRef.collection("videos")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val videos = snapshot?.documents?.mapNotNull { it.toObject(VideoItem::class.java) } ?: emptyList()
                trySend(videos)
            }
        awaitClose { listener.remove() }
    }

    suspend fun addVideo(video: VideoItem): Result<String> {
        return try {
            val id = if (video.id.isBlank()) UUID.randomUUID().toString() else video.id
            val docRef = userRef.collection("videos").document(id)
            val finalVideo = video.copy(id = id)
            docRef.set(finalVideo).await()
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteVideo(videoId: String): Result<Unit> {
        return try {
            userRef.collection("videos").document(videoId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeAlbums(): Flow<List<Album>> = callbackFlow {
        val listener = userRef.collection("albums")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val albums = snapshot?.documents?.mapNotNull { it.toObject(Album::class.java) } ?: emptyList()
                trySend(albums)
            }
        awaitClose { listener.remove() }
    }

    suspend fun saveAlbum(album: Album): Result<String> {
        return try {
            val id = if (album.id.isBlank()) UUID.randomUUID().toString() else album.id
            val docRef = userRef.collection("albums").document(id)
            val finalAlbum = album.copy(id = id)
            docRef.set(finalAlbum, SetOptions.merge()).await()
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteAlbum(albumId: String): Result<Unit> {
        return try {
            userRef.collection("albums").document(albumId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
