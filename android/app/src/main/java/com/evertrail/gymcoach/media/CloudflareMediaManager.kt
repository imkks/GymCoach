package com.evertrail.gymcoach.media

import android.content.Context
import com.evertrail.gymcoach.tracker.CloudflareMediaConfig
import com.evertrail.gymcoach.tracker.EquipmentKind
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.MuscleGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class CatalogSyncResult(
    val ok: Boolean,
    val exercises: List<ExerciseDef> = emptyList(),
    val error: String? = null
)

data class PrefetchSummary(
    val downloaded: Int,
    val cached: Int,
    val failed: Int,
    val total: Int
)

/**
 * Streams and caches exercise demo media (WebP/GIF/PNG/JPG) and remote `catalog.json`
 * directly from Cloudflare R2 (custom domain or r2.dev public bucket URL).
 */
object CloudflareMediaManager {
    private const val CACHE_DIR_NAME = "exercise_media"
    const val DEFAULT_PUBLIC_R2_URL = CloudflareMediaConfig.DEFAULT_BASE_URL

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun cacheDir(context: Context): File =
        File(context.cacheDir, CACHE_DIR_NAME).apply { if (!exists()) mkdirs() }

    fun resolveMediaUrl(def: ExerciseDef, config: CloudflareMediaConfig): String? {
        val raw = def.mediaPath?.trim().orEmpty()
        if (raw.startsWith("https://", true) || raw.startsWith("http://", true)) return raw
        val base = config.baseUrl.trim().trimEnd('/')
        if (base.isBlank()) return null
        val path = if (raw.isNotBlank()) raw.trimStart('/')
        else "${config.mediaPrefix.trim().trimEnd('/')}/${def.id}.webp"
        return "$base/$path"
    }

    fun resolveVideoUrl(def: ExerciseDef, config: CloudflareMediaConfig): String? {
        val raw = def.videoPath?.trim().orEmpty()
        if (raw.isBlank()) return null
        if (raw.startsWith("https://", true) || raw.startsWith("http://", true)) return raw
        val base = config.baseUrl.trim().trimEnd('/')
        if (base.isBlank()) return null
        return "$base/${raw.trimStart('/')}"
    }

    fun resolveCatalogUrl(config: CloudflareMediaConfig): String? {
        val base = config.baseUrl.trim().trimEnd('/')
        if (base.isBlank()) return null
        val path = config.catalogPath.trim().trimStart('/').ifBlank { "catalog.json" }
        return "$base/$path"
    }

    private fun cacheFileFor(context: Context, url: String): File {
        val ext = url.substringBefore('?').substringAfterLast('.', "webp").lowercase()
            .takeIf { it in setOf("webp", "gif", "png", "jpg", "jpeg", "mp4") } ?: "webp"
        val key = Integer.toHexString(url.hashCode())
        val safeTail = url.substringBefore('?').substringAfterLast('/')
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .takeLast(32)
        return File(cacheDir(context), "${key}_${safeTail.ifBlank { "media.$ext" }}")
    }

    fun getCachedFile(context: Context, def: ExerciseDef, config: CloudflareMediaConfig): File? {
        val url = resolveMediaUrl(def, config) ?: return null
        val f = cacheFileFor(context, url)
        return if (f.exists() && f.length() > 0L) f else null
    }

