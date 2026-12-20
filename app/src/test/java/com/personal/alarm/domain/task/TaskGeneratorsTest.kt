package com.personal.alarm.domain.task

import com.personal.alarm.domain.model.MathDifficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TaskGeneratorsTest {

    @Test
    fun `math EASY generates a + b in range 2 to 20`() {
        val random = Random(42)
        repeat(100) {
            val p = MathProblemGenerator.generate(MathDifficulty.EASY, random)
            val parts = p.expression.split(" + ").map { it.toInt() }
            assertEquals(2, parts.size)
            assertTrue(parts[0] in 2..20)
            assertTrue(parts[1] in 2..20)
            assertEquals(parts[0] + parts[1], p.answer)
        }
    }

    @Test
    fun `math MEDIUM generates a x b in range 2 to 19`() {
        val random = Random(42)
        repeat(100) {
            val p = MathProblemGenerator.generate(MathDifficulty.MEDIUM, random)
            val parts = p.expression.split(" × ").map { it.toInt() }
            assertEquals(2, parts.size)
            assertTrue(parts[0] in 2..19)
            assertTrue(parts[1] in 2..19)
            assertEquals(parts[0] * parts[1], p.answer)
        }
    }

    @Test
    fun `math HARD respects multiplication precedence`() {
        val random = Random(123)
        var seenMultFirst = false
        var seenAddFirst = false

        repeat(200) {
            val p = MathProblemGenerator.generate(MathDifficulty.HARD, random)
            val tokens = p.expression.split(" ")
            assertEquals(5, tokens.size)
            val n1 = tokens[0].toInt()
            val op1 = tokens[1]
            val n2 = tokens[2].toInt()
            val op2 = tokens[3]
            val n3 = tokens[4].toInt()

            if (op1 == "×" && op2 == "+") {
                seenMultFirst = true
                assertTrue(n1 in 2..15 && n2 in 2..15 && n3 in 2..30)
                assertEquals(n1 * n2 + n3, p.answer)
            } else if (op1 == "+" && op2 == "×") {
                seenAddFirst = true
                assertTrue(n1 in 2..30 && n2 in 2..15 && n3 in 2..15)
                assertEquals(n1 + n2 * n3, p.answer)
            } else {
                throw AssertionError("Unexpected expression: ${p.expression}")
            }
        }
        assertTrue(seenMultFirst)
        assertTrue(seenAddFirst)
    }

    @Test
    fun `math VERY_HARD generates a x b x c in range 2 to 12`() {
        val random = Random(7)
        repeat(100) {
            val p = MathProblemGenerator.generate(MathDifficulty.VERY_HARD, random)
            val parts = p.expression.split(" × ").map { it.toInt() }
            assertEquals(3, parts.size)
            assertTrue(parts.all { it in 2..12 })
            assertEquals(parts[0] * parts[1] * parts[2], p.answer)
        }
    }

    @Test
    fun `sequence generator stays in bounds and avoids consecutive duplicates`() {
        val random = Random(99)
        for (gridSize in 2..5) {
            for (length in 3..10) {
                val seq = SequenceGenerator.generate(gridSize, length, random)
                assertEquals(length, seq.size)
                assertTrue(seq.all { it in 0 until gridSize * gridSize })
                for (i in 1 until seq.size) {
                    assertNotEquals(seq[i - 1], seq[i])
                }
            }
        }
    }
}
