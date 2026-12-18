package no.nav.klage.oppgave.api.mapper

import com.ninjasquad.springmockk.MockkBean
import io.mockk.every
import io.mockk.mockk
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.PartIdType
import no.nav.klage.kodeverk.Sakstype
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.api.view.BehandlingDetaljerView
import no.nav.klage.oppgave.clients.ereg.EregClient
import no.nav.klage.oppgave.clients.kabaldocument.KabalDocumentGateway
import no.nav.klage.oppgave.clients.klagelookup.KlageLookupGateway
import no.nav.klage.oppgave.clients.krrproxy.KrrProxyClient
import no.nav.klage.oppgave.clients.norg2.Norg2Client
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingITrygderetten
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Klagebehandling
import no.nav.klage.oppgave.domain.behandling.embedded.Klager
import no.nav.klage.oppgave.domain.behandling.embedded.MedunderskriverTildeling
import no.nav.klage.oppgave.domain.behandling.embedded.PartId
import no.nav.klage.oppgave.domain.behandling.embedded.SakenGjelder
import no.nav.klage.oppgave.domain.person.Person
import no.nav.klage.oppgave.domain.representasjon.Representasjonsforhold
import no.nav.klage.oppgave.repositories.PersonProtectionRepository
import no.nav.klage.oppgave.repositories.SakPersongalleriRepository
import no.nav.klage.oppgave.service.DokDistKanalService
import no.nav.klage.oppgave.service.GosysOppgaveService
import no.nav.klage.oppgave.service.KodeverkService
import no.nav.klage.oppgave.service.PersonService
import no.nav.klage.oppgave.service.SaksbehandlerService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@ActiveProfiles("local")
@SpringBootTest(classes = [BehandlingMapper::class])
class BehandlingMapperTest {
    @MockkBean
    lateinit var personService: PersonService

    @MockkBean
    lateinit var norg2Client: Norg2Client

    @MockkBean
    lateinit var eregClient: EregClient

    @MockkBean
    lateinit var saksbehandlerService: SaksbehandlerService

    @MockkBean
    lateinit var kabalDocumentGateway: KabalDocumentGateway

    @MockkBean
    lateinit var krrProxyClient: KrrProxyClient

    @MockkBean
    lateinit var kodeverkService: KodeverkService

    @MockkBean
    lateinit var klageLookupGateway: KlageLookupGateway

    @MockkBean
    lateinit var dokDistKanalService: DokDistKanalService

    @MockkBean
    lateinit var gosysOppgaveService: GosysOppgaveService

    @MockkBean
    lateinit var sakPersongalleriRepository: SakPersongalleriRepository

    @MockkBean
    lateinit var personProtectionRepository: PersonProtectionRepository

    @Autowired
    lateinit var behandlingMapper: BehandlingMapper

    private val fnr = "FNR"
    private val medunderskriverIdent = "MEDUNDERSKRIVER_IDENT"
    private val medunderskriverNavn = "MEDUNDERSKRIVER_NAVN"

    @Test
    fun `mapToMedunderskriverWrapped og mapToMedunderskriverFlowStateView gir forventet resultat når medunderskriver og medunderskriverFlowState ikke er satt`() {
        val klagebehandling = getKlagebehandling()
        val viewResult = behandlingMapper.mapToMedunderskriverWrapped(klagebehandling)
        val flytViewResult = behandlingMapper.mapToMedunderskriverFlowStateView(klagebehandling)

        assertThat(viewResult.employee).isNull()
        assertThat(flytViewResult.flowState).isEqualTo(FlowState.NOT_SENT)
    }

    @Test
    fun `mapToMedunderskriverWrapped og mapToMedunderskriverFlowStateView gir forventet resultat når medunderskriver og medunderskriverFlowState er satt`() {
        val klagebehandling = getKlagebehandlingWithMedunderskriver()
        every { saksbehandlerService.getNameForIdentDefaultIfNull(any()) } returns medunderskriverNavn

        val viewResult = behandlingMapper.mapToMedunderskriverWrapped(klagebehandling)
        val flytViewResult = behandlingMapper.mapToMedunderskriverFlowStateView(klagebehandling)

        assertThat(viewResult.employee?.navIdent).isEqualTo(medunderskriverIdent)
        assertThat(flytViewResult.flowState).isEqualTo(FlowState.SENT)
    }

