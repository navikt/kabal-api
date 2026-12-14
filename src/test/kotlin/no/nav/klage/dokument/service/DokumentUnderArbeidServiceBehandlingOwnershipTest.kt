package no.nav.klage.dokument.service

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import no.nav.klage.dokument.api.view.AvsenderInput
import no.nav.klage.dokument.api.view.InngaaendeKanal
import no.nav.klage.dokument.api.view.JournalfoerteDokumenterInput
import no.nav.klage.dokument.api.view.MottakerInput
import no.nav.klage.dokument.domain.dokumenterunderarbeid.Language
import no.nav.klage.dokument.domain.dokumenterunderarbeid.SmartdokumentUnderArbeidAsHoveddokument
import no.nav.klage.dokument.exceptions.DocumentDoesNotExistException
import no.nav.klage.dokument.repositories.DokumentUnderArbeidRepository
import no.nav.klage.kodeverk.DokumentType
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingRole.KABAL_SAKSBEHANDLING
import no.nav.klage.oppgave.service.BehandlingService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.io.File
import java.time.LocalDate
import java.util.Optional
import java.util.UUID

/**
 * Access is checked against the behandlingId in the URL. A document in another behandling
 * must be treated as if it does not exist, otherwise access to one sak could be used against another.
 */
class DokumentUnderArbeidServiceBehandlingOwnershipTest {
    private val dokumentUnderArbeidRepository = mockk<DokumentUnderArbeidRepository>()
    private val behandlingService = mockk<BehandlingService>()

    private lateinit var service: DokumentUnderArbeidService

    private val accessibleBehandlingId = UUID.randomUUID()
    private val otherBehandlingId = UUID.randomUUID()

