package dev.anilbeesetti.nextplayer.core.common

import kotlin.random.Random

/**
 * Pure-JVM Smart Shuffle (avoids repeating recently played items back-to-back)
 * and Play Next queue insertion helpers.
 */
object SmartShuffleHelper {

    fun pickNextIndex(
        totalCount: Int,
        currentIndex: Int,
        recentIndices: Collection<Int>,
        random: Random = Random.Default,
    ): Int {
        if (totalCount <= 1) return 0
        val avoid = recentIndices.toSet() + currentIndex
        val candidates = (0 until totalCount).filter { it !in avoid }
        return if (candidates.isNotEmpty()) {
            candidates[random.nextInt(candidates.size)]
        } else {
            val fallback = (0 until totalCount).filter { it != currentIndex }
            fallback[random.nextInt(fallback.size)]
        }
    }

    fun <T> insertPlayNext(
        queue: List<T>,
        currentIndex: Int,
        item: T,
    ): List<T> {
        val mutable = queue.toMutableList()
        val insertAt = (currentIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, item)
        return mutable
    }
}
