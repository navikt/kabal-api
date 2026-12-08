package no.nav.klage.dokument.service

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.dokument.domain.dokumenterunderarbeid.Language
import no.nav.klage.dokument.domain.dokumenterunderarbeid.SmartdokumentUnderArbeidAsHoveddokument
import no.nav.klage.dokument.exceptions.DokumentValidationException
import no.nav.klage.dokument.repositories.DokumentUnderArbeidRepository
import no.nav.klage.kodeverk.DokumentType
import no.nav.klage.oppgave.clients.klageunleashproxy.KlageUnleashProxyClient
import no.nav.klage.oppgave.domain.behandling.BehandlingRole.KABAL_SAKSBEHANDLING
import no.nav.klage.oppgave.service.BehandlingService
import no.nav.klage.oppgave.service.SaksbehandlerService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Optional
import java.util.UUID

class DokumentUnderArbeidServiceStopDocumentsToDpoTest {
    private val dokumentUnderArbeidRepository = mockk<DokumentUnderArbeidRepository>()
    private val behandlingService = mockk<BehandlingService>()
    private val saksbehandlerService = mockk<SaksbehandlerService>()
    private val klageUnleashProxyClient = mockk<KlageUnleashProxyClient>()

    private lateinit var service: DokumentUnderArbeidService

    private val dokumentId = UUID.randomUUID()

    @BeforeEach
    fun setup() {
        service =
            DokumentUnderArbeidService(
                dokumentUnderArbeidRepository = dokumentUnderArbeidRepository,
                dokumentUnderArbeidCommonService = mockk(),
                opplastetDokumentUnderArbeidAsHoveddokumentRepository = mockk(),
                opplastetDokumentUnderArbeidAsVedleggRepository = mockk(),
                smartDokumentUnderArbeidAsHoveddokumentRepository = mockk(),
                smartDokumentUnderArbeidAsVedleggRepository = mockk(),
                journalfoertDokumentUnderArbeidRepository = mockk(),
                mellomlagerService = mockk(),
                smartEditorApiGateway = mockk(),
                behandlingService = behandlingService,
                kabalDocumentGateway = mockk(),
                applicationEventPublisher = mockk(),
                innloggetSaksbehandlerService = mockk(),
                dokumentService = mockk(),
                innholdsfortegnelseService = mockk(),
                safFacade = mockk(),
                dokumentMapper = mockk(),
                kafkaInternalEventService = mockk(),
                saksbehandlerService = saksbehandlerService,
                partSearchService = mockk(),
                meterRegistry = SimpleMeterRegistry(),
                kodeverkService = mockk(),
                dokDistKanalService = mockk(),
                kabalJsonToPdfService = mockk(),
                tokenUtil = mockk(),
                innsynsbegjaeringTemplateId = "templateId",
                organisasjonsnummerTrygderetten = "123456789",
                activeSpringProfile = "dev",
                documentPolicyService = mockk(relaxed = true),
                transactionTemplate = mockk(),
                klageUnleashProxyClient = klageUnleashProxyClient,
            )

        every { behandlingService.getBehandlingAndCheckReadAccessToSak(any()) } returns mockk()
        // Signals that the toggle check was passed and finishing continued.
        every { saksbehandlerService.getEnhetForSaksbehandler(any()) } throws IllegalStateException(PASSED_TOGGLE)
    }

    @Test
    fun `blocks finishing ekspedisjonsbrev til Trygderetten when toggle is enabled`() {
        givenDocument(DokumentType.EKSPEDISJONSBREV_TIL_TRYGDERETTEN)
        every { klageUnleashProxyClient.isEnabled(feature = TOGGLE, navIdent = IDENT) } returns true

        val exception = assertThrows<DokumentValidationException> { finish() }

        assertThat(exception.message).isEqualTo("Det er ikke mulig å sende til Trygderetten nå. Prøv igjen senere.")
    }

    @Test
    fun `allows finishing ekspedisjonsbrev til Trygderetten when toggle is disabled`() {
        givenDocument(DokumentType.EKSPEDISJONSBREV_TIL_TRYGDERETTEN)
        every { klageUnleashProxyClient.isEnabled(feature = TOGGLE, navIdent = IDENT) } returns false

        val exception = assertThrows<IllegalStateException> { finish() }

        assertThat(exception.message).isEqualTo(PASSED_TOGGLE)
    }

    @Test
    fun `does not check toggle for other document types`() {
        givenDocument(DokumentType.BREV)

        val exception = assertThrows<IllegalStateException> { finish() }

        assertThat(exception.message).isEqualTo(PASSED_TOGGLE)
        verify(exactly = 0) { klageUnleashProxyClient.isEnabled(feature = any(), navIdent = any()) }
    }

    private fun finish() =
        service.finnOgMarkerFerdigHovedDokument(
            dokumentId = dokumentId,
            utfoerendeIdent = IDENT,
            systemContext = false,
        )

    private fun givenDocument(dokumentType: DokumentType) {
        every { dokumentUnderArbeidRepository.findById(dokumentId) } returns
            Optional.of(
                SmartdokumentUnderArbeidAsHoveddokument(
                    id = dokumentId,
                    size = 1,
                    smartEditorId = UUID.randomUUID(),
                    smartEditorTemplateId = "template",
                    mellomlagerId = null,
                    mellomlagretDate = null,
                    language = Language.NB,
                    mellomlagretVersion = null,
                    name = "Brev",
                    behandlingId = UUID.randomUUID(),
                    creatorIdent = IDENT,
                    creatorRole = KABAL_SAKSBEHANDLING,
                    dokumentType = dokumentType,
                    journalfoerendeEnhetId = null,
                ),
            )
    }

    companion object {
        private const val IDENT = "Z123456"
        private const val TOGGLE = "stop-documents-to-dpo"
        private const val PASSED_TOGGLE = "passed toggle"
    }
}
