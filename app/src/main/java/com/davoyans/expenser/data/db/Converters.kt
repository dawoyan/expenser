package com.davoyans.expenser.data.db

import androidx.room.TypeConverter
import java.time.Instant
import java.time.LocalDate

class Converters {
    @TypeConverter fun fromInstant(v: Instant?): Long? = v?.toEpochMilli()
    @TypeConverter fun toInstant(v: Long?): Instant? = v?.let { Instant.ofEpochMilli(it) }
    @TypeConverter fun fromLocalDate(v: LocalDate?): Long? = v?.toEpochDay()
    @TypeConverter fun toLocalDate(v: Long?): LocalDate? = v?.let { LocalDate.ofEpochDay(it) }
}
