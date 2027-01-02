package com.jarves.mh.tools

import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Deterministic recursive-descent math & unit evaluator so small local LLMs never
 * hallucinate arithmetic, percentages, scientific functions, or unit conversions.
 */
object ExactMathEvaluator {

    fun evaluate(rawExpression: String): Result<Double> = runCatching {
        val cleaned = rawExpression
            .trim()
            .removePrefix("=")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(",", "")
            .trim()
        require(cleaned.isNotEmpty()) { "Expression is empty" }
        val parser = Parser(cleaned)
        val value = parser.parseExpression()
        parser.skipWhitespace()
        require(parser.isAtEnd()) { "Unexpected token at '${cleaned.substring(parser.pos)}'" }
        require(value.isFinite()) { "Result is not a finite number" }
        value
    }

    fun formatNumber(value: Double): String {
        if (!value.isFinite()) return value.toString()
        val roundedInt = round(value)
        if (abs(value - roundedInt) < 1e-10 && abs(value) < 1e15) {
            return roundedInt.toLong().toString()
        }
        return BigDecimal.valueOf(value)
            .setScale(8, java.math.RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
    }

    fun convertUnit(value: Double, rawFrom: String, rawTo: String): Result<String> = runCatching {
        val from = normalizeUnit(rawFrom)
        val to = normalizeUnit(rawTo)
        if (from == to) {
            return@runCatching "${formatNumber(value)} $from = ${formatNumber(value)} $to"
        }

        // Temperature (affine)
        if (from in TEMP_UNITS && to in TEMP_UNITS) {
            val celsius = when (from) {
                "c" -> value
                "f" -> (value - 32.0) * 5.0 / 9.0
                "k" -> value - 273.15
                else -> error("Unsupported temperature unit: $rawFrom")
            }
            val result = when (to) {
                "c" -> celsius
                "f" -> celsius * 9.0 / 5.0 + 32.0
                "k" -> celsius + 273.15
                else -> error("Unsupported temperature unit: $rawTo")
            }
            return@runCatching "${formatNumber(value)} ${tempSymbol(from)} = ${formatNumber(result)} ${tempSymbol(to)}"
        }

        val table = UNIT_GROUPS.firstOrNull { from in it && to in it }
            ?: error("Cannot convert '$rawFrom' to '$rawTo'")
        val base = value * table.getValue(from)
        val converted = base / table.getValue(to)
        "${formatNumber(value)} $from = ${formatNumber(converted)} $to"
    }

    private val TEMP_UNITS = setOf("c", "f", "k")

    private fun tempSymbol(u: String): String = when (u) {
        "c" -> "°C"
        "f" -> "°F"
        "k" -> "K"
        else -> u
    }

    // Factor to group's base unit
    private val UNIT_GROUPS: List<Map<String, Double>> = listOf(
        // Length -> meters
        mapOf(
            "mm" to 0.001,
            "cm" to 0.01,
            "m" to 1.0,
            "km" to 1000.0,
            "in" to 0.0254,
            "ft" to 0.3048,
            "yd" to 0.9144,
            "mi" to 1609.344,
        ),
        // Mass -> kilograms
        mapOf(
            "mg" to 1e-6,
            "g" to 0.001,
            "kg" to 1.0,
            "oz" to 0.028349523125,
            "lb" to 0.45359237,
        ),
        // Volume -> liters
        mapOf(
            "ml" to 0.001,
            "l" to 1.0,
            "gal" to 3.785411784,
            "cup" to 0.2365882365,
        ),
        // Digital storage -> bytes (binary 1024)
        mapOf(
            "b" to 1.0,
            "kb" to 1024.0,
            "mb" to 1024.0 * 1024.0,
            "gb" to 1024.0 * 1024.0 * 1024.0,
            "tb" to 1024.0 * 1024.0 * 1024.0 * 1024.0,
        ),
        // Speed -> km/h
        mapOf(
            "km/h" to 1.0,
            "kph" to 1.0,
            "mph" to 1.609344,
            "m/s" to 3.6,
        ),
        // Time -> seconds
        mapOf(
            "ms" to 0.001,
            "s" to 1.0,
            "min" to 60.0,
            "hr" to 3600.0,
            "day" to 86400.0,
        ),
        // Pressure -> psi (handy for tire pressures!)
        mapOf(
            "psi" to 1.0,
            "bar" to 14.5037738,
            "kpa" to 0.145037738,
        ),
    )

    private fun normalizeUnit(raw: String): String {
        val u = raw.trim().lowercase(Locale.US).removePrefix("°")
        return when (u) {
            "celsius", "centigrade", "degc" -> "c"
            "fahrenheit", "degf" -> "f"
            "kelvin" -> "k"
            "millimeter", "millimeters", "millimetre", "millimetres" -> "mm"
            "centimeter", "centimeters", "centimetre", "centimetres" -> "cm"
            "meter", "meters", "metre", "metres" -> "m"
            "kilometer", "kilometers", "kilometre", "kilometres", "kms" -> "km"
            "inch", "inches" -> "in"
            "foot", "feet" -> "ft"
            "yard", "yards" -> "yd"
            "mile", "miles" -> "mi"
            "milligram", "milligrams" -> "mg"
            "gram", "grams", "gm", "gms" -> "g"
            "kilogram", "kilograms", "kgs" -> "kg"
            "ounce", "ounces" -> "oz"
            "pound", "pounds", "lbs" -> "lb"
            "milliliter", "milliliters", "millilitre", "millilitres" -> "ml"
            "liter", "liters", "litre", "litres" -> "l"
            "gallon", "gallons" -> "gal"
            "cups" -> "cup"
            "byte", "bytes" -> "b"
            "kilobyte", "kilobytes" -> "kb"
            "megabyte", "megabytes" -> "mb"
            "gigabyte", "gigabytes" -> "gb"
            "terabyte", "terabytes" -> "tb"
            "kmh", "kmph" -> "km/h"
            "mps" -> "m/s"
            "sec", "secs", "second", "seconds" -> "s"
            "mins", "minute", "minutes" -> "min"
            "h", "hrs", "hour", "hours" -> "hr"
            "d", "days" -> "day"
            else -> u
        }
    }

    private class Parser(private val src: String) {
        var pos: Int = 0
            private set

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'

        private fun consume(expected: Char): Boolean {
            skipWhitespace()
            if (peek() == expected) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                skipWhitespace()
                left = when {
                    consume('+') -> left + parseTerm()
                    consume('-') -> left - parseTerm()
                    else -> return left
                }
            }
        }

        private fun parseTerm(): Double {
            var left = parsePower()
            while (true) {
                skipWhitespace()
                left = when {
                    consume('*') -> left * parsePower()
                    consume('/') -> {
                        val right = parsePower()
                        require(right != 0.0) { "Division by zero" }
                        left / right
                    }
                    consume('%') -> {
                        val right = parsePower()
                        require(right != 0.0) { "Modulo by zero" }
                        left % right
                    }
                    else -> return left
                }
            }
        }

        private fun parsePower(): Double {
            val base = parseUnary()
            skipWhitespace()
            return if (consume('^')) {
                base.pow(parsePower())
            } else {
                base
            }
        }

        private fun parseUnary(): Double {
            skipWhitespace()
            return when {
                consume('+') -> parseUnary()
                consume('-') -> -parseUnary()
                else -> parsePostfix()
            }
        }

        private fun parsePostfix(): Double {
            var value = parsePrimary()
            skipWhitespace()
            // Support trailing percentage literal like 15% when not followed by a number
            while (peek() == '%') {
                val save = pos
                pos++
                skipWhitespace()
                val next = peek()
                if (next.isDigit() || next == '.' || next == '(' || next.isLetter()) {
                    pos = save
                    break
                }
                value /= 100.0
            }
            return value
        }

        private fun parsePrimary(): Double {
            skipWhitespace()
            if (consume('(')) {
                val inner = parseExpression()
                require(consume(')')) { "Missing closing ')'" }
                return inner
            }
            val start = pos
            val ch = peek()
            if (ch.isDigit() || ch == '.') {
                while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
                return src.substring(start, pos).toDoubleOrNull()
                    ?: error("Invalid number '${src.substring(start, pos)}'")
            }
            if (ch.isLetter()) {
                while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
                val name = src.substring(start, pos).lowercase(Locale.US)
                return when (name) {
                    "pi" -> Math.PI
                    "e" -> Math.E
                    else -> {
                        require(consume('(')) { "Unknown identifier '$name'" }
                        val arg1 = parseExpression()
                        val result = when (name) {
                            "sqrt" -> {
                                require(arg1 >= 0.0) { "sqrt of negative number" }
                                sqrt(arg1)
                            }
                            "abs" -> abs(arg1)
                            "sin" -> sin(Math.toRadians(arg1))
                            "cos" -> cos(Math.toRadians(arg1))
                            "tan" -> tan(Math.toRadians(arg1))
                            "ln" -> {
                                require(arg1 > 0.0) { "ln requires positive input" }
                                ln(arg1)
                            }
                            "log", "log10" -> {
                                require(arg1 > 0.0) { "log requires positive input" }
                                log10(arg1)
                            }
                            "round" -> round(arg1)
                            "pow" -> {
                                require(consume(',')) { "pow(a, b) expects two arguments" }
                                val arg2 = parseExpression()
                                arg1.pow(arg2)
                            }
                            else -> error("Unknown function '$name'")
                        }
                        require(consume(')')) { "Missing ')' after $name(...)" }
                        result
                    }
                }
            }
            error("Unexpected character '$ch'")
        }
    }
}
