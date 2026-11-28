package top.aryun.botclient.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [MessageEntity::class, ConversationEntity::class, ContactEntity::class, EventCursorEntity::class],
    version = 8,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
    abstract fun conversationDao(): ConversationDao
    abstract fun contactDao(): ContactDao
    abstract fun eventCursorDao(): EventCursorDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        /** v1 → v2：加引用凭证列。必须保留历史消息，所以写迁移而不是清库。 */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE message ADD COLUMN quoteRef TEXT")
            }
        }

        /** v2 → v3：加「已撤回」标记——撤回后保留本地内容，只打标。 */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE message ADD COLUMN recalled INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v3 → v4：新增 contact 表（会话删了，联系人要留着）。 */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `contact` (" +
                        "`key` TEXT NOT NULL, `kind` TEXT NOT NULL, `targetId` TEXT NOT NULL, " +
                        "`displayName` TEXT NOT NULL, `lastSeenAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`key`))",
                )
            }
        }

        /** v4 → v5：消息表加「发送者是机器人」标记。 */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE message ADD COLUMN authorIsBot INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v5 → v6：消息表加「被引用摘要」，用来画引用态气泡。 */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE message ADD COLUMN quotedPreview TEXT")
            }
        }

        /**
         * v7 → v8：消息表加「被引用消息的 ref_idx」。
         *
         * 只存预览文本没法点击定位——同一句话可能被引用多次，必须靠 idx 才能找到具体那条。
         */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE message ADD COLUMN quotedRefIdx TEXT")
            }
        }

        /** v6 → v7：消息表加结构化卡片列。 */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE message ADD COLUMN arkJson TEXT")
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "guanji.db",
            ).addMigrations(
                MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
                MIGRATION_7_8,
            ).build().also { instance = it }
        }
    }
}
