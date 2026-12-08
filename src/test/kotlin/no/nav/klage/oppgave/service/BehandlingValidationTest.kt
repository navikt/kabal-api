package no.nav.klage.oppgave.service

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.dokument.repositories.DokumentUnderArbeidRepository
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.Utfall
import no.nav.klage.kodeverk.hjemmel.Registreringshjemmel
import no.nav.klage.kodeverk.typeToUtfall
import no.nav.klage.oppgave.clients.kaka.KakaApiGateway
import no.nav.klage.oppgave.clients.klagenotificationsapi.KlageNotificationsApiClient
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingITrygderetten
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualTrygderettenSaksnummer
import no.nav.klage.oppgave.domain.behandling.BehandlingWithKvalitetsvurdering
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Klagebehandling
import no.nav.klage.oppgave.domain.behandling.noKvalitetsvurderingNeeded
import no.nav.klage.oppgave.exceptions.InvalidProperty
import no.nav.klage.oppgave.exceptions.SectionedValidationErrorWithDetailsException
import no.nav.klage.oppgave.repositories.BehandlingRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.context.ApplicationEventPublisher
import java.time.LocalDateTime
import java.util.Optional
import java.util.UUID

class BehandlingValidationTest {
    private val repository = mockk<BehandlingRepository>()
    private val kakaApiGateway = mockk<KakaApiGateway>()
    private val kantService = mockk<KantService>()
    private val kantActivationService = mockk<KantActivationService>(relaxed = true)
    private val tilgangService = mockk<TilgangService>(relaxed = true)
    private val publisher = mockk<ApplicationEventPublisher>(relaxed = true)
    private val innloggetSaksbehandlerService = mockk<InnloggetSaksbehandlerService>()
    private val dokumentRepository = mockk<DokumentUnderArbeidRepository>()
    private val notificationsClient = mockk<KlageNotificationsApiClient>()
    private val service =
        BehandlingService(
            behandlingRepository = repository,
            tilgangService = tilgangService,
            applicationEventPublisher = publisher,
            kakaApiGateway = kakaApiGateway,
            dokumentService = mockk(),
            dokumentUnderArbeidRepository = dokumentRepository,
            kabalInnstillingerService = mockk(),
            innloggetSaksbehandlerService = innloggetSaksbehandlerService,
            arbeidOgInntektClient = mockk(),
            klankeService = mockk(),
            eregClient = mockk(),
            saksbehandlerService = mockk(),
            behandlingMapper = mockk(),
            historyService = mockk(),
            kafkaInternalEventService = mockk(),
            partSearchService = mockk(),
            safFacade = mockk(),
            systembrukerIdent = "TEST",
            tokenUtil = mockk(),
            gosysOppgaveService = mockk(),
            kodeverkService = mockk(),
            klageNotificationsApiClient = notificationsClient,
            kantService = kantService,
            kantActivationService = kantActivationService,
        )

    @Test
    fun `legacy behandling with Kant reference includes Kant errors after cutoff`() {
        every { kantActivationService.isActive(any()) } returns true
        listOf(
            Type.ANKE_FOER_2027,
            Type.ANKE_I_TRYGDERETTEN_FOER_2027,
            Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
            Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
        ).forEach { type ->
            val kantError = InvalidProperty(field = "kantField", reason = "Kant validation error")
            val behandling = behandlingForValidation(type = type, kantReference = UUID.randomUUID())
            prepare(behandling)
            every {
                kantService.getValidationErrors(behandling as BehandlingWithEventualKantReference)
            } returns listOf(kantError)

            val exception =
                assertThrows<SectionedValidationErrorWithDetailsException> {
                    service.validateBehandlingBeforeFinalize(
                        behandlingId = behandling.id,
                        nyBehandlingEtterTROpphevet = false,
                    )
                }

            assertThat(exception.sections.single { it.section == "kvalitetsvurdering" }.properties)
                .contains(kantError)
            verify(exactly = 1) {
                kantService.getValidationErrors(behandling as BehandlingWithEventualKantReference)
            }
        }
    }

