package no.nav.klage.search.service

import com.ninjasquad.springmockk.MockkBean
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.PartIdType
import no.nav.klage.kodeverk.Sakstype
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.Utfall
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.clients.kabalinnstillinger.KabalInnstillingerClient
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.InnstillingerResponse
import no.nav.klage.oppgave.clients.kabalsearch.KabalSearchBehandlingerListResponse
import no.nav.klage.oppgave.clients.kabalsearch.KabalSearchClient
import no.nav.klage.oppgave.clients.klagelookup.KlageLookupGateway
import no.nav.klage.oppgave.db.PostgresIntegrationTestBase
import no.nav.klage.oppgave.domain.PersonProtection
import no.nav.klage.oppgave.domain.SakPersongalleri
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.Klagebehandling
import no.nav.klage.oppgave.domain.behandling.embedded.Feilregistrering
import no.nav.klage.oppgave.domain.behandling.embedded.Ferdigstilling
import no.nav.klage.oppgave.domain.behandling.embedded.Klager
import no.nav.klage.oppgave.domain.behandling.embedded.PartId
import no.nav.klage.oppgave.domain.behandling.embedded.SakenGjelder
import no.nav.klage.oppgave.domain.behandling.embedded.SattPaaVent
import no.nav.klage.oppgave.domain.behandling.embedded.Tildeling
import no.nav.klage.oppgave.domain.behandling.embedded.VarsletBehandlingstid
import no.nav.klage.oppgave.domain.saksbehandler.SaksbehandlerGroups
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.search.api.view.LedigeOppgaverQueryParams
import no.nav.klage.search.api.view.Rekkefoelge
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.repositories.OppgaveSearchRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager
import org.springframework.test.context.ActiveProfiles
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@ActiveProfiles("local")
@DataJpaTest
class LedigeOppgaverServiceTest : PostgresIntegrationTestBase() {
    @Autowired
    lateinit var testEntityManager: TestEntityManager

    // Because of Hibernate Envers and our setup for audit logs.
    @MockkBean
    lateinit var tokenUtil: TokenUtil

    private val kabalInnstillingerClient = mockk<KabalInnstillingerClient>()
    private val klageLookupGateway = mockk<KlageLookupGateway>()
    private lateinit var meterRegistry: SimpleMeterRegistry
    private lateinit var service: LedigeOppgaverService

    private val saksbehandlerIdent = "Z999999"
    private val ytelse = Ytelse.OMS_OMP
    private val otherYtelse = Ytelse.SYK_SYK
    private val ytelseNotInInnstillinger = Ytelse.BAR_BAR
    private val hjemmel1 = Hjemmel.entries[0]
    private val hjemmel2 = Hjemmel.entries[1]
    private val hjemmelNotInInnstillinger = Hjemmel.entries[2]

    // Synthetic numbers, not real persons.
    private val ordinaryFnr = "10000000001"
    private val fortroligFnr = "10000000002"
    private val strengtFortroligFnr = "10000000003"
    private val skjermetFnr = "10000000004"
    private val fortroligOgSkjermetFnr = "10000000005"
    private val missingProtectionFnr = "10000000006"

    @BeforeEach
    fun setup() {
        meterRegistry = SimpleMeterRegistry()
        service =
            LedigeOppgaverService(
                kabalInnstillingerClient = kabalInnstillingerClient,
                klageLookupGateway = klageLookupGateway,
                oppgaveSearchRepository = OppgaveSearchRepository(testEntityManager.entityManager),
                tokenUtil = tokenUtil,
                meterRegistry = meterRegistry,
                lastDateForOldDefaultTypes = LocalDate.now().plusYears(1),
            )
        every { tokenUtil.getIdent() } returns saksbehandlerIdent
        givenInnstillinger(ytelser = listOf(ytelse, otherYtelse), hjemler = listOf(hjemmel1, hjemmel2))
        givenGroups()

        persistProtection(fnr = ordinaryFnr)
        persistProtection(fnr = fortroligFnr, fortrolig = true)
        persistProtection(fnr = strengtFortroligFnr, strengtFortrolig = true)
        persistProtection(fnr = skjermetFnr, skjermet = true)
        persistProtection(fnr = fortroligOgSkjermetFnr, fortrolig = true, skjermet = true)
    }

