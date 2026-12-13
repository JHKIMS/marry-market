package com.marrymarket.common.cache

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import io.micrometer.core.instrument.MeterRegistry
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionalEventListener
import java.time.Duration
import java.util.UUID

internal data class ReadModelChanged(val key: String)

@Component
internal class ReadCache(
    private val redis: StringRedisTemplate,
    private val mapper: ObjectMapper,
    private val registry: MeterRegistry,
    @param:Value("\${marry.cache.enabled:false}") private val enabled: Boolean,
) {
    private val ttl = Duration.ofSeconds(30)
    private val generationTtl = Duration.ofMinutes(5)
    private val log = LoggerFactory.getLogger(javaClass)

    final inline fun <reified T : Any> read(
        area: String,
        key: String,
        response: HttpServletResponse,
        variant: String = "default",
        noinline load: () -> T?,
    ): T? = read(area, key, response, variant, object : TypeReference<T>() {}, load)

    fun <T : Any> read(
        area: String, key: String, response: HttpServletResponse, variant: String,
        type: TypeReference<T>, load: () -> T?,
    ): T? {
        if (!enabled) return load()
        val dataKey: String
        try {
            val generation = currentGeneration(key)
            dataKey = "marry:v1:$key:$generation:$variant"
            val cached = redis.opsForValue().get(dataKey)
            if (cached != null) {
                val value = mapper.readValue(cached, type)
                result(area, response, "HIT")
                return value
            }
        } catch (error: Exception) {
            result(area, response, "FALLBACK")
            return load()
        }

        val started = System.nanoTime()
        val value = load()
        result(area, response, "MISS")
        val remainingTtl = ttl.minusNanos(System.nanoTime() - started)
        if (value != null && remainingTtl.toMillis() > 0) {
            try {
                redis.opsForValue().set(dataKey, mapper.writeValueAsString(value), remainingTtl)
            } catch (error: Exception) {
                registry.counter("marry.cache.write.errors", "area", area).increment()
            }
        }
        return value
    }

    @TransactionalEventListener
    fun change(event: ReadModelChanged) {
        if (!enabled) return
        try {
            redis.opsForValue().set(generationKey(event.key), UUID.randomUUID().toString(), generationTtl)
        } catch (error: Exception) {
            registry.counter("marry.cache.invalidation.errors").increment()
            log.warn("Read cache invalidation failed; existing values expire within the cache TTL")
        }
    }

    private fun currentGeneration(key: String): String {
        val generationKey = generationKey(key)
        val values = redis.opsForValue()
        values.get(generationKey)?.let { return it }
        val generation = UUID.randomUUID().toString()
        if (values.setIfAbsent(generationKey, generation, generationTtl) == true) return generation
        return checkNotNull(values.get(generationKey))
    }

    private fun generationKey(key: String) = "marry:v1:generation:$key"

    private fun result(area: String, response: HttpServletResponse, value: String) {
        response.setHeader("X-Marry-Cache", value)
        registry.counter("marry.cache.requests", "area", area, "result", value.lowercase()).increment()
    }
}
