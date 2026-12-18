package no.nav.klage.oppgave.service

import com.ninjasquad.springmockk.MockkBean
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.dokument.domain.dokumenterunderarbeid.DokumentUnderArbeid
import no.nav.klage.dokument.domain.dokumenterunderarbeid.Language
import no.nav.klage.dokument.domain.dokumenterunderarbeid.SmartdokumentUnderArbeidAsHoveddokument
import no.nav.klage.dokument.repositories.DokumentUnderArbeidRepository
import no.nav.klage.kodeverk.DokumentType
import no.nav.klage.kodeverk.Enhet
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.PartIdType
import no.nav.klage.kodeverk.Sakstype
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.Utfall
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.hjemmel.Registreringshjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.api.mapper.BehandlingMapper
import no.nav.klage.oppgave.api.view.AvsluttGosysOppgaveInput
import no.nav.klage.oppgave.api.view.GosysOppgaveInput
import no.nav.klage.oppgave.api.view.GosysOppgaveUpdateInput
import no.nav.klage.oppgave.api.view.MedunderskriverFlowStateResponse
import no.nav.klage.oppgave.api.view.MedunderskriverWrapped
import no.nav.klage.oppgave.api.view.RolView
import no.nav.klage.oppgave.clients.arbeidoginntekt.ArbeidOgInntektClient
import no.nav.klage.oppgave.clients.ereg.EregClient
import no.nav.klage.oppgave.clients.kaka.KakaApiGateway
import no.nav.klage.oppgave.db.PostgresIntegrationTestBase
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingRole.KABAL_SAKSBEHANDLING
import no.nav.klage.oppgave.domain.behandling.BehandlingWithKantReference
import no.nav.klage.oppgave.domain.behandling.Klagebehandling
import no.nav.klage.oppgave.domain.behandling.embedded.Ferdigstilling
import no.nav.klage.oppgave.domain.behandling.embedded.Klager
import no.nav.klage.oppgave.domain.behandling.embedded.PartId
import no.nav.klage.oppgave.domain.behandling.embedded.SakenGjelder
import no.nav.klage.oppgave.domain.kafka.ExternalType
import no.nav.klage.oppgave.domain.saksbehandler.SaksbehandlerEnhet
import no.nav.klage.oppgave.exceptions.BehandlingAvsluttetException
import no.nav.klage.oppgave.exceptions.InvalidProperty
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.exceptions.SectionedValidationErrorWithDetailsException
import no.nav.klage.oppgave.exceptions.ValidationSection
import no.nav.klage.oppgave.repositories.BehandlingRepository
import no.nav.klage.oppgave.util.TokenUtil
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager
import org.springframework.context.ApplicationEventPublisher
import org.springframework.test.context.ActiveProfiles
import java.time.LocalDateTime
import java.util.Collections.emptySortedSet
import java.util.UUID

@ActiveProfiles("local")
@DataJpaTest
class BehandlingServiceTest : PostgresIntegrationTestBase() {
    @Autowired
    lateinit var testEntityManager: TestEntityManager

    @Autowired
    lateinit var behandlingRepository: BehandlingRepository

    @MockkBean(relaxed = true)
    lateinit var tilgangService: TilgangService

    @MockkBean
    lateinit var innloggetSaksbehandlerService: InnloggetSaksbehandlerService

    @MockkBean(relaxed = true)
    lateinit var applicationEventPublisher: ApplicationEventPublisher

    @MockkBean
    lateinit var personService: PersonService

    @MockkBean
    lateinit var dokumentUnderArbeidRepository: DokumentUnderArbeidRepository

    @MockkBean
    lateinit var kakaApiGateway: KakaApiGateway

    @MockkBean(relaxed = true)
    lateinit var kantService: KantService

    @MockkBean
    lateinit var dokumentService: DokumentService

    @MockkBean
    lateinit var kabalInnstillingerService: KabalInnstillingerService

    @MockkBean
    lateinit var saksbehandlerService: SaksbehandlerService

    @MockkBean
    lateinit var arbeidOgInntektClient: ArbeidOgInntektClient

    @MockkBean
    lateinit var klankeService: KlankeService