    private suspend fun fetchUrlToCache(context: Context, url: String, capMb: Int): File? =
        withContext(Dispatchers.IO) {
            val target = cacheFileFor(context, url)
            if (target.exists() && target.length() > 0L) {
                target.setLastModified(System.currentTimeMillis())
                return@withContext target
            }
            val tmp = File(target.parentFile, "${target.name}.tmp")
            try {
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val body = resp.body ?: return@withContext null
                    body.byteStream().use { input ->
                        tmp.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
                if (tmp.length() == 0L) {
                    tmp.delete()
                    return@withContext null
                }
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                enforceCacheCap(context, capMb)
                target
            } catch (_: Exception) {
                tmp.delete()
                null
            }
        }

    suspend fun fetchMediaFile(
        context: Context,
        def: ExerciseDef,
        config: CloudflareMediaConfig
    ): File? {
        val url = resolveMediaUrl(def, config) ?: return null
        return fetchUrlToCache(context, url, config.cacheCapMb)
    }

    suspend fun fetchVideoFile(
        context: Context,
        def: ExerciseDef,
        config: CloudflareMediaConfig
    ): File? {
        val url = resolveVideoUrl(def, config) ?: return null
        return fetchUrlToCache(context, url, config.cacheCapMb)
    }

    private fun enforceCacheCap(context: Context, capMb: Int) {
        val capBytes = capMb.coerceIn(25, 2000).toLong() * 1024L * 1024L
        val files = cacheDir(context).listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= capBytes) return
        val oldestFirst = files.sortedBy { it.lastModified() }
        for (f in oldestFirst) {
            if (total <= capBytes) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    fun cacheSizeBytes(context: Context): Long =
        cacheDir(context).listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun clearCache(context: Context): Int {
        var deleted = 0
        cacheDir(context).listFiles()?.forEach { if (it.isFile && it.delete()) deleted++ }
        return deleted
    }

    /**
     * Pure parser supporting both:
     * 1) GymCoach R2 catalog.json (`{"exercises":[...]}` or array with snake_case ExerciseDef)
     * 2) `yuhonas/free-exercise-db` JSON format (`primaryMuscles`, `secondaryMuscles`, `equipment`, `images[]`)
     */
    fun parseRemoteCatalogJson(rawJson: String): List<ExerciseDef> {
        val trimmed = rawJson.trim()
        val arr = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("exercises") ?: obj.optJSONArray("items") ?: JSONArray()
            }
            else -> return emptyList()
        }
        val out = mutableListOf<ExerciseDef>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val isGymCoachShape = obj.has("primary_muscle") || obj.has("default_inc_kg")
            val def = if (isGymCoachShape) {
                runCatching { ExerciseDef.fromJson(obj) }.getOrNull()
            } else {
                parseFreeExerciseDbEntry(obj)
            }
            if (def != null) out.add(def)
        }
        return out
    }

    private fun parseFreeExerciseDbEntry(obj: JSONObject): ExerciseDef? {
        val id = obj.optString("id", "").trim().ifBlank { return null }
        val name = obj.optString("name", "").trim().ifBlank { return null }
        val primArr = obj.optJSONArray("primaryMuscles") ?: JSONArray()
        val secArr = obj.optJSONArray("secondaryMuscles") ?: JSONArray()
        val rawPrimary = if (primArr.length() > 0) primArr.optString(0) else obj.optString("target", obj.optString("bodyPart", ""))
        val primary = mapMuscle(rawPrimary)
        val secondaries = (0 until secArr.length()).mapNotNull {
            val m = mapMuscle(secArr.optString(it))
            if (m != primary) m else null
        }.distinct()
        val eq = mapEquipment(obj.optString("equipment", ""))
        val mechanic = obj.optString("mechanic", "").lowercase()
        val insArr = obj.optJSONArray("instructions") ?: JSONArray()
        val instructions = (0 until insArr.length()).mapNotNull { insArr.optString(it).takeIf { s -> s.isNotBlank() } }
        val imgArr = obj.optJSONArray("images") ?: JSONArray()
        val firstImg = if (imgArr.length() > 0) imgArr.optString(0).takeIf { it.isNotBlank() } else null
        return ExerciseDef(
            id = id.lowercase().replace(Regex("[^a-z0-9_]"), "_"),
            name = name,
            primaryMuscle = primary,
            secondaryMuscles = secondaries,
            equipment = eq,
            isCompound = mechanic != "isolation",
            isBodyweight = eq == EquipmentKind.BODYWEIGHT,
            instructions = instructions,
            mediaPath = firstImg?.let { if (it.startsWith("http")) it else "media/${it.trimStart('/')}" }
        )
    }

    private fun mapMuscle(raw: String?): MuscleGroup = when (raw?.lowercase()?.trim()) {
        "chest", "pectorals" -> MuscleGroup.CHEST
        "lats" -> MuscleGroup.LATS
        "middle back", "upper back", "rhomboids" -> MuscleGroup.UPPER_BACK
        "traps", "trapezius" -> MuscleGroup.TRAPS
        "lower back", "erector spinae" -> MuscleGroup.LOWER_BACK
        "shoulders", "front delts", "anterior deltoid" -> MuscleGroup.FRONT_DELTS
        "side delts", "lateral deltoid" -> MuscleGroup.SIDE_DELTS
        "rear delts", "posterior deltoid" -> MuscleGroup.REAR_DELTS
        "biceps" -> MuscleGroup.BICEPS
        "triceps" -> MuscleGroup.TRICEPS
        "forearms", "brachioradialis" -> MuscleGroup.FOREARMS
        "abdominals", "abs", "core" -> MuscleGroup.ABS
        "quadriceps", "quads" -> MuscleGroup.QUADS
        "hamstrings" -> MuscleGroup.HAMSTRINGS
        "glutes" -> MuscleGroup.GLUTES
        "adductors" -> MuscleGroup.ADDUCTORS
        "calves" -> MuscleGroup.CALVES
        "abductors" -> MuscleGroup.GLUTES
        "tibialis" -> MuscleGroup.TIBIALIS
        else -> MuscleGroup.CHEST
    }

    private fun mapEquipment(raw: String?): EquipmentKind = when (raw?.lowercase()?.trim()) {
        "barbell" -> EquipmentKind.BARBELL
        "dumbbell" -> EquipmentKind.DUMBBELL
        "cable" -> EquipmentKind.CABLE
        "machine", "leverage machine" -> EquipmentKind.MACHINE
        "body only", "bodyweight", "none", "" -> EquipmentKind.BODYWEIGHT
        "kettlebells", "kettlebell" -> EquipmentKind.KETTLEBELL
        "e-z curl bar", "ez bar" -> EquipmentKind.EZ_BAR
        "bands", "band" -> EquipmentKind.BAND
        else -> EquipmentKind.MACHINE
    }

    suspend fun syncCatalog(context: Context, config: CloudflareMediaConfig): CatalogSyncResult =
        withContext(Dispatchers.IO) {
            val url = resolveCatalogUrl(config)
                ?: return@withContext CatalogSyncResult(false, error = "Set your Cloudflare R2 base URL first.")
            try {
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext CatalogSyncResult(false, error = "HTTP ${resp.code} from $url")
                    }
                    val body = resp.body?.string().orEmpty()
                    val parsed = parseRemoteCatalogJson(body)
                    if (parsed.isEmpty()) {
                        return@withContext CatalogSyncResult(false, error = "Catalog JSON parsed 0 exercises.")
                    }
                    CatalogSyncResult(true, exercises = parsed)
                }
            } catch (e: Exception) {
                CatalogSyncResult(false, error = "${e.javaClass.simpleName}: ${e.message ?: "Network error"}")
            }
        }

    suspend fun prefetchMediaPack(
        context: Context,
        catalog: List<ExerciseDef>,
        config: CloudflareMediaConfig,
        onProgress: (done: Int, total: Int) -> Unit
    ): PrefetchSummary = withContext(Dispatchers.IO) {
        val candidates = catalog.filter { resolveMediaUrl(it, config) != null }
        var downloaded = 0
        var cached = 0
        var failed = 0
        candidates.forEachIndexed { idx, def ->
            val already = getCachedFile(context, def, config) != null
            if (already) {
                cached++
            } else {
                val f = fetchMediaFile(context, def, config)
                if (f != null) downloaded++ else failed++
            }
            onProgress(idx + 1, candidates.size)
        }
        PrefetchSummary(downloaded, cached, failed, candidates.size)
    }
}