    @Test
    fun `legacy ankebehandling with both references validates only in Kant`() {
        val behandling =
            behandlingForValidation(
                type = Type.ANKE_FOER_2027,
                kantReference = UUID.randomUUID(),
            )
        val kakaError = InvalidProperty(field = "kakaField", reason = "Kaka validation error")
        val kantError = InvalidProperty(field = "kantField", reason = "Kant validation error")
        prepare(behandling)
        every { (behandling as BehandlingWithKvalitetsvurdering).kakaKvalitetsvurderingId } returns UUID.randomUUID()
        every {
            kakaApiGateway.getValidationErrors(behandling as BehandlingWithKvalitetsvurdering)
        } returns listOf(kakaError)
        every {
            kantService.getValidationErrors(behandling as BehandlingWithEventualKantReference)
        } returns listOf(kantError)

        val exception =
            assertThrows<SectionedValidationErrorWithDetailsException> {
                service.validateBehandlingBeforeFinalize(
                    behandlingId = behandling.id,
                    nyBehandlingEtterTROpphevet = false,
                )
            }

        assertThat(exception.sections.count { it.section == "kvalitetsvurdering" }).isEqualTo(1)
        assertThat(exception.sections.single { it.section == "kvalitetsvurdering" }.properties)
            .containsExactly(kantError)
        verify(exactly = 0) {
            kakaApiGateway.getValidationErrors(any<BehandlingWithKvalitetsvurdering>())
        }
    }

    @Test
    fun `legacy ankebehandling with valid Kant assessment does not fall back to Kaka`() {
        val behandling = behandlingForValidation(type = Type.ANKE_FOER_2027, kantReference = UUID.randomUUID())
        prepare(behandling)
        every { (behandling as BehandlingWithKvalitetsvurdering).kakaKvalitetsvurderingId } returns UUID.randomUUID()
        every {
            kantService.getValidationErrors(behandling as BehandlingWithEventualKantReference)
        } returns emptyList()

        service.validateBehandlingBeforeFinalize(
            behandlingId = behandling.id,
            nyBehandlingEtterTROpphevet = false,
        )

        verify(exactly = 1) {
            kantService.getValidationErrors(behandling as BehandlingWithEventualKantReference)
        }
        verify(exactly = 0) {
            kakaApiGateway.getValidationErrors(any<BehandlingWithKvalitetsvurdering>())
        }
    }

    @Test
    fun `legacy behandling without Kant reference validates only in Kaka before cutoff`() {
        val behandling = behandlingForValidation(type = Type.ANKE_FOER_2027, kantReference = null)
        val kakaError = InvalidProperty(field = "kakaField", reason = "Kaka validation error")
        prepare(behandling)
        every { (behandling as BehandlingWithKvalitetsvurdering).kakaKvalitetsvurderingId } returns UUID.randomUUID()
        every {
            kakaApiGateway.getValidationErrors(behandling as BehandlingWithKvalitetsvurdering)
        } returns listOf(kakaError)

        val exception =
            assertThrows<SectionedValidationErrorWithDetailsException> {
                service.validateBehandlingBeforeFinalize(
                    behandlingId = behandling.id,
                    nyBehandlingEtterTROpphevet = false,
                )
            }

        assertThat(exception.sections.single { it.section == "kvalitetsvurdering" }.properties)
            .containsExactly(kakaError)
        verify(exactly = 1) {
            kakaApiGateway.getValidationErrors(behandling as BehandlingWithKvalitetsvurdering)
        }
        verify(exactly = 0) {
            kantService.getValidationErrors(any<BehandlingWithEventualKantReference>())
        }
    }