    @MockkBean
    lateinit var eregClient: EregClient

    @MockkBean
    lateinit var behandlingMapper: BehandlingMapper

    // Because of Hibernate Envers and our setup for audit logs.
    @MockkBean
    lateinit var tokenUtil: TokenUtil

    lateinit var behandlingService: BehandlingService

    private val saksbehandlerIdent = "SAKSBEHANDLER_IDENT"

    lateinit var behandlingId: UUID

    @BeforeEach
    fun setup() {
        val behandling = simpleInsert()
        behandlingId = behandling.id
        behandlingService =
            BehandlingService(
                behandlingRepository = behandlingRepository,
                tilgangService = tilgangService,
                applicationEventPublisher = applicationEventPublisher,
                kakaApiGateway = kakaApiGateway,
                kantService = kantService,
                kantActivationService = mockk(relaxed = true),
                dokumentService = dokumentService,
                dokumentUnderArbeidRepository = dokumentUnderArbeidRepository,
                kabalInnstillingerService = kabalInnstillingerService,
                innloggetSaksbehandlerService = innloggetSaksbehandlerService,
                arbeidOgInntektClient = arbeidOgInntektClient,
                klankeService = klankeService,
                eregClient = eregClient,
                saksbehandlerService = saksbehandlerService,
                behandlingMapper = behandlingMapper,
                historyService = mockk(),
                systembrukerIdent = "SYSTEMBRUKER",
                kafkaInternalEventService = mockk(relaxed = true),
                partSearchService = mockk(),
                safFacade = mockk(),
                tokenUtil = mockk(),
                gosysOppgaveService = mockk(),
                kodeverkService = mockk(),
                klageNotificationsApiClient = mockk(relaxed = true),
            )
        every { tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(behandling) } returns Unit
        every { innloggetSaksbehandlerService.getInnloggetIdent() } returns saksbehandlerIdent
        every { tilgangService.getSaksbehandlerAccessToPerson(any()) } returns TilgangService.Access(access = true, reason = "")
        every { saksbehandlerService.hasKabalOppgavestyringAlleEnheterRole(any()) } returns false
        every { behandlingMapper.mapToMedunderskriverWrapped(any()) } returns
            MedunderskriverWrapped(
                employee = null,
                modified = LocalDateTime.now(),
                flowState = FlowState.SENT,
            )
        every { behandlingMapper.mapToMedunderskriverFlowStateResponse(any()) } returns
            MedunderskriverFlowStateResponse(
                employee = null,
                modified = LocalDateTime.now(),
                flowState = FlowState.SENT,
            )
        every { kakaApiGateway.getValidationErrors(any()) } returns emptyList()
        every { kantService.getValidationErrors(any<BehandlingWithKantReference>()) } returns emptyList()
        every { dokumentUnderArbeidRepository.findByBehandlingIdAndMarkertFerdigIsNull(any()) } returns emptySortedSet()
        every { saksbehandlerService.isKROL(any()) } returns false
        every { saksbehandlerService.getNameForIdentDefaultIfNull(any()) } returns "Navn Navnesen"
        every { saksbehandlerService.getEnhetForSaksbehandler(any()) } returns SaksbehandlerEnhet(enhetId = "4295", navn = "Klageinstans")
        every { innloggetSaksbehandlerService.isROL() } returns false
        every { behandlingMapper.mapToRolView(any()) } returns
            RolView(
                employee = null,
                flowState = FlowState.NOT_SENT,
                modified = LocalDateTime.now(),
            )
    }

    @Nested
    inner class GetBehandlingForUpdate {
        @Test
        fun `getBehandlingForUpdate ok`() {
            val behandling = simpleInsert()

            assertThat(
                behandlingService.getBehandlingForUpdate(
                    behandlingId = behandling.id,
                    ignoreCheckSkrivetilgang = true,
                ),
            ).isEqualTo(behandling)
        }

        @Test
        fun `getBehandlingForUpdate sjekker skrivetilgang, fanger riktig exception`() {
            val behandling = simpleInsert()

            every { tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(behandling) }.throws(
                BehandlingAvsluttetException(""),
            )

            assertThrows<BehandlingAvsluttetException> { behandlingService.getBehandlingForUpdate(behandling.id) }
        }
    }

