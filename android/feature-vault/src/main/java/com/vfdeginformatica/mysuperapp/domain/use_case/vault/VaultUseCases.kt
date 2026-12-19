package com.vfdeginformatica.mysuperapp.domain.use_case.vault

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.VaultAuthResult
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import com.vfdeginformatica.mysuperapp.domain.model.VaultImportProgress
import com.vfdeginformatica.mysuperapp.domain.model.VaultImportSummary
import com.vfdeginformatica.mysuperapp.domain.model.VaultPreview
import com.vfdeginformatica.mysuperapp.domain.model.VaultPreviewKind
import com.vfdeginformatica.mysuperapp.domain.repository.VaultAuthenticator
import com.vfdeginformatica.mysuperapp.domain.repository.VaultDocuments
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

/** Cria (`create = true`) ou desbloqueia o cofre. `Success(false)` = o usuário cancelou a autenticação. */
class OpenVaultUseCase @Inject constructor(
    private val repository: VaultRepository,
    private val authenticator: VaultAuthenticator,
) {
    operator fun invoke(userId: String, activity: FragmentActivity?, create: Boolean): Flow<Resource<Boolean>> =
        vaultFlow {
            when (val result = authenticator.authenticate(activity)) {
                VaultAuthResult.Cancelled -> false
                is VaultAuthResult.Failed -> error(result.message)
                VaultAuthResult.Success -> {
                    if (create) repository.create(userId) else repository.unlock(userId)
                    true
                }
            }
        }
}

class WipeVaultUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String) = vaultFlow { repository.wipe(userId) }
}

data class VaultContents(val entries: List<VaultEntry>, val folders: List<VaultFolder>)

class GetVaultEntriesUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String) = vaultFlow { VaultContents(repository.list(userId), repository.folders(userId)) }
}

class GetVaultFoldersUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String) = vaultFlow { repository.folders(userId) }
}

class CreateVaultFolderUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, parentId: String?, name: String) =
        vaultFlow { repository.createFolder(userId, parentId, name) }
}

class RenameVaultFolderUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, id: String, name: String) = vaultFlow { repository.renameFolder(userId, id, name) }
}

class MoveVaultFolderUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, id: String, parentId: String?) =
        vaultFlow { repository.moveFolder(userId, id, parentId) }
}

class DeleteVaultFolderUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, id: String, deleteItems: Boolean) =
        vaultFlow { repository.deleteFolder(userId, id, deleteItems) }
}

class MoveVaultEntryUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, id: String, folderId: String?) =
        vaultFlow { repository.moveEntry(userId, id, folderId) }
}

sealed interface VaultImportState {
    data class Running(val progress: VaultImportProgress) : VaultImportState
    data class Finished(val summary: VaultImportSummary) : VaultImportState
}

/** Importa cada arquivo de forma independente: uma falha não interrompe os demais. */
class ImportVaultFilesUseCase @Inject constructor(
    private val repository: VaultRepository,
    private val documents: VaultDocuments,
) {
    operator fun invoke(userId: String, uris: List<String>, folderId: String? = null): Flow<VaultImportState> = channelFlow {
        var imported = 0
        val failed = mutableListOf<String>()
        var lastError: String? = null
        uris.forEachIndexed { index, uri ->
            var name = "Arquivo ${index + 1}"
            try {
                val info = documents.describe(uri)
                name = info.name
                send(VaultImportState.Running(VaultImportProgress(index + 1, uris.size, name, 0, info.size)))
                documents.openInput(uri).use { input ->
                    repository.importFile(userId, info, input, folderId) { bytes ->
                        trySend(VaultImportState.Running(VaultImportProgress(index + 1, uris.size, name, bytes, info.size)))
                    }
                }
                imported++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed += name
                lastError = e.message
            }
        }
        send(VaultImportState.Finished(VaultImportSummary(imported, failed, lastError)))
    }.conflate()
}

class ExportVaultEntryUseCase @Inject constructor(
    private val repository: VaultRepository,
    private val documents: VaultDocuments,
) {
    operator fun invoke(userId: String, id: String, targetUri: String) = vaultFlow {
        documents.openOutput(targetUri).use { repository.export(userId, id, it) }
    }
}

class GetVaultEntryUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, id: String) = vaultFlow { repository.get(userId, id) }
}

class LoadVaultPreviewUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, entry: VaultEntry): Flow<Resource<VaultPreview>> = vaultFlow {
        when (entry.previewKind) {
            VaultPreviewKind.NONE -> VaultPreview.Unavailable(null)
            VaultPreviewKind.VIDEO -> VaultPreview.Video
            VaultPreviewKind.IMAGE ->
                if (entry.size > MAX_IMAGE_BYTES) tooLarge()
                else VaultPreview.Image(repository.readBytes(userId, entry.id, MAX_IMAGE_BYTES))
            VaultPreviewKind.TEXT ->
                if (entry.size > MAX_TEXT_BYTES) tooLarge()
                else VaultPreview.Text(String(repository.readBytes(userId, entry.id, MAX_TEXT_BYTES), Charsets.UTF_8))
            VaultPreviewKind.PDF ->
                if (entry.size > MAX_PDF_BYTES) tooLarge()
                else VaultPreview.Pdf(repository.decryptToTemp(userId, entry.id).path)
        }
    }

    private fun tooLarge() = VaultPreview.Unavailable("Este arquivo é grande demais para abrir no app. Exporte para visualizar.")

    companion object {
        const val MAX_IMAGE_BYTES = 32L * 1024 * 1024
        const val MAX_TEXT_BYTES = 1024L * 1024
        const val MAX_PDF_BYTES = 200L * 1024 * 1024
    }
}

data class VaultNote(val entry: VaultEntry, val text: String)

class GetVaultNoteUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, id: String) = vaultFlow {
        val entry = repository.get(userId, id)
        VaultNote(entry, String(repository.readBytes(userId, id, NOTE_MAX_BYTES), Charsets.UTF_8))
    }

    private companion object {
        const val NOTE_MAX_BYTES = 4L * VaultEntry.MAX_NOTE_LENGTH
    }
}

class SaveVaultNoteUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, id: String?, title: String, text: String, folderId: String? = null) =
        vaultFlow { repository.saveNote(userId, id, title, text, folderId) }
}

class RenameVaultEntryUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, id: String, name: String) = vaultFlow { repository.rename(userId, id, name) }
}

class DeleteVaultEntryUseCase @Inject constructor(private val repository: VaultRepository) {
    operator fun invoke(userId: String, id: String) = vaultFlow { repository.delete(userId, id) }
}

internal fun <T> vaultFlow(block: suspend () -> T): Flow<Resource<T>> = flow {
    emit(Resource.Loading())
    try {
        emit(Resource.Success(block()))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emit(Resource.Error(e.message ?: "Não foi possível concluir a operação"))
    }
}
