package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LocalProfileEntity::class,
        LocalAppEntity::class,
        LocalVersionEntity::class,
        LocalReviewEntity::class,
        LocalWishlistEntity::class,
        LocalDownloadEntity::class,
        LocalNotificationEntity::class,
        LocalTokenEntity::class,
        LocalAccountEntity::class,
        LocalAiUsageEntity::class,
        LocalReportEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao

    companion object {
        @Volatile
        private var instance: VaultDatabase? = null

        fun getInstance(context: Context): VaultDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    VaultDatabase::class.java,
                    "mike_vault_local.db",
                ).build().also { instance = it }
            }
        }
    }
}