    @Nested
    inner class ResolvePaaanketVedtaksdatoFromPreviousBehandling {
        @Test
        fun `finner dato fra klagebehandling lenger bak i kjeden`() {
            val klagebehandling = simpleInsert(fullfoert = true)
            val anke = insertAnke(previousBehandlingId = klagebehandling.id)

            assertThat(
                behandlingService.resolvePaaanketVedtaksdatoFromPreviousBehandling(anke.previousBehandlingId),
            ).isEqualTo(klagebehandling.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate())
        }

        @Test
        fun `sirkel i previousBehandlingId-kjeden gir null i stedet for evig loekke`() {
            val first = insertAnke(previousBehandlingId = null)
            val second = insertAnke(previousBehandlingId = first.id)

            // Lukk sirkelen: first -> second -> first
            behandlingRepository.getReferenceById(first.id).previousBehandlingId = second.id
            testEntityManager.flush()
            testEntityManager.clear()

            assertThat(
                behandlingService.resolvePaaanketVedtaksdatoFromPreviousBehandling(second.previousBehandlingId),
            ).isNull()
        }
    }

    @Nested
    inner class SetMedunderskriverIdent {
//        @Test
//        fun `setMedunderskriverIdent kan sette medunderskriver til null`() {
//            behandlingService.setMedunderskriverNavIdent(
//                behandlingId = behandlingId,
//                utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
//                navIdent = null,
//            )
//
//            val output = behandlingRepository.getReferenceById(behandlingId)
//
//            assertThat(output.medunderskriver?.saksbehandlerident).isNull()
//            assertThat(output.medunderskriverHistorikk).hasSize(1)
//        }
    }

    @Nested
    inner class TilgangssjekkerISetROLIdent {
        @Test
        fun `KROL-grenen sjekker lesetilgang en gang og skrivetilgang null ganger`() {
            every { saksbehandlerService.isKROL(saksbehandlerIdent) } returns true

            behandlingService.setROLIdent(
                behandlingId = behandlingId,
                rolIdent = "ROL_IDENT",
                utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
            )

            verify(exactly = 1) { tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(any()) }
            verify(exactly = 0) { tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(any()) }
        }

        @Test
        fun `oppgavestyring-grenen avviser naar ROL ikke er sendt og utfoerende ikke er tildelt`() {
            every { saksbehandlerService.hasKabalOppgavestyringAlleEnheterRole(saksbehandlerIdent) } returns true

            assertThrows<MissingTilgangException> {
                behandlingService.setROLIdent(
                    behandlingId = behandlingId,
                    rolIdent = "ROL_IDENT",
                    utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
                )
            }

            verify(exactly = 1) { tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(any()) }
        }

        @Test
        fun `ROL som tar ledig ROL-oppgave sjekker lesetilgang en gang og skrivetilgang null ganger`() {
            val behandling = insertMedRolFlowState(FlowState.SENT)
            every { innloggetSaksbehandlerService.isROL() } returns true

            behandlingService.setROLIdent(
                behandlingId = behandling.id,
                rolIdent = "ROL_IDENT",
                utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
            )

            verify(exactly = 1) { tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(any()) }
            verify(exactly = 0) { tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(any()) }
        }

        @Test
        fun `vanlig saksbehandler sjekker lesetilgang en gang og skrivetilgang en gang`() {
            behandlingService.setROLIdent(
                behandlingId = behandlingId,
                rolIdent = "ROL_IDENT",
                utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
            )

            verify(exactly = 1) { tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(any()) }
            verify(exactly = 1) { tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(any()) }
        }

        @Test
        fun `vanlig saksbehandler uten skrivetilgang blir avvist`() {
            every { tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(any()) } throws
                MissingTilgangException("Kun tildelt saksbehandler kan endre behandlingen")

            assertThrows<MissingTilgangException> {
                behandlingService.setROLIdent(
                    behandlingId = behandlingId,
                    rolIdent = "ROL_IDENT",
                    utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
                )
            }
        }
    }

