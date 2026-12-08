package app.abrgram.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "nodes")
data class CachedNode(@PrimaryKey val id: String, val json: String)
@Entity(tableName = "transfers")
data class Transfer(@PrimaryKey val id: String, val uri: String, val parent: String?, val name: String,
    val stagedPath: String = "", val messageId: Long = 0, val checksum: String = "", val size: Long = 0,
    val mime: String = "application/octet-stream", val status: String = "queued", val progress: Int = 0, val session: Long = 0, @ColumnInfo(defaultValue = "0") val queueOrder: Long = 0)
@Entity(tableName = "offline")
data class OfflineFile(@PrimaryKey val id: String, val path: String, val openedAt: Long = 0)
@Entity(tableName = "offline_pins")
data class OfflinePin(@PrimaryKey val id: String, val folder: Boolean, val session: Long, val status: String = "queued", val done: Int = 0, val total: Int = 0)
@Entity(tableName = "provider_drafts")
data class ProviderDraft(@PrimaryKey val id: String, val parent: String?, val name: String, val mime: String, val path: String, val session: Long, val status: String = "draft")
@Dao
interface CacheDao {
    @Query("SELECT * FROM nodes") fun observeNodes(): Flow<List<CachedNode>>
    @Query("DELETE FROM nodes") suspend fun deleteNodes()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertNodes(nodes: List<CachedNode>)
    @Transaction suspend fun replaceNodes(nodes: List<CachedNode>) { deleteNodes(); insertNodes(nodes) }
    @Query("SELECT * FROM transfers ORDER BY queueOrder, rowid") fun observeTransfers(): Flow<List<Transfer>>
    @Query("SELECT * FROM transfers WHERE id=:id") suspend fun transfer(id: String): Transfer?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveTransfer(transfer: Transfer)
    @Query("UPDATE transfers SET stagedPath=:path, messageId=:messageId, checksum=:checksum, size=:size, status=:status, progress=:progress WHERE id=:id AND session=:session AND status NOT IN ('cancelled','paused')")
    suspend fun updateTransferRow(id: String, session: Long, path: String, messageId: Long, checksum: String, size: Long, status: String, progress: Int): Int
    suspend fun updateTransfer(row: Transfer): Int = updateTransferRow(row.id, row.session, row.stagedPath, row.messageId, row.checksum, row.size, row.status, row.progress)
    @Query("UPDATE transfers SET progress=:progress WHERE id=:id AND session=:session AND status='running'")
    suspend fun updateTransferProgress(id: String, session: Long, progress: Int): Int
    @Query("UPDATE transfers SET status='cancelled' WHERE id=:id AND session=:session AND status IN ('queued','scheduled','waiting','running','paused') AND progress < 100")
    suspend fun cancelTransfer(id: String, session: Long): Int
    @Query("UPDATE transfers SET status='waiting' WHERE id=:id AND session=:session AND status IN ('queued','scheduled','waiting','running')")
    suspend fun interruptTransfer(id: String, session: Long): Int
    @Query("UPDATE transfers SET status='queued' WHERE id=:id AND session=:session AND status IN ('failed','cancelled')")
    suspend fun retryTransfer(id: String, session: Long): Int
    @Query("UPDATE transfers SET status=:target WHERE session=:session AND id IN (:ids) AND progress < 100 AND (status IN ('queued','scheduled','waiting','running') OR (:includePaused AND status='paused'))")
    suspend fun batchStop(session: Long, target: String, includePaused: Boolean, ids: List<String>)
    @Query("SELECT * FROM nodes") suspend fun allNodes(): List<CachedNode>
    @Query("SELECT * FROM transfers ORDER BY queueOrder, rowid") suspend fun allTransfers(): List<Transfer>
    @Query("UPDATE transfers SET status='paused' WHERE id=:id AND session=:session AND status IN ('queued','scheduled','waiting','running') AND progress < 100") suspend fun pauseTransfer(id: String, session: Long): Int
    @Query("UPDATE transfers SET status='queued' WHERE id=:id AND session=:session AND status='paused'") suspend fun resumeTransfer(id: String, session: Long): Int
    @Query("UPDATE transfers SET status='scheduled' WHERE id=:id AND session=:session AND status='queued'") suspend fun reserveTransfer(id: String, session: Long): Int
    @Query("UPDATE transfers SET status='queued' WHERE id=:id AND session=:session AND status IN ('running','scheduled','waiting')") suspend fun recoverTransfer(id: String, session: Long): Int
    @Query("UPDATE transfers SET queueOrder=:position WHERE id=:id AND status='queued'") suspend fun setQueueOrder(id: String, position: Long)
    @Transaction suspend fun moveQueued(id: String, direction: Int) {
        val rows = allTransfers().filter { it.status == "queued" }
        val index = rows.indexOfFirst { it.id == id }; val next = index + direction
        if(index < 0 || next !in rows.indices) return
        val reordered = rows.toMutableList().apply { add(next, removeAt(index)) }
        reordered.forEachIndexed { order, row -> setQueueOrder(row.id, order.toLong()) }
    }
    @Query("SELECT * FROM offline") suspend fun allOffline(): List<OfflineFile>
    @Query("DELETE FROM offline WHERE id=:id") suspend fun removeOffline(id: String)
    @Query("SELECT * FROM offline_pins") suspend fun pins(): List<OfflinePin>
    @Query("SELECT * FROM offline_pins") fun observePins(): Flow<List<OfflinePin>>
    @Query("SELECT * FROM offline_pins WHERE id=:id") suspend fun pin(id: String): OfflinePin?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun savePin(pin: OfflinePin)
    @Query("UPDATE offline_pins SET status=:status, done=:done, total=:total WHERE id=:id AND session=:session") suspend fun pinProgress(id: String, session: Long, status: String, done: Int, total: Int)
    @Query("DELETE FROM offline_pins WHERE id=:id") suspend fun removePin(id: String)
    @Query("DELETE FROM offline_pins") suspend fun deletePins()
    @Query("SELECT * FROM provider_drafts") suspend fun drafts(): List<ProviderDraft>
    @Query("SELECT * FROM provider_drafts WHERE id=:id") suspend fun draft(id: String): ProviderDraft?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveDraft(draft: ProviderDraft)
    @Query("DELETE FROM provider_drafts WHERE id=:id") suspend fun removeDraft(id: String)
    @Query("DELETE FROM provider_drafts") suspend fun deleteDrafts()
    @Query("DELETE FROM transfers") suspend fun deleteTransfers()
    @Query("SELECT * FROM offline") fun observeOffline(): Flow<List<OfflineFile>>
    @Query("SELECT * FROM offline WHERE id=:id") suspend fun offline(id: String): OfflineFile?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveOffline(file: OfflineFile)
    @Query("DELETE FROM offline") suspend fun deleteOffline()
}
@Database(entities = [CachedNode::class, Transfer::class, OfflineFile::class, OfflinePin::class, ProviderDraft::class], version = 2, exportSchema = false)
abstract class AbrgramDatabase: RoomDatabase() {
    abstract fun cache(): CacheDao
    companion object {
        val MIGRATION_1_2 = object: Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transfers ADD COLUMN queueOrder INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE transfers SET queueOrder = rowid")
                db.execSQL("CREATE TABLE IF NOT EXISTS offline_pins (id TEXT NOT NULL, folder INTEGER NOT NULL, session INTEGER NOT NULL, status TEXT NOT NULL, done INTEGER NOT NULL, total INTEGER NOT NULL, PRIMARY KEY(id))")
                db.execSQL("CREATE TABLE IF NOT EXISTS provider_drafts (id TEXT NOT NULL, parent TEXT, name TEXT NOT NULL, mime TEXT NOT NULL, path TEXT NOT NULL, session INTEGER NOT NULL, status TEXT NOT NULL, PRIMARY KEY(id))")
                db.execSQL("INSERT OR IGNORE INTO offline_pins (id,folder,session,status,done,total) SELECT id,0,-1,'available',1,1 FROM offline")
            }
        }
        fun open(context: Context): AbrgramDatabase = Room.databaseBuilder(context, AbrgramDatabase::class.java, "abrgram.db").addMigrations(MIGRATION_1_2).build()
    }
}
