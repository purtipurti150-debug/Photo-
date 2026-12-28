package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY lastInspectedAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ProjectEntity?

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<ProjectEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(project: ProjectEntity): Long

    @Update
    suspend fun update(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface BuildJobDao {
    @Query("SELECT * FROM build_jobs ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BuildJobEntity>>

    @Query("SELECT * FROM build_jobs WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BuildJobEntity?

    @Query("SELECT * FROM build_jobs WHERE status IN ('QUEUED', 'PREPARING', 'EXTRACTING', 'VALIDATING', 'RUNNING', 'DISPATCHED_TO_TERMUX') ORDER BY createdAt DESC LIMIT 1")
    fun observeActiveJob(): Flow<BuildJobEntity?>

    @Query("SELECT * FROM build_jobs WHERE status IN ('QUEUED', 'PREPARING', 'EXTRACTING', 'VALIDATING', 'RUNNING', 'DISPATCHED_TO_TERMUX')")
    suspend fun getInProgressJobs(): List<BuildJobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(job: BuildJobEntity): Long

    @Update
    suspend fun update(job: BuildJobEntity)

    @Query("UPDATE build_jobs SET status = :status, progressPercent = :progress, currentStage = :stage, errorSummary = :error, finishedAt = :finishedAt WHERE id = :jobId")
    suspend fun updateStatus(
        jobId: Long,
        status: String,
        progress: Int,
        stage: String,
        error: String? = null,
        finishedAt: Long? = null
    )

    @Query("DELETE FROM build_jobs WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface BuildLogDao {
    @Query("SELECT * FROM build_logs WHERE buildJobId = :jobId ORDER BY id ASC")
    fun observeByJob(jobId: Long): Flow<List<BuildLogEntity>>

    @Query("SELECT * FROM build_logs ORDER BY id DESC LIMIT 400")
    fun observeRecent(): Flow<List<BuildLogEntity>>

    @Query("SELECT * FROM build_logs WHERE buildJobId = :jobId ORDER BY id ASC")
    suspend fun getByJob(jobId: Long): List<BuildLogEntity>

    @Insert
    suspend fun insert(log: BuildLogEntity): Long

    @Query("DELETE FROM build_logs WHERE buildJobId = :jobId")
    suspend fun deleteByJob(jobId: Long)

    @Query("DELETE FROM build_logs")
    suspend fun clearAll()
}