    @Nested
    inner class TilgangssjekkerISetMedunderskriverNavIdent {
        @Test
        fun `oppgavestyring-grenen avviser naar medunderskriver ikke er sendt og utfoerende ikke er tildelt`() {
            every { saksbehandlerService.hasKabalOppgavestyringAlleEnheterRole(saksbehandlerIdent) } returns true

            assertThrows<MissingTilgangException> {
                behandlingService.setMedunderskriverNavIdent(
                    behandlingId = behandlingId,
                    utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
                    navIdent = "MU_IDENT",
                )
            }

            verify(exactly = 1) { tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(any()) }
        }

        @Test
        fun `vanlig saksbehandler sjekker ikke lesetilgang i det hele tatt`() {
            behandlingService.setMedunderskriverNavIdent(
                behandlingId = behandlingId,
                utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
                navIdent = "MU_IDENT",
            )

            verify(exactly = 0) { tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(any()) }
            verify(exactly = 1) { tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(any()) }
            assertThat(
                behandlingRepository
                    .findById(behandlingId)
                    .get()
                    .medunderskriver
                    ?.enhet,
            ).isEqualTo("4295")
        }

        @Test
        fun `fjerner medunderskriverens enhet naar medunderskriver nullstilles`() {
            behandlingService.setMedunderskriverNavIdent(
                behandlingId = behandlingId,
                utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
                navIdent = "MU_IDENT",
            )
            behandlingService.setMedunderskriverNavIdent(
                behandlingId = behandlingId,
                utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
                navIdent = null,
            )

            assertThat(
                behandlingRepository
                    .findById(behandlingId)
                    .get()
                    .medunderskriver
                    ?.enhet,
            ).isNull()
        }

        @Test
        fun `vanlig saksbehandler uten skrivetilgang blir avvist`() {
            every { tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(any()) } throws
                MissingTilgangException("Kun tildelt saksbehandler kan endre behandlingen")

            assertThrows<MissingTilgangException> {
                behandlingService.setMedunderskriverNavIdent(
                    behandlingId = behandlingId,
                    utfoerendeSaksbehandlerIdent = saksbehandlerIdent,
                    navIdent = "MU_IDENT",
                )
            }
        }
    }

    private fun insertMedRolFlowState(flowState: FlowState): Behandling {
        val behandling = simpleInsert()
        behandling.rolFlowState = flowState
        behandlingRepository.save(behandling)

        testEntityManager.flush()
        testEntityManager.clear()

        return behandling
    }

