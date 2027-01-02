package com.jarves.mh.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExactMathEvaluatorTest {

    @Test
    fun evaluatesPrecedenceParenthesesAndUnaryOps() {
        assertEquals(14.0, ExactMathEvaluator.evaluate("2 + 3 * 4").getOrThrow(), 1e-9)
        assertEquals(20.0, ExactMathEvaluator.evaluate("(2 + 3) * 4").getOrThrow(), 1e-9)
        assertEquals(622.3, ExactMathEvaluator.evaluate("= (485 * 1.18) + 50").getOrThrow(), 1e-6)
        assertEquals(-7.5, ExactMathEvaluator.evaluate("-3.5 - 4").getOrThrow(), 1e-9)
        assertEquals(512.0, ExactMathEvaluator.evaluate("2 ^ 3 ^ 2").getOrThrow(), 1e-9)
    }

    @Test
    fun evaluatesPercentagesAndScientificFunctions() {
        assertEquals(17.0, ExactMathEvaluator.evaluate("sqrt(144) + 5").getOrThrow(), 1e-9)
        assertEquals(200.0 * 0.15, ExactMathEvaluator.evaluate("200 * 15%").getOrThrow(), 1e-9)
        assertEquals(1.0, ExactMathEvaluator.evaluate("sin(90)").getOrThrow(), 1e-9)
        assertEquals(3.0, ExactMathEvaluator.evaluate("log10(1000)").getOrThrow(), 1e-9)
        assertEquals(8.0, ExactMathEvaluator.evaluate("pow(2, 3)").getOrThrow(), 1e-9)
    }

    @Test
    fun rejectsDivisionByZeroAndMalformedExpressions() {
        assertTrue(ExactMathEvaluator.evaluate("10 / 0").isFailure)
        assertTrue(ExactMathEvaluator.evaluate("sqrt(-4)").isFailure)
        assertTrue(ExactMathEvaluator.evaluate("(2 + 3").isFailure)
        assertTrue(ExactMathEvaluator.evaluate("").isFailure)
    }

    @Test
    fun convertsCommonUnitsAccurately() {
        assertEquals("10 km = 6.21371192 mi", ExactMathEvaluator.convertUnit(10.0, "km", "mi").getOrThrow())
        assertEquals("100 °C = 212 °F", ExactMathEvaluator.convertUnit(100.0, "celsius", "fahrenheit").getOrThrow())
        assertEquals("2 gb = 2048 mb", ExactMathEvaluator.convertUnit(2.0, "GB", "MB").getOrThrow())
        assertTrue(ExactMathEvaluator.convertUnit(30.0, "psi", "bar").getOrThrow().startsWith("30 psi = 2.068"))
        assertTrue(ExactMathEvaluator.convertUnit(5.0, "kg", "km").isFailure)
    }

    @Test
    fun formatsCleanWholeAndDecimalNumbers() {
        assertEquals("42", ExactMathEvaluator.formatNumber(42.0))
        assertEquals("622.3", ExactMathEvaluator.formatNumber(622.300000))
    }
}