    @Test
    fun `legacy behandlinger without Kant references do not validate in Kaka after cutoff`() {
        every { kantActivationService.isActive(any()) } returns true
        listOf(
            Type.ANKE_FOER_2027,
            Type.ANKE_I_TRYGDERETTEN_FOER_2027,
            Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
            Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
        ).forEach { type ->
            val behandling = behandlingForValidation(type = type, kantReference = null)
            prepare(behandling)

            service.validateBehandlingBeforeFinalize(
                behandlingId = behandling.id,
                nyBehandlingEtterTROpphevet = false,
            )
        }

        verify(exactly = 0) { kakaApiGateway.getValidationErrors(any()) }
        verify(exactly = 0) { kantService.getValidationErrors(any<BehandlingWithEventualKantReference>()) }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `klage validates in Kaka both before and after cutoff`(cutoffReached: Boolean) {
        every { kantActivationService.isActive(any()) } returns cutoffReached
        val behandling = behandlingForValidation(type = Type.KLAGE, kantReference = null)
        val kakaError = InvalidProperty(field = "kakaField", reason = "Kaka validation error")
        prepare(behandling)
        every {
            kakaApiGateway.getValidationErrors(behandling as BehandlingWithKvalitetsvurdering)
        } returns listOf(kakaError)

        val exception =
            assertThrows<SectionedValidationErrorWithDetailsException> {
                service.validateBehandlingBeforeFinalize(
                    behandlingId = behandling.id,
                    nyBehandlingEtterTROpphevet = false,
                )
            }

        assertThat(exception.sections.single { it.section == "kvalitetsvurdering" }.properties)
            .containsExactly(kakaError)
        verify(exactly = 1) { kakaApiGateway.getValidationErrors(behandling as BehandlingWithKvalitetsvurdering) }
    }

    @Test
    fun `klage with outcome exempt from quality assessment skips Kaka after cutoff`() {
        every { kantActivationService.isActive(any()) } returns true
        val behandling = behandlingForValidation(type = Type.KLAGE, kantReference = null, utfall = Utfall.TRUKKET)
        prepare(behandling)

        service.validateBehandlingBeforeFinalize(
            behandlingId = behandling.id,
            nyBehandlingEtterTROpphevet = false,
        )

        verify(exactly = 0) { kakaApiGateway.getValidationErrors(any()) }
    }

    @Test
    fun `legacy behandling skips Kant validation for outcomes without quality assessment`() {
        val behandling =
            behandlingForValidation(
                type = Type.ANKE_FOER_2027,
                kantReference = UUID.randomUUID(),
                utfall = Utfall.TRUKKET,
            )
        prepare(behandling)

        service.validateBehandlingBeforeFinalize(
            behandlingId = behandling.id,
            nyBehandlingEtterTROpphevet = false,
        )

        verify(exactly = 0) {
            kantService.getValidationErrors(any<BehandlingWithEventualKantReference>())
        }
    }

    @Test
    fun `legacy Kant validation exception propagates`() {
        val behandling =
            behandlingForValidation(
                type = Type.ANKE_FOER_2027,
                kantReference = UUID.randomUUID(),
            )
        val kantException = IllegalStateException("Kant unavailable")
        prepare(behandling)
        every {
            kantService.getValidationErrors(behandling as BehandlingWithEventualKantReference)
        } throws kantException

        val thrown =
            assertThrows<IllegalStateException> {
                service.validateBehandlingBeforeFinalize(
                    behandlingId = behandling.id,
                    nyBehandlingEtterTROpphevet = false,
                )
            }

        assertThat(thrown).isSameAs(kantException)
    }

    private fun prepare(behandling: Behandling) {
        every { repository.findById(behandling.id) } returns Optional.of(behandling)
        every { innloggetSaksbehandlerService.isKabalOppgavestyringAlleEnheter() } returns false
        every { dokumentRepository.findByBehandlingIdAndMarkertFerdigIsNull(behandling.id) } returns emptySet()
        every { notificationsClient.getUnreadCount(behandling.id) } returns 0
        every { kakaApiGateway.getValidationErrors(any<BehandlingWithKvalitetsvurdering>()) } returns emptyList()
        every {
            repository.findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(
                trygderettenSaksnummer = any(),
            )
        } returns listOf(behandling.id)
    }

    private fun behandlingForValidation(
        type: Type,
        kantReference: UUID?,
        utfall: Utfall = typeToUtfall.getValue(type).first { it !in noKvalitetsvurderingNeeded },
    ): Behandling {
        val behandling =
            when (type) {
                Type.KLAGE -> {
                    mockk<Klagebehandling>(relaxed = true)
                }

                Type.ANKE_FOER_2027 -> {
                    mockk<AnkebehandlingFoer2027>(relaxed = true)
                }

                Type.ANKE_I_TRYGDERETTEN_FOER_2027 -> {
                    mockk<AnkeITrygderettenbehandlingFoer2027>(relaxed = true)
                }

                Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027 -> {
                    mockk<GjenopptaksbehandlingFoer2027>(relaxed = true)
                }

                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027 -> {
                    mockk<GjenopptakITrygderettenbehandlingFoer2027>(relaxed = true)
                }

                else -> {
                    error("Unsupported test type: $type")
                }
            }
        val id = UUID.randomUUID()
        every { behandling.id } returns id
        every { behandling.type } returns type
        every { behandling.utfall } returns utfall
        every { behandling.mottattKlageinstans } returns BASELINE
        every { behandling.prosessfullmektig } returns null
        every { behandling.gosysOppgaveRequired } returns false
        every { behandling.registreringshjemler } returns mutableSetOf(Registreringshjemmel.ANDRE_TRYGDEAVTALER)
        every { behandling.medunderskriverFlowState } returns no.nav.klage.kodeverk.FlowState.NOT_SENT
        every { behandling.rolFlowState } returns no.nav.klage.kodeverk.FlowState.NOT_SENT
        if (behandling is BehandlingWithEventualKantReference) {
            every { behandling.kantReference } returns kantReference
        }
        if (behandling is Klagebehandling) {
            every { behandling.mottattVedtaksinstans } returns BASELINE.toLocalDate()
        }
        if (behandling is BehandlingWithEventualTrygderettenSaksnummer) {
            every { behandling.trygderettenSaksnummer } returns "2026123"
        }
        if (behandling is BehandlingITrygderetten) {
            every { behandling.sendtTilTrygderetten } returns BASELINE
            every { behandling.kjennelseMottatt } returns BASELINE.plusDays(1)
        }
        return behandling
    }

    private companion object {
        val BASELINE: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
    }
}