    // TODO fix
    @Nested
    inner class SwitchMedunderskriverFlowState {
//        @Test
//        fun `switchMedunderskriverFlowState gir forventet feil når bruker er saksbehandler og medunderskriver ikke er satt`() {
//            assertThrows<BehandlingManglerMedunderskriverException> {
//                behandlingService.switchMedunderskriverFlowState(
//                    behandlingId,
//                    saksbehandlerIdent
//                )
//            }
//        }

//        @Test
//        fun `switchMedunderskriverFlowState gir forventet status når bruker er saksbehandler og medunderskriver er satt`() {
//            behandlingService.setMedunderskriverFlowState(
//                behandlingId,
//                MEDUNDERSKRIVER_IDENT,
//                saksbehandlerIdent
//            )
//
//            behandlingService.switchMedunderskriverFlowState(
//                behandlingId,
//                saksbehandlerIdent
//            )
//
//            val output = behandlingRepository.getReferenceById(behandlingId)
//            assertThat(output.medunderskriverFlowState).isEqualTo(FlowState.SENT)
//        }

//        @Test
//        fun `switchMedunderskriverFlowState gir forventet status når bruker er medunderskriver`() {
//            every { innloggetSaksbehandlerService.getInnloggetIdent() } returns MEDUNDERSKRIVER_IDENT
//
//            behandlingService.setMedunderskriverFlowState(
//                behandlingId,
//                MEDUNDERSKRIVER_IDENT,
//                saksbehandlerIdent,
//                FlowState.SENT,
//            )
//
//            behandlingService.switchMedunderskriverFlowState(
//                behandlingId,
//                MEDUNDERSKRIVER_IDENT
//            )
//
//            val output = behandlingRepository.getReferenceById(behandlingId)
//
//            assertThat(output.medunderskriverFlowState).isEqualTo(FlowState.RETURNED)
//        }

//        @Test
//        fun `flere kall til switchMedunderskriverFlowState fra saksbehandler er idempotent`() {
//            behandlingService.setMedunderskriverFlowState(
//                behandlingId,
//                MEDUNDERSKRIVER_IDENT,
//                saksbehandlerIdent
//            )
//
//            behandlingService.switchMedunderskriverFlowState(
//                behandlingId,
//                saksbehandlerIdent
//            )
//
//            behandlingService.switchMedunderskriverFlowState(
//                behandlingId,
//                saksbehandlerIdent
//            )
//
//            val output = behandlingRepository.getReferenceById(behandlingId)
//
//            assertThat(output.medunderskriverFlowState).isEqualTo(FlowState.SENT)
//        }
//
//        @Test
//        fun `flere kall til switchMedunderskriverFlowState fra medunderskriver er idempotent`() {
//            every { innloggetSaksbehandlerService.getInnloggetIdent() } returns MEDUNDERSKRIVER_IDENT
//
//            behandlingService.setMedunderskriverFlowState(
//                behandlingId,
//                MEDUNDERSKRIVER_IDENT,
//                saksbehandlerIdent,
//                FlowState.SENT,
//            )
//
//            behandlingService.switchMedunderskriverFlowState(
//                behandlingId,
//                MEDUNDERSKRIVER_IDENT
//            )
//
//            behandlingService.switchMedunderskriverFlowState(
//                behandlingId,
//                MEDUNDERSKRIVER_IDENT
//            )
//
//            val output = behandlingRepository.getReferenceById(behandlingId)
//
//            assertThat(output.medunderskriverFlowState).isEqualTo(FlowState.RETURNED)
//        }
    }

    @Test
    fun `Forsøk på ferdigstilling av behandling som allerede er avsluttet av saksbehandler skal ikke lykkes`() {
        val behandling = simpleInsert(fullfoert = true)
        every { tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(behandling) } returns Unit

        assertThrows<BehandlingAvsluttetException> {
            behandlingService.ferdigstillBehandling(
                behandlingId = behandling.id,
                innloggetIdent = saksbehandlerIdent,
                gosysOppgaveInput = null,
                nyBehandlingEtterTROpphevet = false,
            )
        }
    }

    @Nested
    inner class ValidateBehandlingBeforeFinalize {
        @Test
        fun `Forsøk på avslutting av behandling som har uferdige dokumenter skal ikke lykkes`() {
            val behandling = simpleInsert()
            every { dokumentUnderArbeidRepository.findByBehandlingIdAndMarkertFerdigIsNull(any()) } returns
                sortedSetOf(
                    SmartdokumentUnderArbeidAsHoveddokument(
                        mellomlagerId = "",
                        mellomlagretDate = LocalDateTime.now(),
                        size = 0,
                        name = "",
                        smartEditorId = UUID.randomUUID(),
                        smartEditorTemplateId = "null",
                        behandlingId = UUID.randomUUID(),
                        dokumentType = DokumentType.VEDTAK,
                        markertFerdig = null,
                        ferdigstilt = null,
                        dokumentEnhetId = null,
                        creatorIdent = "null",
                        creatorRole = KABAL_SAKSBEHANDLING,
                        journalfoerendeEnhetId = null,
                        language = Language.NB,
                        mellomlagretVersion = null,
                    ),
                )

            assertThrows<SectionedValidationErrorWithDetailsException> {
                behandlingService.validateBehandlingBeforeFinalize(
                    behandlingId = behandling.id,
                    nyBehandlingEtterTROpphevet = false,
                )
            }
        }

        @Test
        fun `Forsøk på avslutting av behandling som ikke har utfall skal ikke lykkes`() {
            val behandling = simpleInsert(fullfoert = false, utfall = false)

            assertThrows<SectionedValidationErrorWithDetailsException> {
                behandlingService.validateBehandlingBeforeFinalize(
                    behandlingId = behandling.id,
                    nyBehandlingEtterTROpphevet = false,
                )
            }
        }

        @Test
        fun `Forsøk på avslutting av behandling som ikke har hjemler skal ikke lykkes`() {
            val behandling =
                simpleInsert(fullfoert = false, utfall = true, hjemler = false)

            assertThrows<SectionedValidationErrorWithDetailsException> {
                behandlingService.validateBehandlingBeforeFinalize(
                    behandlingId = behandling.id,
                    nyBehandlingEtterTROpphevet = false,
                )
            }
        }

        @Test
        fun `Forsøk på avslutting av behandling som er trukket og som ikke har hjemler skal lykkes`() {
            val behandling =
                simpleInsert(
                    fullfoert = false,
                    utfall = true,
                    hjemler = false,
                    trukket = true,
                )

            behandlingService.validateBehandlingBeforeFinalize(
                behandlingId = behandling.id,
                nyBehandlingEtterTROpphevet = false,
            )
        }
    }