    @Nested
    inner class Filters {
        @Test
        fun `returns only open, unassigned and not feilregistrerte behandlinger`() {
            val ledig = insertKlagebehandling()
            insertKlagebehandling(tildeltSaksbehandlerIdent = "Z111111")
            insertKlagebehandling(avsluttetAvSaksbehandler = LocalDateTime.now())
            insertKlagebehandling(feilregistrert = true)

            val response = service.getLedigeOppgaverForInnloggetSaksbehandler(LedigeOppgaverQueryParams())

            assertThat(response.behandlinger).containsExactly(ledig.id)
            assertThat(response.antallTreffTotalt).isEqualTo(1)
        }

        @Test
        fun `default types exclude types not in the default list`() {
            val klage = insertKlagebehandling()
            insertAnkeITrygderetten()

            assertThat(ledigeIds()).containsExactly(klage.id)
        }

        @Test
        fun `explicit types are used as given`() {
            insertKlagebehandling()
            val anke = insertAnkeITrygderetten()

            val response =
                service.getLedigeOppgaverForInnloggetSaksbehandler(
                    LedigeOppgaverQueryParams(typer = listOf(Type.ANKE_I_TRYGDERETTEN_FOER_2027.id)),
                )

            assertThat(response.behandlinger).containsExactly(anke.id)
        }

        @Test
        fun `ytelser are restricted to innstillinger`() {
            val medYtelse = insertKlagebehandling(ytelse = ytelse)
            val medOtherYtelse = insertKlagebehandling(ytelse = otherYtelse)
            insertKlagebehandling(ytelse = ytelseNotInInnstillinger)

            val filtered =
                service.getLedigeOppgaverForInnloggetSaksbehandler(LedigeOppgaverQueryParams(ytelser = listOf(ytelse.id)))

            assertThat(filtered.behandlinger).containsExactly(medYtelse.id)
            assertThat(ledigeIds()).containsExactlyInAnyOrder(medYtelse.id, medOtherYtelse.id)
        }

        @Test
        fun `ytelse outside innstillinger gives empty response`() {
            insertKlagebehandling(ytelse = ytelseNotInInnstillinger)

            val response =
                service.getLedigeOppgaverForInnloggetSaksbehandler(
                    LedigeOppgaverQueryParams(ytelser = listOf(ytelseNotInInnstillinger.id)),
                )

            assertThat(response.behandlinger).isEmpty()
            assertThat(response.antallTreffTotalt).isZero()
        }

        @Test
        fun `empty ytelser in innstillinger gives empty response`() {
            insertKlagebehandling()
            givenInnstillinger(ytelser = emptyList(), hjemler = listOf(hjemmel1))

            assertThat(ledigeIds()).isEmpty()
        }

        @Test
        fun `empty hjemler in innstillinger gives empty response`() {
            insertKlagebehandling()
            givenInnstillinger(ytelser = listOf(ytelse), hjemler = emptyList())

            assertThat(ledigeIds()).isEmpty()
        }

        @Test
        fun `hjemmel filter matches any of the selected hjemler`() {
            val medHjemmel1 = insertKlagebehandling(hjemler = setOf(hjemmel1))
            insertKlagebehandling(hjemler = setOf(hjemmel2))

            val response =
                service.getLedigeOppgaverForInnloggetSaksbehandler(LedigeOppgaverQueryParams(hjemler = listOf(hjemmel1.id)))

            assertThat(response.behandlinger).containsExactly(medHjemmel1.id)
        }

        @Test
        fun `behandling with a hjemmel outside innstillinger is not ledig for the saksbehandler`() {
            val allowed = insertKlagebehandling(hjemler = setOf(hjemmel1, hjemmel2))
            insertKlagebehandling(hjemler = setOf(hjemmel1, hjemmelNotInInnstillinger))

            assertThat(ledigeIds()).containsExactly(allowed.id)
        }

        @Test
        fun `behandling without hjemler is not ledig`() {
            insertKlagebehandling(hjemler = emptySet())

            assertThat(ledigeIds()).isEmpty()
        }

        @Test
        fun `frist range is inclusive and includes behandlinger without frist`() {
            val from = LocalDate.of(2026, 1, 10)
            val to = LocalDate.of(2026, 1, 20)
            val atFrom = insertKlagebehandling(frist = from)
            val atTo = insertKlagebehandling(frist = to)
            val utenFrist = insertKlagebehandling(frist = null)
            insertKlagebehandling(frist = from.minusDays(1))
            insertKlagebehandling(frist = to.plusDays(1))

            val response =
                service.getLedigeOppgaverForInnloggetSaksbehandler(LedigeOppgaverQueryParams(fristFrom = from, fristTo = to))

            assertThat(response.behandlinger).containsExactlyInAnyOrder(atFrom.id, atTo.id, utenFrist.id)
        }

        @Test
        fun `varslet frist range includes behandlinger without varslet frist`() {
            val from = LocalDate.of(2026, 3, 1)
            val to = LocalDate.of(2026, 3, 31)
            val innenfor = insertKlagebehandling(varsletFrist = LocalDate.of(2026, 3, 15))
            val utenVarsletFrist = insertKlagebehandling(varsletFrist = null)
            insertKlagebehandling(varsletFrist = LocalDate.of(2026, 4, 1))

            val response =
                service.getLedigeOppgaverForInnloggetSaksbehandler(
                    LedigeOppgaverQueryParams(varsletFristFrom = from, varsletFristTo = to),
                )

            assertThat(response.behandlinger).containsExactlyInAnyOrder(innenfor.id, utenVarsletFrist.id)
        }

        @Test
        fun `behandlinger paa vent are included`() {
            val paaVent =
                insertKlagebehandling(
                    sattPaaVent =
                        SattPaaVent(
                            from = LocalDate.now(),
                            to = LocalDate.now().plusDays(7),
                            reason = null,
                            reasonId = "1",
                        ),
                )

            assertThat(ledigeIds()).containsExactly(paaVent.id)
        }
    }

