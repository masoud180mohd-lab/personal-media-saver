package com.mediasaver.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mediasaver.core.database.entity.PlaylistEntryEntity
import com.mediasaver.core.database.entity.PlaylistWithCountRow
import com.mediasaver.core.database.entity.UserPlaylistEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: UserPlaylistEntity)

    @Query("DELETE FROM user_playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Query(
        """
        SELECT p.id, p.name, p.createdAt, p.updatedAt, COUNT(e.downloadId) AS itemCount
        FROM user_playlists p
        LEFT JOIN playlist_entries e ON p.id = e.playlistId
        GROUP BY p.id
        ORDER BY p.updatedAt DESC, p.createdAt DESC
        """
    )
    fun observePlaylistsWithCount(): Flow<List<PlaylistWithCountRow>>

    @Query(
        """
        SELECT downloadId FROM playlist_entries
        WHERE playlistId = :playlistId
        ORDER BY position ASC, addedAt ASC
        """
    )
    fun observeDownloadIds(playlistId: String): Flow<List<String>>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_entries WHERE playlistId = :playlistId")
    suspend fun nextPosition(playlistId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addEntry(entry: PlaylistEntryEntity)

    @Query("DELETE FROM playlist_entries WHERE playlistId = :playlistId AND downloadId = :downloadId")
    suspend fun removeEntry(playlistId: String, downloadId: String)

    @Query("UPDATE user_playlists SET updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: String, updatedAt: Long = System.currentTimeMillis())
}