    @Nested
    inner class Feilregistrering {
        @ParameterizedTest
        @ValueSource(booleans = [false, true])
        fun `active documents prevent feilregistrering before any changes`(external: Boolean) {
            val behandling = behandlingRepository.findById(behandlingId).get()
            val originalModified = behandling.modified
            val originalUtfall = behandling.utfall
            val originalHjemler = behandling.registreringshjemler.toSet()
            every { dokumentUnderArbeidRepository.findByBehandlingIdAndMarkertFerdigIsNull(behandlingId) } returns
                setOf(mockk<DokumentUnderArbeid>())

            val exception = assertThrows<SectionedValidationErrorWithDetailsException> { feilregistrer(external) }

            assertThat(exception.sections).containsExactly(
                ValidationSection(
                    section = "dokumenter",
                    properties =
                        listOf(
                            InvalidProperty(
                                field = "underArbeid",
                                reason = "Ferdigstill eller slett alle dokumenter under arbeid.",
                            ),
                        ),
                ),
            )
            assertThat(behandling.feilregistrering).isNull()
            assertThat(behandling.modified).isEqualTo(originalModified)
            assertThat(behandling.utfall).isEqualTo(originalUtfall)
            assertThat(behandling.registreringshjemler).containsExactlyInAnyOrderElementsOf(originalHjemler)
            verify(exactly = 0) { applicationEventPublisher.publishEvent(any()) }
            verify(exactly = 0) {
                kakaApiGateway.deleteKvalitetsvurdering(
                    kvalitetsvurderingId = any(),
                    kvalitetsvurderingVersion = any(),
                )
            }
        }

        @ParameterizedTest
        @ValueSource(booleans = [false, true])
        fun `feilregistrering succeeds without active documents`(external: Boolean) {
            every {
                kakaApiGateway.deleteKvalitetsvurdering(
                    kvalitetsvurderingId = any(),
                    kvalitetsvurderingVersion = any(),
                )
            } returns Unit
            every { kakaApiGateway.createKvalitetsvurdering(any()).kvalitetsvurderingId } returns UUID.randomUUID()

            feilregistrer(external)

            val behandling = behandlingRepository.findById(behandlingId).get()
            assertThat(behandling.feilregistrering?.reason).isEqualTo("Feilregistrert sak")
            assertThat(behandling.feilregistrering?.navIdent).isEqualTo(saksbehandlerIdent)
            verify(exactly = 1) { dokumentUnderArbeidRepository.findByBehandlingIdAndMarkertFerdigIsNull(behandlingId) }
            if (external) {
                verify(exactly = 0) { tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(any()) }
            } else {
                verify(atLeast = 1) { tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(behandling) }
            }
        }

        @Test
        fun `missing read access prevents internal feilregistrering`() {
            every { tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(any()) } throws
                MissingTilgangException("Access denied")

            assertThrows<MissingTilgangException> { feilregistrer(external = false) }

            assertThat(behandlingRepository.findById(behandlingId).get().feilregistrering).isNull()
            verify(exactly = 0) { applicationEventPublisher.publishEvent(any()) }
        }

        @Test
        fun `preflight validation succeeds without active documents`() {
            behandlingService.validateFeilregistrering(behandlingId)
        }

        private fun feilregistrer(external: Boolean) {
            if (external) {
                every { innloggetSaksbehandlerService.getInnloggetIdent() } throws
                    IllegalStateException("No logged-in user for client credentials")
                every { tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(any()) } throws
                    IllegalStateException("An on-behalf-of token is required")
                behandlingService.feilregistrer(
                    type = ExternalType.KLAGE,
                    reason = "Feilregistrert sak",
                    fagsystem = Fagsystem.K9,
                    navIdent = saksbehandlerIdent,
                    kildereferanse = behandlingRepository.findById(behandlingId).get().kildeReferanse,
                )
            } else {
                behandlingService.feilregistrer(
                    behandlingId = behandlingId,
                    reason = "Feilregistrert sak",
                    fagsystem = Fagsystem.K9,
                )
            }
        }
    }

