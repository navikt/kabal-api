package no.nav.klage.oppgave.service

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.PartIdType
import no.nav.klage.kodeverk.Sakstype
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.clients.kaka.KakaApiGateway
import no.nav.klage.oppgave.clients.kaka.model.response.KakaOutput
import no.nav.klage.oppgave.clients.kant.KantSaksdata
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.embedded.Klager
import no.nav.klage.oppgave.domain.behandling.embedded.PartId
import no.nav.klage.oppgave.domain.behandling.embedded.SakenGjelder
import no.nav.klage.oppgave.domain.behandling.embedded.Tildeling
import no.nav.klage.oppgave.domain.mottak.Mottak
import no.nav.klage.oppgave.repositories.GjenopptaksbehandlingEtter2027Repository
import no.nav.klage.oppgave.repositories.GjenopptaksbehandlingFoer2027Repository
import no.nav.klage.oppgave.util.KakaVersionUtil
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.context.ApplicationEventPublisher
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class GjenopptaksbehandlingServiceTest {
    private val repositoryFoer2027 = mockk<GjenopptaksbehandlingFoer2027Repository>()
    private val repositoryEtter2027 = mockk<GjenopptaksbehandlingEtter2027Repository>()
    private val dokumentService = mockk<DokumentService>()
    private val behandlingService = mockk<BehandlingService>(relaxed = true)
    private val eventPublisher = mockk<ApplicationEventPublisher>(relaxed = true)
    private val kakaApiGateway = mockk<KakaApiGateway>()
    private val kakaVersionUtil = mockk<KakaVersionUtil>()
    private val kvalitetsvurderingId = UUID.randomUUID()
    private val kantService = mockk<KantService>()
    private val kantActivationService = mockk<KantActivationService>()

    private val service =
        GjenopptaksbehandlingService(
            gjenopptaksbehandlingFoer2027Repository = repositoryFoer2027,
            gjenopptaksbehandlingEtter2027Repository = repositoryEtter2027,
            dokumentService = dokumentService,
            behandlingService = behandlingService,
            applicationEventPublisher = eventPublisher,
            kakaApiGateway = kakaApiGateway,
            systembrukerIdent = "SYSTEMBRUKER",
            kakaVersionUtil = kakaVersionUtil,
            kantService = kantService,
            kantActivationService = kantActivationService,
        )

    @BeforeEach
    fun setUp() {
        every { kantActivationService.isActive(any()) } returns false
        every { kakaVersionUtil.getKakaVersion() } returns 2
        every { kakaApiGateway.createKvalitetsvurdering(2) } returns
            KakaOutput(kvalitetsvurderingId = kvalitetsvurderingId, kvalitetsvurderingVersion = 2)
        every { dokumentService.createSaksdokumenterFromJournalpostIdList(any()) } returns mutableSetOf()
        every { repositoryFoer2027.save(any<GjenopptaksbehandlingFoer2027>()) } answers { firstArg() }
    }

    @Test
    fun `journalpost Mottak oppretter konkret gjenopptaksbehandling uten paaanket datooppslag`() {
        val result =
            service.createGjenopptaksbehandlingFoer2027FromMottak(
                mottak(isBasedOnJournalpost = true),
            )

        assertThat(result).isExactlyInstanceOf(GjenopptaksbehandlingFoer2027::class.java)
        assertThat((result).paaanketVedtaksdato).isNull()
        assertThat(result.kantReference).isNull()
        verify(exactly = 0) {
            kantService.createSaksdataInKant(
                kabalReference = any(),
                sakstype = any(),
                ytelse = any(),
                trygderettenSaksnummer = any(),
            )
        }
        verify(exactly = 0) { behandlingService.resolvePaaanketVedtaksdatoFromPreviousBehandling(any()) }
    }

    @Test
    fun `creates GjenopptaksbehandlingFoer2027 with Kant reference before saving when activation is enabled`() {
        every { kantActivationService.isActive(any()) } returns true
        val kantId = UUID.randomUUID()
        lateinit var savedEntity: GjenopptaksbehandlingFoer2027

        every {
            kantService.createSaksdataInKant(
                kabalReference = any(),
                sakstype = Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
                ytelse = Ytelse.OMS_OMP,
                trygderettenSaksnummer = null,
            )
        } answers {
            KantSaksdata(
                id = kantId,
                kabalReference = firstArg(),
                sakstype = secondArg(),
                ytelse = thirdArg(),
            )
        }
        every { repositoryFoer2027.save(any<GjenopptaksbehandlingFoer2027>()) } answers {
            savedEntity = firstArg()
            assertThat(savedEntity.kantReference).isEqualTo(kantId)
            savedEntity
        }

        val result = service.createGjenopptaksbehandlingFoer2027FromMottak(mottak(isBasedOnJournalpost = true))

        verify(exactly = 1) {
            kantService.createSaksdataInKant(
                kabalReference = savedEntity.id,
                sakstype = Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
                ytelse = Ytelse.OMS_OMP,
                trygderettenSaksnummer = null,
            )
        }
        assertThat(result.kantReference).isEqualTo(kantId)
        assertThat(result).isSameAs(savedEntity)
    }

    @Test
    fun `Kabal Mottak setter paaanket vedtaksdato fra tidligere behandling`() {
        val previousBehandlingId = UUID.randomUUID()
        val paaanketVedtaksdato = LocalDate.of(2025, 3, 4)
        every {
            behandlingService.resolvePaaanketVedtaksdatoFromPreviousBehandling(previousBehandlingId)
        } returns paaanketVedtaksdato

        val result =
            service.createGjenopptaksbehandlingFoer2027FromMottak(
                mottak(
                    isBasedOnJournalpost = false,
                    forrigeBehandlingId = previousBehandlingId,
                ),
            )

        assertThat(result).isExactlyInstanceOf(GjenopptaksbehandlingFoer2027::class.java)
        assertThat(result.paaanketVedtaksdato).isEqualTo(paaanketVedtaksdato)
        verify(exactly = 1) {
            behandlingService.resolvePaaanketVedtaksdatoFromPreviousBehandling(previousBehandlingId)
        }
    }

    @Test
    fun `ny behandling fra Trygderetten kopierer metadata og lenker til kilden uten aa slaa opp opprinnelig gjenopptak`() {
        val sourceId = UUID.randomUUID()
        val date = LocalDate.of(2024, 9, 17)
        val source =
            GjenopptakITrygderettenbehandlingFoer2027(
                id = sourceId,
                sendtTilTrygderetten = LocalDateTime.of(2024, 1, 1, 0, 0),
                paaanketVedtaksdato = date,
                forsterketRett = true,
                previousBehandlingId = UUID.randomUUID(),
                klager = klager(),
                sakenGjelder = sakenGjelder(),
                prosessfullmektig = null,
                ytelse = Ytelse.OMS_OMP,
                type = Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                kildeReferanse = "source-ref",
                fagsystem = Fagsystem.K9,
                fagsakId = "case-id",
                sakstype = Sakstype.FAGSAK,
                arkivsaksnummer = null,
                mottattKlageinstans = LocalDateTime.of(2024, 1, 1, 0, 0),
                frist = LocalDate.of(2024, 4, 1),
                tildeling =
                    Tildeling(
                        saksbehandlerident = "Z12345",
                        enhet = "4219",
                        tidspunkt = LocalDateTime.of(2024, 1, 2, 0, 0),
                    ),
                previousSaksbehandlerident = "Z12345",
                gosysOppgaveId = null,
                gosysOppgaveRequired = false,
                initiatingSystem = Behandling.InitiatingSystem.KABAL,
            )

        val result =
            service.createGjenopptaksbehandlingFoer2027FromGjenopptakITrygderettenbehandlingFoer2027(source)

        assertThat(result).isExactlyInstanceOf(GjenopptaksbehandlingFoer2027::class.java)
        assertThat(result.previousBehandlingId).isEqualTo(sourceId)
        assertThat(result.paaanketVedtaksdato).isEqualTo(date)
        assertThat(result.forsterketRett).isTrue()
        verify(exactly = 0) { repositoryFoer2027.findById(any()) }
    }

    @Test
    fun `new Gjenopptaksbehandling based on a GjenopptakITrygderettenbehandling receives Kant reference before saving when active`() {
        every { kantActivationService.isActive(any()) } returns true
        val source = gjenopptakITrygderettenSource()
        val kantId = UUID.randomUUID()
        lateinit var savedEntity: GjenopptaksbehandlingFoer2027

        every {
            kantService.createSaksdataInKant(
                kabalReference = any(),
                sakstype = Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
                ytelse = Ytelse.OMS_OMP,
                trygderettenSaksnummer = null,
            )
        } answers {
            KantSaksdata(
                id = kantId,
                kabalReference = firstArg(),
                sakstype = secondArg(),
                ytelse = thirdArg(),
            )
        }
        every { repositoryFoer2027.save(any<GjenopptaksbehandlingFoer2027>()) } answers {
            savedEntity = firstArg()
            assertThat(savedEntity.kantReference).isEqualTo(kantId)
            savedEntity
        }

        val result =
            service.createGjenopptaksbehandlingFoer2027FromGjenopptakITrygderettenbehandlingFoer2027(source)

        verify(exactly = 1) {
            kantService.createSaksdataInKant(
                kabalReference = savedEntity.id,
                sakstype = Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
                ytelse = source.ytelse,
                trygderettenSaksnummer = null,
            )
        }
        assertThat(result.kantReference).isEqualTo(kantId)
        assertThat(result.previousBehandlingId).isEqualTo(source.id)
        assertThat(result).isSameAs(savedEntity)
    }

    @Test
    fun `creates a GjenopptaksbehandlingEtter2027 with Kant reference before saving`() {
        val targetType = Type.BEGJAERING_OM_GJENOPPTAK_ETTER_2027
        val trygderettenSaksnummer = "20261234"
        val kantId = UUID.randomUUID()
        lateinit var savedEntity: GjenopptaksbehandlingEtter2027

        every {
            kantService.createSaksdataInKant(
                kabalReference = any(),
                sakstype = targetType,
                ytelse = Ytelse.OMS_OMP,
                trygderettenSaksnummer = trygderettenSaksnummer,
            )
        } answers {
            KantSaksdata(
                id = kantId,
                kabalReference = firstArg(),
                sakstype = secondArg(),
                ytelse = thirdArg(),
            )
        }
        every { repositoryEtter2027.save(any()) } answers {
            savedEntity = firstArg()
            assertThat(savedEntity.kantReference).isEqualTo(kantId)
            savedEntity
        }

        val result =
            service.createGjenopptaksbehandlingEtter2027FromMottak(
                mottak(
                    isBasedOnJournalpost = true,
                    type = targetType,
                    trygderettenSaksnummer = trygderettenSaksnummer,
                ),
            )

        verify(exactly = 1) {
            kantService.createSaksdataInKant(
                kabalReference = savedEntity.id,
                sakstype = targetType,
                ytelse = Ytelse.OMS_OMP,
                trygderettenSaksnummer = trygderettenSaksnummer,
            )
        }
        assertThat(result.kantReference).isEqualTo(kantId)
        assertThat(result).isSameAs(savedEntity)
    }

    @Test
    fun `propagates Kant failure without saving after creating GjenopptaksbehandlingEtter2027`() {
        val kantException = IllegalStateException("Kant unavailable")
        every {
            kantService.createSaksdataInKant(
                kabalReference = any(),
                sakstype = any(),
                ytelse = any(),
                trygderettenSaksnummer = any(),
            )
        } throws kantException

        assertThatThrownBy {
            service.createGjenopptaksbehandlingEtter2027FromMottak(
                mottak(
                    isBasedOnJournalpost = true,
                    type = Type.BEGJAERING_OM_GJENOPPTAK_ETTER_2027,
                    trygderettenSaksnummer = "20261234",
                ),
            )
        }.isSameAs(kantException)

        verify(exactly = 0) { repositoryEtter2027.save(any()) }
    }

    private fun mottak(
        isBasedOnJournalpost: Boolean,
        forrigeBehandlingId: UUID? = UUID.randomUUID(),
        type: Type = Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
        trygderettenSaksnummer: String? = null,
    ) = Mottak(
        type = type,
        klager = klager(),
        prosessfullmektig = null,
        sakenGjelder = sakenGjelder(),
        fagsystem = Fagsystem.K9,
        fagsakId = "case-id",
        sakstype = Sakstype.FAGSAK,
        arkivsaksnummer = null,
        kildeReferanse = "source-ref",
        dvhReferanse = null,
        hjemler = emptySet(),
        forrigeSaksbehandlerident = "Z12345",
        forrigeBehandlendeEnhet = "4219",
        brukersKlageMottattVedtaksinstans = null,
        sakMottattKaDato = LocalDateTime.of(2024, 1, 1, 0, 0),
        frist = LocalDate.of(2024, 4, 1),
        ytelse = Ytelse.OMS_OMP,
        kommentar = null,
        forrigeBehandlingId = forrigeBehandlingId,
        sentFrom = Mottak.Sender.KABIN,
        isBasedOnJournalpost = isBasedOnJournalpost,
        gosysOppgaveRequired = false,
        gosysOppgaveId = null,
        trygderettenSaksnummer = trygderettenSaksnummer,
    )

    private fun gjenopptakITrygderettenSource() =
        GjenopptakITrygderettenbehandlingFoer2027(
            id = UUID.randomUUID(),
            sendtTilTrygderetten = LocalDateTime.of(2024, 1, 1, 0, 0),
            paaanketVedtaksdato = LocalDate.of(2025, 1, 1),
            forsterketRett = true,
            previousBehandlingId = null,
            klager = klager(),
            sakenGjelder = sakenGjelder(),
            prosessfullmektig = null,
            ytelse = Ytelse.OMS_OMP,
            type = Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
            kildeReferanse = "source-ref",
            fagsystem = Fagsystem.K9,
            fagsakId = "case-id",
            sakstype = Sakstype.FAGSAK,
            arkivsaksnummer = null,
            mottattKlageinstans = LocalDateTime.of(2024, 1, 1, 0, 0),
            frist = LocalDate.of(2024, 4, 1),
            tildeling =
                Tildeling(
                    saksbehandlerident = "Z12345",
                    enhet = "4219",
                    tidspunkt = LocalDateTime.of(2024, 1, 2, 0, 0),
                ),
            previousSaksbehandlerident = "Z12345",
            gosysOppgaveId = null,
            gosysOppgaveRequired = false,
            initiatingSystem = Behandling.InitiatingSystem.KABAL,
        )

    private fun klager() =
        Klager(
            id = UUID.randomUUID(),
            partId = PartId(type = PartIdType.PERSON, value = "01019012345"),
        )

    private fun sakenGjelder() =
        SakenGjelder(
            id = UUID.randomUUID(),
            partId = PartId(type = PartIdType.PERSON, value = "01019012345"),
        )
}
