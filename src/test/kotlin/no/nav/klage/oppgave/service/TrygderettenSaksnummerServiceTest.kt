package no.nav.klage.oppgave.service

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.dokument.repositories.DokumentUnderArbeidRepository
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.PartIdType
import no.nav.klage.kodeverk.Sakstype
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.Utfall
import no.nav.klage.kodeverk.hjemmel.Registreringshjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.api.view.TrygderettenSaksnummerEditedView
import no.nav.klage.oppgave.clients.kaka.KakaApiGateway
import no.nav.klage.oppgave.clients.klagenotificationsapi.KlageNotificationsApiClient
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingITrygderetten
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualTrygderettenSaksnummer
import no.nav.klage.oppgave.domain.behandling.BehandlingWithKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithKvalitetsvurdering
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.embedded.Klager
import no.nav.klage.oppgave.domain.behandling.embedded.PartId
import no.nav.klage.oppgave.domain.behandling.embedded.SakenGjelder
import no.nav.klage.oppgave.domain.events.BehandlingChangedEvent
import no.nav.klage.oppgave.exceptions.IllegalOperation
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.exceptions.SectionedValidationErrorWithDetailsException
import no.nav.klage.oppgave.repositories.BehandlingRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.context.ApplicationEventPublisher
import java.time.LocalDateTime
import java.util.Optional
import java.util.UUID

