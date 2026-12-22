package app.sortbox.sms.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ThreadStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: ThreadStateEntity)

    @Query("SELECT * FROM thread_state")
    fun observeAll(): Flow<List<ThreadStateEntity>>

    @Query("SELECT * FROM thread_state WHERE thread_id = :threadId")
    suspend fun get(threadId: Long): ThreadStateEntity?
}

@Dao
interface SenderRuleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: SenderRuleEntity)

    @Query("SELECT * FROM sender_rules")
    suspend fun getAll(): List<SenderRuleEntity>

    @Query("SELECT * FROM sender_rules")
    fun observeAll(): Flow<List<SenderRuleEntity>>
}

@Dao
interface BlockDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun block(sender: BlockedSenderEntity)

    @Query("DELETE FROM blocked_senders WHERE sender_key = :senderKey")
    suspend fun unblock(senderKey: String)

    @Query("SELECT * FROM blocked_senders ORDER BY label")
    fun observeSenders(): Flow<List<BlockedSenderEntity>>

    @Query("SELECT * FROM blocked_senders")
    suspend fun senders(): List<BlockedSenderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addKeyword(keyword: BlockedKeywordEntity)

    @Query("DELETE FROM blocked_keywords WHERE keyword = :keyword")
    suspend fun removeKeyword(keyword: String)

    @Query("SELECT * FROM blocked_keywords ORDER BY keyword")
    fun observeKeywords(): Flow<List<BlockedKeywordEntity>>

    @Query("SELECT * FROM blocked_keywords")
    suspend fun keywords(): List<BlockedKeywordEntity>
}

@Dao
interface ArchiveDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun archive(thread: ArchivedThreadEntity)

    @Query("DELETE FROM archived_threads WHERE thread_id = :threadId")
    suspend fun unarchive(threadId: Long)

    @Query("SELECT * FROM archived_threads")
    fun observeAll(): Flow<List<ArchivedThreadEntity>>
}

@Dao
interface DraftDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(draft: DraftEntity)

    @Query("DELETE FROM drafts WHERE thread_id = :threadId")
    suspend fun clear(threadId: Long)

    @Query("SELECT * FROM drafts WHERE thread_id = :threadId")
    suspend fun get(threadId: Long): DraftEntity?

    @Query("SELECT * FROM drafts")
    fun observeAll(): Flow<List<DraftEntity>>
}

@Dao
interface InsightStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: InsightStateEntity)

    @Query("SELECT * FROM insight_state")
    suspend fun getAll(): List<InsightStateEntity>
}

@Dao
interface StarredDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun star(message: StarredMessageEntity)

    @Query("DELETE FROM starred_messages WHERE message_id = :messageId")
    suspend fun unstar(messageId: Long)

    @Query("DELETE FROM starred_messages WHERE thread_id = :threadId")
    suspend fun deleteThread(threadId: Long)

    @Query("SELECT * FROM starred_messages ORDER BY date DESC")
    fun observeAll(): Flow<List<StarredMessageEntity>>
}

@Dao
interface ScheduledDao {
    @Insert
    suspend fun insert(message: ScheduledMessageEntity): Long

    @Query("DELETE FROM scheduled_messages WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM scheduled_messages WHERE id = :id")
    suspend fun get(id: Long): ScheduledMessageEntity?

    @Query("SELECT * FROM scheduled_messages ORDER BY send_at")
    suspend fun getAll(): List<ScheduledMessageEntity>

    @Query("SELECT * FROM scheduled_messages WHERE thread_id = :threadId ORDER BY send_at")
    fun observeThread(threadId: Long): Flow<List<ScheduledMessageEntity>>

    @Query("SELECT * FROM scheduled_messages WHERE thread_id = :threadId")
    suspend fun getThread(threadId: Long): List<ScheduledMessageEntity>

    @Query("DELETE FROM scheduled_messages WHERE thread_id = :threadId")
    suspend fun deleteThread(threadId: Long)
}

@Dao
interface ThreadFlagsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(flags: ThreadFlagsEntity)

    @Query("SELECT * FROM thread_flags WHERE thread_id = :threadId")
    suspend fun get(threadId: Long): ThreadFlagsEntity?

    @Query("DELETE FROM thread_flags WHERE thread_id = :threadId")
    suspend fun delete(threadId: Long)

    @Query("SELECT * FROM thread_flags")
    fun observeAll(): Flow<List<ThreadFlagsEntity>>
}

@Dao
interface FolderDao {
    @Insert
    suspend fun insert(folder: FolderEntity): Long

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM folder_rules WHERE folder_id = :folderId")
    suspend fun deleteRulesOf(folderId: Long)

    @Transaction
    suspend fun deleteWithRules(folderId: Long) {
        deleteRulesOf(folderId)
        delete(folderId)
    }

    @Insert
    suspend fun insertRule(rule: FolderRuleEntity): Long

    @Query("DELETE FROM folder_rules WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("SELECT * FROM folders ORDER BY position, id")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folder_rules ORDER BY id")
    fun observeRules(): Flow<List<FolderRuleEntity>>
}