    @Test
    fun `mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView maps optional saksnummer for AnkeITrygderettenFoer2027`() {
        assertTrygderettenSaksnummerIsMapped(
            behandling = createAnkeITrygderettenbehandlingFoer2027("2026123"),
            expectedSaksnummer = "2026123",
        )
        assertTrygderettenSaksnummerIsMapped(behandling = createAnkeITrygderettenbehandlingFoer2027(null), expectedSaksnummer = null)
    }

    @Test
    fun `mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView maps optional saksnummer for GjenopptakITrygderettenbehandlingFoer2027`() {
        assertTrygderettenSaksnummerIsMapped(
            behandling = createGjenopptakITrygderettenbehandlingFoer2027("2026124"),
            expectedSaksnummer = "2026124",
        )
        assertTrygderettenSaksnummerIsMapped(behandling = createGjenopptakITrygderettenbehandlingFoer2027(null), expectedSaksnummer = null)
    }

    @Test
    fun `mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView retains mandatory post-2027 saksnummer`() {
        val kantReference = UUID.fromString("60000000-0000-0000-0000-000000000001")
        assertTrygderettenSaksnummerIsMapped(
            behandling = createAnkeITrygderettenbehandlingEtter2027(kantReference),
            expectedSaksnummer = "2027123",
        )
    }

    @Test
    fun `maps Kant reference for all post-2027 anke and gjenopptak types`() {
        val kantReference = UUID.fromString("60000000-0000-0000-0000-000000000002")
        stubMappingDependencies()

        assertKantReference(
            view =
                behandlingMapper.mapAnkebehandlingEtter2027ToBehandlingDetaljerView(
                    ankebehandling = createAnkebehandlingEtter2027(kantReference),
                    person = testPerson,
                ),
            expectedKantReference = kantReference,
        )
        assertKantReference(
            view =
                behandlingMapper.mapGjenopptaksbehandlingEtter2027ToBehandlingDetaljerView(
                    gjenopptaksbehandling = createGjenopptaksbehandlingEtter2027(kantReference),
                    person = testPerson,
                ),
            expectedKantReference = kantReference,
        )
        assertKantReference(
            view =
                behandlingMapper.mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView(
                    behandling = createAnkeITrygderettenbehandlingEtter2027(kantReference),
                    person = testPerson,
                ),
            expectedKantReference = kantReference,
        )
        assertKantReference(
            view =
                behandlingMapper.mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView(
                    behandling = createGjenopptakITrygderettenbehandlingEtter2027(kantReference),
                    person = testPerson,
                ),
            expectedKantReference = kantReference,
        )
    }

    @Test
    fun `maps optional Kant references for all legacy anke and gjenopptak types`() {
        val kantReference = UUID.fromString("60000000-0000-0000-0000-000000000003")
        stubMappingDependencies()

        listOf(
            behandlingMapper.mapAnkebehandlingFoer2027ToBehandlingDetaljerView(
                ankebehandling = createAnkebehandlingFoer2027(kantReference),
                person = testPerson,
            ) to kantReference,
            behandlingMapper.mapAnkebehandlingFoer2027ToBehandlingDetaljerView(
                ankebehandling = createAnkebehandlingFoer2027(null),
                person = testPerson,
            ) to null,
            behandlingMapper.mapGjenopptaksbehandlingFoer2027ToBehandlingDetaljerView(
                gjenopptaksbehandling = createGjenopptaksbehandlingFoer2027(kantReference),
                person = testPerson,
            ) to kantReference,
            behandlingMapper.mapGjenopptaksbehandlingFoer2027ToBehandlingDetaljerView(
                gjenopptaksbehandling = createGjenopptaksbehandlingFoer2027(null),
                person = testPerson,
            ) to null,
            behandlingMapper.mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView(
                behandling = createAnkeITrygderettenbehandlingFoer2027(trygderettenSaksnummer = "2026123", kantReference = kantReference),
                person = testPerson,
            ) to kantReference,
            behandlingMapper.mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView(
                behandling = createAnkeITrygderettenbehandlingFoer2027(trygderettenSaksnummer = "2026123", kantReference = null),
                person = testPerson,
            ) to null,
            behandlingMapper.mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView(
                behandling =
                    createGjenopptakITrygderettenbehandlingFoer2027(
                        trygderettenSaksnummer = "2026124",
                        kantReference = kantReference,
                    ),
                person = testPerson,
            ) to kantReference,
            behandlingMapper.mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView(
                behandling = createGjenopptakITrygderettenbehandlingFoer2027(trygderettenSaksnummer = "2026124", kantReference = null),
                person = testPerson,
            ) to null,
        ).forEach { (view, expectedKantReference) ->
            assertKantReference(view, expectedKantReference)
        }
    }

