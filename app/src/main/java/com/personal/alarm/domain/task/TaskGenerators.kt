package com.personal.alarm.domain.task

import com.personal.alarm.domain.model.MathDifficulty
import kotlin.random.Random

data class MathProblem(
    val expression: String,
    val answer: Int,
)

object MathProblemGenerator {

    fun generate(difficulty: MathDifficulty, random: Random = Random.Default): MathProblem {
        return when (difficulty) {
            MathDifficulty.EASY -> {
                val a = random.nextInt(2, 21)
                val b = random.nextInt(2, 21)
                MathProblem(expression = "$a + $b", answer = a + b)
            }

            MathDifficulty.MEDIUM -> {
                val a = random.nextInt(2, 20)
                val b = random.nextInt(2, 20)
                MathProblem(expression = "$a × $b", answer = a * b)
            }

            MathDifficulty.HARD -> {
                val multFirst = random.nextBoolean()
                if (multFirst) {
                    val a = random.nextInt(2, 16)
                    val b = random.nextInt(2, 16)
                    val c = random.nextInt(2, 31)
                    MathProblem(expression = "$a × $b + $c", answer = a * b + c)
                } else {
                    val a = random.nextInt(2, 31)
                    val b = random.nextInt(2, 16)
                    val c = random.nextInt(2, 16)
                    MathProblem(expression = "$a + $b × $c", answer = a + b * c)
                }
            }

            MathDifficulty.VERY_HARD -> {
                val a = random.nextInt(2, 13)
                val b = random.nextInt(2, 13)
                val c = random.nextInt(2, 13)
                MathProblem(expression = "$a × $b × $c", answer = a * b * c)
            }
        }
    }
}

object SequenceGenerator {

    fun generate(gridSize: Int, sequenceLength: Int, random: Random = Random.Default): List<Int> {
        require(gridSize in 2..5) { "gridSize must be in 2..5" }
        require(sequenceLength in 3..10) { "sequenceLength must be in 3..10" }

        val totalCells = gridSize * gridSize
        val result = ArrayList<Int>(sequenceLength)
        var previous = -1
        repeat(sequenceLength) {
            var next = random.nextInt(totalCells)
            if (totalCells > 1 && next == previous) {
                next = (next + 1 + random.nextInt(totalCells - 1)) % totalCells
            }
            result.add(next)
            previous = next
        }
        return result
    }
}
