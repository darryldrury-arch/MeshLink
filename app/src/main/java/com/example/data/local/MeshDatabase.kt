package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PeerEntity::class,
        MessageEntity::class,
        FileTransferEntity::class,
        RelayPacketEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class MeshDatabase : RoomDatabase() {
    abstract fun peerDao(): PeerDao
    abstract fun messageDao(): MessageDao
    abstract fun fileTransferDao(): FileTransferDao
    abstract fun relayPacketDao(): RelayPacketDao

    companion object {
        @Volatile
        private var instance: MeshDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE peers ADD COLUMN avatarB64 TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): MeshDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MeshDatabase::class.java,
                    "meshlink_encrypted.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
