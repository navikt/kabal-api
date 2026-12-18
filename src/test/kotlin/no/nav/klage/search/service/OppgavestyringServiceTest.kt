package no.nav.klage.search.service

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.Type
import no.nav.klage.oppgave.clients.kabalinnstillinger.KabalInnstillingerClient
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.service.KabalInnstillingerService
import no.nav.klage.search.api.view.HelperStatus
import no.nav.klage.search.api.view.OppgavestyringLedigeOppgaverQueryParams
import no.nav.klage.search.api.view.ReturnerteRolOppgaverQueryParams
import no.nav.klage.search.api.view.RolOppgaverQueryParams
import no.nav.klage.search.api.view.TildelteOppgaverPaaVentQueryParams
import no.nav.klage.search.api.view.TildelteOppgaverQueryParams
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.test.context.ActiveProfiles
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@ActiveProfiles("local")
@DataJpaTest
class OppgavestyringServiceTest : OppgaveSearchTestBase() {
    private val kabalInnstillingerService = mockk<KabalInnstillingerService>()
    private lateinit var service: OppgavestyringService
    private lateinit var rolService: RolOppgaverService

    private val enhet = "4295"
    private val annenEnhet = "4200"
    private val medunderskriverIEnhet = "Z222222"
    private val medunderskriverIAnnenEnhet = "Z333333"
    private val annenSaksbehandler = "Z111111"

    @BeforeEach
    fun setup() {
        service =
            OppgavestyringService(
                oppgaveSearchSupport = oppgaveSearchSupport,
                kabalInnstillingerService = kabalInnstillingerService,
                ledigeOppgaverService =
                    LedigeOppgaverService(
                        kabalInnstillingerClient = mockk<KabalInnstillingerClient>(),
                        oppgaveSearchSupport = oppgaveSearchSupport,
                        lastDateForOldDefaultTypes = LocalDate.now().plusYears(1),
                    ),
                tokenUtil = tokenUtil,
            )
        rolService = RolOppgaverService(tokenUtil = tokenUtil, oppgaveSearchSupport = oppgaveSearchSupport)
        every { kabalInnstillingerService.getTildelteYtelserForSaksbehandler(navIdent = saksbehandlerIdent) } returns listOf(ytelse)
    }

