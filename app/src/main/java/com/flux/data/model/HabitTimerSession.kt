package com.flux.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    foreignKeys = [ForeignKey(entity = HabitModel::class, parentColumns = ["id"],
        childColumns = ["habitId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("habitId")]
)
data class HabitTimerSession(
    val sessionId: String,
    val habitId: String,
    val instanceDate: Long,
    val targetMillis: Long,
    val accumulatedMillis: Long,
    val startedElapsedMillis: Long?,
    val bootCount: Int,
    val revision: Long = 0,
    @PrimaryKey val slot: Int = 0
) {
    fun elapsedAt(now: Long): Long =
        accumulatedMillis + (startedElapsedMillis?.let { (now - it).coerceAtLeast(0L) } ?: 0L)
}
