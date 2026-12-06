package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val timeLabel: String,
    val category: String = "Schedule",
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "command_logs")
data class CommandLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userCommand: String,
    val assistantReply: String,
    val actionSummary: String,
    val succeeded: Boolean = true,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "app_shortcuts")
data class AppShortcutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val commandPrompt: String,
    val category: String = "Routine",
    val createdAt: Long = System.currentTimeMillis()
)