    @Test
    fun `maps only Kant reference when both Kant and Kaka references are set for legacy anke and gjenopptak`() {
        val kantReference = UUID.fromString("60000000-0000-0000-0000-000000000004")
        val kakaReferenceId = UUID.fromString("60000000-0000-0000-0000-000000000005")
        stubMappingDependencies()

        val ankebehandlingWithBothReferences = createAnkebehandlingFoer2027(kantReference, kakaReferenceId)
        val gjenopptaksbehandlingWithBothReferences = createGjenopptaksbehandlingFoer2027(kantReference, kakaReferenceId)
        val bothReferenceViews =
            listOf(
                behandlingMapper.mapAnkebehandlingFoer2027ToBehandlingDetaljerView(
                    ankebehandling = ankebehandlingWithBothReferences,
                    person = testPerson,
                ),
                behandlingMapper.mapGjenopptaksbehandlingFoer2027ToBehandlingDetaljerView(
                    gjenopptaksbehandling = gjenopptaksbehandlingWithBothReferences,
                    person = testPerson,
                ),
            )

        bothReferenceViews.forEach { view ->
            assertThat(view.kvalitetsvurderingReference).isNull()
            assertKantReference(view = view, expectedKantReference = kantReference)
            assertThat(jacksonObjectMapper().writeValueAsString(view))
                .contains("\"kvalitetsvurderingReference\":null")
        }
        assertThat(ankebehandlingWithBothReferences.kakaKvalitetsvurderingId).isEqualTo(kakaReferenceId)
        assertThat(gjenopptaksbehandlingWithBothReferences.kakaKvalitetsvurderingId).isEqualTo(kakaReferenceId)

        val kakaOnlyViews =
            listOf(
                behandlingMapper.mapAnkebehandlingFoer2027ToBehandlingDetaljerView(
                    ankebehandling =
                        createAnkebehandlingFoer2027(
                            kantReference = null,
                            kakaReferenceId = kakaReferenceId,
                        ),
                    person = testPerson,
                ),
                behandlingMapper.mapGjenopptaksbehandlingFoer2027ToBehandlingDetaljerView(
                    gjenopptaksbehandling =
                        createGjenopptaksbehandlingFoer2027(
                            kantReference = null,
                            kakaReferenceId = kakaReferenceId,
                        ),
                    person = testPerson,
                ),
            )

        kakaOnlyViews.forEach { view ->
            assertThat(view.kvalitetsvurderingReference?.id).isEqualTo(kakaReferenceId)
            assertKantReference(view = view, expectedKantReference = null)
        }
    }

    private fun assertTrygderettenSaksnummerIsMapped(
        behandling: BehandlingITrygderetten,
        expectedSaksnummer: String?,
    ) {
        stubMappingDependencies()

        val view =
            behandlingMapper.mapBehandlingITrygderettenbehandlingToBehandlingDetaljerView(
                behandling = behandling,
                person = testPerson,
            )

        assertThat(view.trygderettenSaksnummer).isEqualTo(expectedSaksnummer)
    }

    private fun stubMappingDependencies() {
        every { personService.getPerson(fnr) } returns testPerson
        every { krrProxyClient.getDigitalKontaktinformasjonForFnrOnBehalfOf(fnr) } returns null
        every { klageLookupGateway.getAddressForPerson(fnr) } returns null
        every { klageLookupGateway.getRepresentasjonsforhold(fnr) } returns
            Representasjonsforhold(fullmakt = emptyList(), vergemaal = emptyList())
        every { norg2Client.fetchEnhet(any()) } returns mockk(relaxed = true)
    }

