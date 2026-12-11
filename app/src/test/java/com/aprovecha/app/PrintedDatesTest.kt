package com.aprovecha.app

import com.aprovecha.app.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PrintedDatesTest {
    @Test fun markedCompactAndSpaceSeparatedDatesIgnoreLotNumbers() {
        val date = LocalDate.of(2027, 5, 13)
        assertEquals(date, read("F. V. 13052027").candidates.single().date)
        assertEquals(date, read("E X P 20270513").candidates.single().date)
        assertEquals(date, read("VTO 13 05 2027").candidates.single().date)
        assertTrue(read("LOT 13052027", "PVP 00081279").candidates.isEmpty())
    }

    @Test fun recognizesDatesSplitIntoIndividualPiecesOnTheSameLine() {
        val reading = parsePrintedDates(listOf(
            TextLine("EXP.", 11, 100, 44, 115),
            TextLine("2027", 50, 100, 84, 115),
            TextLine("MAY", 86, 99, 113, 114),
            TextLine("13", 114, 100, 130, 115),
            TextLine("LOT 20260515", 40, 50, 123, 64),
        ))
        assertEquals(LocalDate.of(2027, 5, 13), reading.candidates.single().date)
        assertEquals(LabelType.EXPIRY, reading.candidates.single().type)
    }

    @Test fun conflictingReadsRemainVisibleInReview() {
        val reading = parsePrintedDates(listOf(TextLine("EXP 2027MAY13"), TextLine("EXP 2027MAY18", pass = 1)))
        assertEquals(setOf(LocalDate.of(2027, 5, 13), LocalDate.of(2027, 5, 18)),
            reading.candidates.map { it.date }.toSet())
    }

    @Test fun distantMisreadingDoesNotOverruleASecondPassWithAPartialMonth() {
        val today = LocalDate.of(2026, 12, 6)
        val result = parsePrintedDates(listOf(TextLine("EXP, 2087MAY 13 H02:09"),
            TextLine("EXP, 2027MA13 H02:0", pass = 1)), today)
        assertEquals(LocalDate.of(2027, 5, 13), result.candidates.first().date)
        assertTrue(result.candidates.first().needsConfirmation(today))
        assertTrue(result.candidates.single { it.date.year == 2087 }.needsConfirmation(today))
    }

    @Test fun expiryMarkerCanTouchTheYear() {
        val reading = parsePrintedDates(listOf(TextLine("EXP2027MAY13")))
        assertEquals(LocalDate.of(2027, 5, 13), reading.candidates.single().date)
        assertEquals(LabelType.EXPIRY, reading.candidates.single().type)
    }

    @Test fun dayAndMonthOnTheirOwnRequireAnExplicitYear() {
        val reading = parsePrintedDates(listOf(TextLine("VTO 05/06")))
        assertTrue(reading.candidates.isEmpty())
        assertEquals(listOf(5 to 6, 6 to 5), reading.missingYear.map { it.day to it.month })
        assertEquals(LocalDate.of(2027, 6, 5), reading.missingYear.first().withYear(2027))
        assertTrue(parsePrintedDates(listOf(TextLine("LOT 05/06"))).missingYear.isEmpty())
        assertTrue(parsePrintedDates(listOf(TextLine("CAD 29/02"))).missingYear.single().withYear(2027) == null)
    }

    @Test fun printedMonthWithLotPriceAndTime() {
        val candidates = read("LOTE Y FECHA DE EXPIRACIÓN:", "L.69557  PVP $2.24", "L09AU 008040",
            "EXP. 2027MAY13 H.02:09").candidates
        assertEquals(listOf(DateCandidate(LocalDate.of(2027, 5, 13), LabelType.EXPIRY, "EXP. 2027MAY13 H.02:09")), candidates)
    }

    @Test fun namedAndNumericDatesAreValidatedWithoutChoosingAnAmbiguousOrder() {
        assertEquals(LocalDate.of(2027, 5, 13), read("EXP MAY 13, 2027").candidates.single().date)
        assertEquals(LocalDate.of(2027, 12, 31), read("VENC 31DIC27").candidates.single().date)
        assertEquals(LocalDate.of(2027, 5, 13), read("EXP 05/13/27").candidates.single().date)
        assertEquals(listOf("Día/mes/año", "Mes/día/año"), read("EXP 05/06/27").candidates.map { it.notation })
        assertTrue(read("EXP 2027FEB29", "LOT 2027MAY13", "PVP $2.24 H.02:09").candidates.isEmpty())
        assertTrue(read("EXP 2O27MAY13").candidates.single().corrected)
    }
    @Test fun expiryExpandsYear() {
        val candidates = read("CAD 18/01/27.").candidates
        assertEquals(listOf(DateCandidate(LocalDate.of(2027, 1, 18), LabelType.EXPIRY, "CAD 18/01/27.")), candidates)
    }

    @Test fun fabricationAndLotAreExcluded() {
        assertEquals(
            listOf(DateCandidate(LocalDate.of(2027, 1, 18), LabelType.EXPIRY, "EXP 2027-01-18")),
            read("FAB 2026-12-01", "EXP 2027-01-18").candidates,
        )
        assertEquals(listOf("FAB 2026-12-01"), read("FAB 2026-12-01", "EXP 2027-01-18").excluded)
        assertEquals(listOf(LocalDate.of(2027, 1, 18)),
            read("FAB 2026-12-01 EXP 2027-01-18").candidates.map { it.date })
        assertTrue(read("LOT 12/01/27").candidates.isEmpty())
    }

    @Test fun ambiguousOrdersAreDistinctAndUnselectedByParser() {
        val result = read("05/06/2027", "05/06/2027")
        assertEquals(listOf(LocalDate.of(2027, 6, 5), LocalDate.of(2027, 5, 6)), result.candidates.map { it.date })
        assertTrue(result.candidates.all { it.type == LabelType.UNKNOWN })
    }

    @Test fun leapDayAndMalformedReadings() {
        assertEquals(listOf(LocalDate.of(2028, 2, 29)), read("29/02/2028", "29/02/2027").candidates.map { it.date })
        listOf("LOT 2522", "31/02/2027", "ENE 2027", "15/12", "2027-13-02", "18.01-2027", "0207-01-00").forEach {
            assertTrue(it, read(it).candidates.isEmpty())
        }
    }

    @Test fun nearbyLabelUsesGeometry() {
        val reading = parsePrintedDates(listOf(
            TextLine("Consumo preferente", 8, 0, 100, 10),
            TextLine("18.01.2027", 10, 13, 80, 23),
            TextLine("20-01-2027", 400, 300, 460, 311),
        ))
        assertEquals(LabelType.BEST_BEFORE, reading.candidates[0].type)
        assertEquals(LabelType.UNKNOWN, reading.candidates[1].type)
        assertEquals("18 de enero de 2027", reading.candidates[0].date.display())
    }

    @Test fun manualDateAndBarcodePreserveMeaning() {
        assertNull(readManualDate("31/02/2027"))
        assertEquals(LocalDate.of(2028, 2, 29), readManualDate("29/02/2028"))
        assertEquals("0012345678905", barcodeText("0012345678905"))
        assertEquals("0012345678905", barcodeText("012345678905"))
        assertEquals("0012345000065", barcodeText("01234565", compressedUpc = true))
        assertNull(barcodeText("01234A678905"))
    }

    private fun read(vararg lines: String) = parsePrintedDates(lines.map { TextLine(it) })
}