    @Nested
    inner class Sorting {
        @Test
        fun `frist ascending puts missing frist last`() {
            val tidlig = insertKlagebehandling(frist = LocalDate.of(2026, 1, 1))
            val sen = insertKlagebehandling(frist = LocalDate.of(2026, 6, 1))
            val utenFrist = insertKlagebehandling(frist = null)

            assertThat(ledigeIds()).containsExactly(tidlig.id, sen.id, utenFrist.id)
        }

        @Test
        fun `frist descending also puts missing frist last`() {
            val tidlig = insertKlagebehandling(frist = LocalDate.of(2026, 1, 1))
            val sen = insertKlagebehandling(frist = LocalDate.of(2026, 6, 1))
            val utenFrist = insertKlagebehandling(frist = null)

            val response =
                service.getLedigeOppgaverForInnloggetSaksbehandler(LedigeOppgaverQueryParams(rekkefoelge = Rekkefoelge.SYNKENDE))

            assertThat(response.behandlinger).containsExactly(sen.id, tidlig.id, utenFrist.id)
        }

        @Test
        fun `alder ascending gives the youngest first`() {
            val eldst = insertKlagebehandling(mottattKlageinstans = LocalDateTime.of(2025, 1, 1, 0, 0))
            val yngst = insertKlagebehandling(mottattKlageinstans = LocalDateTime.of(2025, 6, 1, 0, 0))

            val response =
                service.getLedigeOppgaverForInnloggetSaksbehandler(LedigeOppgaverQueryParams(sortering = Sortering.ALDER))

            assertThat(response.behandlinger).containsExactly(yngst.id, eldst.id)
        }

        @Test
        fun `alder uses sendt til trygderetten when present`() {
            val klage = insertKlagebehandling(mottattKlageinstans = LocalDateTime.of(2025, 3, 1, 0, 0))
            val anke =
                insertAnkeITrygderetten(
                    mottattKlageinstans = LocalDateTime.of(2024, 1, 1, 0, 0),
                    sendtTilTrygderetten = LocalDateTime.of(2025, 6, 1, 0, 0),
                )

            val response =
                service.getLedigeOppgaverForInnloggetSaksbehandler(
                    LedigeOppgaverQueryParams(
                        typer = listOf(Type.KLAGE.id, Type.ANKE_I_TRYGDERETTEN_FOER_2027.id),
                        sortering = Sortering.ALDER,
                    ),
                )

            assertThat(response.behandlinger).containsExactly(anke.id, klage.id)
        }

        @Test
        fun `varslet frist sorts on the subtype attribute`() {
            val sen = insertKlagebehandling(varsletFrist = LocalDate.of(2026, 6, 1))
            val tidlig = insertKlagebehandling(varsletFrist = LocalDate.of(2026, 1, 1))
            val uten = insertKlagebehandling(varsletFrist = null)

            val response =
                service.getLedigeOppgaverForInnloggetSaksbehandler(LedigeOppgaverQueryParams(sortering = Sortering.VARSLET_FRIST))

            assertThat(response.behandlinger).containsExactly(tidlig.id, sen.id, uten.id)
        }

        @Test
        fun `sendt til trygderetten sorts with missing values last`() {
            val klage = insertKlagebehandling()
            val anke = insertAnkeITrygderetten()

            val response =
                service.getLedigeOppgaverForInnloggetSaksbehandler(
                    LedigeOppgaverQueryParams(
                        typer = listOf(Type.KLAGE.id, Type.ANKE_I_TRYGDERETTEN_FOER_2027.id),
                        sortering = Sortering.SENDT_TIL_TRYGDERETTEN,
                        rekkefoelge = Rekkefoelge.SYNKENDE,
                    ),
                )

            assertThat(response.behandlinger).containsExactly(anke.id, klage.id)
        }

        @Test
        fun `all sort fields run against the database`() {
            insertKlagebehandling()

            Sortering.entries.forEach { sortering ->
                Rekkefoelge.entries.forEach { rekkefoelge ->
                    val response =
                        service.getLedigeOppgaverForInnloggetSaksbehandler(
                            LedigeOppgaverQueryParams(sortering = sortering, rekkefoelge = rekkefoelge),
                        )
                    assertThat(response.behandlinger).hasSize(1)
                }
            }
        }
    }

