package com.tamerslab.vpet

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tamerslab.data.database.AppDatabase
import com.tamerslab.domain.device_data.DigimonIndividual
import com.tamerslab.domain.vpet.VpetProfile
import com.tamerslab.transfer.vpet.data.VpetProfileSchema
import com.tamerslab.transfer.vpet.data.toDomain
import com.tamerslab.transfer.vpet.data.toEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real-Room regression for the V-Pet provenance sidecar (`vpet_profile`, schema 61).
 *
 * Uses an in-memory [AppDatabase] for the DAO/cascade behavior and a raw
 * `FrameworkSQLiteOpenHelper` database to exercise [VpetProfileSchema.migrate] directly. The
 * `room-testing`/`MigrationTestHelper` artifact is not available offline, so the complete
 * 60→61 upgrade of an existing on-device database is only covered by a real build/deploy
 * migration; these tests pin the new table's shape, its cascade and the reads the import
 * transaction relies on.
 */
@RunWith(AndroidJUnit4::class)
class VpetProfilePersistenceTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun profileIsStoredAndReadBackByIndividualId() = runBlocking {
        db.digimonIndividualDao().insert(DigimonIndividual(individualId = INDIVIDUAL_ID, createdAt = 1_000L))
        val profile = sampleProfile(INDIVIDUAL_ID)

        db.vpetProfileDao().upsert(profile.toEntity())

        assertEquals(profile, db.vpetProfileDao().find(INDIVIDUAL_ID)?.toDomain())
        assertNull(db.vpetProfileDao().find("another-individual"))
    }

    @Test
    fun deletingTheIndividualCascadesToItsProfile() = runBlocking {
        val individualId = "vpet-cascade-individual"
        db.digimonIndividualDao().insert(DigimonIndividual(individualId = individualId, createdAt = 2_000L))
        db.vpetProfileDao().upsert(sampleProfile(individualId).toEntity())

        db.openHelper.writableDatabase.execSQL(
            "DELETE FROM DigimonIndividual WHERE individualId = ?",
            arrayOf(individualId),
        )

        assertNull(db.vpetProfileDao().find(individualId))
    }

    @Test
    fun migrationSchemaCreatesTheRoomTableShape() {
        val databaseName = "vpet-profile-schema-test.db"
        context.deleteDatabase(databaseName)
        val helper = openRawDatabase(databaseName)
        try {
            val raw = helper.writableDatabase
            // The cascade parent only exists to give the raw database the same reference target.
            raw.execSQL(
                "CREATE TABLE IF NOT EXISTS `DigimonIndividual` " +
                    "(`individualId` TEXT NOT NULL, PRIMARY KEY(`individualId`))",
            )

            VpetProfileSchema.migrate(raw)
            // Re-running the helper must stay safe: migrations are not guaranteed to run once.
            VpetProfileSchema.migrate(raw)

            assertEquals(
                listOf(
                    RawColumn("individualId", "TEXT", notNull = true, primaryKeyPosition = 1),
                    RawColumn("sourceModelKey", "TEXT", notNull = true, primaryKeyPosition = 0),
                    RawColumn("sourceModelLabel", "TEXT", notNull = true, primaryKeyPosition = 0),
                    RawColumn("sourceVersion", "INTEGER", notNull = true, primaryKeyPosition = 0),
                    RawColumn("sourceIndex", "INTEGER", notNull = true, primaryKeyPosition = 0),
                    RawColumn("decodedName", "TEXT", notNull = false, primaryKeyPosition = 0),
                    RawColumn("stage", "INTEGER", notNull = false, primaryKeyPosition = 0),
                    RawColumn("attribute", "INTEGER", notNull = false, primaryKeyPosition = 0),
                    RawColumn("power", "INTEGER", notNull = false, primaryKeyPosition = 0),
                    RawColumn("payloadHex", "TEXT", notNull = true, primaryKeyPosition = 0),
                    RawColumn("readAtMillis", "INTEGER", notNull = true, primaryKeyPosition = 0),
                    RawColumn("profileFormatVersion", "INTEGER", notNull = true, primaryKeyPosition = 0),
                ),
                rawColumns(raw),
            )
            assertEquals(
                listOf(
                    RawForeignKey(
                        table = "DigimonIndividual",
                        from = "individualId",
                        to = "individualId",
                        onUpdate = "NO ACTION",
                        onDelete = "CASCADE",
                    ),
                ),
                rawForeignKeys(raw),
            )
        } finally {
            helper.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun openRawDatabase(name: String): SupportSQLiteOpenHelper =
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )

    private fun rawColumns(db: SupportSQLiteDatabase): List<RawColumn> =
        db.query("PRAGMA table_info(`vpet_profile`)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            val typeIndex = cursor.getColumnIndexOrThrow("type")
            val notNullIndex = cursor.getColumnIndexOrThrow("notnull")
            val primaryKeyIndex = cursor.getColumnIndexOrThrow("pk")
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        RawColumn(
                            name = cursor.getString(nameIndex),
                            type = cursor.getString(typeIndex),
                            notNull = cursor.getInt(notNullIndex) != 0,
                            primaryKeyPosition = cursor.getInt(primaryKeyIndex),
                        ),
                    )
                }
            }
        }

    private fun rawForeignKeys(db: SupportSQLiteDatabase): List<RawForeignKey> =
        db.query("PRAGMA foreign_key_list(`vpet_profile`)").use { cursor ->
            val tableIndex = cursor.getColumnIndexOrThrow("table")
            val fromIndex = cursor.getColumnIndexOrThrow("from")
            val toIndex = cursor.getColumnIndexOrThrow("to")
            val onUpdateIndex = cursor.getColumnIndexOrThrow("on_update")
            val onDeleteIndex = cursor.getColumnIndexOrThrow("on_delete")
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        RawForeignKey(
                            table = cursor.getString(tableIndex),
                            from = cursor.getString(fromIndex),
                            to = cursor.getString(toIndex),
                            onUpdate = cursor.getString(onUpdateIndex),
                            onDelete = cursor.getString(onDeleteIndex),
                        ),
                    )
                }
            }
        }

    private data class RawColumn(
        val name: String,
        val type: String,
        val notNull: Boolean,
        val primaryKeyPosition: Int,
    )

    private data class RawForeignKey(
        val table: String,
        val from: String,
        val to: String,
        val onUpdate: String,
        val onDelete: String,
    )

    private companion object {
        const val INDIVIDUAL_ID = "vpet-profile-individual"

        fun sampleProfile(individualId: String): VpetProfile = VpetProfile(
            individualId = individualId,
            sourceModelKey = "dm20",
            sourceModelLabel = "Digital Monster Ver.20th",
            sourceVersion = 2,
            sourceIndex = 7,
            decodedName = "Greymon",
            stage = 3,
            attribute = 0,
            power = 42,
            payloadHex = "0A0B0C",
            readAtMillis = 1_700_000_000_000L,
            profileFormatVersion = 1,
        )
    }
}
