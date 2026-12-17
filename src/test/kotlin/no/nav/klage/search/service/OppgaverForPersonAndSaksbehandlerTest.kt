package no.nav.klage.search.service

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.oppgave.api.view.SaksbehandlerView
import no.nav.klage.oppgave.clients.kabalsearch.KabalSearchClient
import no.nav.klage.oppgave.clients.kabalsearch.KabalSearchOppgaverOmPersonResponse
import no.nav.klage.oppgave.clients.kabalsearch.KabalSearchSaksbehandlerView
import no.nav.klage.oppgave.clients.klagelookup.UserResponse
import no.nav.klage.oppgave.domain.AuditLogEvent
import no.nav.klage.oppgave.domain.saksbehandler.SaksbehandlerEnhet
import no.nav.klage.oppgave.domain.saksbehandler.SaksbehandlerPersonligInfo
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.service.SaksbehandlerService
import no.nav.klage.oppgave.util.AuditLogger
import no.nav.klage.search.repositories.OppgaveSearchRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.test.context.ActiveProfiles
import java.time.LocalDateTime
import java.util.UUID

@ActiveProfiles("local")
@DataJpaTest
class OppgaverForPersonAndSaksbehandlerTest : OppgaveSearchTestBase() {
    @Nested
    inner class OppgaverOmPerson {
        private val auditLogger = mockk<AuditLogger>(relaxed = true)
        private val kabalSearchClient = mockk<KabalSearchClient>()
        private lateinit var service: OppgaverForPersonService

        @BeforeEach
        fun setup() {
            every { kabalSearchClient.searchOppgaverOmPerson(any()) } throws IllegalStateException("kabal-search svarer ikke")
            service = service(compareWithKabalSearch = true)
        }

        private fun comparisonService(enabled: Boolean) =
            OppgaveSearchComparisonService(
                kabalSearchClient = kabalSearchClient,
                oppgaveSearchRepository = OppgaveSearchRepository(testEntityManager.entityManager),
                meterRegistry = meterRegistry,
                enabled = enabled,
            )

        private fun service(compareWithKabalSearch: Boolean) =
            OppgaverForPersonService(
                oppgaveSearchSupport = oppgaveSearchSupport,
                oppgaveSearchRepository = OppgaveSearchRepository(testEntityManager.entityManager),
                auditLogger = auditLogger,
                tokenUtil = tokenUtil,
                oppgaveSearchComparisonService = comparisonService(enabled = compareWithKabalSearch),
            )

        @Test
        fun `groups the person's behandlinger by status`() {
            val aapen = insertKlagebehandling(tildeltSaksbehandlerIdent = "Z111111")
            val ledig = insertKlagebehandling()
            val paaVent = insertKlagebehandling(tildeltSaksbehandlerIdent = "Z111111", sattPaaVent = sattPaaVent())
            val avsluttetFoerst = insertKlagebehandling(avsluttetAvSaksbehandler = LocalDateTime.now().minusDays(2))
            val avsluttetSist = insertKlagebehandling(avsluttetAvSaksbehandler = LocalDateTime.now().minusDays(1))
            val feilregistrert = insertKlagebehandling(feilregistrert = true)
            insertKlagebehandling(fnr = skjermetFnr)

            val response = service.searchOppgaverForPerson(ordinaryFnr).response

            assertThat(response.aapneBehandlinger).containsExactlyInAnyOrder(aapen.id, ledig.id)
            assertThat(response.paaVentBehandlinger).containsExactly(paaVent.id)
            assertThat(response.avsluttedeBehandlinger).containsExactly(avsluttetSist.id, avsluttetFoerst.id)
            assertThat(response.feilregistrerteBehandlinger).containsExactly(feilregistrert.id)
        }

        @Test
        fun `hides behandlinger the saksbehandler may not see, and audit logs the search when kabal-search does not answer`() {
            insertKlagebehandling(fnr = skjermetFnr)
            val event = slot<AuditLogEvent>()
            every { auditLogger.log(capture(event)) } returns Unit

            val response = service.searchOppgaverForPerson(skjermetFnr).response

            assertThat(response.aapneBehandlinger).isEmpty()
            verify(exactly = 1) { auditLogger.log(any()) }
            assertThat(event.captured.navIdent).isEqualTo(saksbehandlerIdent)
            assertThat(event.captured.personFnr).isEqualTo(skjermetFnr)
        }

        // TODO(kabal-search-sammenligning): slett testen. Da auditlogger kabal-api alltid.
        @Test
        fun `does not audit log when kabal-search answered, since kabal-search logged the search`() {
            every { kabalSearchClient.searchOppgaverOmPerson(ordinaryFnr) } returns kabalSearchResponse()

            service.searchOppgaverForPerson(ordinaryFnr)

            verify(exactly = 1) { kabalSearchClient.searchOppgaverOmPerson(ordinaryFnr) }
            verify(exactly = 0) { auditLogger.log(any()) }
        }

        @Test
        fun `audit logs when the comparison is turned off`() {
            service(compareWithKabalSearch = false).searchOppgaverForPerson(ordinaryFnr)

            verify(exactly = 0) { kabalSearchClient.searchOppgaverOmPerson(any()) }
            verify(exactly = 1) { auditLogger.log(any()) }
        }

        @Test
        fun `rejects anything but eleven digits without audit logging`() {
            assertThatThrownBy { service.searchOppgaverForPerson("1234567890") }.isInstanceOf(IllegalArgumentException::class.java)
            assertThatThrownBy { service.searchOppgaverForPerson("1000000000a") }.isInstanceOf(IllegalArgumentException::class.java)

            verify(exactly = 0) { auditLogger.log(any()) }
            verify(exactly = 0) { kabalSearchClient.searchOppgaverOmPerson(any()) }
        }

        // TODO(kabal-search-sammenligning): slett testen.
        @Test
        fun `comparison checks the group of each behandling`() {
            val aapen = insertKlagebehandling()
            val avsluttet = insertKlagebehandling(avsluttetAvSaksbehandler = LocalDateTime.now())
            val result = service.searchOppgaverForPerson(ordinaryFnr)
            val comparisonService = comparisonService(enabled = true)

            fun compare(response: KabalSearchOppgaverOmPersonResponse) =
                comparisonService.compareOppgaverOmPersonOrThrow(kabalSearchResponse = response, result = result).result

            assertThat(compare(kabalSearchResponse(aapne = listOf(aapen.id), avsluttede = listOf(avsluttet.id)))).isEqualTo("lik")
            assertThat(compare(kabalSearchResponse(aapne = listOf(aapen.id, avsluttet.id)))).isEqualTo("ulik_gruppe")
            assertThat(compare(kabalSearchResponse(aapne = listOf(aapen.id)))).isEqualTo("ulik")
        }

        private fun kabalSearchResponse(
            aapne: List<UUID> = emptyList(),
            avsluttede: List<UUID> = emptyList(),
        ) = KabalSearchOppgaverOmPersonResponse(
            aapneBehandlinger = aapne.map { it.toString() },
            avsluttedeBehandlinger = avsluttede.map { it.toString() },
            feilregistrerteBehandlinger = emptyList(),
            paaVentBehandlinger = emptyList(),
        )
    }

