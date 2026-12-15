package com.karanavi.app.domain.dedup

import com.karanavi.app.data.db.entity.SongEntity

object DuplicateDetector {
    fun assignDuplicateGroups(songs: List<SongEntity>): List<SongEntity> {
        val groupIds = DuplicateGroupAssigner.computeGroupIds(
            songs.map { DuplicateKeyItem(it.cleanSongName, it.partTitle) }
        )
        return songs.mapIndexed { index, song ->
            val gid = groupIds[index]
            if (gid != null) song.copy(duplicateGroupId = gid) else song
        }
    }
}
