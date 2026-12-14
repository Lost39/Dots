package dev.example.dots.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ConversationEntity::class, MessageEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class DotsDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        fun create(context: Context): DotsDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                DotsDatabase::class.java,
                "dots.db",
            ).build()
    }
}
