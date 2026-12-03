/**
 * Metrolist Plus — "Agregar a playlist" con buscador, usadas recientemente, fijadas y carpetas.
 *
 * El original ya deja marcar varias playlists. Aquí solo se reordena la lista en secciones (como Plus 13) y se
 * filtra por nombre. Las recientes se guardan en "plusRecentAddToPlaylist", el mismo ajuste de Plus 13.
 */

package com.metrolist.shared.plus

import com.metrolist.shared.settings.Settings

object PlusPlaylistPicker {
    const val HEADER_PREFIX = "plusheader:"
    const val FOLDER_PREFIX = "plusfolder:"
    private const val MAX_RECENTS = 5

    enum class Kind { PLAYLIST, HEADER, FOLDER }

    data class Entry<T>(
        val key: String,
        val kind: Kind,
        val playlist: T? = null,
        val title: String = "",
        val folderId: String? = null,
        val count: Int = 0,
        val open: Boolean = false,
    )

    data class Labels(
        val recent: String,
        val pinned: String,
        val folders: String,
        val all: String,
    )

    fun recents(): List<String> =
        Settings.shared.plusRecentAddToPlaylist
            .split('\n')
            .filter(String::isNotBlank)

    fun rememberUsed(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val used = keys.toList()
        Settings.shared.plusRecentAddToPlaylist =
            (used + (recents() - used.toSet())).take(MAX_RECENTS).joinToString("\n")
    }

    /**
     * [playlists] ya viene en el orden elegido. [keyOf] da la llave de la playlist (id de YouTube o id local),
     * la misma que usan las carpetas de la Biblioteca.
     */
    fun <T> arrange(
        playlists: List<T>,
        query: String,
        keyOf: (T) -> String,
        titleOf: (T) -> String,
        organization: PlusLibraryOrganization,
        recentKeys: List<String>,
        openFolders: Set<String>,
        labels: Labels,
    ): List<Entry<T>> {
        fun row(
            prefix: String,
            playlist: T,
        ) = Entry(key = prefix + keyOf(playlist), kind = Kind.PLAYLIST, playlist = playlist)

        fun header(title: String) = Entry<T>(key = HEADER_PREFIX + title, kind = Kind.HEADER, title = title)

        val term = query.trim()
        if (term.isNotEmpty()) {
            return playlists.filter { titleOf(it).contains(term, ignoreCase = true) }.map { row("", it) }
        }
        val byKey = playlists.associateBy(keyOf)
        val recents = recentKeys.mapNotNull(byKey::get)
        val pinned = organization.pinnedKeys.mapNotNull(byKey::get)
        val folders =
            organization.folders
                .map { folder -> folder to folder.playlistKeys.mapNotNull(byKey::get) }
                .filter { (_, list) -> list.isNotEmpty() }
                .sortedBy { (folder, _) -> folder.name.lowercase() }
        val inFolders = organization.folders.flatMapTo(HashSet()) { it.playlistKeys }
        val rest = playlists.filter { keyOf(it) !in inFolders && !organization.isPinned(keyOf(it)) }
        if (recents.isEmpty() && pinned.isEmpty() && folders.isEmpty()) return playlists.map { row("", it) }

        return buildList {
            if (recents.isNotEmpty()) {
                add(header(labels.recent))
                recents.forEach { add(row("r:", it)) }
            }
            if (pinned.isNotEmpty()) {
                add(header(labels.pinned))
                pinned.forEach { add(row("p:", it)) }
            }
            if (folders.isNotEmpty()) {
                add(header(labels.folders))
                folders.forEach { (folder, list) ->
                    val open = folder.id in openFolders
                    add(
                        Entry(
                            key = FOLDER_PREFIX + folder.id,
                            kind = Kind.FOLDER,
                            title = folder.name,
                            folderId = folder.id,
                            count = list.size,
                            open = open,
                        ),
                    )
                    if (open) list.forEach { add(row("f:${folder.id}:", it)) }
                }
            }
            if (rest.isNotEmpty()) {
                add(header(labels.all))
                rest.forEach { add(row("", it)) }
            }
        }
    }
}
