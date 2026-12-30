package com.example.core.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "camera_profiles")
data class CameraProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val protocol: String,
    val host: String,
    val port: Int,
    val streamPath: String,
    val isDefault: Boolean = false,
    val lastConnectedAt: Long = 0L,
)

@Entity(tableName = "connection_logs")
data class ConnectionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val level: String, // "INFO", "WARN", "ERROR", "OK"
    val source: String,
    val message: String,
)

@Entity(tableName = "saved_snapshots")
data class SavedSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filePath: String,
    val title: String,
    val width: Int,
    val height: Int,
    val lutName: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "custom_luts")
data class CustomLutEntity(
    @PrimaryKey val id: String,
    val name: String,
    val filePath: String,
    val lutSize: Int,
    val importedAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface CameraProfileDao {
    @Query("SELECT * FROM camera_profiles ORDER BY lastConnectedAt DESC, id ASC")
    fun observeAll(): Flow<List<CameraProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: CameraProfileEntity): Long

    @Query("UPDATE camera_profiles SET lastConnectedAt = :timestamp WHERE id = :id")
    suspend fun markConnected(id: Long, timestamp: Long)

    @Query("DELETE FROM camera_profiles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM camera_profiles")
    suspend fun count(): Int
}

@Dao
interface ConnectionLogDao {
    @Query("SELECT * FROM connection_logs ORDER BY timestampMs DESC LIMIT 120")
    fun observeRecent(): Flow<List<ConnectionLogEntity>>

    @Insert
    suspend fun insert(log: ConnectionLogEntity)

    @Query("DELETE FROM connection_logs")
    suspend fun clearAll()
}

@Dao
interface SnapshotDao {
    @Query("SELECT * FROM saved_snapshots ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<SavedSnapshotEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snapshot: SavedSnapshotEntity): Long

    @Query("DELETE FROM saved_snapshots WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CustomLutDao {
    @Query("SELECT * FROM custom_luts ORDER BY importedAtMs DESC")
    fun observeAll(): Flow<List<CustomLutEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(lut: CustomLutEntity)

    @Query("DELETE FROM custom_luts WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [
        CameraProfileEntity::class,
        ConnectionLogEntity::class,
        SavedSnapshotEntity::class,
        CustomLutEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class CineLinkDatabase : RoomDatabase() {
    abstract fun cameraProfileDao(): CameraProfileDao
    abstract fun connectionLogDao(): ConnectionLogDao
    abstract fun snapshotDao(): SnapshotDao
    abstract fun customLutDao(): CustomLutDao

    companion object {
        @Volatile
        private var INSTANCE: CineLinkDatabase? = null

        fun getInstance(context: Context): CineLinkDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CineLinkDatabase::class.java,
                    "cinelink_monitor.db",
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { INSTANCE = it }
            }
        }
    }
}
