package com.agon.app.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import com.agon.app.domain.Bundle
import com.agon.app.domain.Goal
import com.agon.app.domain.Milestone
import com.agon.app.domain.Period
import com.agon.app.domain.SyncRecord
import com.agon.app.domain.Task
import com.agon.app.domain.Workspace
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class Converters {
    @TypeConverter fun date(v: LocalDate?): String? = v?.toString()
    @TypeConverter fun toDate(v: String?): LocalDate? = v?.let(LocalDate::parse)
    @TypeConverter fun time(v: LocalTime?): String? = v?.toString()
    @TypeConverter fun toTime(v: String?): LocalTime? = v?.let(LocalTime::parse)
    @TypeConverter fun month(v: YearMonth?): String? = v?.toString()
    @TypeConverter fun toMonth(v: String?): YearMonth? = v?.let(YearMonth::parse)
}

@Dao
interface PlannerDao {
    @Query("SELECT * FROM workspaces ORDER BY archivedAt IS NOT NULL, createdAt, name") fun observeWorkspaces(): Flow<List<Workspace>>
    @Query("SELECT * FROM goals WHERE workspaceId = :ws ORDER BY createdAt, file") fun observeGoals(ws: String): Flow<List<Goal>>
    @Query("SELECT * FROM milestones WHERE workspaceId = :ws ORDER BY month, deadline, file") fun observeMilestones(ws: String): Flow<List<Milestone>>
    @Query("SELECT * FROM tasks WHERE workspaceId = :ws ORDER BY date, time, file") fun observeTasks(ws: String): Flow<List<Task>>
    @Query("SELECT * FROM periods WHERE workspaceId = :ws ORDER BY `key`") fun observePeriods(ws: String): Flow<List<Period>>

    @Query("SELECT * FROM workspaces ORDER BY archivedAt IS NOT NULL, createdAt, name") suspend fun workspaces(): List<Workspace>
    @Query("SELECT * FROM workspaces WHERE id = :id") suspend fun workspace(id: String): Workspace?
    @Query("SELECT * FROM goals WHERE workspaceId = :ws ORDER BY createdAt, file") suspend fun goals(ws: String): List<Goal>
    @Query("SELECT * FROM milestones WHERE workspaceId = :ws ORDER BY month, deadline, file") suspend fun milestones(ws: String): List<Milestone>
    @Query("SELECT * FROM tasks WHERE workspaceId = :ws ORDER BY date, time, file") suspend fun tasks(ws: String): List<Task>
    @Query("SELECT * FROM periods WHERE workspaceId = :ws ORDER BY `key`") suspend fun periods(ws: String): List<Period>
    @Query("SELECT * FROM goals WHERE id = :id") suspend fun goal(id: String): Goal?
    @Query("SELECT * FROM milestones WHERE id = :id") suspend fun milestone(id: String): Milestone?
    @Query("SELECT * FROM tasks WHERE id = :id") suspend fun task(id: String): Task?
    @Query("SELECT * FROM periods WHERE workspaceId = :ws AND `key` = :key") suspend fun period(ws: String, key: String): Period?

    @Upsert suspend fun put(v: Workspace)
    @Upsert suspend fun put(v: Goal)
    @Upsert suspend fun put(v: Milestone)
    @Upsert suspend fun put(v: Task)
    @Upsert suspend fun put(v: Period)
    @Upsert suspend fun putGoals(v: List<Goal>)
    @Upsert suspend fun putMilestones(v: List<Milestone>)
    @Upsert suspend fun putTasks(v: List<Task>)
    @Upsert suspend fun putPeriods(v: List<Period>)

    @Query("DELETE FROM goals WHERE id = :id") suspend fun deleteGoal(id: String)
    @Query("DELETE FROM milestones WHERE id = :id") suspend fun deleteMilestone(id: String)
    @Query("DELETE FROM tasks WHERE id = :id") suspend fun deleteTask(id: String)
    @Query("UPDATE milestones SET goalId = NULL WHERE goalId = :id") suspend fun unlinkMilestonesFromGoal(id: String)
    @Query("UPDATE tasks SET goalId = NULL WHERE goalId = :id") suspend fun unlinkTasksFromGoal(id: String)
    @Query("UPDATE tasks SET milestoneId = NULL WHERE milestoneId = :id") suspend fun unlinkTasksFromMilestone(id: String)

    @Query("DELETE FROM workspaces WHERE id = :ws") suspend fun deleteWorkspaceRow(ws: String)
    @Query("DELETE FROM goals WHERE workspaceId = :ws") suspend fun deleteGoals(ws: String)
    @Query("DELETE FROM milestones WHERE workspaceId = :ws") suspend fun deleteMilestones(ws: String)
    @Query("DELETE FROM tasks WHERE workspaceId = :ws") suspend fun deleteTasks(ws: String)
    @Query("DELETE FROM periods WHERE workspaceId = :ws") suspend fun deletePeriods(ws: String)

    @Query("SELECT * FROM sync_records WHERE store = :store") suspend fun records(store: String): List<SyncRecord>
    @Upsert suspend fun put(v: SyncRecord)
    @Query("DELETE FROM sync_records WHERE store = :store AND path = :path") suspend fun deleteRecord(store: String, path: String)
    @Query("DELETE FROM sync_records WHERE store = :store") suspend fun deleteRecords(store: String)

    @Transaction
    suspend fun bundle(id: String): Bundle? =
        workspace(id)?.let { Bundle(it, goals(id), milestones(id), tasks(id), periods(id)) }

    @Transaction
    suspend fun insertBundle(b: Bundle) {
        put(b.workspace); putGoals(b.goals); putMilestones(b.milestones); putTasks(b.tasks); putPeriods(b.periods)
    }

    @Transaction
    suspend fun deleteWorkspace(id: String) {
        deleteGoals(id); deleteMilestones(id); deleteTasks(id); deletePeriods(id); deleteWorkspaceRow(id)
    }
}

@Database(
    entities = [Workspace::class, Goal::class, Milestone::class, Task::class, Period::class, SyncRecord::class],
    version = 1,
)
@TypeConverters(Converters::class)
abstract class PlannerDb : RoomDatabase() {
    abstract fun dao(): PlannerDao
}
