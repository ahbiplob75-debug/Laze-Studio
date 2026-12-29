package com.example.data

import com.example.core.AssetType
import com.example.core.DailyQuota
import com.example.core.OperationType
import com.example.core.ReusableAsset
import com.example.core.ScenePlan
import com.example.core.StoryProject
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class StudioRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before accessing studio projects.")

    fun todayDateKeyUtc(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun safeId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    fun observeProjects(userId: String): Flow<List<StoryProject>> = flow {
        val path = "users/$userId/projects"
        emitAll(
            db.collection("users").document(userId).collection("projects")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        StoryProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeScenes(userId: String, projectId: String): Flow<List<ScenePlan>> = flow {
        val path = "users/$userId/projects/$projectId/scenes"
        emitAll(
            db.collection("users").document(userId)
                .collection("projects").document(projectId)
                .collection("scenes")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ScenePlan::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.sceneNumber }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAssets(userId: String): Flow<List<ReusableAsset>> = flow {
        val path = "users/$userId/assets"
        emitAll(
            db.collection("users").document(userId).collection("assets")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ReusableAsset::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTodayQuota(userId: String): Flow<DailyQuota?> = flow {
        val dateKey = todayDateKeyUtc()
        val path = "users/$userId/quotas/$dateKey"
        emitAll(
            db.collection("users").document(userId).collection("quotas").document(dateKey)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            DailyQuota::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createProjectWithScenes(
        project: StoryProject,
        scenes: List<ScenePlan>,
        assets: List<ReusableAsset>
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val projectId = safeId("proj")
        val projPath = "users/$uid/projects/$projectId"
        return try {
            val projRef = db.collection("users").document(uid).collection("projects").document(projectId)
            val totalDuration = scenes.sumOf { it.durationSec }.coerceIn(0L, 1800L)
            val projPayload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "title" to project.title.trim().ifBlank { "Untitled Story" }.take(160),
                "script" to project.script.trim().take(40000),
                "language" to project.language.take(24),
                "targetDurationMinutes" to project.targetDurationMinutes.coerceIn(1L, 20L),
                "aspectRatio" to project.aspectRatio,
                "status" to project.status,
                "visualMood" to project.visualMood.take(400).ifBlank { null },
                "musicMood" to project.musicMood.take(200).ifBlank { null },
                "voiceProfile" to project.voiceProfile.take(120).ifBlank { null },
                "sceneCount" to scenes.size.toLong().coerceIn(0L, 200L),
                "characterCount" to assets.count { it.assetType == AssetType.CHARACTER.wireValue }.toLong().coerceIn(0L, 50L),
                "environmentCount" to assets.count { it.assetType == AssetType.ENVIRONMENT.wireValue }.toLong().coerceIn(0L, 50L),
                "totalDurationSec" to totalDuration,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val batch = db.batch()
            batch.set(projRef, projPayload)

            scenes.take(200).forEachIndexed { idx, scene ->
                val sceneId = "scene_${String.format(Locale.US, "%03d", idx + 1)}"
                val sceneRef = projRef.collection("scenes").document(sceneId)
                val scenePayload = mutableMapOf<String, Any?>(
                    "sceneNumber" to (idx + 1).toLong(),
                    "title" to scene.title.trim().ifBlank { "Scene ${idx + 1}" }.take(160),
                    "description" to scene.description.take(1500),
                    "location" to scene.location.take(200),
                    "characterNames" to scene.characterNames.take(10),
                    "actions" to scene.actions.take(800),
                    "expression" to scene.expression.take(200),
                    "cameraAngle" to scene.cameraAngle.take(120),
                    "cameraMovement" to scene.cameraMovement.take(120),
                    "lighting" to scene.lighting.take(200),
                    "durationSec" to scene.durationSec.coerceIn(2L, 120L),
                    "narration" to scene.narration.take(2500),
                    "dialogue" to scene.dialogue.take(1500).ifBlank { null },
                    "asmrSounds" to scene.asmrSounds.take(10),
                    "transitionType" to scene.transitionType.ifBlank { "Crossfade" }.take(80),
                    "imagePrompt" to scene.imagePrompt.take(2000),
                    "visualStatus" to scene.visualStatus,
                    "localImagePath" to scene.localImagePath.take(500).ifBlank { null },
                    "localAudioPath" to scene.localAudioPath.take(500).ifBlank { null },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(sceneRef, scenePayload)
            }

            assets.take(40).forEach { asset ->
                val assetId = safeId("asset")
                val assetRef = db.collection("users").document(uid).collection("assets").document(assetId)
                val assetPayload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "assetType" to asset.assetType,
                    "name" to asset.name.trim().ifBlank { "Studio Asset" }.take(120),
                    "category" to asset.category.ifBlank { "General" }.take(80),
                    "summary" to asset.summary.take(600),
                    "details" to asset.details.take(2000),
                    "voiceProfile" to asset.voiceProfile.take(120).ifBlank { null },
                    "sourceLabel" to asset.sourceLabel.ifBlank { "Original Studio AI" }.take(120),
                    "licenseInfo" to asset.licenseInfo.ifBlank { "Original user project asset" }.take(200),
                    "localImagePath" to asset.localImagePath.take(500).ifBlank { null },
                    "reusableFlag" to asset.reusableFlag,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(assetRef, assetPayload)
            }

            batch.commit().await()
            Result.success(projectId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, projPath)
            Result.failure(e)
        }
    }

    suspend fun recordDailyQuotaUsage(projectId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val dateKey = todayDateKeyUtc()
        val path = "users/$uid/quotas/$dateKey"
        return try {
            val docRef = db.collection("users").document(uid).collection("quotas").document(dateKey)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "dateKey" to dateKey,
                    "generationsUsed" to 1L,
                    "dailyLimit" to 1L,
                    "timezone" to "UTC",
                    "lastProjectId" to projectId.take(128),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val currentUsed = snapshot.getLong("generationsUsed") ?: 0L
                if (currentUsed < 1L) {
                    docRef.update(
                        mapOf(
                            "generationsUsed" to 1L,
                            "lastProjectId" to projectId.take(128),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSceneFields(
        projectId: String,
        sceneId: String,
        updates: Map<String, Any?>
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/projects/$projectId/scenes/$sceneId"
        return try {
            require(projectId.isNotBlank() && sceneId.isNotBlank())
            val payload = updates.filterValues { it != null }.toMutableMap()
            payload["updatedAt"] = FieldValue.serverTimestamp()
            db.document(path).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProjectFields(
        projectId: String,
        updates: Map<String, Any?>
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/projects/$projectId"
        return try {
            require(projectId.isNotBlank())
            val payload = updates.filterValues { it != null }.toMutableMap()
            payload["updatedAt"] = FieldValue.serverTimestamp()
            db.document(path).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/projects/$projectId"
        return try {
            val projRef = db.document(path)
            val scenes = projRef.collection("scenes").get().await()
            val batch = db.batch()
            scenes.documents.forEach { batch.delete(it.reference) }
            batch.delete(projRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addAsset(asset: ReusableAsset): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val assetId = safeId("asset")
        val path = "users/$uid/assets/$assetId"
        return try {
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "assetType" to asset.assetType,
                "name" to asset.name.trim().ifBlank { "Studio Asset" }.take(120),
                "category" to asset.category.ifBlank { "General" }.take(80),
                "summary" to asset.summary.take(600),
                "details" to asset.details.take(2000),
                "voiceProfile" to asset.voiceProfile.take(120).ifBlank { null },
                "sourceLabel" to asset.sourceLabel.ifBlank { "Original Studio AI" }.take(120),
                "licenseInfo" to asset.licenseInfo.ifBlank { "Original user project asset" }.take(200),
                "localImagePath" to asset.localImagePath.take(500).ifBlank { null },
                "reusableFlag" to asset.reusableFlag,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.document(path).set(payload).await()
            Result.success(assetId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAssetFields(assetId: String, updates: Map<String, Any?>): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/assets/$assetId"
        return try {
            val payload = updates.filterValues { it != null }.toMutableMap()
            payload["updatedAt"] = FieldValue.serverTimestamp()
            db.document(path).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAsset(assetId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/assets/$assetId"
        return try {
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
