package com.gmtkgamejam.services

import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class InMemoryRateLimiter(
    private val maxRequests: Int,
    private val windowSeconds: Long,
) {
    private val entries = ConcurrentHashMap<String, MutableList<Long>>()
    private val lastPruneEpochSecond = AtomicLong(0L)

    fun isAllowed(key: String, now: Long = Instant.now().epochSecond): Boolean {
        val cutoff = now - windowSeconds
        var allowed = false

        entries.compute(key) { _, existing ->
            val list = existing ?: mutableListOf()
            list.removeIf { it < cutoff }
            if (list.size < maxRequests) {
                list.add(now)
                allowed = true
            }
            if (list.isEmpty()) null else list
        }

        val lastPrune = lastPruneEpochSecond.get()
        if (entries.size > 1_000 && now - lastPrune >= windowSeconds && lastPruneEpochSecond.compareAndSet(lastPrune, now)) {
            for (k in entries.keys) {
                entries.computeIfPresent(k) { _, list ->
                    list.removeIf { it < cutoff }
                    if (list.isEmpty()) null else list
                }
            }
        }

        return allowed
    }
}