    @Nested
    inner class Access {
        @Test
        fun `without special groups only ordinary persons are visible`() {
            val ordinary = insertKlagebehandling(fnr = ordinaryFnr)
            insertKlagebehandling(fnr = fortroligFnr)
            insertKlagebehandling(fnr = strengtFortroligFnr)
            insertKlagebehandling(fnr = skjermetFnr)

            assertThat(ledigeIds()).containsExactly(ordinary.id)
        }

        @Test
        fun `fortrolig group sees fortrolig, also when the person is skjermet`() {
            givenGroups(AzureGroup.FORTROLIG)
            val ordinary = insertKlagebehandling(fnr = ordinaryFnr)
            val fortrolig = insertKlagebehandling(fnr = fortroligFnr)
            val fortroligOgSkjermet = insertKlagebehandling(fnr = fortroligOgSkjermetFnr)
            insertKlagebehandling(fnr = skjermetFnr)
            insertKlagebehandling(fnr = strengtFortroligFnr)

            assertThat(ledigeIds()).containsExactlyInAnyOrder(ordinary.id, fortrolig.id, fortroligOgSkjermet.id)
        }

        @Test
        fun `egen ansatt group sees skjermet, but not fortrolig and skjermet`() {
            givenGroups(AzureGroup.EGEN_ANSATT)
            val ordinary = insertKlagebehandling(fnr = ordinaryFnr)
            val skjermet = insertKlagebehandling(fnr = skjermetFnr)
            insertKlagebehandling(fnr = fortroligOgSkjermetFnr)

            assertThat(ledigeIds()).containsExactlyInAnyOrder(ordinary.id, skjermet.id)
        }

        @Test
        fun `strengt fortrolig group sees strengt fortrolig`() {
            givenGroups(AzureGroup.STRENGT_FORTROLIG)
            val ordinary = insertKlagebehandling(fnr = ordinaryFnr)
            val strengt = insertKlagebehandling(fnr = strengtFortroligFnr)
            insertKlagebehandling(fnr = fortroligFnr)

            assertThat(ledigeIds()).containsExactlyInAnyOrder(ordinary.id, strengt.id)
        }

        @Test
        fun `protected person in persongalleri hides the behandling`() {
            insertKlagebehandling(fnr = ordinaryFnr, fagsakId = "galleri-1")
            persistPersongalleri(fagsakId = "galleri-1", fnr = fortroligFnr)
            val synlig = insertKlagebehandling(fnr = ordinaryFnr, fagsakId = "galleri-2")
            persistPersongalleri(fagsakId = "galleri-2", fnr = ordinaryFnr)

            assertThat(ledigeIds()).containsExactly(synlig.id)
        }

        @Test
        fun `persongalleri is ignored for generell sak`() {
            val generell = insertKlagebehandling(fnr = ordinaryFnr, fagsakId = "galleri-3", sakstype = Sakstype.GENERELL_SAK)
            persistPersongalleri(fagsakId = "galleri-3", fnr = fortroligFnr)

            assertThat(ledigeIds()).containsExactly(generell.id)
        }

        @Test
        fun `virksomhet as saken gjelder is visible without person_protection`() {
            val virksomhet = insertKlagebehandling(fnr = "999999999", sakenGjelderType = PartIdType.VIRKSOMHET)

            assertThat(ledigeIds()).containsExactly(virksomhet.id)
        }

        @Test
        fun `missing person_protection hides the behandling and is counted`() {
            val ordinary = insertKlagebehandling(fnr = ordinaryFnr)
            insertKlagebehandling(fnr = missingProtectionFnr)
            insertKlagebehandling(fnr = ordinaryFnr, fagsakId = "galleri-4")
            persistPersongalleri(fagsakId = "galleri-4", fnr = missingProtectionFnr)

            assertThat(ledigeIds()).containsExactly(ordinary.id)
            assertThat(meterRegistry.counter("search.ledige_oppgaver.mangler_person_protection").count()).isEqualTo(2.0)
        }

        @Test
        fun `fails when group lookup fails, instead of returning a filtered list`() {
            insertKlagebehandling()
            every { klageLookupGateway.getGroupsForGivenNavIdent(any()) } throws RuntimeException("klage-lookup nede")

            assertThatThrownBy { ledigeIds() }.isInstanceOf(RuntimeException::class.java)
        }
    }

