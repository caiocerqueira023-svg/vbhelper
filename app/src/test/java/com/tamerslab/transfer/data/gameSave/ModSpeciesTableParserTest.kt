package com.tamerslab.transfer.data.gameSave

import org.junit.Assert.assertEquals
import org.junit.Test

class ModSpeciesTableParserTest {
    @Test fun readsCsvWithHeader() {
        val entries = ModSpeciesTableParser.parse(
            "id,name\n94221,HeavyLeomon\n94222,\"Arkadimon, Ultimate\"\n")
        assertEquals(listOf(
            ModSpeciesTableEntry(94221, "HeavyLeomon"),
            ModSpeciesTableEntry(94222, "Arkadimon, Ultimate"),
        ), entries)
    }

    @Test fun readsPlainIdNameLinesInEitherOrder() {
        assertEquals(listOf(ModSpeciesTableEntry(94221, "HeavyLeomon")),
            ModSpeciesTableParser.parse("94221\tHeavyLeomon"))
        assertEquals(listOf(ModSpeciesTableEntry(94221, "HeavyLeomon")),
            ModSpeciesTableParser.parse("HeavyLeomon,94221"))
    }

    @Test fun readsJsonArrayOfObjects() {
        val entries = ModSpeciesTableParser.parse(
            """[{"speciesId":94221,"displayName":"HeavyLeomon"},{"id":94222,"name":"Arkadimon"}]""")
        assertEquals(listOf(
            ModSpeciesTableEntry(94221, "HeavyLeomon"),
            ModSpeciesTableEntry(94222, "Arkadimon"),
        ), entries)
    }

    @Test fun readsJsonObjectKeyedById() {
        assertEquals(listOf(ModSpeciesTableEntry(94221, "HeavyLeomon")),
            ModSpeciesTableParser.parse("""{"94221":"HeavyLeomon"}"""))
    }

    @Test fun ignoresInvalidAndDuplicateRows() {
        val entries = ModSpeciesTableParser.parse("id,name\n0,None\n94221,First\n94221,Second\nbad,row")
        assertEquals(listOf(ModSpeciesTableEntry(94221, "Second")), entries)
    }

    @Test fun emptyAndUnknownInputsReturnNothing() {
        assertEquals(emptyList<ModSpeciesTableEntry>(), ModSpeciesTableParser.parse(""))
        assertEquals(emptyList<ModSpeciesTableEntry>(), ModSpeciesTableParser.parse("just some text"))
    }
}
