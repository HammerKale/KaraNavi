package com.karanavi.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.karanavi.app.data.db.dao.CategoryDao
import com.karanavi.app.data.db.dao.FavoriteFolderDao
import com.karanavi.app.data.db.dao.PlayHistoryDao
import com.karanavi.app.data.db.dao.PlaylistDao
import com.karanavi.app.data.db.dao.SongDao
import com.karanavi.app.data.db.dao.VideoDao
import com.karanavi.app.data.db.entity.CategoryEntity
import com.karanavi.app.data.db.entity.FavoriteFolderEntity
import com.karanavi.app.data.db.entity.PlayHistoryEntity
import com.karanavi.app.data.db.entity.PlaylistEntity
import com.karanavi.app.data.db.entity.PlaylistSongJoin
import com.karanavi.app.data.db.entity.SongCategoryJoin
import com.karanavi.app.data.db.entity.SongEntity
import com.karanavi.app.data.db.entity.TagEntity
import com.karanavi.app.data.db.entity.VideoEntity

@Database(
    entities = [
        FavoriteFolderEntity::class,
        VideoEntity::class,
        SongEntity::class,
        CategoryEntity::class,
        SongCategoryJoin::class,
        TagEntity::class,
        PlayHistoryEntity::class,
        PlaylistEntity::class,
        PlaylistSongJoin::class
    ],
    version = 6,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun favoriteFolderDao(): FavoriteFolderDao
    abstract fun videoDao(): VideoDao
    abstract fun songDao(): SongDao
    abstract fun categoryDao(): CategoryDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playHistoryDao(): PlayHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE videos ADD COLUMN pendingRemovalReview INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. 创建收藏夹元信息表，并将存量视频按 mediaId 迁移为独立收藏夹条目
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `favorite_folders` (
                        `mediaId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `creatorName` TEXT NOT NULL,
                        `creatorMid` INTEGER NOT NULL,
                        `remoteMediaCount` INTEGER NOT NULL,
                        `lastSyncTime` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `favorite_folders` (`mediaId`, `title`, `creatorName`, `creatorMid`, `remoteMediaCount`, `lastSyncTime`, `createdAt`)
                    SELECT
                        `mediaId`,
                        '收藏夹 ml' || `mediaId`,
                        '',
                        0,
                        COUNT(*),
                        COALESCE(MAX(`lastSyncTime`), 0),
                        CAST(strftime('%s', 'now') AS INTEGER) * 1000
                    FROM `videos`
                    WHERE `mediaId` > 0
                    GROUP BY `mediaId`
                    """.trimIndent()
                )

                // 2. 重建 videos 表，改为 (mediaId, bvid) 复合主键，彻底隔离不同收藏夹中的重复视频
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `videos_new` (
                        `bvid` TEXT NOT NULL,
                        `aid` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `coverUrl` TEXT NOT NULL,
                        `upperName` TEXT NOT NULL,
                        `upperMid` INTEGER NOT NULL,
                        `totalDuration` INTEGER NOT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `tid` INTEGER NOT NULL,
                        `tname` TEXT NOT NULL,
                        `favTime` INTEGER NOT NULL,
                        `isInvalid` INTEGER NOT NULL,
                        `lastSyncTime` INTEGER NOT NULL,
                        `mediaId` INTEGER NOT NULL,
                        `pendingRemovalReview` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaId`, `bvid`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `videos_new` (
                        `bvid`, `aid`, `title`, `description`, `coverUrl`, `upperName`, `upperMid`,
                        `totalDuration`, `pageCount`, `tid`, `tname`, `favTime`, `isInvalid`,
                        `lastSyncTime`, `mediaId`, `pendingRemovalReview`
                    )
                    SELECT
                        `bvid`, `aid`, `title`, `description`, `coverUrl`, `upperName`, `upperMid`,
                        `totalDuration`, `pageCount`, `tid`, `tname`, `favTime`, `isInvalid`,
                        `lastSyncTime`, `mediaId`, `pendingRemovalReview`
                    FROM `videos`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `videos`")
                db.execSQL("ALTER TABLE `videos_new` RENAME TO `videos`")

                // 3. 重建 songs 表：补充 mediaId 并绑定 (mediaId, bvid) 外键，保留原 id 不破坏歌单与播放历史
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `songs_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `mediaId` INTEGER NOT NULL,
                        `bvid` TEXT NOT NULL,
                        `pageNum` INTEGER NOT NULL,
                        `cid` INTEGER NOT NULL,
                        `partTitle` TEXT NOT NULL,
                        `duration` INTEGER NOT NULL,
                        `cleanSongName` TEXT NOT NULL,
                        `cleanArtist` TEXT,
                        `language` TEXT,
                        `isManuallyEdited` INTEGER NOT NULL,
                        `duplicateGroupId` INTEGER,
                        `isStarred` INTEGER NOT NULL,
                        `hasVocalVariants` INTEGER NOT NULL,
                        `offVocalPageNum` INTEGER,
                        `onVocalPageNum` INTEGER,
                        FOREIGN KEY(`mediaId`, `bvid`) REFERENCES `videos`(`mediaId`, `bvid`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `songs_new` (
                        `id`, `mediaId`, `bvid`, `pageNum`, `cid`, `partTitle`, `duration`,
                        `cleanSongName`, `cleanArtist`, `language`, `isManuallyEdited`,
                        `duplicateGroupId`, `isStarred`, `hasVocalVariants`, `offVocalPageNum`, `onVocalPageNum`
                    )
                    SELECT
                        s.`id`, v.`mediaId`, s.`bvid`, s.`pageNum`, s.`cid`, s.`partTitle`, s.`duration`,
                        s.`cleanSongName`, s.`cleanArtist`, s.`language`, s.`isManuallyEdited`,
                        s.`duplicateGroupId`, s.`isStarred`, s.`hasVocalVariants`, s.`offVocalPageNum`, s.`onVocalPageNum`
                    FROM `songs` s
                    INNER JOIN `videos` v ON s.`bvid` = v.`bvid`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `songs`")
                db.execSQL("ALTER TABLE `songs_new` RENAME TO `songs`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_mediaId_bvid` ON `songs` (`mediaId`, `bvid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_mediaId` ON `songs` (`mediaId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_isStarred` ON `songs` (`isStarred`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_language` ON `songs` (`language`)")

                // 4. 重建 tags 表：补充 mediaId 并绑定 (mediaId, bvid) 外键
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tags_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `mediaId` INTEGER NOT NULL,
                        `bvid` TEXT NOT NULL,
                        `tagId` INTEGER NOT NULL,
                        `tagName` TEXT NOT NULL,
                        FOREIGN KEY(`mediaId`, `bvid`) REFERENCES `videos`(`mediaId`, `bvid`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `tags_new` (`id`, `mediaId`, `bvid`, `tagId`, `tagName`)
                    SELECT t.`id`, v.`mediaId`, t.`bvid`, t.`tagId`, t.`tagName`
                    FROM `tags` t
                    INNER JOIN `videos` v ON t.`bvid` = v.`bvid`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `tags`")
                db.execSQL("ALTER TABLE `tags_new` RENAME TO `tags`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tags_mediaId_bvid` ON `tags` (`mediaId`, `bvid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tags_tagName` ON `tags` (`tagName`)")

                // 5. 重建 categories 表：补充 mediaId 实现各收藏夹分类树独立
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `categories_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `mediaId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `parentId` INTEGER,
                        `iconEmoji` TEXT,
                        `sortOrder` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `categories_new` (`id`, `mediaId`, `name`, `type`, `parentId`, `iconEmoji`, `sortOrder`)
                    SELECT
                        c.`id`,
                        COALESCE(
                            (SELECT s.`mediaId` FROM `song_categories` sc INNER JOIN `songs` s ON sc.`songId` = s.`id` WHERE sc.`categoryId` = c.`id` LIMIT 1),
                            (SELECT `mediaId` FROM `videos` WHERE `mediaId` > 0 LIMIT 1),
                            0
                        ),
                        c.`name`, c.`type`, c.`parentId`, c.`iconEmoji`, c.`sortOrder`
                    FROM `categories` c
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `categories`")
                db.execSQL("ALTER TABLE `categories_new` RENAME TO `categories`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_mediaId` ON `categories` (`mediaId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_parentId` ON `categories` (`parentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_type` ON `categories` (`type`)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `songs` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `songs` ADD COLUMN `deletedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_isDeleted` ON `songs` (`isDeleted`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. songs 反范式缓存 minCategoryName 并按现有分类回填
                db.execSQL("ALTER TABLE `songs` ADD COLUMN `minCategoryName` TEXT")
                db.execSQL(
                    """
                    UPDATE `songs` SET `minCategoryName` = (
                        SELECT c.`name` FROM `categories` c
                        INNER JOIN `song_categories` sc ON c.`id` = sc.`categoryId`
                        WHERE sc.`songId` = `songs`.`id` AND c.`type` = 'ip'
                        ORDER BY c.`parentId` DESC, c.`id` DESC LIMIT 1
                    )
                    """.trimIndent()
                )

                // 2. 重建复合索引并清理冗余单列索引
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_videos_mediaId_isInvalid_favTime` ON `videos` (`mediaId`, `isInvalid`, `favTime`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_videos_mediaId_pendingRemovalReview` ON `videos` (`mediaId`, `pendingRemovalReview`)")

                db.execSQL("DROP INDEX IF EXISTS `index_songs_mediaId_bvid`")
                db.execSQL("DROP INDEX IF EXISTS `index_songs_mediaId`")
                db.execSQL("DROP INDEX IF EXISTS `index_songs_language`")
                db.execSQL("DROP INDEX IF EXISTS `index_songs_isDeleted`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_mediaId_bvid_pageNum` ON `songs` (`mediaId`, `bvid`, `pageNum`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_mediaId_isDeleted` ON `songs` (`mediaId`, `isDeleted`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_mediaId_isDeleted_language` ON `songs` (`mediaId`, `isDeleted`, `language`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_mediaId_isDeleted_duplicateGroupId` ON `songs` (`mediaId`, `isDeleted`, `duplicateGroupId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_isStarred` ON `songs` (`isStarred`)")

                db.execSQL("DROP INDEX IF EXISTS `index_categories_mediaId`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_mediaId_parentId_name` ON `categories` (`mediaId`, `parentId`, `name`)")

                db.execSQL("DROP INDEX IF EXISTS `index_song_categories_songId`")

                db.execSQL("DROP INDEX IF EXISTS `index_playlist_songs_playlistId`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_songs_playlistId_sortOrder_addedAt` ON `playlist_songs` (`playlistId`, `sortOrder`, `addedAt`)")

                // 3. play_history 去重并建立 songId 唯一索引，避免历史列表全表 GROUP BY
                db.execSQL(
                    """
                    DELETE FROM `play_history`
                    WHERE `id` NOT IN (
                        SELECT MAX(h.`id`)
                        FROM `play_history` h
                        INNER JOIN (
                            SELECT `songId`, MAX(`playedAt`) AS maxPlayedAt
                            FROM `play_history`
                            GROUP BY `songId`
                        ) latest ON h.`songId` = latest.`songId` AND h.`playedAt` = latest.`maxPlayedAt`
                        GROUP BY h.`songId`
                    )
                    """.trimIndent()
                )
                db.execSQL("DROP INDEX IF EXISTS `index_play_history_songId`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_play_history_songId` ON `play_history` (`songId`)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "karanavi.db"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
