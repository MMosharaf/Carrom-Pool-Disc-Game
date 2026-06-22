package com.example.data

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

@Entity(tableName = "game_stats")
data class GameStats(
    @PrimaryKey val id: Int = 1,
    val playerName: String = "Jack",
    val playerAvatarIndex: Int = 0, // Avatar index (0 to 5)
    val strikerSkinIndex: Int = 0,  // Skin index (0 to 3)
    val coins: Int = 1000,          // User's virtual chip balance
    val totalMatches: Int = 0,
    val totalWins: Int = 0,
    val practiceHighScore: Int = 0,
    val easyWins: Int = 0,
    val mediumWins: Int = 0,
    val hardWins: Int = 0,
    val queensPocketed: Int = 0
)

@Dao
interface StatsDao {
    @Query("SELECT * FROM game_stats WHERE id = 1 LIMIT 1")
    fun getStats(): Flow<GameStats?>

    @Query("SELECT * FROM game_stats WHERE id = 1 LIMIT 1")
    suspend fun getStatsDirect(): GameStats?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(stats: GameStats)
}

@Database(entities = [GameStats::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun statsDao(): StatsDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "carrom_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

class StatsRepository(private val statsDao: StatsDao) {
    val statsFlow: Flow<GameStats?> = statsDao.getStats()

    suspend fun getStatsDirect(): GameStats {
        return statsDao.getStatsDirect() ?: GameStats()
    }

    suspend fun updateStats(stats: GameStats) {
        statsDao.insertOrUpdate(stats)
    }

    suspend fun addCoins(amount: Int) {
        val current = getStatsDirect()
        updateStats(current.copy(coins = (current.coins + amount).coerceAtLeast(0)))
    }

    suspend fun recordMatch(won: Boolean, difficulty: String?, coinsGained: Int, pocketedQueen: Boolean) {
        val current = getStatsDirect()
        val wins = if (won) current.totalWins + 1 else current.totalWins
        val easyW = if (won && difficulty == "Easy") current.easyWins + 1 else current.easyWins
        val medW = if (won && difficulty == "Medium") current.mediumWins + 1 else current.mediumWins
        val hardW = if (won && difficulty == "Hard") current.hardWins + 1 else current.hardWins
        val queens = if (pocketedQueen) current.queensPocketed + 1 else current.queensPocketed

        updateStats(current.copy(
            totalMatches = current.totalMatches + 1,
            totalWins = wins,
            easyWins = easyW,
            mediumWins = medW,
            hardWins = hardW,
            queensPocketed = queens,
            coins = (current.coins + coinsGained).coerceAtLeast(0)
        ))
    }

    suspend fun updatePracticeHighScore(score: Int) {
        val current = getStatsDirect()
        if (score > current.practiceHighScore) {
            updateStats(current.copy(practiceHighScore = score))
        }
    }
}
