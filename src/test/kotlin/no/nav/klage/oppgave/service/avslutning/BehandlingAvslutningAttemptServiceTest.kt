package no.nav.klage.oppgave.service.avslutning

import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.dokument.domain.dokumenterunderarbeid.DokumentUnderArbeidAsHoveddokument
import no.nav.klage.dokument.service.DokumentUnderArbeidCommonService
import no.nav.klage.oppgave.clients.kaka.KakaApiGateway
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.Klagebehandling
import no.nav.klage.oppgave.domain.behandling.embedded.Ferdigstilling
import no.nav.klage.oppgave.service.BehandlingService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDateTime
import java.util.UUID

class BehandlingAvslutningAttemptServiceTest {
    private val behandlingService = mockk<BehandlingService>()
    private val behandlingAvslutningService = mockk<BehandlingAvslutningService>(relaxed = true)
    private val dokumentUnderArbeidCommonService = mockk<DokumentUnderArbeidCommonService>()
    private val kakaApiGateway = mockk<KakaApiGateway>(relaxed = true)

    private val service =
        BehandlingAvslutningAttemptService(
            behandlingService = behandlingService,
            behandlingAvslutningService = behandlingAvslutningService,
            dokumentUnderArbeidCommonService = dokumentUnderArbeidCommonService,
            kakaApiGateway = kakaApiGateway,
        )

    private val behandlingId = UUID.randomUUID()

    @AfterEach
    fun tearDown() {
        clearAllMocks()
    }

    private fun ferdigstilling(avsluttet: LocalDateTime? = null) =
        Ferdigstilling(
            avsluttet = avsluttet,
            avsluttetAvSaksbehandler = LocalDateTime.now(),
            navIdent = "Z999999",
            navn = "Test Testesen",
        )

    private fun givenBehandling(
        ferdigstilling: Ferdigstilling?,
        isFeilregistrert: Boolean = false,
    ): Klagebehandling {
        val behandling =
            mockk<Klagebehandling>(relaxed = true) {
                every { this@mockk.ferdigstilling } returns ferdigstilling
                every { feilregistrering } returns if (isFeilregistrert) mockk() else null
            }
        every { behandlingService.getBehandlingEagerForReadWithoutCheckForAccess(behandlingId) } returns behandling
        return behandling
    }

    private fun givenUnfinishedDocuments(count: Int) {
        every {
            dokumentUnderArbeidCommonService.findHoveddokumenterOnBehandlingByMarkertFerdigNotNullAndFerdigstiltNull(
                behandlingId = behandlingId,
            )
        } returns (1..count).map { mockk<DokumentUnderArbeidAsHoveddokument>() }.toSet()
    }

    @Test
    fun `avslutter behandling marked by saksbehandler when all documents are ferdigstilt`() {
        val behandling = givenBehandling(ferdigstilling = ferdigstilling())
        givenUnfinishedDocuments(0)

        service.attemptAvslutning(behandlingId)

        verify(exactly = 1) { kakaApiGateway.finalizeBehandling(behandling) }
        verify(exactly = 1) { behandlingAvslutningService.avsluttBehandling(behandlingId) }
    }

    @Test
    fun `skips behandling not marked by saksbehandler`() {
        givenBehandling(ferdigstilling = null)

        service.attemptAvslutning(behandlingId)

        verify(exactly = 0) { kakaApiGateway.finalizeBehandling(any()) }
        verify(exactly = 0) { behandlingAvslutningService.avsluttBehandling(any()) }
    }

    @Test
    fun `skips behandling already technically avsluttet`() {
        givenBehandling(ferdigstilling = ferdigstilling(avsluttet = LocalDateTime.now()))

        service.attemptAvslutning(behandlingId)

        verify(exactly = 0) { kakaApiGateway.finalizeBehandling(any()) }
        verify(exactly = 0) { behandlingAvslutningService.avsluttBehandling(any()) }
    }

    @Test
    fun `skips feilregistrert behandling`() {
        givenBehandling(ferdigstilling = ferdigstilling(), isFeilregistrert = true)

        service.attemptAvslutning(behandlingId)

        verify(exactly = 0) { kakaApiGateway.finalizeBehandling(any()) }
        verify(exactly = 0) { behandlingAvslutningService.avsluttBehandling(any()) }
    }

    @Test
    fun `waits when documents are markert ferdig but not ferdigstilt`() {
        givenBehandling(ferdigstilling = ferdigstilling())
        givenUnfinishedDocuments(1)

        service.attemptAvslutning(behandlingId)

        verify(exactly = 0) { kakaApiGateway.finalizeBehandling(any()) }
        verify(exactly = 0) { behandlingAvslutningService.avsluttBehandling(any()) }
    }

    @Test
    fun `rethrows when kaka fails, without avslutning`() {
        val behandling: Behandling = givenBehandling(ferdigstilling = ferdigstilling())
        givenUnfinishedDocuments(0)
        every { kakaApiGateway.finalizeBehandling(any()) } throws RuntimeException("kaka down")

        assertThrows<RuntimeException> { service.attemptAvslutning(behandlingId) }

        verify(exactly = 0) { behandlingAvslutningService.avsluttBehandling(behandling.id) }
    }
}
