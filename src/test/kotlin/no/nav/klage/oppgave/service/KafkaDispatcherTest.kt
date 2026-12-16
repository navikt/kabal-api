package no.nav.klage.oppgave.service

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.oppgave.domain.kafka.EventType
import no.nav.klage.oppgave.domain.kafka.KafkaEvent
import no.nav.klage.oppgave.domain.kafka.UtsendingStatus
import no.nav.klage.oppgave.repositories.KafkaEventRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.support.SendResult
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException

class KafkaDispatcherTest {
    private val kafkaTemplate = mockk<KafkaTemplate<String, String>>()
    private val kafkaEventRepository = mockk<KafkaEventRepository>()
    private val kafkaProducer = KafkaProducer(kafkaTemplate)
    private val kafkaDispatcher =
        KafkaDispatcher(
            kafkaEventRepository = kafkaEventRepository,
            kafkaProducer = kafkaProducer,
        )

    @BeforeEach
    fun setup() {
        kafkaDispatcher.vedtakTopic = VEDTAK_TOPIC
        kafkaDispatcher.dvhTopic = "dvh-topic"
        kafkaDispatcher.dvhV2Topic = "dvh-v2-topic"
        kafkaDispatcher.behandlingEventTopic = "behandling-event-topic"
        kafkaDispatcher.minSideMicrofrontendTopic = "minside-topic"
    }

    @Test
    fun `producer rethrows when send fails`() {
        every { kafkaTemplate.send(any<String>(), any(), any()) } returns failedSend()

        assertThatThrownBy {
            kafkaProducer.publishToKafkaTopic(
                klagebehandlingId = UUID.randomUUID(),
                json = "{}",
                topic = VEDTAK_TOPIC,
            )
        }.isInstanceOf(ExecutionException::class.java)
            .hasRootCauseMessage("broker unavailable")
    }

    @Test
    fun `event is marked FEILET when send fails`() {
        val event = kafkaEvent(status = UtsendingStatus.IKKE_SENDT)
        givenEvents(event)
        every { kafkaTemplate.send(any<String>(), any(), any()) } returns failedSend()

        dispatchVedtak()

        assertThat(event.status).isEqualTo(UtsendingStatus.FEILET)
        assertThat(event.errorMessage).contains("broker unavailable")
    }

    @Test
    fun `event is marked SENDT and error cleared when send succeeds`() {
        val event = kafkaEvent(status = UtsendingStatus.FEILET, errorMessage = "previous failure")
        givenEvents(event)
        every { kafkaTemplate.send(any<String>(), any(), any()) } returns
            CompletableFuture.completedFuture(mockk<SendResult<String, String>>())

        dispatchVedtak()

        assertThat(event.status).isEqualTo(UtsendingStatus.SENDT)
        assertThat(event.errorMessage).isNull()
        verify(exactly = 1) {
            kafkaTemplate.send(VEDTAK_TOPIC, event.behandlingId.toString(), event.jsonPayload)
        }
    }

    @Test
    fun `one failing event does not stop the remaining events in the batch`() {
        val failing = kafkaEvent(status = UtsendingStatus.IKKE_SENDT)
        val succeeding = kafkaEvent(status = UtsendingStatus.IKKE_SENDT)
        givenEvents(failing, succeeding)
        every { kafkaTemplate.send(VEDTAK_TOPIC, failing.behandlingId.toString(), any()) } returns failedSend()
        every { kafkaTemplate.send(VEDTAK_TOPIC, succeeding.behandlingId.toString(), any()) } returns
            CompletableFuture.completedFuture(mockk<SendResult<String, String>>())

        dispatchVedtak()

        assertThat(failing.status).isEqualTo(UtsendingStatus.FEILET)
        assertThat(succeeding.status).isEqualTo(UtsendingStatus.SENDT)
    }

    private fun dispatchVedtak() {
        kafkaDispatcher.dispatchEventsToKafka(
            type = EventType.KLAGE_VEDTAK,
            utsendingStatusList = listOf(UtsendingStatus.IKKE_SENDT, UtsendingStatus.FEILET),
        )
    }

    private fun givenEvents(vararg events: KafkaEvent) {
        every {
            kafkaEventRepository.getAllByStatusInAndTypeOrderByCreated(
                statuses = any(),
                type = EventType.KLAGE_VEDTAK,
            )
        } returns events.toList()
    }

    private fun failedSend(): CompletableFuture<SendResult<String, String>> =
        CompletableFuture.failedFuture(RuntimeException("broker unavailable"))

    private fun kafkaEvent(
        status: UtsendingStatus,
        errorMessage: String? = null,
    ) = KafkaEvent(
        behandlingId = UUID.randomUUID(),
        kildeReferanse = "kildeReferanse",
        kilde = "kilde",
        status = status,
        jsonPayload = "{}",
        errorMessage = errorMessage,
        type = EventType.KLAGE_VEDTAK,
    )

    companion object {
        private const val VEDTAK_TOPIC = "vedtak-topic"
    }
}