    // TODO(kabal-search-sammenligning): slett hele klassen.
    @Nested
    inner class ComparisonWithKabalSearch {
        private val kabalSearchClient = mockk<KabalSearchClient>()
        private lateinit var comparisonService: LedigeOppgaverComparisonService

        @BeforeEach
        fun setupComparison() {
            comparisonService =
                LedigeOppgaverComparisonService(
                    kabalSearchClient = kabalSearchClient,
                    oppgaveSearchRepository = OppgaveSearchRepository(testEntityManager.entityManager),
                    meterRegistry = meterRegistry,
                    enabled = true,
                )
        }

        @Test
        fun `same ids in same order is lik`() {
            val first = insertKlagebehandling(frist = LocalDate.of(2026, 1, 1))
            val second = insertKlagebehandling(frist = LocalDate.of(2026, 2, 1))
            givenKabalSearchReturns(first.id, second.id)

            assertThat(compare().result).isEqualTo("lik")
        }

        @Test
        fun `same ids in another order is ulik_rekkefoelge`() {
            val first = insertKlagebehandling(frist = LocalDate.of(2026, 1, 1))
            val second = insertKlagebehandling(frist = LocalDate.of(2026, 2, 1))
            givenKabalSearchReturns(second.id, first.id)

            assertThat(compare().result).isEqualTo("ulik_rekkefoelge")
        }

        @Test
        fun `another order among equal sort values is lik_ved_like_verdier`() {
            insertKlagebehandling(frist = LocalDate.of(2026, 1, 1))
            insertKlagebehandling(frist = LocalDate.of(2026, 1, 1))
            givenKabalSearchReturns(*ledigeIds().reversed().toTypedArray())

            assertThat(compare().result).isEqualTo("lik_ved_like_verdier")
        }

        @Test
        fun `explains which criteria a behandling only in kabal-search fails`() {
            val ledig = insertKlagebehandling()
            val tildelt = insertKlagebehandling(tildeltSaksbehandlerIdent = "Z111111")
            val fortrolig = insertKlagebehandling(fnr = fortroligFnr)
            val manglerBeskyttelse = insertKlagebehandling(fnr = missingProtectionFnr)
            val ukjent = UUID.randomUUID()
            givenKabalSearchReturns(ledig.id, tildelt.id, fortrolig.id, manglerBeskyttelse.id, ukjent)

            val comparison = compare()

            assertThat(comparison.result).isEqualTo("ulik")
            assertThat(comparison.onlyInKabalSearch).containsOnlyKeys(tildelt.id, fortrolig.id, manglerBeskyttelse.id, ukjent)
            assertThat(comparison.onlyInKabalSearch[tildelt.id]).isEqualTo("oppfyller ikke: ikke tildelt")
            assertThat(comparison.onlyInKabalSearch[fortrolig.id]).isEqualTo("oppfyller ikke: tilgang")
            assertThat(comparison.onlyInKabalSearch[manglerBeskyttelse.id]).isEqualTo("oppfyller ikke: har person_protection, tilgang")
            assertThat(comparison.onlyInKabalSearch[ukjent]).isEqualTo("finnes ikke i kabal-api")
        }

        @Test
        fun `lists behandlinger only in kabal-api`() {
            val ledig = insertKlagebehandling()
            givenKabalSearchReturns()

            val comparison = compare()

            assertThat(comparison.result).isEqualTo("ulik")
            assertThat(comparison.onlyInKabalApi).containsExactly(ledig.id)
        }

        @Test
        fun `a failing kabal-search call is counted and does not throw`() {
            every { kabalSearchClient.getLedigeOppgaver(any()) } throws RuntimeException("kabal-search nede")
            val search = service.searchLedigeOppgaver(LedigeOppgaverQueryParams())

            comparisonService.compareWithKabalSearch(queryParams = LedigeOppgaverQueryParams(), search = search)

            assertThat(meterRegistry.counter("search.ledige_oppgaver.sammenligning", "resultat", "feil").count()).isEqualTo(1.0)
        }

        private fun compare(): LedigeOppgaverComparison {
            val queryParams = LedigeOppgaverQueryParams()
            return comparisonService.compare(queryParams = queryParams, search = service.searchLedigeOppgaver(queryParams))
        }

        private fun givenKabalSearchReturns(vararg ids: UUID) {
            every { kabalSearchClient.getLedigeOppgaver(any()) } returns
                KabalSearchBehandlingerListResponse(antallTreffTotalt = ids.size, behandlinger = ids.map { it.toString() })
        }
    }

