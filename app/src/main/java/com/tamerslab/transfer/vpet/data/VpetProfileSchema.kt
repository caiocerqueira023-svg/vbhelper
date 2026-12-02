package com.tamerslab.transfer.vpet.data

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Schema for the V-Pet provenance sidecar (`vpet_profile`, database version 61).
 *
 * The statement mirrors the SQL Room generates for [VpetProfileEntity] (check
 * `app/schemas/com.tamerslab.data.database.AppDatabase/61.json`): camelCase columns in
 * declaration order, nullable decoder columns without `NOT NULL`, no SQL defaults, a primary key
 * on `individualId` and the cascade foreign key to `DigimonIndividual`.
 */
object VpetProfileSchema {
    fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `vpet_profile` (" +
                "`individualId` TEXT NOT NULL, `sourceModelKey` TEXT NOT NULL, " +
                "`sourceModelLabel` TEXT NOT NULL, `sourceVersion` INTEGER NOT NULL, " +
                "`sourceIndex` INTEGER NOT NULL, `decodedName` TEXT, `stage` INTEGER, " +
                "`attribute` INTEGER, `power` INTEGER, `payloadHex` TEXT NOT NULL, " +
                "`readAtMillis` INTEGER NOT NULL, `profileFormatVersion` INTEGER NOT NULL, " +
                "PRIMARY KEY(`individualId`), FOREIGN KEY(`individualId`) " +
                "REFERENCES `DigimonIndividual`(`individualId`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
    }
}
