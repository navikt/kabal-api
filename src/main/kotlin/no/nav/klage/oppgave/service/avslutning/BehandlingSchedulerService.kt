package no.nav.klage.oppgave.service.avslutning

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock
import no.nav.klage.oppgave.config.SchedulerHealthGate
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.kafka.EventType
import no.nav.klage.oppgave.domain.kafka.UtsendingStatus.FEILET
import no.nav.klage.oppgave.domain.kafka.UtsendingStatus.IKKE_SENDT
import no.nav.klage.oppgave.eventlisteners.CleanupAfterBehandlingEventListener
import no.nav.klage.oppgave.service.BehandlingService
import no.nav.klage.oppgave.service.KafkaDispatcher
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.getTeamLogger
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

@Service
class BehandlingSchedulerService(
    private val behandlingService: BehandlingService,
    private val behandlingAvslutningAttemptService: BehandlingAvslutningAttemptService,
    private val kafkaDispatcher: KafkaDispatcher,
    private val cleanupAfterBehandlingEventListener: CleanupAfterBehandlingEventListener,
    private val schedulerHealthGate: SchedulerHealthGate,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
        private val teamLogger = getTeamLogger()
    }

    @Scheduled(cron = "0 5 * * * *")
    @SchedulerLock(name = "cleanupMergedDocuments", lockAtLeastFor = "PT1M")
    fun cleanupMergedDocuments() {
        if (!schedulerHealthGate.isReady()) return
        logSchedulerMessage(functionName = ::cleanupMergedDocuments.name)
        cleanupAfterBehandlingEventListener.cleanupMergedDocuments()
    }

    @Scheduled(cron = "0 */2 * * * *")
    @SchedulerLock(name = "avsluttBehandling", lockAtLeastFor = "PT2S")
    fun avsluttBehandling() {
        if (!schedulerHealthGate.isReady()) return
        logSchedulerMessage(functionName = ::avsluttBehandling.name)
        val behandlingList: List<Behandling> = behandlingService.findBehandlingerForAvslutning()

        behandlingList.forEach { behandling ->
            try {
                behandlingAvslutningAttemptService.attemptAvslutning(behandlingId = behandling.id)
            } catch (e: Exception) {
                logger.error(
                    "Avslutning of behandling {} failed. Will retry on next run. See team-logs for details.",
                    behandling.id,
                )
                teamLogger.error("Avslutning of behandling ${behandling.id} failed", e)
            }
        }
    }

    @Scheduled(cron = "0 */4 * * * *")
    @SchedulerLock(name = "dispatchUnsentVedtakToKafka", lockAtLeastFor = "PT1M")
    fun dispatchUnsentVedtakToKafka() {
        if (!schedulerHealthGate.isReady()) return
        logSchedulerMessage(functionName = ::dispatchUnsentVedtakToKafka.name)
        kafkaDispatcher.dispatchEventsToKafka(
            type = EventType.KLAGE_VEDTAK,
            utsendingStatusList = listOf(IKKE_SENDT, FEILET),
        )
    }

    @Scheduled(cron = "0 1/4 * * * *")
    @SchedulerLock(name = "dispatchUnsentDVHStatsToKafka", lockAtLeastFor = "PT1M")
    fun dispatchUnsentDVHStatsToKafka() {
        if (!schedulerHealthGate.isReady()) return
        logSchedulerMessage(functionName = ::dispatchUnsentDVHStatsToKafka.name)
        kafkaDispatcher.dispatchEventsToKafka(
            type = EventType.STATS_DVH,
            utsendingStatusList = listOf(IKKE_SENDT, FEILET),
        )
    }

    @Scheduled(cron = "30 1/4 * * * *")
    @SchedulerLock(name = "dispatchUnsentDVHStatsV2ToKafka", lockAtLeastFor = "PT1M")
    fun dispatchUnsentDVHStatsV2ToKafka() {
        if (!schedulerHealthGate.isReady()) return
        logSchedulerMessage(functionName = ::dispatchUnsentDVHStatsV2ToKafka.name)
        kafkaDispatcher.dispatchEventsToKafka(
            type = EventType.STATS_DVH_V2,
            utsendingStatusList = listOf(IKKE_SENDT, FEILET),
        )
    }

    @Scheduled(cron = "0 2/4 * * * *")
    @SchedulerLock(name = "dispatchUnsentBehandlingEventsToKafka", lockAtLeastFor = "PT1M")
    fun dispatchUnsentBehandlingEventsToKafka() {
        if (!schedulerHealthGate.isReady()) return
        logSchedulerMessage(functionName = ::dispatchUnsentBehandlingEventsToKafka.name)
        kafkaDispatcher.dispatchEventsToKafka(
            type = EventType.BEHANDLING_EVENT,
            utsendingStatusList = listOf(IKKE_SENDT, FEILET),
        )
    }

    @Scheduled(cron = "0 3/4 * * * *")
    @SchedulerLock(name = "dispatchUnsentMinsideMicrofrontendEventsToKafka", lockAtLeastFor = "PT1M")
    fun dispatchUnsentMinsideMicrofrontendEventsToKafka() {
        if (!schedulerHealthGate.isReady()) return
        logSchedulerMessage(functionName = ::dispatchUnsentMinsideMicrofrontendEventsToKafka.name)
        kafkaDispatcher.dispatchEventsToKafka(
            type = EventType.MINSIDE_MICROFRONTEND_EVENT,
            utsendingStatusList = listOf(IKKE_SENDT, FEILET),
        )
    }

    private fun logSchedulerMessage(functionName: String) {
        logger.debug("$functionName is called by scheduler")
    }
}