class TrygderettenSaksnummerServiceTest {
    private val repository = mockk<BehandlingRepository>()
    private val kakaApiGateway = mockk<KakaApiGateway>()
    private val tilgangService = mockk<TilgangService>(relaxed = true)
    private val publisher = mockk<ApplicationEventPublisher>(relaxed = true)
    private val innloggetSaksbehandlerService = mockk<InnloggetSaksbehandlerService>()
    private val dokumentRepository = mockk<DokumentUnderArbeidRepository>()
    private val notificationsClient = mockk<KlageNotificationsApiClient>()
    private val kantService = mockk<KantService>()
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
            kantActivationService = mockk(relaxed = true),
        )

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["20260", "not-a-number", "", " ", " 2026123 ", "2026123"])
    fun `setter saves incoming value as supplied and reports duplicates without rejecting them`(saksnummer: String?) {
        behandlingerWithTrygerettenSaksnummer().forEach { behandling ->
            prepare(behandling)
            (behandling as BehandlingWithEventualTrygderettenSaksnummer).trygderettenSaksnummer = "2026001"
            every {
                repository.findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(
                    trygderettenSaksnummer = "2026123",
                )
            } returns listOf(UUID.randomUUID())

            every {
                kantService.updateSaksdata(any<BehandlingWithKantReference>())
            } returns Unit

            every {
                kantService.updateSaksdata(any<BehandlingWithEventualKantReference>())
            } returns Unit

            val result =
                service.setTrygderettenSaksnummer(
                    behandlingId = behandling.id,
                    trygderettenSaksnummer = saksnummer,
                    utfoerendeSaksbehandlerIdent = "TEST",
                )

            assertThat((behandling as BehandlingWithEventualTrygderettenSaksnummer).trygderettenSaksnummer)
                .isEqualTo(saksnummer)
            assertThat(result.modified).isEqualTo(behandling.modified).isAfter(BASELINE)
            assertThat(result.trygderettenSaksnummerIsDuplicate).isEqualTo(saksnummer == "2026123")
            verify(exactly = 1) {
                tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(behandling)
                tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(behandling)
                publisher.publishEvent(
                    match<BehandlingChangedEvent> {
                        it.behandling === behandling &&
                            it.changeList.single().felt == BehandlingChangedEvent.Felt.TRYGDERETTEN_SAKSNUMMER
                    },
                )
            }
            verify(exactly = 0) {
                repository.findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(
                    trygderettenSaksnummer = match { it.isBlank() },
                )
            }
        }
    }

    @Test
    fun `setter clears saksnummer and does not publish an event for a repeated null`() {
        val behandling = behandlingerWithTrygerettenSaksnummer().first()
        prepare(behandling)
        (behandling as BehandlingWithEventualTrygderettenSaksnummer).trygderettenSaksnummer = "2026123"

        every {
            kantService.updateSaksdata(any<BehandlingWithKantReference>())
        } returns Unit

        every {
            kantService.updateSaksdata(any<BehandlingWithEventualKantReference>())
        } returns Unit

        val modified =
            service.setTrygderettenSaksnummer(
                behandlingId = behandling.id,
                trygderettenSaksnummer = null,
                utfoerendeSaksbehandlerIdent = "TEST",
            )
        val repeatedModified =
            service.setTrygderettenSaksnummer(
                behandlingId = behandling.id,
                trygderettenSaksnummer = null,
                utfoerendeSaksbehandlerIdent = "TEST",
            )

        assertThat(behandling.trygderettenSaksnummer).isNull()
        assertThat(repeatedModified).isEqualTo(modified)
        verify(exactly = 1) { publisher.publishEvent(any<BehandlingChangedEvent>()) }
    }

    @Test
    fun `unsupported mandatory types do not publish events`() {
        val mandatory = mockk<AnkebehandlingEtter2027>(relaxed = true)
        every { mandatory.feilregistrering } returns null
        every { mandatory.ferdigstilling } returns null
        prepare(mandatory)
        assertThrows<IllegalOperation> {
            service.setTrygderettenSaksnummer(
                behandlingId = mandatory.id,
                trygderettenSaksnummer = null,
                utfoerendeSaksbehandlerIdent = "TEST",
            )
        }
        verify(exactly = 0) { publisher.publishEvent(any<BehandlingChangedEvent>()) }
    }

    @Test
    fun `denied write access prevents mutation and events`() {
        val behandling = behandlingerWithTrygerettenSaksnummer().first()
        prepare(behandling)
        every { tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(behandling) } throws MissingTilgangException("Test")

        assertThrows<MissingTilgangException> {
            service.setTrygderettenSaksnummer(
                behandlingId = behandling.id,
                trygderettenSaksnummer = "2026123",
                utfoerendeSaksbehandlerIdent = "TEST",
            )
        }

        assertThat((behandling as BehandlingWithEventualTrygderettenSaksnummer).trygderettenSaksnummer).isNull()
        verify(exactly = 0) { publisher.publishEvent(any<BehandlingChangedEvent>()) }
    }

    @Test
    fun `duplicate search detects a matching number`() {
        every {
            repository.findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(
                trygderettenSaksnummer = "2026123",
            )
        } returns listOf(UUID.randomUUID())

        assertThat(service.trygderettenSaksnummerIsDuplicate("2026123")).isTrue()
        verify {
            repository.findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(
                trygderettenSaksnummer = "2026123",
            )
        }
    }

    @Test
    fun `duplicate check excludes current behandling but still detects other matches`() {
        val ownId = UUID.randomUUID()
        val otherId = UUID.randomUUID()
        listOf(
            emptyList<UUID>() to false,
            listOf(ownId) to false,
            listOf(otherId) to true,
            listOf(ownId, otherId) to true,
        ).forEach { (matches, expected) ->
            every {
                repository.findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(
                    trygderettenSaksnummer = "2026123",
                )
            } returns matches

            assertThat(
                service.trygderettenSaksnummerIsDuplicate(
                    trygderettenSaksnummer = "2026123",
                    excludeBehandlingId = ownId,
                ),
            ).isEqualTo(expected)
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["2026123", "legacy-invalid-number"])
    fun `unchanged number returns existing modified without validation or event`(saksnummer: String?) {
        val behandling = behandlingerWithTrygerettenSaksnummer().first()
        prepare(behandling)
        (behandling as BehandlingWithEventualTrygderettenSaksnummer).trygderettenSaksnummer = saksnummer

        assertThat(
            service.setTrygderettenSaksnummer(
                behandlingId = behandling.id,
                trygderettenSaksnummer = saksnummer,
                utfoerendeSaksbehandlerIdent = "TEST",
            ),
        ).isEqualTo(TrygderettenSaksnummerEditedView(modified = BASELINE, trygderettenSaksnummerIsDuplicate = false))
        verify(exactly = 0) {
            publisher.publishEvent(any<BehandlingChangedEvent>())
        }
    }

    @Test
    fun `unchanged number still reports duplicate`() {
        val behandling = behandlingerWithTrygerettenSaksnummer().first()
        prepare(behandling)
        (behandling as BehandlingWithEventualTrygderettenSaksnummer).trygderettenSaksnummer = "2026123"
        every {
            repository.findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(
                trygderettenSaksnummer = "2026123",
            )
        } returns listOf(behandling.id, UUID.randomUUID())

        assertThat(
            service.setTrygderettenSaksnummer(
                behandlingId = behandling.id,
                trygderettenSaksnummer = "2026123",
                utfoerendeSaksbehandlerIdent = "TEST",
            ),
        ).isEqualTo(TrygderettenSaksnummerEditedView(modified = BASELINE, trygderettenSaksnummerIsDuplicate = true))
        verify(exactly = 0) {
            publisher.publishEvent(any<BehandlingChangedEvent>())
        }
    }

    @Test
    fun `ordinary and opphevet finalize validation require a number for both trygderettenSaksnummer types`() {
        behandlingerWithTrygerettenSaksnummer().forEach { behandling ->
            prepare(behandling)
            prepareForFinalize(behandling)

            listOf(null, "", " ").forEach { missingNumber ->
                (behandling as BehandlingWithEventualTrygderettenSaksnummer).trygderettenSaksnummer = missingNumber
                listOf(false, true).forEach { opphevet ->
                    val exception =
                        assertThrows<SectionedValidationErrorWithDetailsException> {
                            service.validateBehandlingBeforeFinalize(
                                behandlingId = behandling.id,
                                nyBehandlingEtterTROpphevet = opphevet,
                            )
                        }
                    assertThat(exception.sections.single().section).isEqualTo("behandling")
                    val property =
                        exception.sections
                            .single()
                            .properties
                            .single()
                    assertThat(property.field).isEqualTo("trygderettenSaksnummer")
                    assertThat(property.reason)
                        .isEqualTo("Sett saksnummeret i Trygderetten før du fullfører behandlingen.")
                }
            }

            (behandling as BehandlingWithEventualTrygderettenSaksnummer).trygderettenSaksnummer = "2026123"
            listOf(false, true).forEach { opphevet ->
                service.validateBehandlingBeforeFinalize(
                    behandlingId = behandling.id,
                    nyBehandlingEtterTROpphevet = opphevet,
                )
            }
        }
        verify(exactly = 0) {
            repository.findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(
                trygderettenSaksnummer = any(),
            )
        }
    }

    @Test
    fun `ordinary and opphevet finalize validation reject invalid number formats for both trygderettenSaksnummer types`() {
        behandlingerWithTrygerettenSaksnummer().forEach { behandling ->
            prepare(behandling)
            prepareForFinalize(behandling)
            (behandling as BehandlingWithEventualTrygderettenSaksnummer).trygderettenSaksnummer = "20260"

            listOf(false, true).forEach { opphevet ->
                val exception =
                    assertThrows<SectionedValidationErrorWithDetailsException> {
                        service.validateBehandlingBeforeFinalize(
                            behandlingId = behandling.id,
                            nyBehandlingEtterTROpphevet = opphevet,
                        )
                    }

                assertThat(exception.sections.single().section).isEqualTo("behandling")
                val property =
                    exception.sections
                        .single()
                        .properties
                        .single()
                assertThat(property.field).isEqualTo("trygderettenSaksnummer")
                assertThat(property.reason).isEqualTo(
                    "Saksnummeret i Trygderetten er ugyldig. Bruk årstall etterfulgt av et løpenummer større enn null.",
                )
            }
            verify(exactly = 0) {
                repository.findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(
                    trygderettenSaksnummer = any(),
                )
            }
        }
    }

    @Test
    fun `ordinary and opphevet finalize validation allow duplicate numbers on both trygderettenSaksnummer types`() {
        behandlingerWithTrygerettenSaksnummer().forEach { behandling ->
            prepare(behandling)
            prepareForFinalize(behandling)
            (behandling as BehandlingWithEventualTrygderettenSaksnummer).trygderettenSaksnummer = "2026123"
            every {
                repository.findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(
                    trygderettenSaksnummer = "2026123",
                )
            } returns listOf(behandling.id, UUID.randomUUID())

            listOf(false, true).forEach { opphevet ->
                service.validateBehandlingBeforeFinalize(
                    behandlingId = behandling.id,
                    nyBehandlingEtterTROpphevet = opphevet,
                )
            }
        }
    }

    @Test
    fun `alternative successor validation still allows missing number for both trygderettenSaksnummer types`() {
        behandlingerWithTrygerettenSaksnummer().forEach { behandling ->
            prepare(behandling)
            every { dokumentRepository.findByBehandlingIdAndMarkertFerdigIsNull(behandling.id) } returns emptySet()

            service.validateTrygderettenbehandlingBeforeNyBehandling(behandling.id)
        }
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

    private fun prepareForFinalize(behandling: Behandling) {
        behandling.utfall =
            if (behandling is AnkeITrygderettenbehandlingFoer2027) Utfall.OPPHEVET else Utfall.GJENOPPTATT_OPPHEVET
        behandling.registreringshjemler.add(Registreringshjemmel.ANDRE_TRYGDEAVTALER)
        (behandling as BehandlingITrygderetten).kjennelseMottatt = BASELINE
        every { dokumentRepository.findByBehandlingIdAndMarkertFerdigIsNull(behandling.id) } returns emptySet()
        every { notificationsClient.getUnreadCount(behandling.id) } returns 0
    }

    private fun behandlingerWithTrygerettenSaksnummer(): List<Behandling> =
        listOf(
            AnkeITrygderettenbehandlingFoer2027(
                sendtTilTrygderetten = BASELINE,
                klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = "synthetic-test")),
                sakenGjelder =
                    SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = "synthetic-test")),
                prosessfullmektig = null,
                ytelse = Ytelse.OMS_OMP,
                type = Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                kildeReferanse = "synthetic-reference",
                fagsystem = Fagsystem.AO01,
                fagsakId = null,
                sakstype = Sakstype.GENERELL_SAK,
                arkivsaksnummer = "TEST",
                mottattKlageinstans = BASELINE,
                modified = BASELINE,
                previousSaksbehandlerident = null,
                gosysOppgaveId = null,
                gosysOppgaveRequired = false,
                initiatingSystem = Behandling.InitiatingSystem.KABAL,
                previousBehandlingId = null,
            ),
            GjenopptakITrygderettenbehandlingFoer2027(
                sendtTilTrygderetten = BASELINE,
                klager = Klager(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = "synthetic-test")),
                sakenGjelder =
                    SakenGjelder(id = UUID.randomUUID(), partId = PartId(type = PartIdType.PERSON, value = "synthetic-test")),
                prosessfullmektig = null,
                ytelse = Ytelse.OMS_OMP,
                type = Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                kildeReferanse = "synthetic-reference",
                fagsystem = Fagsystem.AO01,
                fagsakId = null,
                sakstype = Sakstype.GENERELL_SAK,
                arkivsaksnummer = "TEST",
                mottattKlageinstans = BASELINE,
                modified = BASELINE,
                previousSaksbehandlerident = null,
                gosysOppgaveId = null,
                gosysOppgaveRequired = false,
                initiatingSystem = Behandling.InitiatingSystem.KABAL,
                previousBehandlingId = null,
            ),
        )

    private companion object {
        val BASELINE: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
    }
}
