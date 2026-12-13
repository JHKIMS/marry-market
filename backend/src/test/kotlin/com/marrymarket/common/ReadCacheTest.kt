package com.marrymarket.common

import com.marrymarket.common.cache.ReadCache
import com.marrymarket.common.cache.ReadModelChanged
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest(properties = ["marry.cache.enabled=true"])
@Testcontainers
internal class ReadCacheTest @Autowired constructor(
    private val cache: ReadCache,
    private val redis: StringRedisTemplate,
    private val events: ApplicationEventPublisher,
    private val transactions: TransactionTemplate,
) {
    @Test
    fun `a stale fill cannot repopulate the generation after a committed change`() {
        val loaded = CountDownLatch(1)
        val release = CountDownLatch(1)
        val key = "test:race"
        Executors.newSingleThreadExecutor().use { pool ->
            val stale = pool.submit<String?> {
                cache.read<String>("test", key, MockHttpServletResponse()) {
                    loaded.countDown()
                    check(release.await(10, TimeUnit.SECONDS))
                    "old"
                }
            }
            try {
                check(loaded.await(10, TimeUnit.SECONDS))
                transactions.executeWithoutResult { events.publishEvent(ReadModelChanged(key)) }
                val fresh = MockHttpServletResponse()
                assertThat(cache.read<String>("test", key, fresh) { "new" }).isEqualTo("new")
                assertThat(fresh.getHeader("X-Marry-Cache")).isEqualTo("MISS")
            } finally {
                release.countDown()
            }
            assertThat(stale.get(10, TimeUnit.SECONDS)).isEqualTo("old")
        }
        val hit = MockHttpServletResponse()
        assertThat(cache.read<String>("test", key, hit) { error("expected cached value") }).isEqualTo("new")
        assertThat(hit.getHeader("X-Marry-Cache")).isEqualTo("HIT")
    }

    @Test
    fun `rollbacks keep the current generation and Redis errors fall back to the loader`() {
        val key = "test:rollback"
        cache.read<String>("test", key, MockHttpServletResponse()) { "committed" }
        transactions.executeWithoutResult { status ->
            events.publishEvent(ReadModelChanged(key))
            status.setRollbackOnly()
        }
        val hit = MockHttpServletResponse()
        assertThat(cache.read<String>("test", key, hit) { error("rollback should not invalidate") }).isEqualTo("committed")
        assertThat(hit.getHeader("X-Marry-Cache")).isEqualTo("HIT")

        // A wrong Redis value type exercises command failure without stopping the shared container.
        redis.opsForList().leftPush("marry:v1:generation:test:bad-read", "wrong type")
        val fallback = MockHttpServletResponse()
        assertThat(cache.read<String>("test", "test:bad-read", fallback) { "database" }).isEqualTo("database")
        assertThat(fallback.getHeader("X-Marry-Cache")).isEqualTo("FALLBACK")
    }

    companion object {
        @Container
        @ServiceConnection
        @JvmField
        val postgres = PostgreSQLContainer("postgres:17")

        @Container
        @JvmField
        val redisContainer = GenericContainer("redis:7.4-alpine").withExposedPorts(6379)

        @JvmStatic
        @DynamicPropertySource
        fun redisProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.data.redis.host", redisContainer::getHost)
            registry.add("spring.data.redis.port") { redisContainer.getMappedPort(6379) }
        }
    }
}