    @Nested
    inner class Enhet {
        @BeforeEach
        fun givenAccess() {
            givenGroups(AzureGroup.KABAL_INNSYN_EGEN_ENHET)
        }

        @Test
        fun `uferdige includes tildelt in enhet and sent to a medunderskriver in enhet`() {
            val iEnhet = insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, tildeltEnhet = enhet)
            val sendtTilMuIEnhet =
                insertKlagebehandling(
                    tildeltSaksbehandlerIdent = annenSaksbehandler,
                    tildeltEnhet = annenEnhet,
                    medunderskriverIdent = medunderskriverIEnhet,
                    medunderskriverEnhet = enhet,
                    medunderskriverFlowState = FlowState.SENT,
                )
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = annenSaksbehandler,
                tildeltEnhet = annenEnhet,
                medunderskriverIdent = medunderskriverIEnhet,
                medunderskriverEnhet = enhet,
                medunderskriverFlowState = FlowState.NOT_SENT,
            )
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = annenSaksbehandler,
                tildeltEnhet = annenEnhet,
                medunderskriverIdent = medunderskriverIAnnenEnhet,
                medunderskriverEnhet = annenEnhet,
                medunderskriverFlowState = FlowState.SENT,
            )
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, tildeltEnhet = enhet, sattPaaVent = sattPaaVent())
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = annenSaksbehandler,
                tildeltEnhet = enhet,
                avsluttetAvSaksbehandler = LocalDateTime.now(),
            )
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, tildeltEnhet = enhet, feilregistrert = true)
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, tildeltEnhet = enhet, fnr = fortroligFnr)

            assertThat(uferdigeIds()).containsExactlyInAnyOrder(iEnhet.id, sendtTilMuIEnhet.id)
        }

        @Test
        fun `uses the medunderskriver's enhet from when they were set, without asking klage-lookup`() {
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = annenSaksbehandler,
                tildeltEnhet = annenEnhet,
                medunderskriverIdent = medunderskriverIEnhet,
                medunderskriverEnhet = annenEnhet,
                medunderskriverFlowState = FlowState.SENT,
            )
            val paaVent =
                insertKlagebehandling(
                    tildeltSaksbehandlerIdent = annenSaksbehandler,
                    tildeltEnhet = annenEnhet,
                    medunderskriverIdent = medunderskriverIAnnenEnhet,
                    medunderskriverEnhet = enhet,
                    medunderskriverFlowState = FlowState.SENT,
                    sattPaaVent = sattPaaVent(),
                )

            assertThat(uferdigeIds()).isEmpty()
            assertThat(
                service
                    .searchEnhetensOppgaverPaaVent(enhet = enhet, queryParams = TildelteOppgaverPaaVentQueryParams())
                    .response.behandlinger,
            ).containsExactly(paaVent.id)
            verify(exactly = 0) { klageLookupGateway.getUsersInEnhet(any()) }
        }

        @Test
        fun `uferdige only counts a chosen medunderskriver when sent to them`() {
            val sendt =
                insertKlagebehandling(
                    tildeltSaksbehandlerIdent = annenSaksbehandler,
                    tildeltEnhet = enhet,
                    medunderskriverIdent = medunderskriverIEnhet,
                    medunderskriverEnhet = enhet,
                    medunderskriverFlowState = FlowState.SENT,
                )
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = annenSaksbehandler,
                tildeltEnhet = enhet,
                medunderskriverIdent = medunderskriverIEnhet,
                medunderskriverEnhet = enhet,
                medunderskriverFlowState = FlowState.NOT_SENT,
            )

            assertThat(uferdigeIds(TildelteOppgaverQueryParams(medunderskrivere = listOf(medunderskriverIEnhet))))
                .containsExactly(sendt.id)
        }

        @Test
        fun `uferdige filters on chosen saksbehandlere and helper status for anyone`() {
            val min = insertKlagebehandling(tildeltSaksbehandlerIdent = saksbehandlerIdent, tildeltEnhet = enhet)
            val sendtTilMu =
                insertKlagebehandling(
                    tildeltSaksbehandlerIdent = annenSaksbehandler,
                    tildeltEnhet = enhet,
                    medunderskriverIdent = medunderskriverIEnhet,
                    medunderskriverEnhet = enhet,
                    medunderskriverFlowState = FlowState.SENT,
                )

            assertThat(uferdigeIds(TildelteOppgaverQueryParams(tildelteSaksbehandlere = listOf(saksbehandlerIdent))))
                .containsExactly(min.id)
            assertThat(uferdigeIds(TildelteOppgaverQueryParams(helperStatusList = listOf(HelperStatus.SENDT_TIL_MU))))
                .containsExactly(sendtTilMu.id)
        }

        @Test
        fun `uferdige uses the old default types until the cutoff date`() {
            val klage = insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, tildeltEnhet = enhet)
            val anke =
                insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, tildeltEnhet = enhet, type = Type.ANKE_FOER_2027)
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, tildeltEnhet = enhet, type = Type.ANKE_ETTER_2027)

            assertThat(uferdigeIds()).containsExactlyInAnyOrder(klage.id, anke.id)
            assertThat(uferdigeIds(TildelteOppgaverQueryParams(typer = listOf(Type.ANKE_FOER_2027.id)))).containsExactly(anke.id)
        }

        @Test
        fun `paa vent includes only behandlinger satt paa vent in enhet`() {
            val paaVent =
                insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, tildeltEnhet = enhet, sattPaaVent = sattPaaVent())
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, tildeltEnhet = enhet)
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, tildeltEnhet = annenEnhet, sattPaaVent = sattPaaVent())

            val ids = service.searchEnhetensOppgaverPaaVent(enhet = enhet, queryParams = TildelteOppgaverPaaVentQueryParams())

            assertThat(ids.response.behandlinger).containsExactly(paaVent.id)
        }

        @Test
        fun `requires innsyn i egen enhet`() {
            givenGroups()

            assertThatThrownBy { uferdigeIds() }.isInstanceOf(MissingTilgangException::class.java)
            assertThatThrownBy {
                service.searchEnhetensOppgaverPaaVent(enhet = enhet, queryParams = TildelteOppgaverPaaVentQueryParams())
            }.isInstanceOf(MissingTilgangException::class.java)
        }

        private fun uferdigeIds(queryParams: TildelteOppgaverQueryParams = TildelteOppgaverQueryParams()): List<UUID> =
            service.searchEnhetensUferdigeOppgaver(enhet = enhet, queryParams = queryParams).response.behandlinger
    }

    @Nested
    inner class Krol {
        @BeforeEach
        fun givenAccess() {
            givenGroups(AzureGroup.KABAL_KROL)
        }

        @Test
        fun `uferdige includes behandlinger sent to any assigned ROL`() {
            val hosRol1 =
                insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, rolIdent = "Z444444", rolFlowState = FlowState.SENT)
            val hosRol2 =
                insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, rolIdent = "Z555555", rolFlowState = FlowState.SENT)
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, rolFlowState = FlowState.SENT)
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, rolIdent = "Z444444", rolFlowState = FlowState.RETURNED)
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = annenSaksbehandler,
                rolIdent = "Z444444",
                rolFlowState = FlowState.SENT,
                avsluttetAvSaksbehandler = LocalDateTime.now(),
            )

            assertThat(service.searchKrolsUferdigeOppgaver(RolOppgaverQueryParams()).response.behandlinger)
                .containsExactlyInAnyOrder(hosRol1.id, hosRol2.id)
            assertThat(service.searchKrolsUferdigeOppgaver(RolOppgaverQueryParams(tildelteRol = listOf("Z555555"))).response.behandlinger)
                .containsExactly(hosRol2.id)
        }

        @Test
        fun `returnerte filters on the returned date`() {
            val igaar =
                insertKlagebehandling(
                    rolIdent = "Z444444",
                    rolFlowState = FlowState.RETURNED,
                    rolReturnedDate = LocalDateTime.now().minusDays(1),
                )
            val forLengeSiden =
                insertKlagebehandling(
                    rolIdent = "Z555555",
                    rolFlowState = FlowState.RETURNED,
                    rolReturnedDate = LocalDateTime.now().minusDays(10),
                )
            insertKlagebehandling(rolIdent = "Z444444", rolFlowState = FlowState.SENT, rolReturnedDate = LocalDateTime.now())

            assertThat(service.searchKrolsReturnerteOppgaver(ReturnerteRolOppgaverQueryParams()).response.behandlinger)
                .containsExactly(forLengeSiden.id, igaar.id)
            assertThat(
                service
                    .searchKrolsReturnerteOppgaver(ReturnerteRolOppgaverQueryParams(returnertFrom = LocalDate.now().minusDays(2)))
                    .response.behandlinger,
            ).containsExactly(igaar.id)
        }

        @Test
        fun `requires KROL`() {
            givenGroups(AzureGroup.KABAL_ROL)

            assertThatThrownBy { service.searchKrolsUferdigeOppgaver(RolOppgaverQueryParams()) }
                .isInstanceOf(MissingTilgangException::class.java)
            assertThatThrownBy { service.searchKrolsReturnerteOppgaver(ReturnerteRolOppgaverQueryParams()) }
                .isInstanceOf(MissingTilgangException::class.java)
        }
    }

    @Nested
    inner class Trygderetten {
        @BeforeEach
        fun givenAccess() {
            givenGroups(AzureGroup.KABAL_OPPGAVESTYRING_ALLE_ENHETER)
        }

        @Test
        fun `tildelte defaults to Trygderetten types and the saksbehandler's ytelser`() {
            val iTr = insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, type = Type.ANKE_I_TRYGDERETTEN_FOER_2027)
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler)
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = annenSaksbehandler,
                type = Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                ytelse = otherYtelse,
            )
            insertKlagebehandling(type = Type.ANKE_I_TRYGDERETTEN_FOER_2027)

            assertThat(service.searchTildelteOppgaverITR(TildelteOppgaverQueryParams()).response.behandlinger).containsExactly(iTr.id)
        }

        @Test
        fun `a requested ytelse the saksbehandler lacks gives an empty list`() {
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = annenSaksbehandler,
                type = Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                ytelse = otherYtelse,
            )

            val search = service.searchTildelteOppgaverITR(TildelteOppgaverQueryParams(ytelser = listOf(otherYtelse.id)))

            assertThat(search.response.behandlinger).isEmpty()
            assertThat(search.response.antallTreffTotalt).isZero()
        }

        @Test
        fun `ledige and paa vent`() {
            val ledig = insertKlagebehandling(type = Type.ANKE_I_TRYGDERETTEN_FOER_2027)
            val paaVent =
                insertKlagebehandling(
                    tildeltSaksbehandlerIdent = annenSaksbehandler,
                    type = Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                    sattPaaVent = sattPaaVent(),
                )

            assertThat(service.searchLedigeOppgaverITR(OppgavestyringLedigeOppgaverQueryParams()).response.behandlinger)
                .containsExactly(ledig.id)
            assertThat(service.searchOppgaverPaaVentITR(TildelteOppgaverPaaVentQueryParams()).response.behandlinger)
                .containsExactly(paaVent.id)
        }

        @Test
        fun `requires oppgavestyring alle enheter`() {
            givenGroups()

            assertThatThrownBy { service.searchTildelteOppgaverITR(TildelteOppgaverQueryParams()) }
                .isInstanceOf(MissingTilgangException::class.java)
        }
    }

    @Nested
    inner class Anketeam {
        @BeforeEach
        fun givenAccess() {
            givenGroups(AzureGroup.KABAL_OPPGAVESTYRING_ANKETEAM)
        }

        @Test
        fun `ledige includes anker and ignores types outside the allowed list`() {
            val anke = insertKlagebehandling(type = Type.ANKE_FOER_2027)
            insertKlagebehandling(type = Type.ANKE_I_TRYGDERETTEN_FOER_2027)
            insertKlagebehandling()

            assertThat(service.searchAnketeamLedigeOppgaver(OppgavestyringLedigeOppgaverQueryParams()).response.behandlinger)
                .containsExactly(anke.id)
            assertThat(
                service
                    .searchAnketeamLedigeOppgaver(OppgavestyringLedigeOppgaverQueryParams(typer = listOf(Type.KLAGE.id)))
                    .response.behandlinger,
            ).containsExactly(anke.id)
        }

        @Test
        fun `uferdige and paa vent cover anker in Trygderetten too`() {
            val anke = insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, type = Type.ANKE_FOER_2027)
            val iTr = insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, type = Type.ANKE_I_TRYGDERETTEN_FOER_2027)
            val paaVent =
                insertKlagebehandling(
                    tildeltSaksbehandlerIdent = annenSaksbehandler,
                    type = Type.ANKE_FOER_2027,
                    sattPaaVent = sattPaaVent(),
                )
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler)

            assertThat(service.searchAnketeamUferdigeOppgaver(TildelteOppgaverQueryParams()).response.behandlinger)
                .containsExactlyInAnyOrder(anke.id, iTr.id)
            assertThat(service.searchAnketeamOppgaverPaaVent(TildelteOppgaverPaaVentQueryParams()).response.behandlinger)
                .containsExactly(paaVent.id)
        }

        @Test
        fun `requires oppgavestyring anketeam`() {
            givenGroups(AzureGroup.KABAL_OPPGAVESTYRING_ALLE_ENHETER)

            assertThatThrownBy { service.searchAnketeamLedigeOppgaver(OppgavestyringLedigeOppgaverQueryParams()) }
                .isInstanceOf(MissingTilgangException::class.java)
        }
    }

    @Nested
    inner class Rol {
        @Test
        fun `ledige are tildelt, sent to ROL and not assigned to a ROL`() {
            val ledig = insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, rolFlowState = FlowState.SENT)
            insertKlagebehandling(rolFlowState = FlowState.SENT)
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, rolIdent = "Z444444", rolFlowState = FlowState.SENT)
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler)

            assertThat(rolService.searchLedigeRolOppgaver(RolOppgaverQueryParams()).response.behandlinger).containsExactly(ledig.id)
        }

        @Test
        fun `uferdige are sent to me`() {
            val min =
                insertKlagebehandling(
                    tildeltSaksbehandlerIdent = annenSaksbehandler,
                    rolIdent = saksbehandlerIdent,
                    rolFlowState = FlowState.SENT,
                )
            insertKlagebehandling(tildeltSaksbehandlerIdent = annenSaksbehandler, rolIdent = "Z444444", rolFlowState = FlowState.SENT)
            insertKlagebehandling(
                tildeltSaksbehandlerIdent = annenSaksbehandler,
                rolIdent = saksbehandlerIdent,
                rolFlowState = FlowState.RETURNED,
            )

            assertThat(rolService.searchUferdigeRolOppgaver(RolOppgaverQueryParams()).response.behandlinger).containsExactly(min.id)
        }

        @Test
        fun `returnerte are mine within the date range, also when avsluttet`() {
            val idag =
                insertKlagebehandling(
                    rolIdent = saksbehandlerIdent,
                    rolFlowState = FlowState.RETURNED,
                    rolReturnedDate = LocalDateTime.now(),
                    avsluttetAvSaksbehandler = LocalDateTime.now(),
                )
            insertKlagebehandling(rolIdent = "Z444444", rolFlowState = FlowState.RETURNED, rolReturnedDate = LocalDateTime.now())
            insertKlagebehandling(
                rolIdent = saksbehandlerIdent,
                rolFlowState = FlowState.RETURNED,
                rolReturnedDate = LocalDateTime.now().minusDays(5),
            )

            val search =
                rolService.searchReturnerteRolOppgaver(
                    ReturnerteRolOppgaverQueryParams(returnertFrom = LocalDate.now().minusDays(1), returnertTo = LocalDate.now()),
                )

            assertThat(search.response.behandlinger).containsExactly(idag.id)
        }

        @Test
        fun `needs no group`() {
            givenGroups()

            assertThat(rolService.searchLedigeRolOppgaver(RolOppgaverQueryParams()).response.behandlinger).isEmpty()
        }
    }
}
