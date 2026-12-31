package com.example.data

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.AiPatchDraft
import com.example.model.FillSpec
import com.example.model.FillType
import com.example.model.LayerNode
import com.example.model.LayerType
import com.example.model.ProjectAsset
import com.example.model.ProjectDocument
import com.example.model.ProjectJsonCodec
import com.example.model.ProjectSummary
import com.example.model.ShapeSpec
import com.example.model.ShapeType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

class ProjectRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()
    private var debouncedSaveJob: Job? = null

    private val projectsDir: File = File(context.filesDir, "projects").apply { mkdirs() }
    private val assetsDir: File = File(projectsDir, "assets").apply { mkdirs() }

    private val _projects = MutableStateFlow<List<ProjectSummary>>(emptyList())
    val projects: StateFlow<List<ProjectSummary>> = _projects.asStateFlow()

    private val _activeProject = MutableStateFlow<ProjectDocument?>(null)
    val activeProject: StateFlow<ProjectDocument?> = _activeProject.asStateFlow()

    private val _lockedProjectId = MutableStateFlow<String?>(null)
    val lockedProjectId: StateFlow<String?> = _lockedProjectId.asStateFlow()

    // Grouped Undo / Redo per project (up to 100 steps)
    private val undoStacks = mutableMapOf<String, ArrayDeque<ProjectDocument>>()
    private val redoStacks = mutableMapOf<String, ArrayDeque<ProjectDocument>>()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    init {
        refreshProjectListSync()
    }

    fun refreshProjectListSync() {
        val files = projectsDir.listFiles { file ->
            file.isFile && file.name.endsWith(".json") && !file.name.endsWith(".tmp")
        }.orEmpty()
        val summaries = files.mapNotNull { f ->
            runCatching {
                val doc = ProjectJsonCodec.decode(f.readText())
                ProjectJsonCodec.toSummary(doc)
            }.getOrNull()
        }.sortedWith(
            compareByDescending<ProjectSummary> { it.pinned }
                .thenByDescending { it.lastOpenedAtMs }
        )
        _projects.value = summaries
    }

    fun isProjectLocked(projectId: String?): Boolean =
        projectId != null && _lockedProjectId.value == projectId

    fun setProjectLock(projectId: String?) {
        _lockedProjectId.value = projectId
    }

    fun createStarterProject(): ProjectDocument {
        val existingCount = _projects.value.size
        val num = existingCount + 1
        val circleLayer = LayerNode(
            name = "Circle 1",
            type = LayerType.SHAPE,
            startTimeMs = 0L,
            endTimeMs = 5000L,
            x = 540f,
            y = 960f,
            width = 220f,
            height = 220f,
            fill = FillSpec(
                type = FillType.GRADIENT,
                solidColorArgb = 0xFFC56F8D
            ),
            shape = ShapeSpec(
                shapeType = ShapeType.CIRCLE,
                width = 220f,
                height = 220f
            )
        )
        val doc = ProjectDocument(
            name = "Project $num",
            width = 1080,
            height = 1920,
            fps = 30,
            durationMs = 5000L,
            backgroundColorArgb = 0xFF000000,
            layers = listOf(circleLayer)
        )
        saveAtomicSync(doc)
        openProjectSync(doc.id)
        return doc
    }

    fun createProject(
        name: String,
        width: Int,
        height: Int,
        fps: Int,
        backgroundColorArgb: Long,
        durationMs: Long = 5000L
    ): ProjectDocument {
        val cleanName = name.trim().ifBlank { "Project ${_projects.value.size + 1}" }
        val doc = ProjectDocument(
            name = cleanName,
            width = width.coerceIn(64, 4320),
            height = height.coerceIn(64, 4320),
            fps = fps.coerceIn(1, 120),
            durationMs = durationMs.coerceIn(500L, 7_200_000L),
            backgroundColorArgb = backgroundColorArgb
        )
        saveAtomicSync(doc)
        openProjectSync(doc.id)
        return doc
    }

    fun ensureActiveProjectForAgent(): ProjectDocument {
        _activeProject.value?.let { return it }
        val latest = _projects.value.firstOrNull()
        if (latest != null) {
            openProjectSync(latest.id)?.let { return it }
        }
        return createProject(
            name = "Project 1",
            width = 1080,
            height = 1920,
            fps = 30,
            backgroundColorArgb = 0xFF000000
        )
    }

    fun openProjectSync(projectId: String): ProjectDocument? {
        val file = projectFile(projectId)
        if (!file.exists()) return null
        val loaded = runCatching { ProjectJsonCodec.decode(file.readText()) }.getOrNull() ?: return null
        val updated = loaded.copy(lastOpenedAtMs = System.currentTimeMillis())
        saveAtomicSync(updated)
        _activeProject.value = updated
        updateUndoFlags(updated.id)
        return updated
    }

    fun getProjectCopy(projectId: String): ProjectDocument? {
        val active = _activeProject.value
        if (active?.id == projectId) return active
        val file = projectFile(projectId)
        if (!file.exists()) return null
        return runCatching { ProjectJsonCodec.decode(file.readText()) }.getOrNull()
    }

    /**
     * Manual gesture mutation:
     * - [recordUndo]: true when a discrete edit occurs or a drag gesture starts/commits
     * - [scheduleSave]: true for 220ms debounced atomic save, false during continuous touch-move
     */
    fun applyManualMutation(
        recordUndo: Boolean = true,
        scheduleSave: Boolean = true,
        transform: (ProjectDocument) -> ProjectDocument
    ): ProjectDocument? {
        val current = _activeProject.value ?: return null
        if (isProjectLocked(current.id)) return current

        val next = transform(current).copy(
            revision = current.revision + 1,
            lastOpenedAtMs = System.currentTimeMillis()
        )
        if (next == current) return current

        if (recordUndo) {
            pushUndoSnapshot(current)
        }
        _activeProject.value = next
        if (scheduleSave) {
            updateSummaryInMemory(next)
            scheduleDebouncedSave(next)
        }
        return next
    }

    fun recordUndoCheckpoint(snapshot: ProjectDocument) {
        if (isProjectLocked(snapshot.id)) return
        pushUndoSnapshot(snapshot)
    }

    fun scheduleDebouncedSave(project: ProjectDocument? = _activeProject.value) {
        val target = project ?: return
        debouncedSaveJob?.cancel()
        debouncedSaveJob = scope.launch {
            delay(220L)
            ioMutex.withLock {
                saveAtomicInternal(target)
            }
        }
    }

    fun flushActiveProjectNow() {
        debouncedSaveJob?.cancel()
        val current = _activeProject.value ?: return
        saveAtomicSync(current)
    }

    fun undo(): ProjectDocument? {
        val current = _activeProject.value ?: return null
        if (isProjectLocked(current.id)) return current
        val uStack = undoStacks[current.id] ?: return null
        if (uStack.isEmpty()) return null
        val previous = uStack.removeLast()
        val rStack = redoStacks.getOrPut(current.id) { ArrayDeque() }
        rStack.addLast(current)
        if (rStack.size > 100) rStack.removeFirst()

        val restored = previous.copy(lastOpenedAtMs = System.currentTimeMillis())
        _activeProject.value = restored
        updateUndoFlags(current.id)
        scheduleDebouncedSave(restored)
        return restored
    }

    fun redo(): ProjectDocument? {
        val current = _activeProject.value ?: return null
        if (isProjectLocked(current.id)) return current
        val rStack = redoStacks[current.id] ?: return null
        if (rStack.isEmpty()) return null
        val next = rStack.removeLast()
        val uStack = undoStacks.getOrPut(current.id) { ArrayDeque() }
        uStack.addLast(current)
        if (uStack.size > 100) uStack.removeFirst()

        val restored = next.copy(lastOpenedAtMs = System.currentTimeMillis())
        _activeProject.value = restored
        updateUndoFlags(current.id)
        scheduleDebouncedSave(restored)
        return restored
    }

    fun applyAiDraftAtomically(
        projectId: String,
        draft: AiPatchDraft,
        userPrompt: String
    ): DraftValidationResult {
        val current = getProjectCopy(projectId)
            ?: return DraftValidationResult.Invalid("Target project no longer exists.")
        val result = AiPatchValidator.validateAndApply(current, draft, userPrompt)
        if (result is DraftValidationResult.Valid) {
            val updated = result.updatedProject
            pushUndoSnapshot(current)
            if (_activeProject.value?.id == projectId) {
                _activeProject.value = updated
                updateUndoFlags(projectId)
            }
            updateSummaryInMemory(updated)
            // Persist atomically on IO without blocking live editor/canvas synchronization
            debouncedSaveJob?.cancel()
            scope.launch {
                ioMutex.withLock {
                    saveAtomicInternal(updated)
                }
            }
        }
        return result
    }

    fun revertToAiVersion(projectId: String, versionId: String): Boolean {
        if (isProjectLocked(projectId)) return false
        val current = getProjectCopy(projectId) ?: return false
        val entry = current.aiHistory.firstOrNull { it.id == versionId } ?: return false
        val restored = runCatching { ProjectJsonCodec.decode(entry.snapshotJson) }.getOrNull() ?: return false
        val withNewRevision = restored.copy(
            revision = current.revision + 1,
            lastOpenedAtMs = System.currentTimeMillis(),
            aiHistory = current.aiHistory
        )
        pushUndoSnapshot(current)
        saveAtomicSync(withNewRevision)
        if (_activeProject.value?.id == projectId) {
            _activeProject.value = withNewRevision
            updateUndoFlags(projectId)
        }
        return true
    }

    fun togglePinProject(projectId: String) {
        val doc = getProjectCopy(projectId) ?: return
        val updated = doc.copy(pinned = !doc.pinned)
        saveAtomicSync(updated)
        if (_activeProject.value?.id == projectId) {
            _activeProject.value = updated
        }
    }

    fun renameProject(projectId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val doc = getProjectCopy(projectId) ?: return
        val updated = doc.copy(name = clean)
        saveAtomicSync(updated)
        if (_activeProject.value?.id == projectId) {
            _activeProject.value = updated
        }
    }

    fun deleteProject(projectId: String) {
        debouncedSaveJob?.cancel()
        val file = projectFile(projectId)
        if (file.exists()) file.delete()
        undoStacks.remove(projectId)
        redoStacks.remove(projectId)
        if (_activeProject.value?.id == projectId) {
            _activeProject.value = null
        }
        refreshProjectListSync()
    }

    /** Creates a copy of a project without opening or disturbing the currently active project. */
    fun duplicateProject(projectId: String): ProjectDocument? {
        val source = getProjectCopy(projectId) ?: return null
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            name = "${source.name} copy",
            pinned = false,
            lastOpenedAtMs = System.currentTimeMillis()
        )
        saveAtomicSync(copy)
        return copy
    }

    fun exportProjectJson(projectId: String): String? {
        val doc = getProjectCopy(projectId) ?: return null
        return ProjectJsonCodec.encode(doc, pretty = true)
    }

    fun createShareableJsonFile(projectId: String): File? {
        val doc = getProjectCopy(projectId) ?: return null
        val exportsDir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeName = doc.name.replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "project" }
        val target = File(exportsDir, "${safeName}.json")
        target.writeText(ProjectJsonCodec.encode(doc, pretty = true))
        return target
    }

    fun importProjectJson(rawJson: String): Result<ProjectDocument> = runCatching {
        val decoded = ProjectJsonCodec.decode(rawJson)
        val newId = if (projectFile(decoded.id).exists()) UUID.randomUUID().toString() else decoded.id
        val imported = decoded.copy(
            id = newId,
            lastOpenedAtMs = System.currentTimeMillis()
        )
        saveAtomicSync(imported)
        openProjectSync(imported.id)
        imported
    }

    suspend fun importMediaAsset(uri: Uri): Result<ProjectAsset> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
            val displayName = queryDisplayName(uri) ?: "media_${System.currentTimeMillis()}"
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read selected file.")
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val sha256 = digest.joinToString("") { "%02x".format(it) }
            val ext = displayName.substringAfterLast('.', "").take(8).ifBlank {
                when {
                    mimeType.startsWith("image/") -> "png"
                    mimeType.startsWith("video/") -> "mp4"
                    mimeType.startsWith("audio/") -> "m4a"
                    else -> "bin"
                }
            }
            val relPath = "assets/${sha256.take(16)}.$ext"
            val outFile = File(projectsDir, relPath)
            outFile.parentFile?.mkdirs()
            if (!outFile.exists()) {
                val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                FileOutputStream(tmp).use { fos ->
                    fos.write(bytes)
                    fos.fd.sync()
                }
                tmp.renameTo(outFile)
            }

            var w = 0
            var h = 0
            var dur = 0L
            if (mimeType.startsWith("image/")) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(outFile.absolutePath, opts)
                w = opts.outWidth.coerceAtLeast(100)
                h = opts.outHeight.coerceAtLeast(100)
            } else if (mimeType.startsWith("video/") || mimeType.startsWith("audio/")) {
                val mmr = MediaMetadataRetriever()
                runCatching {
                    mmr.setDataSource(outFile.absolutePath)
                    dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L
                    w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 720
                    h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1280
                }
                runCatching { mmr.release() }
            }

            ProjectAsset(
                name = displayName,
                relativePath = relPath,
                sha256 = sha256,
                mimeType = mimeType,
                width = w,
                height = h,
                durationMs = dur
            )
        }
    }

    fun resolveAssetFile(asset: ProjectAsset): File {
        val candidate = File(projectsDir, asset.relativePath)
        return candidate
    }

    private fun queryDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment
    }

    private fun pushUndoSnapshot(snapshot: ProjectDocument) {
        val stack = undoStacks.getOrPut(snapshot.id) { ArrayDeque() }
        stack.addLast(snapshot)
        while (stack.size > 100) {
            stack.removeFirst()
        }
        redoStacks[snapshot.id]?.clear()
        updateUndoFlags(snapshot.id)
    }

    private fun updateUndoFlags(projectId: String) {
        _canUndo.value = undoStacks[projectId]?.isNotEmpty() == true
        _canRedo.value = redoStacks[projectId]?.isNotEmpty() == true
    }

    private fun updateSummaryInMemory(doc: ProjectDocument) {
        val summary = ProjectJsonCodec.toSummary(doc)
        val list = _projects.value.toMutableList()
        val idx = list.indexOfFirst { it.id == doc.id }
        if (idx >= 0) {
            list[idx] = summary
        } else {
            list.add(0, summary)
        }
        _projects.value = list.sortedWith(
            compareByDescending<ProjectSummary> { it.pinned }
                .thenByDescending { it.lastOpenedAtMs }
        )
    }

    private fun saveAtomicSync(doc: ProjectDocument) {
        saveAtomicInternal(doc)
        refreshProjectListSync()
    }

    private fun saveAtomicInternal(doc: ProjectDocument) {
        val target = projectFile(doc.id)
        val tmp = File(projectsDir, "${doc.id}.json.tmp")
        val json = ProjectJsonCodec.encode(doc, pretty = true)
        FileOutputStream(tmp).use { fos ->
            fos.write(json.toByteArray(Charsets.UTF_8))
            fos.flush()
            fos.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            target.writeText(json)
            tmp.delete()
        }
    }

    private fun projectFile(projectId: String): File = File(projectsDir, "$projectId.json")
}