    @Test
    fun `records timers per step and hits`() {
        insertKlagebehandling()

        ledigeIds()

        listOf("innstillinger", "grupper", "sql", "mangler_beskyttelse", "totalt").forEach { step ->
            assertThat(
                meterRegistry
                    .get("search.ledige_oppgaver")
                    .tag("steg", step)
                    .timer()
                    .count(),
            ).isEqualTo(1)
        }
        assertThat(meterRegistry.get("search.ledige_oppgaver.treff").summary().totalAmount()).isEqualTo(1.0)
    }

    private fun ledigeIds(): List<UUID> = service.getLedigeOppgaverForInnloggetSaksbehandler(LedigeOppgaverQueryParams()).behandlinger

    private fun givenInnstillinger(
        ytelser: List<Ytelse>,
        hjemler: List<Hjemmel>,
    ) {
        every { kabalInnstillingerClient.getInnloggetSaksbehandlersInnstillinger() } returns
            InnstillingerResponse(hjemler = hjemler.map { it.id }, ytelser = ytelser.map { it.id })
    }

    private fun givenGroups(vararg groups: AzureGroup) {
        every { klageLookupGateway.getGroupsForGivenNavIdent(saksbehandlerIdent) } returns
            SaksbehandlerGroups(groups = groups.toList())
    }

    private fun persistProtection(
        fnr: String,
        fortrolig: Boolean = false,
        strengtFortrolig: Boolean = false,
        skjermet: Boolean = false,
    ) {
        testEntityManager.persist(
            PersonProtection(
                foedselsnummer = fnr,
                fortrolig = fortrolig,
                strengtFortrolig = strengtFortrolig,
                skjermet = skjermet,
            ),
        )
    }

    private fun persistPersongalleri(
        fagsakId: String,
        fnr: String,
    ) {
        testEntityManager.persistAndFlush(SakPersongalleri(fagsystem = Fagsystem.K9, fagsakId = fagsakId, foedselsnummer = fnr))
    }

