package com.programmersbox.favoritesdatabase

import androidx.room3.ColumnInfo
import androidx.room3.ConstructedBy
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Database(
    entities = [WorkRunEntity::class],
    version = 1,
)
@ConstructedBy(WorkRunDatabaseConstructor::class)
abstract class WorkRunDatabase : RoomDatabase() {

    abstract fun workRunDao(): WorkRunDao

    companion object {
        fun getInstance(builder: DatabaseBuilder): WorkRunDatabase = builder
            .build<WorkRunDatabase>("work_runs.db")
            .build()
    }
}

@Entity(
    tableName = "work_runs",
    indices = [Index("worker_key"), Index("work_id")],
)
data class WorkRunEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "worker_key")
    val workerKey: String,
    @ColumnInfo(name = "work_id")
    val workId: String,
    @ColumnInfo(name = "started_at")
    val startedAt: Long,
    @ColumnInfo(name = "ended_at")
    val endedAt: Long? = null,
    @ColumnInfo(name = "result")
    val result: String? = null,
    @ColumnInfo(name = "message")
    val message: String? = null,
)

@Dao
interface WorkRunDao {

    @Query("SELECT * FROM work_runs ORDER BY started_at ASC")
    fun observeAll(): Flow<List<WorkRunEntity>>

    @Query("SELECT * FROM work_runs ORDER BY started_at ASC")
    suspend fun getAll(): List<WorkRunEntity>

    @Insert
    suspend fun insert(run: WorkRunEntity)

    @Query("SELECT COUNT(*) FROM work_runs WHERE work_id = :workId AND ended_at IS NULL")
    suspend fun openCount(workId: String): Int

    @Query(
        """
        DELETE FROM work_runs WHERE worker_key = :workerKey AND id NOT IN (
            SELECT id FROM work_runs WHERE worker_key = :workerKey ORDER BY started_at DESC, id DESC LIMIT :keep
        )
        """
    )
    suspend fun trim(workerKey: String, keep: Int)

    @Transaction
    suspend fun ensureOpen(workId: String, workerKey: String, startedAt: Long, keep: Int = 20) {
        if (openCount(workId) == 0) {
            insert(WorkRunEntity(workerKey = workerKey, workId = workId, startedAt = startedAt))
        }
        trim(workerKey, keep)
    }

    @Query("UPDATE work_runs SET result = 'Failed', message = :message WHERE work_id = :workId AND ended_at IS NULL")
    suspend fun setOpenFailed(workId: String, message: String)

    @Transaction
    suspend fun markFailed(workId: String, workerKey: String, message: String, at: Long) {
        ensureOpen(workId, workerKey, at)
        setOpenFailed(workId, message)
    }

    @Query(
        """
        UPDATE work_runs SET ended_at = :endedAt, result = COALESCE(result, :result), message = COALESCE(message, :message)
        WHERE work_id = :workId AND ended_at IS NULL
        """
    )
    suspend fun finish(workId: String, endedAt: Long, result: String, message: String?)

    @Query(
        """
        UPDATE work_runs SET ended_at = :endedAt, result = COALESCE(result, 'Stopped'), message = COALESCE(message, :message)
        WHERE ended_at IS NULL AND work_id NOT IN (:runningWorkIds)
        """
    )
    suspend fun closeOpenExcept(runningWorkIds: List<String>, endedAt: Long, message: String)

    @Query(
        """
        UPDATE work_runs SET ended_at = :endedAt, result = COALESCE(result, 'Stopped'), message = COALESCE(message, :message)
        WHERE ended_at IS NULL AND started_at < :cutoff
        """
    )
    suspend fun closeOpenStartedBefore(cutoff: Long, endedAt: Long, message: String)

    @Query(
        """
        UPDATE work_runs SET ended_at = :endedAt, result = COALESCE(result, 'Stopped'), message = COALESCE(message, :message)
        WHERE ended_at IS NULL AND worker_key IN (:workerKeys)
        """
    )
    suspend fun closeOpenForKeys(workerKeys: List<String>, endedAt: Long, message: String)

    @Query("DELETE FROM work_runs WHERE started_at < :cutoff")
    suspend fun deleteStartedBefore(cutoff: Long)
}
