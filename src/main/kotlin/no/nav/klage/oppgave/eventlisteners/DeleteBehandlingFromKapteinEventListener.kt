package no.nav.klage.oppgave.eventlisteners

import no.nav.klage.oppgave.clients.kaptein.KapteinApiClient
import no.nav.klage.oppgave.domain.events.BehandlingDeletedInDevEvent
import no.nav.klage.oppgave.repositories.BehandlingRepository
import no.nav.klage.oppgave.util.getLogger
import org.springframework.context.annotation.Profile
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
@Profile("dev")
class DeleteBehandlingFromKapteinEventListener(
    private val kapteinApiClient: KapteinApiClient,
    private val behandlingRepository: BehandlingRepository,
) {
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun deleteBehandling(event: BehandlingDeletedInDevEvent) {
        val behandling = behandlingRepository.findByIdOrNull(event.behandlingId)
        logger.debug("Deleting behandling {} of type {} in kaptein-api.", event.behandlingId, behandling?.type)
        try {
            val status = kapteinApiClient.deleteBehandling(event.behandlingId)
            if (status != HttpStatus.NO_CONTENT && status != HttpStatus.NOT_FOUND) {
                logger.warn("Could not delete behandling from Kaptein cache in dev: HTTP {}", status.value())
            }
        } catch (_: Exception) {
            logger.warn("Could not delete behandling from Kaptein cache in dev: token or HTTP request failed")
        }

        logger.debug("Finished deleting behandling {} in kaptein-api.", event.behandlingId)
    }

    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }
}