    private fun assertKantReference(
        view: BehandlingDetaljerView,
        expectedKantReference: UUID?,
    ) {
        assertThat(view.kantReference).isEqualTo(expectedKantReference)
        val json = jacksonObjectMapper().writeValueAsString(view)
        if (expectedKantReference == null) {
            assertThat(json).contains("\"kantReference\":null")
        } else {
            assertThat(view.kvalitetsvurderingReference).isNull()
            assertThat(json).contains("\"kantReference\":\"$expectedKantReference\"")
        }
    }

    private val testPerson =
        Person(
            foedselsnr = fnr,
            fornavn = "Test",
            mellomnavn = null,
            etternavn = "Person",
            sammensattNavn = "Test Person",
            kjoenn = null,
            doed = null,
            strengtFortrolig = false,
            strengtFortroligUtland = false,
            fortrolig = false,
            egenAnsatt = false,
            vergemaalEllerFremtidsfullmakt = false,
            sikkerhetstiltak = null,
            falskId = false,
        )

    private fun createAnkeITrygderettenbehandlingFoer2027(
        trygderettenSaksnummer: String?,
        kantReference: UUID? = null,
    ) = AnkeITrygderettenbehandlingFoer2027(
        sendtTilTrygderetten = LocalDateTime.of(2026, 1, 1, 0, 0),
        trygderettenSaksnummer = trygderettenSaksnummer,
        kantReference = kantReference,
        klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
        sakenGjelder =
            SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
        prosessfullmektig = null,
        ytelse = Ytelse.OMS_OMP,
        type = Type.ANKE_I_TRYGDERETTEN_FOER_2027,
        kildeReferanse = "test-reference",
        fagsystem = Fagsystem.AO01,
        fagsakId = null,
        sakstype = Sakstype.GENERELL_SAK,
        arkivsaksnummer = "TEST-123",
        mottattKlageinstans = LocalDateTime.of(2026, 1, 1, 0, 0),
        previousSaksbehandlerident = null,
        gosysOppgaveId = null,
        gosysOppgaveRequired = false,
        initiatingSystem = Behandling.InitiatingSystem.KABAL,
        previousBehandlingId = null,
    )

    private fun createAnkebehandlingFoer2027(
        kantReference: UUID?,
        kakaReferenceId: UUID? = null,
    ) = AnkebehandlingFoer2027(
        klageBehandlendeEnhet = "4219",
        kakaKvalitetsvurderingId = kakaReferenceId,
        kakaKvalitetsvurderingVersion = 2,
        varsletBehandlingstid = null,
        forlengetBehandlingstidDraft = null,
        kantReference = kantReference,
        previousBehandlingId = null,
        klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
        sakenGjelder = SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
        prosessfullmektig = null,
        ytelse = Ytelse.OMS_OMP,
        type = Type.ANKE_FOER_2027,
        kildeReferanse = "test-reference",
        fagsystem = Fagsystem.AO01,
        fagsakId = "TEST-123",
        sakstype = Sakstype.GENERELL_SAK,
        arkivsaksnummer = "TEST-123",
        mottattKlageinstans = LocalDateTime.of(2026, 1, 1, 0, 0),
        frist = LocalDate.of(2026, 4, 1),
        previousSaksbehandlerident = null,
        gosysOppgaveId = null,
        gosysOppgaveRequired = false,
        initiatingSystem = Behandling.InitiatingSystem.KABAL,
    )