    @Nested
    inner class SaksbehandlerListe {
        private val saksbehandlerService = mockk<SaksbehandlerService>()
        private lateinit var service: SaksbehandlerListeService

        private val enhet = "4295"
        private val kollega = UserResponse(navIdent = "Z222222", sammensattNavn = "Berit Kollega", fornavn = "Berit", etternavn = "Kollega")
        private val ikkeSaksbehandler =
            UserResponse(navIdent = "Z444444", sammensattNavn = "Ola Leder", fornavn = "Ola", etternavn = "Leder")

        @BeforeEach
        fun setup() {
            service =
                SaksbehandlerListeService(
                    oppgaveSearchSupport = oppgaveSearchSupport,
                    klageLookupGateway = klageLookupGateway,
                    saksbehandlerService = saksbehandlerService,
                    tokenUtil = tokenUtil,
                )
            every { saksbehandlerService.getEnhetForSaksbehandler(navIdent = saksbehandlerIdent) } returns
                SaksbehandlerEnhet(enhetId = enhet, navn = "Klageinstans")
            every { klageLookupGateway.getUsersInEnhet(enhetsnummer = enhet) } returns listOf(kollega, ikkeSaksbehandler)
            every { klageLookupGateway.getUsersInGroup(AzureGroup.KABAL_SAKSBEHANDLING) } returns listOf(kollega)
            every { klageLookupGateway.getUserInfoForNavIdentList(navIdentList = any()) } answers {
                firstArg<List<String>>().filter { it == "Z111111" }.map { personligInfo(navIdent = it, navn = "Anne Annen") }
            }
        }

        @Test
        fun `saksbehandlere combines tildelte in enhet with the enhet's saksbehandlere`() {
            insertKlagebehandling(tildeltSaksbehandlerIdent = "Z111111", tildeltEnhet = enhet)
            insertKlagebehandling(tildeltSaksbehandlerIdent = "Z555555", tildeltEnhet = enhet)
            insertKlagebehandling(tildeltSaksbehandlerIdent = "Z666666", tildeltEnhet = "4200")
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = "Z777777",
                tildeltEnhet = enhet,
                avsluttetAvSaksbehandler = LocalDateTime.now(),
            )
            insertKlagebehandling(tildeltSaksbehandlerIdent = "Z888888", tildeltEnhet = enhet, fnr = fortroligFnr)

            assertThat(service.getSaksbehandlereIEnhet(enhet)).containsExactly(
                SaksbehandlerView(navIdent = "Z111111", navn = "Anne Annen"),
                SaksbehandlerView(navIdent = "Z222222", navn = "Berit Kollega"),
                SaksbehandlerView(navIdent = "Z555555", navn = SaksbehandlerListeService.UKJENT_NAVN),
            )
        }

