package app.abrgram.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "nodes")
data class CachedNode(@PrimaryKey val id: String, val json: String)
@Entity(tableName = "transfers")
data class Transfer(@PrimaryKey val id: String, val uri: String, val parent: String?, val name: String,
    val stagedPath: String = "", val messageId: Long = 0, val checksum: String = "", val size: Long = 0,
    val mime: String = "application/octet-stream", val status: String = "queued", val progress: Int = 0, val session: Long = 0)
@Entity(tableName = "offline")
data class OfflineFile(@PrimaryKey val id: String, val path: String, val openedAt: Long = 0)
@Dao
interface CacheDao {
    @Query("SELECT * FROM nodes") fun observeNodes(): Flow<List<CachedNode>>
    @Query("DELETE FROM nodes") suspend fun deleteNodes()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertNodes(nodes: List<CachedNode>)
    @Transaction suspend fun replaceNodes(nodes: List<CachedNode>) { deleteNodes(); insertNodes(nodes) }
    @Query("SELECT * FROM transfers ORDER BY rowid") fun observeTransfers(): Flow<List<Transfer>>
    @Query("SELECT * FROM transfers WHERE id=:id") suspend fun transfer(id: String): Transfer?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveTransfer(transfer: Transfer)
    @Query("UPDATE transfers SET stagedPath=:path, messageId=:messageId, checksum=:checksum, size=:size, status=:status, progress=:progress WHERE id=:id AND session=:session AND status != 'cancelled'")
    suspend fun updateTransferRow(id: String, session: Long, path: String, messageId: Long, checksum: String, size: Long, status: String, progress: Int): Int
    suspend fun updateTransfer(row: Transfer): Int = updateTransferRow(row.id, row.session, row.stagedPath, row.messageId, row.checksum, row.size, row.status, row.progress)
    @Query("UPDATE transfers SET progress=:progress WHERE id=:id AND session=:session AND status='running'")
    suspend fun updateTransferProgress(id: String, session: Long, progress: Int): Int
    @Query("UPDATE transfers SET status='cancelled' WHERE id=:id AND session=:session AND status IN ('queued','waiting','running') AND progress < 100")
    suspend fun cancelTransfer(id: String, session: Long): Int
    @Query("UPDATE transfers SET status='cancelled' WHERE id=:id AND session=:session AND status IN ('queued','waiting','running')")
    suspend fun interruptTransfer(id: String, session: Long): Int
    @Query("UPDATE transfers SET status='queued' WHERE id=:id AND session=:session AND status IN ('failed','cancelled')")
    suspend fun retryTransfer(id: String, session: Long): Int
    @Query("DELETE FROM transfers") suspend fun deleteTransfers()
    @Query("SELECT * FROM offline") fun observeOffline(): Flow<List<OfflineFile>>
    @Query("SELECT * FROM offline WHERE id=:id") suspend fun offline(id: String): OfflineFile?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveOffline(file: OfflineFile)
    @Query("DELETE FROM offline") suspend fun deleteOffline()
}
@Database(entities = [CachedNode::class, Transfer::class, OfflineFile::class], version = 1, exportSchema = false)
abstract class AbrgramDatabase: RoomDatabase() {
    abstract fun cache(): CacheDao
    companion object { fun open(context: Context): AbrgramDatabase = Room.databaseBuilder(context, AbrgramDatabase::class.java, "abrgram.db").build() }
}