    private fun createGjenopptaksbehandlingFoer2027(
        kantReference: UUID?,
        kakaReferenceId: UUID? = null,
    ) = GjenopptaksbehandlingFoer2027(
        klageBehandlendeEnhet = "4219",
        kantReference = kantReference,
        kakaKvalitetsvurderingId = kakaReferenceId,
        kakaKvalitetsvurderingVersion = 2,
        varsletBehandlingstid = null,
        forlengetBehandlingstidDraft = null,
        previousBehandlingId = null,
        klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
        sakenGjelder = SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
        prosessfullmektig = null,
        ytelse = Ytelse.OMS_OMP,
        type = Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
        kildeReferanse = "test-reference",
        fagsystem = Fagsystem.AO01,
        fagsakId = "TEST-123",
        sakstype = Sakstype.GENERELL_SAK,
        arkivsaksnummer = "TEST-123",
        mottattKlageinstans = LocalDateTime.of(2026, 1, 1, 0, 0),
        frist = LocalDate.of(2026, 4, 1),
        previousSaksbehandlerident = null,
        gosysOppgaveId = null,
        gosysOppgaveRequired = false,
        initiatingSystem = Behandling.InitiatingSystem.KABAL,
    )

    private fun createGjenopptakITrygderettenbehandlingFoer2027(
        trygderettenSaksnummer: String?,
        kantReference: UUID? = null,
    ) = GjenopptakITrygderettenbehandlingFoer2027(
        sendtTilTrygderetten = LocalDateTime.of(2026, 1, 1, 0, 0),
        trygderettenSaksnummer = trygderettenSaksnummer,
        kantReference = kantReference,
        klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
        sakenGjelder =
            SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
        prosessfullmektig = null,
        ytelse = Ytelse.OMS_OMP,
        type = Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
        kildeReferanse = "test-reference",
        fagsystem = Fagsystem.AO01,
        fagsakId = null,
        sakstype = Sakstype.GENERELL_SAK,
        arkivsaksnummer = "TEST-123",
        mottattKlageinstans = LocalDateTime.of(2026, 1, 1, 0, 0),
        previousSaksbehandlerident = null,
        gosysOppgaveId = null,
        gosysOppgaveRequired = false,
        initiatingSystem = Behandling.InitiatingSystem.KABAL,
        previousBehandlingId = null,
    )

    private fun createAnkeITrygderettenbehandlingEtter2027(kantReference: UUID = UUID.randomUUID()) =
        AnkeITrygderettenbehandlingEtter2027(
            kantReference = kantReference,
            sendtTilTrygderetten = LocalDateTime.of(2027, 1, 1, 0, 0),
            trygderettenSaksnummer = "2027123",
            klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
            sakenGjelder =
                SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
            prosessfullmektig = null,
            ytelse = Ytelse.OMS_OMP,
            type = Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
            kildeReferanse = "test-reference",
            fagsystem = Fagsystem.AO01,
            fagsakId = null,
            sakstype = Sakstype.GENERELL_SAK,
            arkivsaksnummer = "TEST-123",
            mottattKlageinstans = LocalDateTime.of(2027, 1, 1, 0, 0),
            previousSaksbehandlerident = null,
            gosysOppgaveId = null,
            gosysOppgaveRequired = false,
            initiatingSystem = Behandling.InitiatingSystem.KABAL,
            previousBehandlingId = null,
        )

    private fun createAnkebehandlingEtter2027(kantReference: UUID) =
        AnkebehandlingEtter2027(
            kantReference = kantReference,
            kakaKvalitetsvurderingId = UUID.randomUUID(),
            kakaKvalitetsvurderingVersion = 3,
            trygderettenSaksnummer = "2027125",
            klageBehandlendeEnhet = "4219",
            previousBehandlingId = null,
            klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
            sakenGjelder =
                SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
            prosessfullmektig = null,
            ytelse = Ytelse.OMS_OMP,
            type = Type.ANKE_ETTER_2027,
            kildeReferanse = "test-reference",
            fagsystem = Fagsystem.AO01,
            fagsakId = "TEST-123",
            sakstype = Sakstype.GENERELL_SAK,
            arkivsaksnummer = "TEST-123",
            mottattKlageinstans = LocalDateTime.of(2027, 1, 1, 0, 0),
            frist = LocalDate.of(2027, 4, 1),
            feilregistrering = null,
            ferdigstilling = null,
            previousSaksbehandlerident = null,
            gosysOppgaveId = null,
            gosysOppgaveRequired = false,
            initiatingSystem = Behandling.InitiatingSystem.KABAL,
        )