    @Test
    fun `Ferdigstill behandling med både ignoreGosysOppgave og gosysOppgaveUpdateInput gir feil`() {
        assertThrows<SectionedValidationErrorWithDetailsException> {
            behandlingService.ferdigstillBehandling(
                behandlingId = UUID.randomUUID(),
                innloggetIdent = saksbehandlerIdent,
                gosysOppgaveInput =
                    GosysOppgaveInput(
                        gosysOppgaveUpdate =
                            GosysOppgaveUpdateInput(
                                tildeltEnhet = Enhet.E0119.id,
                                mappeId = 123,
                                kommentar = "Kommentar",
                            ),
                        ignoreGosysOppgave = true,
                    ),
                nyBehandlingEtterTROpphevet = false,
            )
        }
    }

    @Test
    fun `Ferdigstill behandling med både avsluttGosysOppgave og ignoreGosysOppgave gir feil`() {
        assertThrows<SectionedValidationErrorWithDetailsException> {
            behandlingService.ferdigstillBehandling(
                behandlingId = UUID.randomUUID(),
                innloggetIdent = saksbehandlerIdent,
                gosysOppgaveInput =
                    GosysOppgaveInput(
                        gosysOppgaveUpdate = null,
                        ignoreGosysOppgave = true,
                        avsluttGosysOppgave = AvsluttGosysOppgaveInput(kommentar = "Kommentar"),
                    ),
                nyBehandlingEtterTROpphevet = false,
            )
        }
    }

    @Test
    fun `Ferdigstill behandling med både avsluttGosysOppgave og gosysOppgaveUpdateInput gir feil`() {
        assertThrows<SectionedValidationErrorWithDetailsException> {
            behandlingService.ferdigstillBehandling(
                behandlingId = UUID.randomUUID(),
                innloggetIdent = saksbehandlerIdent,
                gosysOppgaveInput =
                    GosysOppgaveInput(
                        gosysOppgaveUpdate =
                            GosysOppgaveUpdateInput(
                                tildeltEnhet = Enhet.E0119.id,
                                mappeId = 123,
                                kommentar = "Kommentar",
                            ),
                        ignoreGosysOppgave = null,
                        avsluttGosysOppgave = AvsluttGosysOppgaveInput(kommentar = "Kommentar"),
                    ),
                nyBehandlingEtterTROpphevet = false,
            )
        }
    }

    @Test
    fun `Ferdigstill behandling med avsluttGosysOppgave uten kommentar gir feil`() {
        assertThrows<SectionedValidationErrorWithDetailsException> {
            behandlingService.ferdigstillBehandling(
                behandlingId = UUID.randomUUID(),
                innloggetIdent = saksbehandlerIdent,
                gosysOppgaveInput =
                    GosysOppgaveInput(
                        gosysOppgaveUpdate = null,
                        ignoreGosysOppgave = null,
                        avsluttGosysOppgave = AvsluttGosysOppgaveInput(kommentar = "  "),
                    ),
                nyBehandlingEtterTROpphevet = false,
            )
        }
    }

