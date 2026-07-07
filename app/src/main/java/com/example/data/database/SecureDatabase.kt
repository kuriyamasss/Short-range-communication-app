package com.example.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.dao.SecureDao
import com.example.data.entity.MessageEntity
import com.example.data.entity.TransferEntity

@Database(entities = [MessageEntity::class, TransferEntity::class], version = 1, exportSchema = false)
abstract class SecureDatabase : RoomDatabase() {
    abstract fun secureDao(): SecureDao

    companion object {
        @Volatile
        private var INSTANCE: SecureDatabase? = null

        fun getDatabase(context: Context): SecureDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    SecureDatabase::class.java,
                    "secure_link_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