    private fun createGjenopptaksbehandlingEtter2027(kantReference: UUID) =
        GjenopptaksbehandlingEtter2027(
            kantReference = kantReference,
            trygderettenSaksnummer = "2027126",
            klageBehandlendeEnhet = "4219",
            kakaKvalitetsvurderingId = null,
            kakaKvalitetsvurderingVersion = 2,
            previousBehandlingId = null,
            klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
            sakenGjelder =
                SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
            prosessfullmektig = null,
            ytelse = Ytelse.OMS_OMP,
            type = Type.BEGJAERING_OM_GJENOPPTAK_ETTER_2027,
            kildeReferanse = "test-reference",
            fagsystem = Fagsystem.AO01,
            fagsakId = null,
            sakstype = Sakstype.GENERELL_SAK,
            arkivsaksnummer = "TEST-123",
            mottattKlageinstans = LocalDateTime.of(2027, 1, 1, 0, 0),
            frist = LocalDate.of(2027, 4, 1),
            feilregistrering = null,
            ferdigstilling = null,
            previousSaksbehandlerident = null,
            gosysOppgaveId = null,
            gosysOppgaveRequired = false,
            initiatingSystem = Behandling.InitiatingSystem.KABAL,
        )

    private fun createGjenopptakITrygderettenbehandlingEtter2027(kantReference: UUID) =
        GjenopptakITrygderettenbehandlingEtter2027(
            kantReference = kantReference,
            trygderettenSaksnummer = "2027124",
            sendtTilTrygderetten = LocalDateTime.of(2027, 1, 1, 0, 0),
            previousBehandlingId = null,
            klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
            sakenGjelder =
                SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = fnr)),
            prosessfullmektig = null,
            ytelse = Ytelse.OMS_OMP,
            type = Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_ETTER_2027,
            kildeReferanse = "test-reference",
            fagsystem = Fagsystem.AO01,
            fagsakId = null,
            sakstype = Sakstype.GENERELL_SAK,
            arkivsaksnummer = "TEST-123",
            mottattKlageinstans = LocalDateTime.of(2027, 1, 1, 0, 0),
            frist = null,
            feilregistrering = null,
            ferdigstilling = null,
            previousSaksbehandlerident = null,
            gosysOppgaveId = null,
            gosysOppgaveRequired = false,
            initiatingSystem = Behandling.InitiatingSystem.KABAL,
        )

    private fun getKlagebehandling(): Klagebehandling =
        Klagebehandling(
            fagsystem = Fagsystem.AO01,
            fagsakId = "123",
            sakstype = Sakstype.FAGSAK,
            arkivsaksnummer = null,
            kildeReferanse = "abc",
            klager =
                Klager(
                    id = UUID.randomUUID(),
                    partId = PartId(type = PartIdType.PERSON, value = fnr),
                ),
            sakenGjelder =
                SakenGjelder(
                    id = UUID.randomUUID(),
                    partId = PartId(type = PartIdType.PERSON, value = fnr),
                ),
            prosessfullmektig = null,
            mottattKlageinstans = LocalDateTime.now(),
            ytelse = Ytelse.OMS_OMP,
            type = Type.KLAGE,
            avsenderEnhetFoersteinstans = "4100",
            mottattVedtaksinstans = LocalDate.now(),
            kakaKvalitetsvurderingId = UUID.randomUUID(),
            kakaKvalitetsvurderingVersion = 2,
            frist = LocalDate.now().plusWeeks(12),
            previousSaksbehandlerident = "C78901",
            gosysOppgaveId = null,
            varsletBehandlingstid = null,
            forlengetBehandlingstidDraft = null,
            gosysOppgaveRequired = false,
            initiatingSystem = Behandling.InitiatingSystem.KABAL,
            previousBehandlingId = null,
        )

    private fun getKlagebehandlingWithMedunderskriver(): Klagebehandling =
        getKlagebehandling().apply {
            medunderskriver =
                MedunderskriverTildeling(
                    saksbehandlerident = medunderskriverIdent,
                    tidspunkt = LocalDateTime.now(),
                    enhet = "4295",
                )
            medunderskriverFlowState = FlowState.SENT
        }
}