    @Suppress("LongParameterList")
    private fun insertKlagebehandling(
        ytelse: Ytelse = this.ytelse,
        hjemler: Set<Hjemmel> = setOf(hjemmel1),
        tildeltSaksbehandlerIdent: String? = null,
        avsluttetAvSaksbehandler: LocalDateTime? = null,
        feilregistrert: Boolean = false,
        frist: LocalDate? = LocalDate.now(),
        varsletFrist: LocalDate? = null,
        sattPaaVent: SattPaaVent? = null,
        mottattKlageinstans: LocalDateTime = LocalDateTime.now(),
        fnr: String = ordinaryFnr,
        sakenGjelderType: PartIdType = PartIdType.PERSON,
        fagsakId: String = "SAK-${UUID.randomUUID()}",
        sakstype: Sakstype = Sakstype.FAGSAK,
    ): Behandling {
        val now = LocalDateTime.now()
        val behandling =
            Klagebehandling(
                klager = Klager(id = UUID.randomUUID(), partId = PartId(type = sakenGjelderType, value = fnr)),
                sakenGjelder = SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = sakenGjelderType, value = fnr)),
                prosessfullmektig = null,
                ytelse = ytelse,
                type = Type.KLAGE,
                frist = frist ?: LocalDate.now(),
                hjemler = hjemler,
                created = now,
                modified = now,
                mottattKlageinstans = mottattKlageinstans,
                fagsystem = Fagsystem.K9,
                fagsakId = fagsakId,
                sakstype = sakstype,
                arkivsaksnummer = null,
                kildeReferanse = "abc",
                mottattVedtaksinstans = LocalDate.now(),
                avsenderEnhetFoersteinstans = "4200",
                kakaKvalitetsvurderingId = UUID.randomUUID(),
                kakaKvalitetsvurderingVersion = 2,
                utfall = if (avsluttetAvSaksbehandler != null) Utfall.STADFESTELSE else null,
                extraUtfallSet = emptySet(),
                registreringshjemler = mutableSetOf(),
                ferdigstilling =
                    avsluttetAvSaksbehandler?.let {
                        Ferdigstilling(avsluttet = it, avsluttetAvSaksbehandler = it, navIdent = "Z111111", navn = "navn")
                    },
                previousSaksbehandlerident = null,
                tildeling = tildeltSaksbehandlerIdent?.let { Tildeling(saksbehandlerident = it, enhet = "4295", tidspunkt = now) },
                sattPaaVent = sattPaaVent,
                feilregistrering =
                    if (feilregistrert) {
                        Feilregistrering(navIdent = "Z111111", navn = null, registered = now, reason = "test", fagsystem = Fagsystem.K9)
                    } else {
                        null
                    },
                gosysOppgaveId = null,
                varsletBehandlingstid =
                    varsletFrist?.let {
                        VarsletBehandlingstid(
                            varsletFrist = it,
                            reasonNoLetter = null,
                            varselType = VarsletBehandlingstid.VarselType.OPPRINNELIG,
                            doNotSendLetter = false,
                        )
                    },
                forlengetBehandlingstidDraft = null,
                gosysOppgaveRequired = false,
                initiatingSystem = Behandling.InitiatingSystem.KABAL,
                previousBehandlingId = null,
            )
        if (frist == null) {
            behandling.frist = null
        }
        return testEntityManager.persistAndFlush(behandling)
    }

    private fun insertAnkeITrygderetten(
        mottattKlageinstans: LocalDateTime = LocalDateTime.now(),
        sendtTilTrygderetten: LocalDateTime = LocalDateTime.now(),
    ): Behandling {
        val now = LocalDateTime.now()
        val behandling =
            AnkeITrygderettenbehandlingFoer2027(
                klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = ordinaryFnr)),
                sakenGjelder = SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = ordinaryFnr)),
                prosessfullmektig = null,
                ytelse = ytelse,
                type = Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                hjemler = setOf(hjemmel1),
                created = now,
                modified = now,
                mottattKlageinstans = mottattKlageinstans,
                fagsystem = Fagsystem.K9,
                fagsakId = "SAK-${UUID.randomUUID()}",
                sakstype = Sakstype.FAGSAK,
                arkivsaksnummer = null,
                kildeReferanse = "abc",
                utfall = null,
                extraUtfallSet = emptySet(),
                registreringshjemler = mutableSetOf(),
                ferdigstilling = null,
                previousSaksbehandlerident = null,
                tildeling = null,
                sendtTilTrygderetten = sendtTilTrygderetten,
                gosysOppgaveId = null,
                gosysOppgaveRequired = false,
                initiatingSystem = Behandling.InitiatingSystem.KABAL,
                previousBehandlingId = null,
            )
        return testEntityManager.persistAndFlush(behandling)
    }
}
