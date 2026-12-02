package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.db.dao.CampaignDao
import com.example.data.db.dao.CharacterDao
import com.example.data.db.dao.ProviderDao
import com.example.data.db.dao.WorldDao
import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.CharacterEntity
import com.example.data.db.entities.ClockEntity
import com.example.data.db.entities.CombatStateEntity
import com.example.data.db.entities.EventEntity
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.db.entities.LlmCallLogEntity
import com.example.data.db.entities.PlayerNoteEntity
import com.example.data.db.entities.ProviderKeyEntity
import com.example.data.db.entities.RandomTableEntity
import com.example.data.db.entities.RelationEntity
import com.example.data.db.entities.RollLogEntity
import com.example.data.db.entities.RulesetPackEntity
import com.example.data.db.entities.SessionEntity
import com.example.data.db.entities.SummaryEntity
import com.example.data.db.entities.TurnEntity

@Database(
    entities = [
        CampaignEntity::class,
        SessionEntity::class,
        TurnEntity::class,
        EventEntity::class,
        SummaryEntity::class,
        GameEntityRecord::class,
        FactEntity::class,
        ClockEntity::class,
        RelationEntity::class,
        RandomTableEntity::class,
        PlayerNoteEntity::class,
        CharacterEntity::class,
        InventoryItemEntity::class,
        RollLogEntity::class,
        CombatStateEntity::class,
        RulesetPackEntity::class,
        ProviderKeyEntity::class,
        LlmCallLogEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class GrimorioDatabase : RoomDatabase() {
    abstract fun campaignDao(): CampaignDao
    abstract fun worldDao(): WorldDao
    abstract fun characterDao(): CharacterDao
    abstract fun providerDao(): ProviderDao

    companion object {
        const val DATABASE_NAME = "grimorio.db"

        fun create(context: Context): GrimorioDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                GrimorioDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(*GrimorioMigrations.ALL)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        Fts5SchemaInitializer.ensureFtsTablesAndTriggers(db)
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        Fts5SchemaInitializer.ensureFtsTablesAndTriggers(db)
                    }
                })
                .build()
        }
    }
}
