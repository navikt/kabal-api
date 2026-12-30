package no.nav.klage.oppgave.eventlisteners

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock
import no.nav.klage.oppgave.domain.events.BehandlingReadyForAvslutningEvent
import no.nav.klage.oppgave.service.avslutning.BehandlingAvslutningAttemptService
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.getTeamLogger
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Service
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Service
class AttemptAvslutningEventListener(
    private val behandlingAvslutningAttemptService: BehandlingAvslutningAttemptService,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
        private val teamLogger = getTeamLogger()
    }

    // Same lock as the scheduler. If the lock is taken, this attempt is skipped and the scheduler picks it up.
    // fallbackExecution is needed because document ferdigstilling publishes the event outside a transaction.
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @SchedulerLock(name = "avsluttBehandling")
    fun attemptAvslutning(event: BehandlingReadyForAvslutningEvent) {
        logger.debug("Immediate avslutning attempt for behandling {}", event.behandlingId)
        try {
            behandlingAvslutningAttemptService.attemptAvslutning(behandlingId = event.behandlingId)
        } catch (e: Exception) {
            logger.warn(
                "Immediate avslutning attempt for behandling {} failed. The scheduler will retry. See team-logs for details.",
                event.behandlingId,
            )
            teamLogger.warn("Immediate avslutning attempt for behandling ${event.behandlingId} failed", e)
        }
    }
}
