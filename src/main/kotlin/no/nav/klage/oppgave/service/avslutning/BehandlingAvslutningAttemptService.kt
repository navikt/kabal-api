package no.nav.klage.oppgave.service.avslutning

import no.nav.klage.dokument.service.DokumentUnderArbeidCommonService
import no.nav.klage.oppgave.clients.kaka.KakaApiGateway
import no.nav.klage.oppgave.domain.behandling.BehandlingWithKvalitetsvurdering
import no.nav.klage.oppgave.service.BehandlingService
import no.nav.klage.oppgave.util.getLogger
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * Shared entry point for technical avslutning of a behandling, used by both the scheduler and the immediate attempt.
 * Callers must hold the ShedLock "avsluttBehandling" so the same behandling is not processed in parallel.
 */
@Service
class BehandlingAvslutningAttemptService(
    private val behandlingService: BehandlingService,
    private val behandlingAvslutningService: BehandlingAvslutningService,
    private val dokumentUnderArbeidCommonService: DokumentUnderArbeidCommonService,
    private val kakaApiGateway: KakaApiGateway,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }

    fun attemptAvslutning(behandlingId: UUID) {
        val behandling = behandlingService.getBehandlingEagerForReadWithoutCheckForAccess(behandlingId)

        val ferdigstilling = behandling.ferdigstilling
        if (ferdigstilling == null || ferdigstilling.avsluttet != null || behandling.feilregistrering != null) {
            logger.debug("Behandling {} is not ready for technical avslutning, skipping.", behandlingId)
            return
        }

        if (dokumentUnderArbeidCommonService
                .findHoveddokumenterOnBehandlingByMarkertFerdigNotNullAndFerdigstiltNull(behandlingId = behandlingId)
                .isNotEmpty()
        ) {
            logger.debug("Behandling {} is waiting for documents to be ferdigstilt, will retry later.", behandlingId)
            return
        }

        if (behandling is BehandlingWithKvalitetsvurdering) {
            kakaApiGateway.finalizeBehandling(behandling)
        }

        behandlingAvslutningService.avsluttBehandling(behandlingId)
    }
}
