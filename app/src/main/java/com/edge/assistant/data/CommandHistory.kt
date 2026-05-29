package com.edge.assistant.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "command_history")
data class CommandEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val spokenPrompt: String,
    val inferredTool: String,
    val toolArguments: String,
    val executionResult: String,
    val wasSuccessful: Boolean
)

@Dao
interface CommandDao {

    @Query("SELECT * FROM command_history ORDER BY timestamp DESC")
    suspend fun getAllHistory(): List<CommandEntry>

    @Insert
    suspend fun insertCommand(entry: CommandEntry): Long

    @Query("DELETE FROM command_history")
    suspend fun clearAllHistory()
}
