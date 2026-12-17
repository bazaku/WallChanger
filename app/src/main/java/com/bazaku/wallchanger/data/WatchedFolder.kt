package com.bazaku.wallchanger.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.DayOfWeek

const val ALL_DAYS_MASK = 0b1111111

@Entity(tableName = "watched_folders")
data class WatchedFolder(
    @PrimaryKey val uri: String,
    val displayName: String,
    val enabled: Boolean = true,
    val activeDaysMask: Int = ALL_DAYS_MASK,
    val startMinuteOfDay: Int = 0,
    val endMinuteOfDay: Int = 1440,
    val weight: Int = 1,
    @ColumnInfo(defaultValue = "0") val isFavorite: Boolean = false,
)

private fun DayOfWeek.bit(): Int = 1 shl (value - 1)

fun WatchedFolder.isDayActive(day: DayOfWeek): Boolean = (activeDaysMask and day.bit()) != 0

fun WatchedFolder.isTimeActive(minuteOfDay: Int): Boolean =
    if (startMinuteOfDay <= endMinuteOfDay) {
        minuteOfDay in startMinuteOfDay..endMinuteOfDay
    } else {
        minuteOfDay >= startMinuteOfDay || minuteOfDay <= endMinuteOfDay
    }

fun daysMaskOf(days: Set<DayOfWeek>): Int = days.fold(0) { acc, d -> acc or d.bit() }

fun WatchedFolder.activeDays(): Set<DayOfWeek> =
    DayOfWeek.values().filter { isDayActive(it) }.toSet()

const val MIN_FOLDER_WEIGHT = 1
const val MAX_FOLDER_WEIGHT = 99

fun clampFolderWeight(weight: Int): Int = weight.coerceIn(MIN_FOLDER_WEIGHT, MAX_FOLDER_WEIGHT)
