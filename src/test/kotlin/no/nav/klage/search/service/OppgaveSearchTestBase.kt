package no.nav.klage.search.service

import com.ninjasquad.springmockk.MockkBean
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.PartIdType
import no.nav.klage.kodeverk.Sakstype
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.Utfall
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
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
import no.nav.klage.oppgave.domain.behandling.embedded.MedunderskriverTildeling
import no.nav.klage.oppgave.domain.behandling.embedded.PartId
import no.nav.klage.oppgave.domain.behandling.embedded.SakenGjelder
import no.nav.klage.oppgave.domain.behandling.embedded.SattPaaVent
import no.nav.klage.oppgave.domain.behandling.embedded.Tildeling
import no.nav.klage.oppgave.domain.behandling.embedded.VarsletBehandlingstid
import no.nav.klage.oppgave.domain.saksbehandler.SaksbehandlerGroups
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.search.repositories.OppgaveSearchRepository
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/** Shared setup for the search tests: persons with each protection, and helpers that persist behandlinger. */
abstract class OppgaveSearchTestBase : PostgresIntegrationTestBase() {
    @Autowired
    lateinit var testEntityManager: TestEntityManager

    // Because of Hibernate Envers and our setup for audit logs.
    @MockkBean
    lateinit var tokenUtil: TokenUtil

    protected val klageLookupGateway = mockk<KlageLookupGateway>()
    protected lateinit var meterRegistry: SimpleMeterRegistry
    protected lateinit var oppgaveSearchSupport: OppgaveSearchSupport

    protected val saksbehandlerIdent = "Z999999"
    protected val ytelse = Ytelse.OMS_OMP
    protected val otherYtelse = Ytelse.SYK_SYK
    protected val ytelseNotInInnstillinger = Ytelse.BAR_BAR
    protected val hjemmel1 = Hjemmel.entries[0]
    protected val hjemmel2 = Hjemmel.entries[1]
    protected val hjemmelNotInInnstillinger = Hjemmel.entries[2]

    // Synthetic numbers, not real persons.
    protected val ordinaryFnr = "10000000001"
    protected val fortroligFnr = "10000000002"
    protected val strengtFortroligFnr = "10000000003"
    protected val skjermetFnr = "10000000004"
    protected val fortroligOgSkjermetFnr = "10000000005"
    protected val strengtFortroligOgSkjermetFnr = "10000000007"
    protected val missingProtectionFnr = "10000000006"

    @BeforeEach
    fun setupSearchBase() {
        meterRegistry = SimpleMeterRegistry()
        oppgaveSearchSupport =
            OppgaveSearchSupport(
                klageLookupGateway = klageLookupGateway,
                tokenUtil = tokenUtil,
                oppgaveSearchRepository = OppgaveSearchRepository(testEntityManager.entityManager),
                meterRegistry = meterRegistry,
            )
        every { tokenUtil.getIdent() } returns saksbehandlerIdent
        givenGroups()

        persistProtection(fnr = ordinaryFnr)
        persistProtection(fnr = fortroligFnr, fortrolig = true)
        persistProtection(fnr = strengtFortroligFnr, strengtFortrolig = true)
        persistProtection(fnr = skjermetFnr, skjermet = true)
        persistProtection(fnr = fortroligOgSkjermetFnr, fortrolig = true, skjermet = true)
        persistProtection(fnr = strengtFortroligOgSkjermetFnr, strengtFortrolig = true, skjermet = true)
    }

    protected fun sattPaaVent(
        to: LocalDate = LocalDate.now().plusWeeks(2),
        reasonId: String = "1",
    ) = SattPaaVent(from = LocalDate.now(), to = to, reason = null, reasonId = reasonId)

    protected fun givenGroups(vararg groups: AzureGroup) {
        every { klageLookupGateway.getGroupsForGivenNavIdent(saksbehandlerIdent) } returns
            SaksbehandlerGroups(groups = groups.toList())
    }

    protected fun persistProtection(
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

    protected fun persistPersongalleri(
        fagsakId: String,
        fnr: String,
    ) {
        testEntityManager.persistAndFlush(SakPersongalleri(fagsystem = Fagsystem.K9, fagsakId = fagsakId, foedselsnummer = fnr))
    }

    @Suppress("LongParameterList")
    protected fun insertKlagebehandling(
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
        medunderskriverIdent: String? = null,
        medunderskriverEnhet: String? = null,
        medunderskriverFlowState: FlowState = FlowState.NOT_SENT,
        rolIdent: String? = null,
        rolFlowState: FlowState = FlowState.NOT_SENT,
        rolReturnedDate: LocalDateTime? = null,
        type: Type = Type.KLAGE,
        tildeltEnhet: String = "4295",
    ): Behandling {
        val now = LocalDateTime.now()
        val behandling =
            Klagebehandling(
                klager = Klager(id = UUID.randomUUID(), partId = PartId(type = sakenGjelderType, value = fnr)),
                sakenGjelder = SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = sakenGjelderType, value = fnr)),
                prosessfullmektig = null,
                ytelse = ytelse,
                type = type,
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
                medunderskriver =
                    medunderskriverIdent?.let {
                        MedunderskriverTildeling(saksbehandlerident = it, tidspunkt = now, enhet = medunderskriverEnhet)
                    },
                medunderskriverFlowState = medunderskriverFlowState,
                rolIdent = rolIdent,
                rolFlowState = rolFlowState,
                tildeling = tildeltSaksbehandlerIdent?.let { Tildeling(saksbehandlerident = it, enhet = tildeltEnhet, tidspunkt = now) },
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
        behandling.rolReturnedDate = rolReturnedDate
        return testEntityManager.persistAndFlush(behandling)
    }

    protected fun insertAnkeITrygderetten(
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
