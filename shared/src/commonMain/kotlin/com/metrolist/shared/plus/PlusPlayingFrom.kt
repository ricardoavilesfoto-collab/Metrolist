/**
 * Metrolist Plus — tocar "Reproduciendo desde…" en el reproductor abre la playlist, la lista automática o el álbum.
 *
 * La cola solo guarda su nombre, así que se busca: listas automáticas ("Me gusta", "Descargadas"…), luego playlists
 * de la Biblioteca por nombre y, si el nombre es el del álbum de la canción, ese álbum.
 */

package com.metrolist.shared.plus

import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.screens.LibraryAutoPlaylist

object PlusPlayingFrom {
    suspend fun resolve(
        database: MusicDatabase,
        title: String,
        autoPlaylists: List<LibraryAutoPlaylist>,
        currentSong: SongItem?,
    ): Screen? {
        val name = title.trim()
        if (name.isEmpty()) return null
        autoPlaylists.firstOrNull { it.title.equals(name, ignoreCase = true) }?.let { return Screen.AutoPlaylist(it.type) }
        database.dao().findPlaylistByName(name)?.let { return Screen.Playlist(it.browseId ?: it.id) }
        val album = currentSong?.album
        if (album?.id != null && album.name.equals(name, ignoreCase = true)) return Screen.Album(album.id)
        return null
    }
}
