/**
 * Metrolist Plus — carpetas y playlists fijadas en la Biblioteca (estilo Spotify).
 *
 * Se guarda como JSON en el ajuste "plusLibraryOrganization", el mismo nombre y formato que usa Metrolist Plus 13,
 * así que al restaurar un respaldo de Plus 13 las carpetas llegan solas. Las playlists sincronizadas se identifican
 * por su id de YouTube, que no cambia entre apps ni al volver a iniciar sesión.
 */

package com.metrolist.shared.plus

import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.settings.Settings
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Serializable
data class PlusPlaylistFolder(
    val id: String,
    val name: String,
    val playlistKeys: List<String> = emptyList(),
)

@Serializable
data class PlusLibraryOrganization(
    /** El más reciente primero. Guarda llaves de playlists y de carpetas. */
    val pinnedKeys: List<String> = emptyList(),
    val folders: List<PlusPlaylistFolder> = emptyList(),
) {
    fun isPinned(key: String) = key in pinnedKeys

    fun folderOf(playlistKey: String) = folders.firstOrNull { playlistKey in it.playlistKeys }

    fun folder(id: String) = folders.firstOrNull { it.id == id }
}

object PlusLibrary {
    const val FOLDER_KEY_PREFIX = "folder:"

    /** Id de la tarjeta de carpeta dentro de la lista de la Biblioteca. */
    const val FOLDER_ITEM_PREFIX = "plusfolder:"

    private val lock = SynchronizedObject()
    private val json = Json { ignoreUnknownKeys = true }

    /** Lee del ajuste observable, así que la Biblioteca se redibuja sola al cambiar. */
    val organization: PlusLibraryOrganization
        get() = decode(Settings.shared.plusLibraryOrganization)

    private fun decode(raw: String): PlusLibraryOrganization =
        raw
            .takeIf(String::isNotBlank)
            ?.let { runCatching { json.decodeFromString(PlusLibraryOrganization.serializer(), it) }.getOrNull() }
            ?: PlusLibraryOrganization()

    fun update(transform: (PlusLibraryOrganization) -> PlusLibraryOrganization) {
        synchronized(lock) {
            val current = decode(Settings.shared.plusLibraryOrganization)
            val next = transform(current)
            if (next != current) {
                Settings.shared.plusLibraryOrganization = json.encodeToString(PlusLibraryOrganization.serializer(), next)
            }
        }
    }

    fun playlistKey(item: PlaylistItem): String = item.id.removePrefix("VL")

    fun folderKey(folderId: String) = FOLDER_KEY_PREFIX + folderId

    fun isFolderItem(item: YTItem) = item is PlaylistItem && item.id.startsWith(FOLDER_ITEM_PREFIX)

    fun folderIdOf(item: YTItem): String? = (item as? PlaylistItem)?.id?.takeIf { it.startsWith(FOLDER_ITEM_PREFIX) }?.removePrefix(FOLDER_ITEM_PREFIX)

    fun canOrganize(item: PlaylistItem) = !item.id.startsWith("auto:") && !item.id.startsWith(FOLDER_ITEM_PREFIX)

    fun setPinned(
        key: String,
        pinned: Boolean,
    ) = update { org -> org.copy(pinnedKeys = if (pinned) listOf(key) + (org.pinnedKeys - key) else org.pinnedKeys - key) }

    fun removeFromFolders(playlistKey: String) =
        update { org -> org.copy(folders = org.folders.map { it.copy(playlistKeys = it.playlistKeys - playlistKey) }) }

    fun moveToFolder(
        playlistKey: String,
        folderId: String,
    ) = update { it.moveToFolder(playlistKey, folderId) }

    @OptIn(ExperimentalUuidApi::class)
    fun createFolder(
        name: String,
        playlistKey: String? = null,
    ) = update { org ->
        val folder = PlusPlaylistFolder(id = Uuid.random().toString(), name = name.trim())
        val withFolder = org.copy(folders = org.folders + folder)
        if (playlistKey != null) withFolder.moveToFolder(playlistKey, folder.id) else withFolder
    }

    fun renameFolder(
        folderId: String,
        name: String,
    ) = update { org -> org.copy(folders = org.folders.map { if (it.id == folderId) it.copy(name = name.trim()) else it }) }

    /** Solo se va la carpeta: sus playlists regresan a la Biblioteca. */
    fun deleteFolder(folderId: String) =
        update { org ->
            org.copy(
                folders = org.folders.filterNot { it.id == folderId },
                pinnedKeys = org.pinnedKeys - folderKey(folderId),
            )
        }

    private fun PlusLibraryOrganization.moveToFolder(
        playlistKey: String,
        folderId: String,
    ): PlusLibraryOrganization =
        copy(
            folders =
                folders.map {
                    when {
                        it.id == folderId -> it.copy(playlistKeys = (it.playlistKeys - playlistKey) + playlistKey)
                        else -> it.copy(playlistKeys = it.playlistKeys - playlistKey)
                    }
                },
        )

    /**
     * Raíz de la Biblioteca: lo fijado (en orden de fijado), luego las carpetas por nombre y luego todo lo que no esté
     * fijado ni dentro de una carpeta, respetando el orden que eligió el usuario.
     * Dentro de una carpeta ([openFolderId]) solo se muestran sus playlists, fijadas primero.
     */
    fun arrange(
        items: List<YTItem>,
        organization: PlusLibraryOrganization,
        openFolderId: String?,
    ): List<YTItem> {
        if (organization.pinnedKeys.isEmpty() && organization.folders.isEmpty()) return items
        val playlists = items.filterIsInstance<PlaylistItem>().filter(::canOrganize)
        val byKey = playlists.associateBy(::playlistKey)

        if (openFolderId != null) {
            val keys = organization.folder(openFolderId)?.playlistKeys?.toSet() ?: return items
            val inside = playlists.filter { playlistKey(it) in keys }
            return inside.filter { organization.isPinned(playlistKey(it)) } + inside.filterNot { organization.isPinned(playlistKey(it)) }
        }

        val folderItems =
            organization.folders.associate { folder ->
                val children = folder.playlistKeys.mapNotNull(byKey::get)
                folderKey(folder.id) to
                    PlaylistItem(
                        id = FOLDER_ITEM_PREFIX + folder.id,
                        title = folder.name,
                        thumbnail = children.firstOrNull()?.thumbnail,
                        songCount = children.size.toString(),
                        artworkThumbnails = children.mapNotNull { it.thumbnail }.take(4),
                        isLocal = true,
                    )
            }
        val inFolders = organization.folders.flatMapTo(HashSet()) { it.playlistKeys }
        val pinned =
            organization.pinnedKeys.mapNotNull { key -> folderItems[key] ?: byKey[key]?.takeIf { key !in inFolders } }
        val pinnedSet = pinned.toSet()
        val folders = folderItems.values.filterNot { it in pinnedSet }.sortedBy { it.title.lowercase() }
        val rest =
            items.filter { item ->
                item !in pinnedSet &&
                    !(item is PlaylistItem && canOrganize(item) && playlistKey(item) in inFolders)
            }
        return pinned + folders + rest
    }
}
