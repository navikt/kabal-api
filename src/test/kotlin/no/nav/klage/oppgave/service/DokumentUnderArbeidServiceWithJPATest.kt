package no.nav.klage.oppgave.service

import com.ninjasquad.springmockk.MockkBean
import io.mockk.mockk
import no.nav.klage.dokument.api.mapper.DokumentMapper
import no.nav.klage.dokument.clients.kabaljsontopdf.KabalJsonToPdfClient
import no.nav.klage.dokument.domain.dokumenterunderarbeid.OpplastetDokumentUnderArbeidAsHoveddokument
import no.nav.klage.dokument.gateway.DefaultKabalSmartEditorApiGateway
import no.nav.klage.dokument.repositories.DokumentUnderArbeidRepository
import no.nav.klage.dokument.repositories.JournalfoertDokumentUnderArbeidAsVedleggRepository
import no.nav.klage.dokument.repositories.OpplastetDokumentUnderArbeidAsHoveddokumentRepository
import no.nav.klage.dokument.repositories.OpplastetDokumentUnderArbeidAsVedleggRepository
import no.nav.klage.dokument.repositories.SmartdokumentUnderArbeidAsHoveddokumentRepository
import no.nav.klage.dokument.repositories.SmartdokumentUnderArbeidAsVedleggRepository
import no.nav.klage.dokument.service.DokumentUnderArbeidCommonService
import no.nav.klage.dokument.service.DokumentUnderArbeidService
import no.nav.klage.dokument.service.InnholdsfortegnelseService
import no.nav.klage.dokument.service.MellomlagerService
import no.nav.klage.dokument.service.MellomlagretDokumentValidatorService
import no.nav.klage.kodeverk.DokumentType
import no.nav.klage.oppgave.clients.kabaldocument.KabalDocumentGateway
import no.nav.klage.oppgave.clients.saf.SafFacade
import no.nav.klage.oppgave.db.PostgresIntegrationTestBase
import no.nav.klage.oppgave.domain.behandling.BehandlingRole.KABAL_SAKSBEHANDLING
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.context.ApplicationEventPublisher
import org.springframework.test.context.ActiveProfiles
import java.time.LocalDateTime
import java.util.UUID

@ActiveProfiles("local")
@DataJpaTest
class DokumentUnderArbeidServiceWithJPATest : PostgresIntegrationTestBase() {
    @Autowired
    lateinit var dokumentUnderArbeidRepository: DokumentUnderArbeidRepository

    @MockkBean
    lateinit var dokumentUnderArbeidCommonService: DokumentUnderArbeidCommonService

    @MockkBean
    lateinit var opplastetDokumentUnderArbeidAsHoveddokumentRepository: OpplastetDokumentUnderArbeidAsHoveddokumentRepository

    @MockkBean
    lateinit var opplastetDokumentUnderArbeidAsVedleggRepository: OpplastetDokumentUnderArbeidAsVedleggRepository

    @MockkBean
    lateinit var smartDokumentUnderArbeidAsHoveddokumentRepository: SmartdokumentUnderArbeidAsHoveddokumentRepository

    @MockkBean
    lateinit var smartDokumentUnderArbeidAsVedleggRepository: SmartdokumentUnderArbeidAsVedleggRepository

    @MockkBean
    lateinit var journalfoertDokumentUnderArbeidRepository: JournalfoertDokumentUnderArbeidAsVedleggRepository

    @MockkBean
    lateinit var attachmentValidator: MellomlagretDokumentValidatorService

    @MockkBean
    lateinit var mellomlagerService: MellomlagerService

    @MockkBean
    lateinit var smartEditorApiGateway: DefaultKabalSmartEditorApiGateway

    @MockkBean
    lateinit var kabalJsonToPdfClient: KabalJsonToPdfClient

    @MockkBean
    lateinit var behandlingService: BehandlingService

    @MockkBean
    lateinit var kabalDocumentGateway: KabalDocumentGateway

    @MockkBean
    lateinit var applicationEventPublisher: ApplicationEventPublisher

    @MockkBean
    lateinit var innloggetSaksbehandlerService: InnloggetSaksbehandlerService

    @MockkBean
    lateinit var dokumentService: DokumentService

    @MockkBean
    lateinit var innholdsfortegnelseService: InnholdsfortegnelseService

    @MockkBean
    lateinit var safFacade: SafFacade

    @MockkBean
    lateinit var dokumentMapper: DokumentMapper

    lateinit var dokumentUnderArbeidService: DokumentUnderArbeidService

    @BeforeEach
    fun setup() {
        dokumentUnderArbeidService =
            DokumentUnderArbeidService(
                dokumentUnderArbeidRepository = dokumentUnderArbeidRepository,
                dokumentUnderArbeidCommonService = dokumentUnderArbeidCommonService,
                opplastetDokumentUnderArbeidAsHoveddokumentRepository = opplastetDokumentUnderArbeidAsHoveddokumentRepository,
                opplastetDokumentUnderArbeidAsVedleggRepository = opplastetDokumentUnderArbeidAsVedleggRepository,
                smartDokumentUnderArbeidAsHoveddokumentRepository = smartDokumentUnderArbeidAsHoveddokumentRepository,
                smartDokumentUnderArbeidAsVedleggRepository = smartDokumentUnderArbeidAsVedleggRepository,
                journalfoertDokumentUnderArbeidRepository = journalfoertDokumentUnderArbeidRepository,
                mellomlagerService = mellomlagerService,
                smartEditorApiGateway = smartEditorApiGateway,
                behandlingService = behandlingService,
                kabalDocumentGateway = kabalDocumentGateway,
                applicationEventPublisher = applicationEventPublisher,
                innloggetSaksbehandlerService = innloggetSaksbehandlerService,
                dokumentService = dokumentService,
                innholdsfortegnelseService = innholdsfortegnelseService,
                safFacade = safFacade,
                dokumentMapper = dokumentMapper,
                kafkaInternalEventService = mockk(),
                saksbehandlerService = mockk(),
                meterRegistry = mockk(),
                partSearchService = mockk(),
                kodeverkService = mockk(),
                dokDistKanalService = mockk(),
                kabalJsonToPdfService = mockk(),
                tokenUtil = mockk(),
                innsynsbegjaeringTemplateId = "templateId",
                organisasjonsnummerTrygderetten = "123456789",
                activeSpringProfile = "dev",
                documentPolicyService = mockk(),
                transactionTemplate = mockk(),
                klageUnleashProxyClient = mockk(),
            )

        val behandlingId = UUID.randomUUID()
        val hovedDokument =
            OpplastetDokumentUnderArbeidAsHoveddokument(
                id = UUID.fromString("0a57804e-6da4-4e4b-9f74-33e8791dbe7e"),
                mellomlagerId = UUID.randomUUID().toString(),
                mellomlagretDate = LocalDateTime.now(),
                markertFerdig = LocalDateTime.now(),
                size = 1002,
                name = "Vedtak.pdf",
                behandlingId = behandlingId,
                dokumentType = DokumentType.BREV,
                creatorIdent = "null",
                creatorRole = KABAL_SAKSBEHANDLING,
                datoMottatt = null,
                journalfoerendeEnhetId = null,
                inngaaendeKanal = null,
            )
        dokumentUnderArbeidRepository.save(hovedDokument)
    }
}