    private fun simpleInsert(
        fullfoert: Boolean = false,
        utfall: Boolean = true,
        hjemler: Boolean = true,
        trukket: Boolean = false,
    ): Behandling {
        val now = LocalDateTime.now()

        val ferdigstilling =
            Ferdigstilling(
                avsluttet = now,
                avsluttetAvSaksbehandler = now,
                navIdent = "navIdent",
                navn = "navn",
            )

        val behandling =
            Klagebehandling(
                klager =
                    Klager(
                        id = UUID.randomUUID(),
                        partId = PartId(type = PartIdType.PERSON, value = "23452354"),
                    ),
                sakenGjelder =
                    SakenGjelder(
                        id = UUID.randomUUID(),
                        partId = PartId(type = PartIdType.PERSON, value = "23452354"),
                    ),
                prosessfullmektig = null,
                ytelse = Ytelse.OMS_OMP,
                type = Type.KLAGE,
                frist = now.toLocalDate(),
                hjemler =
                    if (hjemler) {
                        mutableSetOf(
                            Hjemmel.FTRL_8_7,
                        )
                    } else {
                        mutableSetOf()
                    },
                created = now,
                mottattKlageinstans = now,
                fagsystem = Fagsystem.K9,
                fagsakId = "123",
                sakstype = Sakstype.FAGSAK,
                arkivsaksnummer = null,
                kildeReferanse = UUID.randomUUID().toString(),
                mottattVedtaksinstans = now.toLocalDate(),
                avsenderEnhetFoersteinstans = "enhet",
                kakaKvalitetsvurderingId = UUID.randomUUID(),
                kakaKvalitetsvurderingVersion = 2,
                utfall =
                    when {
                        trukket -> Utfall.TRUKKET
                        utfall -> Utfall.AVVIST
                        else -> null
                    },
                extraUtfallSet =
                    when {
                        trukket -> setOf(Utfall.TRUKKET)
                        utfall -> setOf(Utfall.AVVIST)
                        else -> emptySet()
                    },
                registreringshjemler =
                    if (hjemler) {
                        mutableSetOf(
                            Registreringshjemmel.ANDRE_TRYGDEAVTALER,
                        )
                    } else {
                        mutableSetOf()
                    },
                ferdigstilling = if (fullfoert) ferdigstilling else null,
                previousSaksbehandlerident = "C78901",
                gosysOppgaveId = null,
                varsletBehandlingstid = null,
                forlengetBehandlingstidDraft = null,
                gosysOppgaveRequired = false,
                initiatingSystem = Behandling.InitiatingSystem.KABAL,
                previousBehandlingId = null,
            )

        behandlingRepository.save(behandling)

        testEntityManager.flush()
        testEntityManager.clear()

        return behandling
    }

    private fun insertAnke(previousBehandlingId: UUID?): Behandling {
        val now = LocalDateTime.now()

        val behandling =
            AnkebehandlingEtter2027(
                kantReference = UUID.randomUUID(),
                kakaKvalitetsvurderingId = UUID.randomUUID(),
                kakaKvalitetsvurderingVersion = 3,
                paaanketVedtaksdato = null,
                trygderettenSaksnummer = "TR-123",
                klageBehandlendeEnhet = "enhet",
                previousBehandlingId = previousBehandlingId,
                klager =
                    Klager(
                        id = UUID.randomUUID(),
                        partId = PartId(type = PartIdType.PERSON, value = "23452354"),
                    ),
                sakenGjelder =
                    SakenGjelder(
                        id = UUID.randomUUID(),
                        partId = PartId(type = PartIdType.PERSON, value = "23452354"),
                    ),
                prosessfullmektig = null,
                ytelse = Ytelse.OMS_OMP,
                type = Type.ANKE_ETTER_2027,
                kildeReferanse = "abc",
                fagsystem = Fagsystem.K9,
                fagsakId = "123",
                sakstype = Sakstype.FAGSAK,
                arkivsaksnummer = null,
                mottattKlageinstans = now,
                frist = now.toLocalDate(),
                previousSaksbehandlerident = "C78901",
                gosysOppgaveId = null,
                gosysOppgaveRequired = false,
                initiatingSystem = Behandling.InitiatingSystem.KABAL,
            )

        behandlingRepository.save(behandling)

        testEntityManager.flush()
        testEntityManager.clear()

        return behandling
    }
}