        @Test
        fun `medunderskrivere lists medunderskrivere on the enhet's behandlinger`() {
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = "Z333333",
                tildeltEnhet = enhet,
                medunderskriverIdent = "Z111111",
                medunderskriverFlowState = FlowState.SENT,
            )

            assertThat(service.getMedunderskrivereIEnhet(enhet).map { it.navIdent }).containsExactly("Z111111", "Z222222")
        }

        @Test
        fun `another enhet than the saksbehandler's own is forbidden`() {
            assertThatThrownBy { service.getSaksbehandlereIEnhet("4200") }.isInstanceOf(MissingTilgangException::class.java)
            assertThatThrownBy { service.getMedunderskrivereIEnhet("4200") }.isInstanceOf(MissingTilgangException::class.java)
        }

        @Test
        fun `ROL list combines assigned ROL with the ROL group`() {
            every { klageLookupGateway.getUsersInGroup(AzureGroup.KABAL_ROL) } returns listOf(kollega)
            insertKlagebehandling(tildeltSaksbehandlerIdent = "Z333333", rolIdent = "Z111111", rolFlowState = FlowState.SENT)
            insertKlagebehandling(rolIdent = "Z999998", rolFlowState = FlowState.SENT)

            assertThat(service.getRolList().map { it.navIdent }).containsExactly("Z111111", "Z222222")
        }

        // TODO(kabal-search-sammenligning): slett testen.
        @Test
        fun `comparison counts more idents in kabal-api as expected`() {
            val kabalSearchClient = mockk<KabalSearchClient>()
            val comparisonService =
                OppgaveSearchComparisonService(
                    kabalSearchClient = kabalSearchClient,
                    oppgaveSearchRepository = OppgaveSearchRepository(testEntityManager.entityManager),
                    meterRegistry = meterRegistry,
                    enabled = true,
                )
            val path = "/enheter/$enhet/saksbehandlere"
            val kabalApiListe = listOf(view(navIdent = "Z111111"), view(navIdent = "Z222222"))

            givenKabalSearchReturns(kabalSearchClient, path, "Z111111")
            assertThat(compare(comparisonService, path, kabalApiListe)).isEqualTo("kabal_api_har_flere")

            givenKabalSearchReturns(kabalSearchClient, path, "Z111111", "Z222222")
            assertThat(compare(comparisonService, path, kabalApiListe)).isEqualTo("lik")

            givenKabalSearchReturns(kabalSearchClient, path, "Z333333")
            assertThat(compare(comparisonService, path, kabalApiListe)).isEqualTo("ulik")
        }

        private fun view(navIdent: String) = SaksbehandlerView(navIdent = navIdent, navn = "Navn $navIdent")

        private fun givenKabalSearchReturns(
            kabalSearchClient: KabalSearchClient,
            path: String,
            vararg navIdents: String,
        ) {
            every { kabalSearchClient.getSaksbehandlere(path) } returns
                navIdents.map { KabalSearchSaksbehandlerView(navIdent = it, navn = "Navn $it") }
        }

        private fun compare(
            comparisonService: OppgaveSearchComparisonService,
            path: String,
            kabalApiListe: List<SaksbehandlerView>,
        ) = comparisonService
            .compareSaksbehandlerListeOrThrow(liste = OppgaveListe.SAKSBEHANDLERE_I_ENHET, path = path, kabalApiListe = kabalApiListe)
            .result

        private fun personligInfo(
            navIdent: String,
            navn: String,
        ) = SaksbehandlerPersonligInfo(
            navIdent = navIdent,
            fornavn = navn.substringBefore(" "),
            etternavn = navn.substringAfter(" "),
            sammensattNavn = navn,
            enhet = SaksbehandlerEnhet(enhetId = enhet, navn = "Klageinstans"),
        )
    }
}
