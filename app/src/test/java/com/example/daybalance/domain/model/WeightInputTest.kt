package com.example.daybalance.domain.model

import com.example.daybalance.ui.weight.formatWeightChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeightInputTest {
    @Test
    fun wholeWeightsAndBothDecimalSeparatorsConvertExactly() {
        assertEquals(78_000, parseWeightGrams("78"))
        assertEquals(78_500, parseWeightGrams("78,5"))
        assertEquals(78_500, parseWeightGrams("78.5"))
        assertEquals(78_500, parseWeightGrams(" 78,5 "))
    }

    @Test
    fun rangeIncludesBothLimitsAndRejectsValuesOutside() {
        assertEquals(100, parseWeightGrams("0,1"))
        assertEquals(1_000_000, parseWeightGrams("1000"))
        assertEquals(1_000_000, parseWeightGrams("1000.0"))
        listOf("0", "0.0", "1000,1", "1001", "999999999999999999").forEach {
            assertNull(it, parseWeightGrams(it))
        }
    }

    @Test
    fun missingInvalidAndExcessPrecisionAreRejected() {
        listOf("", "  ", "-", "-78", "вес", "78..5", "78,50", "78.", "7e1", "7 8", "78,5.1").forEach {
            assertNull(it, parseWeightGrams(it))
        }
    }

    @Test
    fun changeUsesSignedTenthsAndDisplaysZeroWithoutASign() {
        assertEquals("+0,1", formatWeightChange(100))
        assertEquals("−0,1", formatWeightChange(-100))
        assertEquals("0,0", formatWeightChange(0))
    }
}