    private val documentInOtherBehandling = smartDocument(behandlingId = otherBehandlingId)
    private val documentInAccessibleBehandling = smartDocument(behandlingId = accessibleBehandlingId)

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
                saksbehandlerService = mockk(),
                partSearchService = mockk(),
                meterRegistry = SimpleMeterRegistry(),
                kodeverkService = mockk(),
                dokDistKanalService = mockk(),
                kabalJsonToPdfService = mockk(),
                tokenUtil = mockk(),
                innsynsbegjaeringTemplateId = "templateId",
                organisasjonsnummerTrygderetten = "123456789",
                activeSpringProfile = "dev",
                documentPolicyService = mockk(),
                transactionTemplate = TransactionTemplate(mockk<PlatformTransactionManager>(relaxed = true)),
                klageUnleashProxyClient = mockk(),
            )

        every { dokumentUnderArbeidRepository.findById(documentInOtherBehandling.id) } returns Optional.of(documentInOtherBehandling)
        every { dokumentUnderArbeidRepository.findById(documentInAccessibleBehandling.id) } returns
            Optional.of(documentInAccessibleBehandling)
        every { behandlingService.getBehandlingAndCheckReadAccessToSak(any()) } returns mockk<Behandling>(relaxed = true)
    }

    @Test
    fun `rejects changing dokumenttype on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.updateDokumentType(
                behandlingId = accessibleBehandlingId,
                dokumentId = documentInOtherBehandling.id,
                newDokumentType = DokumentType.BREV,
                innloggetIdent = LOGGED_IN_IDENT,
            )
        }
    }

    @Test
    fun `rejects setting dato mottatt on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.updateDatoMottatt(
                behandlingId = accessibleBehandlingId,
                dokumentId = documentInOtherBehandling.id,
                datoMottatt = LocalDate.now(),
                innloggetIdent = LOGGED_IN_IDENT,
            )
        }
    }

    @Test
    fun `rejects setting inngaaende kanal on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.updateInngaaendeKanal(
                behandlingId = accessibleBehandlingId,
                dokumentId = documentInOtherBehandling.id,
                inngaaendeKanal = InngaaendeKanal.entries.first(),
                innloggetIdent = LOGGED_IN_IDENT,
            )
        }
    }

    @Test
    fun `rejects setting avsender on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.updateAvsender(
                behandlingId = accessibleBehandlingId,
                dokumentId = documentInOtherBehandling.id,
                avsenderInput = AvsenderInput(identifikator = "00000000000"),
                innloggetIdent = LOGGED_IN_IDENT,
            )
        }
    }

    @Test
    fun `rejects setting mottakere on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.updateMottakere(
                behandlingId = accessibleBehandlingId,
                dokumentId = documentInOtherBehandling.id,
                mottakerInput = MottakerInput(mottakerList = emptyList()),
                utfoerendeIdent = LOGGED_IN_IDENT,
                systemContext = false,
            )
        }
    }

    @Test
    fun `rejects connecting vedlegg when document is in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.kobleEllerFrikobleVedlegg(
                behandlingId = accessibleBehandlingId,
                persistentDokumentId = documentInOtherBehandling.id,
                optionalParentDocumentId = documentInAccessibleBehandling.id,
            )
        }
    }

    @Test
    fun `rejects setting as vedlegg when document and parent are in different behandlinger`() {
        assertThrows<DocumentDoesNotExistException> {
            service.setAsVedlegg(
                newParentId = documentInAccessibleBehandling.id,
                dokumentId = documentInOtherBehandling.id,
                innloggetIdent = LOGGED_IN_IDENT,
            )
        }
    }

    @Test
    fun `rejects uploading vedlegg when parent is in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.createOpplastetDokumentUnderArbeid(
                behandlingId = accessibleBehandlingId,
                dokumentTypeId = DokumentType.BREV.id,
                parentId = documentInOtherBehandling.id,
                file = File("brukes-ikke"),
                filename = "vedlegg.pdf",
                utfoerendeIdent = LOGGED_IN_IDENT,
                systemContext = false,
            )
        }
    }

    @Test
    fun `rejects adding journalfoerte vedlegg when parent is in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.addJournalfoerteDokumenterAsVedlegg(
                behandlingId = accessibleBehandlingId,
                journalfoerteDokumenterInput =
                    JournalfoerteDokumenterInput(
                        parentId = documentInOtherBehandling.id,
                        journalfoerteDokumenter = emptySet(),
                    ),
                innloggetIdent = LOGGED_IN_IDENT,
            )
        }
    }

    @Test
    fun `rejects getting document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.getDokumentUnderArbeidView(
                dokumentUnderArbeidId = documentInOtherBehandling.id,
                behandlingId = accessibleBehandlingId,
            )
        }
    }

    @Test
    fun `rejects getting title of document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.getDokumentUnderArbeidTitle(
                behandlingId = accessibleBehandlingId,
                dokumentId = documentInOtherBehandling.id,
            )
        }
    }

    @Test
    fun `rejects validating document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.validateDokumentUnderArbeidAndVedlegg(
                behandlingId = accessibleBehandlingId,
                dokumentUnderArbeidId = documentInOtherBehandling.id,
            )
        }
    }

    @Test
    fun `rejects merged pdf for document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.mergeDUAAndCreatePDF(
                behandlingId = accessibleBehandlingId,
                dokumentUnderArbeidId = documentInOtherBehandling.id,
            )
        }
    }

    @Test
    fun `rejects vedleggsoversikt metadata for document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.getInnholdsfortegnelseMetadata(
                behandlingId = accessibleBehandlingId,
                dokumentId = documentInOtherBehandling.id,
            )
        }
    }

    @Test
    fun `rejects vedleggsoversikt pdf for document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.getInnholdsfortegnelseAsFysiskDokument(
                behandlingId = accessibleBehandlingId,
                hoveddokumentId = documentInOtherBehandling.id,
                innloggetIdent = LOGGED_IN_IDENT,
            )
        }
    }

    @Test
    fun `returns title of document in same behandling`() {
        val title =
            service.getDokumentUnderArbeidTitle(
                behandlingId = accessibleBehandlingId,
                dokumentId = documentInAccessibleBehandling.id,
            )

        assertThat(title).isEqualTo(documentInAccessibleBehandling.name)
    }

    private fun smartDocument(behandlingId: UUID) =
        SmartdokumentUnderArbeidAsHoveddokument(
            id = UUID.randomUUID(),
            size = 1,
            smartEditorId = UUID.randomUUID(),
            smartEditorTemplateId = "template",
            mellomlagerId = null,
            mellomlagretDate = null,
            language = Language.NB,
            mellomlagretVersion = null,
            name = "Vedtak",
            behandlingId = behandlingId,
            creatorIdent = LOGGED_IN_IDENT,
            creatorRole = KABAL_SAKSBEHANDLING,
            dokumentType = DokumentType.BREV,
            journalfoerendeEnhetId = null,
        )

    companion object {
        private const val LOGGED_IN_IDENT = "Z999999"
    }
}
