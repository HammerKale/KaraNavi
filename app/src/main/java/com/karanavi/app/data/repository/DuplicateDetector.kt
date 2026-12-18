package com.karanavi.app.data.repository

import com.karanavi.app.data.db.entity.SongEntity
import com.karanavi.app.domain.dedup.DuplicateGroupAssigner
import com.karanavi.app.domain.dedup.DuplicateKeyItem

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
