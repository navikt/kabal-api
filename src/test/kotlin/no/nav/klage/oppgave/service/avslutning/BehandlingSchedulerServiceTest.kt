package no.nav.klage.oppgave.service.avslutning

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.oppgave.config.SchedulerHealthGate
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.service.BehandlingService
import org.junit.jupiter.api.Test
import java.util.UUID

class BehandlingSchedulerServiceTest {
    private val behandlingService = mockk<BehandlingService>()
    private val behandlingAvslutningAttemptService = mockk<BehandlingAvslutningAttemptService>()
    private val schedulerHealthGate = mockk<SchedulerHealthGate> { every { isReady() } returns true }

    private val schedulerService =
        BehandlingSchedulerService(
            behandlingService = behandlingService,
            behandlingAvslutningAttemptService = behandlingAvslutningAttemptService,
            kafkaDispatcher = mockk(),
            cleanupAfterBehandlingEventListener = mockk(),
            schedulerHealthGate = schedulerHealthGate,
        )

    @Test
    fun `avsluttBehandling continues with next behandling when one fails`() {
        val failing = behandlingWithId(UUID.randomUUID())
        val ok = behandlingWithId(UUID.randomUUID())
        every { behandlingService.findBehandlingerForAvslutning() } returns listOf(failing, ok)
        every { behandlingAvslutningAttemptService.attemptAvslutning(failing.id) } throws RuntimeException("failure")
        every { behandlingAvslutningAttemptService.attemptAvslutning(ok.id) } returns Unit

        schedulerService.avsluttBehandling()

        verify(exactly = 1) { behandlingAvslutningAttemptService.attemptAvslutning(ok.id) }
    }

    private fun behandlingWithId(id: UUID): Behandling = mockk { every { this@mockk.id } returns id }
}
