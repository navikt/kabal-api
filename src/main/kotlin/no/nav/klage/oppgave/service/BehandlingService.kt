package no.nav.klage.oppgave.service

import no.nav.klage.dokument.api.view.JournalfoertDokumentReference
import no.nav.klage.dokument.domain.SmartDocumentAccessBehandlingEvent
import no.nav.klage.dokument.domain.dokumenterunderarbeid.Adresse
import no.nav.klage.dokument.exceptions.DokumentValidationException
import no.nav.klage.dokument.repositories.DokumentUnderArbeidRepository
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.FradelingReason
import no.nav.klage.kodeverk.SattPaaVentReason
import no.nav.klage.kodeverk.Tema
import no.nav.klage.kodeverk.TimeUnitType
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.Utfall
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.hjemmel.Registreringshjemmel
import no.nav.klage.kodeverk.hjemmel.ytelseToRegistreringshjemlerV2
import no.nav.klage.kodeverk.typeToSattPaaVentReason
import no.nav.klage.kodeverk.typeToUtfall
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.api.mapper.BehandlingMapper
import no.nav.klage.oppgave.api.view.BehandlingDetaljerView
import no.nav.klage.oppgave.api.view.BehandlingFullfoertView
import no.nav.klage.oppgave.api.view.DokumenterResponse
import no.nav.klage.oppgave.api.view.ExtraUtfallEditedView
import no.nav.klage.oppgave.api.view.FeilregistreringResponse
import no.nav.klage.oppgave.api.view.FlowStateView
import no.nav.klage.oppgave.api.view.FradeltSaksbehandlerViewWrapped
import no.nav.klage.oppgave.api.view.FullmektigInput
import no.nav.klage.oppgave.api.view.GosysOppgaveEditedView
import no.nav.klage.oppgave.api.view.GosysOppgaveInput
import no.nav.klage.oppgave.api.view.GosysOppgaveView
import no.nav.klage.oppgave.api.view.HistoryResponse
import no.nav.klage.oppgave.api.view.MedunderskriverWrapped
import no.nav.klage.oppgave.api.view.OppgaveView
import no.nav.klage.oppgave.api.view.RolView
import no.nav.klage.oppgave.api.view.Rols
import no.nav.klage.oppgave.api.view.SaksbehandlerView
import no.nav.klage.oppgave.api.view.SaksbehandlerViewWrapped
import no.nav.klage.oppgave.api.view.SattPaaVentInput
import no.nav.klage.oppgave.api.view.TrygderettenSaksnummerEditedView
import no.nav.klage.oppgave.api.view.UtfallEditedView
import no.nav.klage.oppgave.api.view.WithPrevious
import no.nav.klage.oppgave.api.view.kabin.CompletedBehandling
import no.nav.klage.oppgave.api.view.kabin.toKabinPartView
import no.nav.klage.oppgave.clients.arbeidoginntekt.ArbeidOgInntektClient
import no.nav.klage.oppgave.clients.ereg.EregClient
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.Medunderskrivere
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.Saksbehandlere
import no.nav.klage.oppgave.clients.kaka.KakaApiGateway
import no.nav.klage.oppgave.clients.klagenotificationsapi.KlageNotificationsApiClient
import no.nav.klage.oppgave.clients.klanke.HandledInKabalInput
import no.nav.klage.oppgave.clients.klanke.SakAssignedInput
import no.nav.klage.oppgave.clients.saf.SafFacade
import no.nav.klage.oppgave.clients.saf.graphql.Journalstatus
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingITrygderetten
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualTrygderettenSaksnummer
import no.nav.klage.oppgave.domain.behandling.BehandlingWithKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithKvalitetsvurdering
import no.nav.klage.oppgave.domain.behandling.BehandlingWithTrygderettenMetadata
import no.nav.klage.oppgave.domain.behandling.BehandlingWithVarsletBehandlingstid
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Klagebehandling
import no.nav.klage.oppgave.domain.behandling.Omgjoeringskravbehandling
import no.nav.klage.oppgave.domain.behandling.embedded.Feilregistrering
import no.nav.klage.oppgave.domain.behandling.embedded.Mottaker
import no.nav.klage.oppgave.domain.behandling.embedded.PartId
import no.nav.klage.oppgave.domain.behandling.embedded.SattPaaVent
import no.nav.klage.oppgave.domain.behandling.embedded.VarsletBehandlingstid
import no.nav.klage.oppgave.domain.behandling.noKvalitetsvurderingNeeded
import no.nav.klage.oppgave.domain.behandling.noRegistringshjemmelNeeded
import no.nav.klage.oppgave.domain.behandling.setters.AnkeITrygderettenbehandlingSetters.setNyAnkebehandlingKA
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingITrygderettenSetters.setKjennelseMottatt
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingITrygderettenSetters.setNyBehandlingEtterTROpphevet
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingITrygderettenSetters.setSendtTilTrygderetten
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingITrygderettenSetters.setTrygderettenSaksnummer
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.addSaksdokumenter
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.clearSaksdokumenter
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.removeSaksdokument
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.removeSaksdokumenter
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setAvsluttGosysOppgave
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setAvsluttetAvSaksbehandler
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setExtraUtfallSet
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setFeilregistrering
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setForsterketRett
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setFrist
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setFullmektig
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setGosysOppgaveId
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setGosysOppgaveUpdate
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setIgnoreGosysOppgave
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setInnsendingshjemler
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setKlager
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setMedunderskriverFlowState
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setMedunderskriverNavIdent
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setMottattKlageinstans
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setPaaanketVedtaksdato
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setROLFlowState
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setROLIdent
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setROLReturnedDate
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setRegistreringshjemler
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setSattPaaVent
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setTilbakekreving
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setTildeling
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingSetters.setUtfall
import no.nav.klage.oppgave.domain.behandling.setters.BehandlingWithVarsletBehandlingstidSetters.setVarsletBehandlingstid
import no.nav.klage.oppgave.domain.behandling.setters.GjenopptakITrygderettenbehandlingSetters.setNyGjenopptaksbehandlingKA
import no.nav.klage.oppgave.domain.behandling.setters.KlagebehandlingSetters.setMottattVedtaksinstans
import no.nav.klage.oppgave.domain.behandling.subentities.Saksdokument
import no.nav.klage.oppgave.domain.behandling.utfallITrygderettenOpphevetEllerHenvist
import no.nav.klage.oppgave.domain.behandling.ytelserNoLongerInInfotrygd
import no.nav.klage.oppgave.domain.events.BehandlingChangedEvent
import no.nav.klage.oppgave.domain.events.BehandlingReadyForAvslutningEvent
import no.nav.klage.oppgave.domain.kafka.BehandlingFerdigstiltEvent
import no.nav.klage.oppgave.domain.kafka.Employee
import no.nav.klage.oppgave.domain.kafka.ExternalType
import no.nav.klage.oppgave.domain.kafka.ExtraUtfallEvent
import no.nav.klage.oppgave.domain.kafka.FeilregistreringEvent
import no.nav.klage.oppgave.domain.kafka.FullmektigEvent
import no.nav.klage.oppgave.domain.kafka.GosysoppgaveEvent
import no.nav.klage.oppgave.domain.kafka.IncludedDocumentsChangedEvent
import no.nav.klage.oppgave.domain.kafka.InnsendingshjemlerEvent
import no.nav.klage.oppgave.domain.kafka.InternalBehandlingEvent
import no.nav.klage.oppgave.domain.kafka.InternalEventType
import no.nav.klage.oppgave.domain.kafka.JournalfoertDokument
import no.nav.klage.oppgave.domain.kafka.KlagerEvent
import no.nav.klage.oppgave.domain.kafka.MedunderskriverEvent
import no.nav.klage.oppgave.domain.kafka.MinimalEvent
import no.nav.klage.oppgave.domain.kafka.MottattVedtaksinstansEvent
import no.nav.klage.oppgave.domain.kafka.Part
import no.nav.klage.oppgave.domain.kafka.RegistreringshjemlerEvent
import no.nav.klage.oppgave.domain.kafka.RolEvent
import no.nav.klage.oppgave.domain.kafka.SattPaaVentEvent
import no.nav.klage.oppgave.domain.kafka.TilbakekrevingEvent
import no.nav.klage.oppgave.domain.kafka.TildelingEvent
import no.nav.klage.oppgave.domain.kafka.UtfallEvent
import no.nav.klage.oppgave.domain.kafka.VarsletFristEvent
import no.nav.klage.oppgave.domain.kafka.currentTraceparent
import no.nav.klage.oppgave.exceptions.BehandlingAvsluttetException
import no.nav.klage.oppgave.exceptions.BehandlingNotFoundException
import no.nav.klage.oppgave.exceptions.DuplicateGosysOppgaveIdException
import no.nav.klage.oppgave.exceptions.FeilregistreringException
import no.nav.klage.oppgave.exceptions.GosysOppgaveNotFoundException
import no.nav.klage.oppgave.exceptions.IllegalOperation
import no.nav.klage.oppgave.exceptions.InvalidProperty
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.exceptions.SectionedValidationErrorWithDetailsException
import no.nav.klage.oppgave.exceptions.ValidationSection
import no.nav.klage.oppgave.repositories.BehandlingRepository
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.TrygderettenSaksnummer
import no.nav.klage.oppgave.util.findDateBasedOnTimeUnitTypeAndUnits
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.getPartIdFromIdentifikator
import no.nav.klage.oppgave.util.getTeamLogger
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@Service
@Transactional
class BehandlingService(
    private val behandlingRepository: BehandlingRepository,
    private val tilgangService: TilgangService,
    private val applicationEventPublisher: ApplicationEventPublisher,
    private val kakaApiGateway: KakaApiGateway,
    private val kantService: KantService,
    private val kantActivationService: KantActivationService,
    private val dokumentService: DokumentService,
    private val dokumentUnderArbeidRepository: DokumentUnderArbeidRepository,
    private val kabalInnstillingerService: KabalInnstillingerService,
    private val innloggetSaksbehandlerService: InnloggetSaksbehandlerService,
    private val arbeidOgInntektClient: ArbeidOgInntektClient,
    private val klankeService: KlankeService,
    private val eregClient: EregClient,
    private val saksbehandlerService: SaksbehandlerService,
    private val behandlingMapper: BehandlingMapper,
    private val historyService: HistoryService,
    private val kafkaInternalEventService: KafkaInternalEventService,
    private val partSearchService: PartSearchService,
    private val safFacade: SafFacade,
    @Value($$"${SYSTEMBRUKER_IDENT}") private val systembrukerIdent: String,
    private val tokenUtil: TokenUtil,
    private val gosysOppgaveService: GosysOppgaveService,
    private val kodeverkService: KodeverkService,
    private val klageNotificationsApiClient: KlageNotificationsApiClient,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
        private val teamLogger = getTeamLogger()
        private val jacksonObjectMapper = jacksonObjectMapper()
    }

    fun ferdigstillBehandling(
        behandlingId: UUID,
        innloggetIdent: String,
        gosysOppgaveInput: GosysOppgaveInput?,
        nyBehandlingEtterTROpphevet: Boolean,
    ): BehandlingFullfoertView {
        validateGosysOppgaveInputChoices(gosysOppgaveInput)

        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
            )

        val ankeITRHenvist =
            (
                behandling is AnkeITrygderettenbehandlingFoer2027 ||
                    behandling is AnkeITrygderettenbehandlingEtter2027
            ) &&
                behandling.utfall == Utfall.HENVIST

        if ((ankeITRHenvist || nyBehandlingEtterTROpphevet) && gosysOppgaveInput != null) {
            throw SectionedValidationErrorWithDetailsException(
                title = "Validation error",
                sections =
                    listOf(
                        ValidationSection(
                            section = "behandling",
                            properties =
                                listOf(
                                    InvalidProperty(
                                        field = "gosysOppgaveUpdate",
                                        reason =
                                            "Gosys-oppgaven kan ikke oppdateres for en ankebehandling som er henvist eller opphevet " +
                                                "fra Trygderetten, og der det skal opprettes ny behandling i KA.",
                                    ),
                                ),
                        ),
                    ),
            )
        }

        val behandlingShouldBeCompletedInKA = behandling.shouldBeCompletedInKA()

        if (behandlingShouldBeCompletedInKA && gosysOppgaveInput != null) {
            throw SectionedValidationErrorWithDetailsException(
                title = "Validation error",
                sections =
                    listOf(
                        ValidationSection(
                            section = "behandling",
                            properties =
                                listOf(
                                    InvalidProperty(
                                        field = "gosysOppgaveUpdate",
                                        reason =
                                            "Gosys-oppgaven skal ikke oppdateres da den automatisk vil bli avsluttet i Kabal ved " +
                                                "fullføring.",
                                    ),
                                ),
                        ),
                    ),
            )
        }

        if (behandling.ferdigstilling != null) throw BehandlingAvsluttetException("Behandlingen er avsluttet")

        // Forretningsmessige krav før vedtak kan ferdigstilles
        validateBehandlingBeforeFinalize(
            behandlingId = behandlingId,
            nyBehandlingEtterTROpphevet = nyBehandlingEtterTROpphevet,
        )

        if (nyBehandlingEtterTROpphevet) {
            return behandlingMapper.mapToBehandlingFullfoertView(
                setNyBehandlingEtterTROpphevetAndSetToAvsluttet(
                    behandlingId = behandlingId,
                    utfoerendeSaksbehandlerIdent = innloggetIdent,
                ),
            )
        }

        validateAndUpdateGosysOppgaveInput(
            behandling = behandling,
            behandlingShouldBeCompletedInKA = behandlingShouldBeCompletedInKA,
            ankeITRHenvist = ankeITRHenvist,
            gosysOppgaveInput = gosysOppgaveInput,
            innloggetIdent = innloggetIdent,
        )

        applicationEventPublisher.publishEvent(SmartDocumentAccessBehandlingEvent(behandling))

        // Her settes en markør som så brukes async i kallet klagebehandlingRepository.findByAvsluttetIsNullAndAvsluttetAvSaksbehandlerIsNotNull
        return behandlingMapper.mapToBehandlingFullfoertView(
            markerBehandlingSomAvsluttetAvSaksbehandler(
                behandling,
                innloggetIdent,
            ),
        )
    }

    private fun validateGosysOppgaveInputChoices(gosysOppgaveInput: GosysOppgaveInput?) {
        if (gosysOppgaveInput == null) return

        val numberOfChoices =
            listOf(
                gosysOppgaveInput.gosysOppgaveUpdate != null,
                gosysOppgaveInput.ignoreGosysOppgave == true,
                gosysOppgaveInput.avsluttGosysOppgave != null,
            ).count { it }

        val reason =
            if (numberOfChoices > 1) {
                "Du kan bare velge ett av alternativene: oppdatere, avslutte eller ignorere Gosys-oppgaven."
            } else if (gosysOppgaveInput.avsluttGosysOppgave?.kommentar?.isBlank() == true) {
                "Du må skrive en kommentar når Gosys-oppgaven skal avsluttes."
            } else {
                return
            }

        throw SectionedValidationErrorWithDetailsException(
            title = "Validation error",
            sections =
                listOf(
                    ValidationSection(
                        section = "behandling",
                        properties =
                            listOf(
                                InvalidProperty(
                                    field = "gosysOppgaveInput",
                                    reason = reason,
                                ),
                            ),
                    ),
                ),
        )
    }

    private fun validateAndUpdateGosysOppgaveInput(
        behandling: Behandling,
        gosysOppgaveInput: GosysOppgaveInput?,
        innloggetIdent: String,
        behandlingShouldBeCompletedInKA: Boolean,
        ankeITRHenvist: Boolean,
    ) {
        if (behandling.gosysOppgaveId != null) {
            if (behandlingShouldBeCompletedInKA || ankeITRHenvist) {
                // Ikke relevant å håndtere Gosys-oppgave her
                logger.debug("Not updating Gosys oppgave, not relevant for this case.")
                return
            } else {
                val gosysOppgave = gosysOppgaveService.getGosysOppgave(behandling.gosysOppgaveId!!)

                if (!gosysOppgave.editable && gosysOppgaveInput?.ignoreGosysOppgave != true) {
                    throw SectionedValidationErrorWithDetailsException(
                        title = "Validation error",
                        sections =
                            listOf(
                                ValidationSection(
                                    section = "behandling",
                                    properties =
                                        listOf(
                                            InvalidProperty(
                                                field = "gosysOppgaveInput",
                                                reason =
                                                    "Gosys-oppgaven kan ikke redigeres. Du må bekrefte at du fremdeles vil bruke " +
                                                        "denne Gosys-oppgaven, eller velge en annen.",
                                            ),
                                        ),
                                ),
                            ),
                    )
                }

                if (gosysOppgaveInput?.gosysOppgaveUpdate == null &&
                    gosysOppgaveInput?.ignoreGosysOppgave != true &&
                    gosysOppgaveInput?.avsluttGosysOppgave == null
                ) {
                    throw SectionedValidationErrorWithDetailsException(
                        title = "Validation error",
                        sections =
                            listOf(
                                ValidationSection(
                                    section = "behandling",
                                    properties =
                                        listOf(
                                            InvalidProperty(
                                                field = "gosysOppgaveUpdate",
                                                reason =
                                                    "Du må oppdatere, avslutte eller ignorere Gosys-oppgaven for å avslutte behandlingen.",
                                            ),
                                        ),
                                ),
                            ),
                    )
                } else {
                    if (gosysOppgaveInput.gosysOppgaveUpdate != null) {
                        if ((
                                behandling.type in
                                    listOf(
                                        Type.ANKE_FOER_2027,
                                        Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
                                    ) && behandling.shouldBeSentToTrygderetten()
                            ) ||
                            (behandling.type in listOf(Type.ANKE_ETTER_2027, Type.BEGJAERING_OM_GJENOPPTAK_ETTER_2027))
                        ) {
                            if (gosysOppgaveInput.gosysOppgaveUpdate.mappeId == null) {
                                throw SectionedValidationErrorWithDetailsException(
                                    title = "Validation error",
                                    sections =
                                        listOf(
                                            ValidationSection(
                                                section = "behandling",
                                                properties =
                                                    listOf(
                                                        InvalidProperty(
                                                            field = "gosysOppgaveUpdate",
                                                            reason = "Du må oppgi hvilken enhetsmappe denne saken skal overføres til.",
                                                        ),
                                                    ),
                                            ),
                                        ),
                                )
                            }
                        }
                        logger.debug("Updating behandling with gosysOppgaveInput")
                        behandling.setGosysOppgaveUpdate(
                            tildeltEnhet = gosysOppgaveInput.gosysOppgaveUpdate.tildeltEnhet,
                            mappeId = gosysOppgaveInput.gosysOppgaveUpdate.mappeId,
                            kommentar = gosysOppgaveInput.gosysOppgaveUpdate.kommentar,
                            saksbehandlerident = innloggetIdent,
                        )
                    } else if (gosysOppgaveInput.avsluttGosysOppgave != null) {
                        logger.debug("Updating behandling {} with avsluttGosysOppgave", behandling.id)
                        behandling.setAvsluttGosysOppgave(
                            kommentar = gosysOppgaveInput.avsluttGosysOppgave.kommentar.trim(),
                            saksbehandlerident = innloggetIdent,
                        )
                    } else {
                        logger.debug("Updating behandling with ignoreGosysOppgave")
                        // Her må ignoreGosysOppgave være true
                        behandling.setIgnoreGosysOppgave(
                            ignoreGosysOppgaveNewValue = true,
                            saksbehandlerident = innloggetIdent,
                        )
                    }
                }
            }
        }
    }

    private fun markerBehandlingSomAvsluttetAvSaksbehandler(
        behandling: Behandling,
        innloggetIdent: String,
    ): Behandling {
        val event =
            behandling.setAvsluttetAvSaksbehandler(
                saksbehandlerident = innloggetIdent,
                saksbehandlernavn = saksbehandlerService.getNameForIdentDefaultIfNull(innloggetIdent),
            )
        applicationEventPublisher.publishEvent(event)
        applicationEventPublisher.publishEvent(BehandlingReadyForAvslutningEvent(behandlingId = behandling.id))

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    BehandlingFerdigstiltEvent(
                        actor =
                            Employee(
                                navIdent = innloggetIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(innloggetIdent),
                            ),
                        timestamp = behandling.modified,
                        avsluttetAvSaksbehandlerDate = behandling.ferdigstilling!!.avsluttetAvSaksbehandler,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandling.id,
            type = InternalEventType.FERDIGSTILT,
        )

        return behandling
    }

    fun validateBehandlingBeforeFinalize(
        behandlingId: UUID,
        nyBehandlingEtterTROpphevet: Boolean,
    ) {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        val dokumentValidationErrors = mutableListOf<InvalidProperty>()
        val behandlingValidationErrors = mutableListOf<InvalidProperty>()
        val notificationValidationErrors = mutableListOf<InvalidProperty>()
        val sectionList = mutableListOf<ValidationSection>()

        if (nyBehandlingEtterTROpphevet) {
            if (behandling is AnkeITrygderettenbehandlingFoer2027 ||
                behandling is AnkeITrygderettenbehandlingEtter2027
            ) {
                if (behandling.utfall != Utfall.OPPHEVET) {
                    throw IllegalOperation(
                        "NyBehandlingEtterTROpphevet kan kun opprettes på Anke i Trygderetten hvis utfall er 'Opphevet'.",
                    )
                }
            } else if (behandling is GjenopptakITrygderettenbehandlingFoer2027 ||
                behandling is GjenopptakITrygderettenbehandlingEtter2027
            ) {
                if (behandling.utfall != Utfall.GJENOPPTATT_OPPHEVET) {
                    throw IllegalOperation(
                        "NyBehandlingEtterTROpphevet kan kun opprettes på Gjenopptak i Trygderetten hvis utfall er 'Gjenopptatt - Opphevet'.",
                    )
                }
            } else {
                throw IllegalOperation("NyBehandlingEtterTROpphevet kan kun brukes på behandlinger i Trygderetten.")
            }
        }

        val unfinishedDocuments =
            dokumentUnderArbeidRepository.findByBehandlingIdAndMarkertFerdigIsNull(behandling.id)

        if (unfinishedDocuments.isNotEmpty()) {
            dokumentValidationErrors.add(
                InvalidProperty(
                    field = "underArbeid",
                    reason = "Ferdigstill eller slett alle dokumenter under arbeid.",
                ),
            )
        }

        if (dokumentValidationErrors.isNotEmpty()) {
            sectionList.add(
                ValidationSection(
                    section = "dokumenter",
                    properties = dokumentValidationErrors,
                ),
            )
        }

        if (behandling is BehandlingWithEventualTrygderettenSaksnummer) {
            val saksnummer = behandling.trygderettenSaksnummer
            val reason =
                when {
                    saksnummer.isNullOrBlank() -> {
                        "Sett saksnummeret i Trygderetten før du fullfører behandlingen."
                    }

                    !TrygderettenSaksnummer.isValid(saksnummer) -> {
                        "Saksnummeret i Trygderetten er ugyldig. Bruk årstall etterfulgt av et løpenummer større enn null."
                    }

                    else -> {
                        null
                    }
                }
            if (reason != null) {
                behandlingValidationErrors.add(
                    InvalidProperty(
                        field = "trygderettenSaksnummer",
                        reason = reason,
                    ),
                )
            }
        }

        if (behandling.utfall == null) {
            behandlingValidationErrors.add(
                InvalidProperty(
                    field = "utfall",
                    reason = "Sett et utfall på saken.",
                ),
            )
        }

        // TODO: Create test for invalid utfall when such are added
        if (behandling.utfall != null && behandling.utfall !in typeToUtfall[behandling.type]!!) {
            behandlingValidationErrors.add(
                InvalidProperty(
                    field = "utfall",
                    reason = "Dette utfallet er ikke gyldig for denne behandlingstypen.",
                ),
            )
        }

        if (behandling.utfall !in noRegistringshjemmelNeeded) {
            if (behandling.registreringshjemler.isEmpty()) {
                behandlingValidationErrors.add(
                    InvalidProperty(
                        field = "hjemmel",
                        reason = "Sett en eller flere hjemler på saken.",
                    ),
                )
            }
        }

        if (behandling.utfall !in noKvalitetsvurderingNeeded) {
            val kvalitetsvurderingValidationErrors =
                when {
                    behandling is BehandlingWithKantReference -> {
                        kantService.getValidationErrors(behandling)
                    }

                    behandling is BehandlingWithEventualKantReference && behandling.kantReference != null -> {
                        kantService.getValidationErrors(behandling)
                    }

                    behandling.type == Type.KLAGE ||
                        (behandling.type == Type.ANKE_FOER_2027 && !kantActivationService.isActive()) -> {
                        kakaApiGateway.getValidationErrors(behandling as BehandlingWithKvalitetsvurdering)
                    }

                    else -> {
                        emptyList()
                    }
                }

            if (kvalitetsvurderingValidationErrors.isNotEmpty()) {
                sectionList.add(
                    ValidationSection(
                        section = "kvalitetsvurdering",
                        properties = kvalitetsvurderingValidationErrors,
                    ),
                )
            }
        }

        if (LocalDateTime.now().isBefore(behandling.mottattKlageinstans)) {
            behandlingValidationErrors.add(
                InvalidProperty(
                    field = "mottattKlageinstans",
                    reason = "Denne datoen kan ikke være i fremtiden.",
                ),
            )
        }

        if (behandling is Klagebehandling &&
            LocalDate.now().isBefore(behandling.mottattVedtaksinstans)
        ) {
            behandlingValidationErrors.add(
                InvalidProperty(
                    field = "mottattVedtaksinstans",
                    reason = "Denne datoen kan ikke være i fremtiden.",
                ),
            )
        }

        if (behandling is BehandlingITrygderetten) {
            if (behandling.kjennelseMottatt == null) {
                behandlingValidationErrors.add(
                    InvalidProperty(
                        field = "kjennelseMottatt",
                        reason = "Denne datoen må være satt.",
                    ),
                )
            }

            if (behandling.kjennelseMottatt != null &&
                behandling.sendtTilTrygderetten.isAfter(behandling.kjennelseMottatt)
            ) {
                behandlingValidationErrors.add(
                    InvalidProperty(
                        field = "sendtTilTrygderetten",
                        reason = "Sendt til Trygderetten må være før Kjennelse mottatt.",
                    ),
                )
            }
        }

        if (behandling.prosessfullmektig?.partId != null) {
            if (behandling.prosessfullmektig?.partId?.isPerson() == false &&
                !eregClient
                    .hentNoekkelInformasjonOmOrganisasjon(behandling.prosessfullmektig!!.partId!!.value)
                    .isActive()
            ) {
                behandlingValidationErrors.add(
                    InvalidProperty(
                        field = "fullmektig",
                        reason = "Fullmektig/organisasjon har opphørt.",
                    ),
                )
            }
        }

        if (behandling.gosysOppgaveRequired && behandling.gosysOppgaveId == null) {
            behandlingValidationErrors.add(
                InvalidProperty(
                    field = "gosysOppgave",
                    reason = "Velg Gosys-oppgave.",
                ),
            )
        }

        if (behandling.medunderskriverFlowState == FlowState.SENT) {
            behandlingValidationErrors.add(
                InvalidProperty(
                    field = "medunderskriver",
                    reason = "Behandlingen er sendt til medunderskriver og kan ikke fullføres før den er tilbake.",
                ),
            )
        }

        if (behandling.rolFlowState == FlowState.SENT) {
            behandlingValidationErrors.add(
                InvalidProperty(
                    field = "rol",
                    reason = "Behandlingen er sendt til rådgivende overlege og kan ikke fullføres før den er tilbake.",
                ),
            )
        }

        validateNotifications(behandlingId = behandlingId, notificationValidationErrors = notificationValidationErrors)

        if (notificationValidationErrors.isNotEmpty()) {
            sectionList.add(
                ValidationSection(
                    section = "notifications",
                    properties = notificationValidationErrors,
                ),
            )
        }

        if (behandlingValidationErrors.isNotEmpty()) {
            sectionList.add(
                ValidationSection(
                    section = "behandling",
                    properties = behandlingValidationErrors,
                ),
            )
        }

        if (sectionList.isNotEmpty()) {
            throw SectionedValidationErrorWithDetailsException(
                title = "Validation error",
                sections = sectionList,
            )
        }
    }

    private fun validateNotifications(
        behandlingId: UUID,
        notificationValidationErrors: MutableList<InvalidProperty>,
    ) {
        try {
            val unreadCount = klageNotificationsApiClient.getUnreadCount(behandlingId)
            if (unreadCount > 0) {
                notificationValidationErrors.add(
                    InvalidProperty(
                        field = "notifications",
                        reason =
                            "Du må markere alle varsler knyttet til behandlingen som lest før du kan fullføre. Uleste varsler: " +
                                "$unreadCount.",
                    ),
                )
            }
        } catch (e: Exception) {
            logger.error("Noe gikk galt ved validering av varsler for behandling $behandlingId", e)
            notificationValidationErrors.add(
                InvalidProperty(
                    field = "notifications",
                    reason = "Noe gikk galt ved validering av varsler. Kontakt Team klage.",
                ),
            )
        }
    }

    fun validateTrygderettenbehandlingBeforeNyBehandling(behandlingId: UUID) {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        if (behandling !is BehandlingITrygderetten) {
            throw RuntimeException("Ugyldig operasjon for behandling av typen ${behandling.type}")
        }

        val dokumentValidationErrors = mutableListOf<InvalidProperty>()
        val behandlingValidationErrors = mutableListOf<InvalidProperty>()
        val sectionList = mutableListOf<ValidationSection>()

        val unfinishedDocuments =
            dokumentUnderArbeidRepository.findByBehandlingIdAndMarkertFerdigIsNull(behandling.id)

        if (unfinishedDocuments.isNotEmpty()) {
            dokumentValidationErrors.add(
                InvalidProperty(
                    field = "underArbeid",
                    reason = "Kan ikke lukke behandling. Ferdigstill eller slett alle dokumenter under arbeid.",
                ),
            )
        }

        if (dokumentValidationErrors.isNotEmpty()) {
            sectionList.add(
                ValidationSection(
                    section = "dokumenter",
                    properties = dokumentValidationErrors,
                ),
            )
        }

        fun getErrorText(prop: String) =
            "Kan ikke lukke behandling. Fjern $prop. Dersom Trygderetten har behandlet saken, kan du ikke starte ny behandling av samme sak."

        if (behandling.utfall != null) {
            when (behandling.utfall) {
                Utfall.HENVIST -> {
                    behandlingValidationErrors.add(
                        InvalidProperty(
                            field = "utfall",
                            reason =
                                "Kan ikke lukke behandling. Dersom resultatet fra Trygderetten er «Henvist», må du først fullføre " +
                                    "registrering av resultatet fra Trygderetten før du kan starte ny behandling. " +
                                    "Når du trykker «Fullfør», vil Kabal opprette en ny ankeoppgave for deg.",
                        ),
                    )
                }

                Utfall.OPPHEVET -> {
                    behandlingValidationErrors.add(
                        InvalidProperty(
                            field = "utfall",
                            reason =
                                "Kan ikke lukke behandling. Dersom resultatet fra Trygderetten er «Opphevet», må du først fullføre " +
                                    "registrering av resultatet fra Trygderetten før du kan starte ny behandling. " +
                                    "Når du trykker «Fullfør», vil du få mulighet til å opprette en ny ankeoppgave.",
                        ),
                    )
                }

                Utfall.GJENOPPTATT_OPPHEVET -> {
                    behandlingValidationErrors.add(
                        InvalidProperty(
                            field = "utfall",
                            reason =
                                "Kan ikke lukke behandling. Dersom resultatet fra Trygderetten er «Gjenopptatt - Opphevet», må du " +
                                    "først fullføre registrering av resultatet fra Trygderetten før du kan starte ny behandling. Når du " +
                                    "trykker «Fullfør», vil du få mulighet til å opprette en ny gjenopptaksbegjæring.",
                        ),
                    )
                }

                else -> {
                    behandlingValidationErrors.add(
                        InvalidProperty(
                            field = "utfall",
                            reason = getErrorText("utfall"),
                        ),
                    )
                }
            }
        }

        if (behandling.kjennelseMottatt != null) {
            behandlingValidationErrors.add(
                InvalidProperty(
                    field = "kjennelseMottatt",
                    reason = getErrorText("kjennelse mottatt"),
                ),
            )
        }

        if (behandlingValidationErrors.isNotEmpty()) {
            sectionList.add(
                ValidationSection(
                    section = "behandling",
                    properties = behandlingValidationErrors,
                ),
            )
        }

        if (sectionList.isNotEmpty()) {
            throw SectionedValidationErrorWithDetailsException(
                title = "Validation error",
                sections = sectionList,
            )
        }
    }

    fun validateFeilregistrering(behandlingId: UUID) {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        validateFeilregistrering(behandling)
    }

    private fun validateFeilregistrering(behandling: Behandling) {
        val dokumentValidationErrors = mutableListOf<InvalidProperty>()
        val sectionList = mutableListOf<ValidationSection>()

        val unfinishedDocuments =
            dokumentUnderArbeidRepository.findByBehandlingIdAndMarkertFerdigIsNull(behandling.id)

        if (unfinishedDocuments.isNotEmpty()) {
            dokumentValidationErrors.add(
                InvalidProperty(
                    field = "underArbeid",
                    reason = "Ferdigstill eller slett alle dokumenter under arbeid.",
                ),
            )
        }

        if (dokumentValidationErrors.isNotEmpty()) {
            sectionList.add(
                ValidationSection(
                    section = "dokumenter",
                    properties = dokumentValidationErrors,
                ),
            )
        }

        if (sectionList.isNotEmpty()) {
            throw SectionedValidationErrorWithDetailsException(
                title = "Validation error",
                sections = sectionList,
            )
        }
    }

    fun fradelSaksbehandlerAndMaybeSetHjemler(
        behandlingId: UUID,
        fradelingReason: FradelingReason,
        utfoerendeSaksbehandlerIdent: String,
        hjemmelIdList: List<String>?,
    ) {
        if (fradelingReason == FradelingReason.FEIL_HJEMMEL) {
            if (hjemmelIdList.isNullOrEmpty()) {
                throw IllegalOperation("Hjemmel må velges når årsak til fradeling er \"Feil hjemmel\"")
            }
            setInnsendingshjemler(
                behandlingId = behandlingId,
                hjemler = hjemmelIdList,
                utfoerendeSaksbehandlerIdent = utfoerendeSaksbehandlerIdent,
            )
        }

        if (fradelingReason == FradelingReason.ANGRET) {
            val behandling = getBehandlingForReadWithoutCheckForAccess(behandlingId)
            if (behandling.tildeling!!.tidspunkt.isBefore(LocalDateTime.now().minusSeconds(30))) {
                throw MissingTilgangException("Det er for sent å angre tildelingen. Du må velge en grunn.")
            }
        }

        if (dokumentUnderArbeidRepository.findByBehandlingIdAndMarkertFerdigIsNull(behandlingId).isNotEmpty()) {
            throw IllegalOperation("Dokumenter under arbeid må ferdigstilles eller slettes før du kan legge tilbake oppgaven.")
        }

        setSaksbehandler(
            behandlingId = behandlingId,
            tildeltSaksbehandlerIdent = null,
            enhetId = null,
            fradelingReason = fradelingReason,
            utfoerendeSaksbehandlerIdent = utfoerendeSaksbehandlerIdent,
            fradelingWithChangedHjemmelIdList = if (!hjemmelIdList.isNullOrEmpty()) hjemmelIdList.joinToString(",") else null,
        )
    }

    fun setSaksbehandler(
        behandlingId: UUID,
        tildeltSaksbehandlerIdent: String?,
        enhetId: String?,
        fradelingReason: FradelingReason?,
        utfoerendeSaksbehandlerIdent: String,
        fradelingWithChangedHjemmelIdList: String? = null,
        systemUserContext: Boolean = false,
    ): SaksbehandlerViewWrapped {
        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                ignoreCheckSkrivetilgang = true,
                systemUserContext = systemUserContext,
            )
        if (tildeltSaksbehandlerIdent != null) {
            // Denne sjekken gjøres kun når det er en tildeling:

            if (!systemUserContext) {
                checkYtelseAccess(tildeltSaksbehandlerIdent = tildeltSaksbehandlerIdent, behandling = behandling)
                checkAnkeTypeAfter2027Access(tildeltSaksbehandlerIdent = tildeltSaksbehandlerIdent, behandlingType = behandling.type)
            }

            if (tildeltSaksbehandlerIdent == behandling.medunderskriver?.saksbehandlerident) {
                setMedunderskriverAndMedunderskriverFlowToNull(
                    behandlingId = behandlingId,
                    systemUserContext = systemUserContext,
                )
            }

            // Transfer notification ownership if there are any notifications, and the behandling was previously assigned
            if (behandling.tildeling?.saksbehandlerident != null) {
                klageNotificationsApiClient.transferNotificationOwnership(
                    behandlingId = behandlingId,
                    newNavIdent = tildeltSaksbehandlerIdent,
                )
            }

            // if fagsystem is Infotrygd also do this.
            if (behandling.shouldUpdateInfotrygd()) {
                logger.debug("Tildeling av behandling skal registreres i Infotrygd.")
                klankeService.setToAssigned(
                    sakId = behandling.kildeReferanse,
                    input =
                        SakAssignedInput(
                            saksbehandlerIdent = tildeltSaksbehandlerIdent,
                            enhetsnummer = enhetId,
                        ),
                )
                logger.debug("Tildeling av behandling ble registrert i Infotrygd.")
            }
        } else {
            // Means fradeling

            if (fradelingReason == null &&
                !innloggetSaksbehandlerService.hasKabalInnsynEgenEnhetRole() &&
                !innloggetSaksbehandlerService.isKabalOppgavestyringAlleEnheter()
            ) {
                throw IllegalOperation(
                    "Kun de med rollen 'innsyn egen enhet' eller 'oppgavestyring alle enheter' kan fradele behandling uten å oppgi årsak.",
                )
            }

            if (behandling.medunderskriverFlowState == FlowState.SENT) {
                throw IllegalOperation("Kan ikke fradele behandling sendt til medunderskriver.")
            }

            val unreadNotificationsForBehandling =
                klageNotificationsApiClient.getUnreadCount(behandlingId = behandlingId)
            if (behandling.tildeling?.saksbehandlerident == utfoerendeSaksbehandlerIdent && unreadNotificationsForBehandling > 0) {
                throw IllegalOperation(
                    "Du må markere alle varsler knyttet til behandlingen som lest før du kan fradele behandlingen. Uleste varsler: $unreadNotificationsForBehandling.",
                )
            }

            // if fagsystem is Infotrygd also do this.
            if (behandling.shouldUpdateInfotrygd() && behandling.type != Type.ANKE_I_TRYGDERETTEN_FOER_2027) {
                logger.debug("Fradeling av behandling skal registreres i Infotrygd.")
                klankeService.setToHandledInKabal(
                    sakId = behandling.kildeReferanse,
                    input =
                        HandledInKabalInput(
                            frist = behandling.frist!!,
                        ),
                )
                logger.debug("Fradeling av behandling ble registrert i Infotrygd.")
            }

            // Perform cleanup

            if (behandling.sattPaaVent != null) {
                // Fjern på vent-status
                setSattPaaVent(
                    behandlingId = behandlingId,
                    utfoerendeSaksbehandlerIdent = utfoerendeSaksbehandlerIdent,
                    systemUserContext =
                        saksbehandlerService.hasKabalOppgavestyringAlleEnheterRole(
                            utfoerendeSaksbehandlerIdent,
                        ),
                    input = null,
                )
            }

            if (behandling is BehandlingWithKvalitetsvurdering) {
                kakaApiGateway.deleteKvalitetsvurdering(
                    kvalitetsvurderingId = behandling.kakaKvalitetsvurderingId!!,
                    kvalitetsvurderingVersion = behandling.kakaKvalitetsvurderingVersion,
                )

                val kakaOutput =
                    kakaApiGateway.createKvalitetsvurdering(
                        kvalitetsvurderingVersion = behandling.kakaKvalitetsvurderingVersion,
                    )

                behandling.kakaKvalitetsvurderingId = kakaOutput.kvalitetsvurderingId
            }

            if (behandling is BehandlingWithKantReference) {
                kantService.deleteSaksdata(behandling = behandling)
                val newSaksdata =
                    kantService.createSaksdataInKant(
                        kabalReference = behandling.id,
                        sakstype = behandling.type,
                        ytelse = behandling.ytelse,
                    )
                behandling.kantReference = newSaksdata.id
            }
            if (behandling is BehandlingWithEventualKantReference && behandling.kantReference != null) {
                kantService.deleteSaksdata(behandling = behandling)

                val newSaksdata =
                    kantService.createSaksdataInKant(
                        kabalReference = behandling.id,
                        sakstype = behandling.type,
                        ytelse = behandling.ytelse,
                    )
                behandling.kantReference = newSaksdata.id
            }

            behandling.utfall = null
            behandling.registreringshjemler.clear()
            behandling.tilbakekreving = false

            klageNotificationsApiClient.deleteNotificationsForBehandling(behandlingId = behandlingId)
        }

        val event =
            behandling.setTildeling(
                nyVerdiSaksbehandlerident = tildeltSaksbehandlerIdent,
                nyVerdiEnhet = enhetId,
                fradelingReason = fradelingReason,
                utfoerendeIdent = utfoerendeSaksbehandlerIdent,
                utfoerendeNavn = getUtfoerendeNavn(utfoerendeSaksbehandlerIdent),
                fradelingWithChangedHjemmelIdList = fradelingWithChangedHjemmelIdList,
            )
        applicationEventPublisher.publishEvent(event)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    TildelingEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = behandling.modified,
                        saksbehandler =
                            if (tildeltSaksbehandlerIdent != null) {
                                Employee(
                                    navIdent = tildeltSaksbehandlerIdent,
                                    navn = saksbehandlerService.getNameForIdentDefaultIfNull(tildeltSaksbehandlerIdent),
                                )
                            } else {
                                null
                            },
                        hjemmelIdList = fradelingWithChangedHjemmelIdList?.split(",") ?: emptyList(),
                        fradelingReasonId = fradelingReason?.id,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.TILDELING,
        )

        applicationEventPublisher.publishEvent(SmartDocumentAccessBehandlingEvent(behandling))

        return getSaksbehandlerViewWrapped(behandling)
    }

    fun setVarsletFrist(
        varsletFrist: LocalDate?,
        varsletBehandlingstidUnitType: TimeUnitType,
        varsletBehandlingstidUnits: Int?,
        behandlingId: UUID,
        systemUserContext: Boolean,
        mottakere: List<Mottaker>,
        doNotSendLetter: Boolean,
        reasonNoLetter: String?,
        fromDate: LocalDate,
        varselType: VarsletBehandlingstid.VarselType,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                ignoreCheckSkrivetilgang = true,
                systemUserContext = systemUserContext,
            )

        val newVarsletFrist =
            (
                varsletFrist
                    ?: findDateBasedOnTimeUnitTypeAndUnits(
                        timeUnitType = varsletBehandlingstidUnitType,
                        units = varsletBehandlingstidUnits!!,
                        fromDate = fromDate,
                    )
            )

        return privateSetVarsletFrist(
            systemUserContext = systemUserContext,
            varsletFrist = newVarsletFrist,
            behandlingstidUnits = varsletBehandlingstidUnits,
            behandlingstidUnitType = varsletBehandlingstidUnitType,
            behandling = behandling,
            mottakere = mottakere,
            varselType = varselType,
            doNotSendLetter = doNotSendLetter,
            reasonNoLetter = reasonNoLetter,
        )
    }

    private fun privateSetVarsletFrist(
        systemUserContext: Boolean,
        varsletFrist: LocalDate,
        behandlingstidUnits: Int?,
        behandlingstidUnitType: TimeUnitType?,
        behandling: Behandling,
        mottakere: List<Mottaker>,
        varselType: VarsletBehandlingstid.VarselType,
        doNotSendLetter: Boolean,
        reasonNoLetter: String?,
    ): LocalDateTime {
        val saksbehandlerIdent = if (systemUserContext) systembrukerIdent else tokenUtil.getIdent()

        val varsletBehandlingstid =
            VarsletBehandlingstid(
                varsletFrist = varsletFrist,
                varsletBehandlingstidUnits = if (behandlingstidUnitType != null) behandlingstidUnits else null,
                varsletBehandlingstidUnitType = if (behandlingstidUnits != null) behandlingstidUnitType else null,
                varselType = varselType,
                doNotSendLetter = doNotSendLetter,
                reasonNoLetter = reasonNoLetter,
            )

        if (behandling is BehandlingWithVarsletBehandlingstid) {
            applicationEventPublisher.publishEvent(
                behandling.setVarsletBehandlingstid(
                    varsletBehandlingstid = varsletBehandlingstid,
                    saksbehandlerident = saksbehandlerIdent,
                    saksbehandlernavn = getUtfoerendeNavn(saksbehandlerIdent),
                    mottakere = mottakere,
                ),
            )
        } else {
            throw IllegalOperation("Behandlingstid kan ikke endres for denne behandlingstypen: ${behandling.javaClass.name}.")
        }

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    VarsletFristEvent(
                        actor =
                            Employee(
                                navIdent = saksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(saksbehandlerIdent),
                            ),
                        timestamp = behandling.modified,
                        varsletFrist = varsletFrist,
                        timesPreviouslyExtended = behandling.getTimesPreviouslyExtended(),
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandling.id,
            type = InternalEventType.VARSLET_FRIST,
        )

        if (behandling.gosysOppgaveId != null) {
            gosysOppgaveService.updateVarsletFristInGosysOppgave(
                behandling = behandling,
                systemContext = systemUserContext,
                throwExceptionIfFerdigstilt = false,
            )
        }

        return behandling.modified
    }

    fun setExpiredTildeltSaksbehandlerToNullInSystemContext(behandlingId: UUID) {
        val behandling = getBehandlingForUpdate(behandlingId = behandlingId, systemUserContext = true)

        if (behandling.medunderskriver != null) {
            logger.debug("Setter medunderskriver til null fordi saksbehandler settes til null i opprydding")
            setMedunderskriverAndMedunderskriverFlowToNull(behandlingId = behandlingId, systemUserContext = true)
        }

        if (behandling.rolIdent != null) {
            logger.debug("Setter ROL til null fordi saksbehandler settes til null i opprydding")
            setRolToNullInSystemContext(behandlingId)
        }

        // if fagsystem is Infotrygd also do this.
        if (behandling.shouldUpdateInfotrygd() && behandling.type != Type.ANKE_I_TRYGDERETTEN_FOER_2027) {
            logger.debug("Fradeling av behandling skal registreres i Infotrygd.")
            klankeService.setToHandledInKabal(
                sakId = behandling.kildeReferanse,
                input =
                    HandledInKabalInput(
                        frist = behandling.frist!!,
                    ),
            )
            logger.debug("Fradeling av behandling ble registrert i Infotrygd.")
        }

        if (behandling.sattPaaVent != null) {
            // Fjern på vent-status
            setSattPaaVent(
                behandlingId = behandlingId,
                utfoerendeSaksbehandlerIdent = systembrukerIdent,
                systemUserContext = true,
                input = null,
            )
        }

        // Fjern påbegynt kvalitetsvurdering.
        if (behandling is BehandlingWithKvalitetsvurdering) {
            kakaApiGateway.deleteKvalitetsvurdering(
                kvalitetsvurderingId = behandling.kakaKvalitetsvurderingId!!,
                kvalitetsvurderingVersion = behandling.kakaKvalitetsvurderingVersion,
            )

            val kakaOutput =
                kakaApiGateway.createKvalitetsvurdering(
                    kvalitetsvurderingVersion = behandling.kakaKvalitetsvurderingVersion,
                )

            behandling.kakaKvalitetsvurderingId = kakaOutput.kvalitetsvurderingId
        }

        if (behandling is BehandlingWithKantReference) {
            kantService.deleteSaksdata(behandling = behandling)
            val newSaksdata =
                kantService.createSaksdataInKant(
                    kabalReference = behandling.id,
                    sakstype = behandling.type,
                    ytelse = behandling.ytelse,
                )
            behandling.kantReference = newSaksdata.id
        } else if (behandling is BehandlingWithEventualKantReference && behandling.kantReference != null) {
            kantService.deleteSaksdata(behandling = behandling)

            val newSaksdata =
                kantService.createSaksdataInKant(
                    kabalReference = behandling.id,
                    sakstype = behandling.type,
                    ytelse = behandling.ytelse,
                )
            behandling.kantReference = newSaksdata.id
        }

        behandling.utfall = null
        behandling.registreringshjemler.clear()
        behandling.tilbakekreving = false

        klageNotificationsApiClient.deleteNotificationsForBehandling(behandlingId = behandlingId)

        val event =
            behandling.setTildeling(
                nyVerdiSaksbehandlerident = null,
                nyVerdiEnhet = null,
                fradelingReason = FradelingReason.UTGAATT,
                utfoerendeIdent = systembrukerIdent,
                utfoerendeNavn = systembrukerIdent,
                fradelingWithChangedHjemmelIdList = null,
            )
        applicationEventPublisher.publishEvent(event)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    TildelingEvent(
                        actor =
                            Employee(
                                navIdent = systembrukerIdent,
                                navn = systembrukerIdent,
                            ),
                        timestamp = behandling.modified,
                        saksbehandler = null,
                        hjemmelIdList = emptyList(),
                        fradelingReasonId = FradelingReason.UTGAATT.id,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.TILDELING,
        )

        applicationEventPublisher.publishEvent(SmartDocumentAccessBehandlingEvent(behandling))
    }

    fun setMedunderskriverAndMedunderskriverFlowToNull(
        behandlingId: UUID,
        systemUserContext: Boolean,
    ) {
        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                ignoreCheckSkrivetilgang = true,
                systemUserContext = systemUserContext,
            )
        val utfoerendeIdent =
            if (systemUserContext) systembrukerIdent else innloggetSaksbehandlerService.getInnloggetIdent()
        val utfoerendeNavn = if (systemUserContext) systembrukerIdent else getUtfoerendeNavn(utfoerendeIdent)

        if (behandling.medunderskriverFlowState !in
            listOf(
                FlowState.RETURNED,
                FlowState.RETURNED_APPROVED,
                FlowState.RETURNED_NOT_APPROVED,
            )
        ) {
            val medunderskriverFlowEvent =
                behandling.setMedunderskriverFlowState(
                    nyMedunderskriverFlowState = FlowState.NOT_SENT,
                    utfoerendeIdent = utfoerendeIdent,
                    utfoerendeNavn = utfoerendeNavn,
                )
            applicationEventPublisher.publishEvent(medunderskriverFlowEvent)
        }

        val medunderskriverIdentEvent =
            behandling.setMedunderskriverNavIdent(
                nyMedunderskriverNavIdent = null,
                nyMedunderskriverEnhet = null,
                utfoerendeIdent = utfoerendeIdent,
                utfoerendeNavn = utfoerendeNavn,
            )
        applicationEventPublisher.publishEvent(medunderskriverIdentEvent)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    MedunderskriverEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeIdent,
                                navn = utfoerendeNavn,
                            ),
                        timestamp = behandling.modified,
                        medunderskriver = null,
                        flowState = FlowState.NOT_SENT,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.MEDUNDERSKRIVER,
        )
    }

    fun setRolToNullInSystemContext(behandlingId: UUID) {
        val behandling = getBehandlingForUpdate(behandlingId = behandlingId, systemUserContext = true)

        if (behandling.rolFlowState != FlowState.RETURNED) {
            val rolFlowStateEvent =
                behandling.setROLFlowState(
                    newROLFlowStateState = FlowState.NOT_SENT,
                    utfoerendeIdent = systembrukerIdent,
                    utfoerendeNavn = systembrukerIdent,
                )
            applicationEventPublisher.publishEvent(rolFlowStateEvent)

            if (behandling.rolReturnedDate != null) {
                val rolReturnedDateEvent =
                    behandling.setROLReturnedDate(
                        setNull = true,
                        utfoerendeIdent = systembrukerIdent,
                    )
                applicationEventPublisher.publishEvent(rolReturnedDateEvent)
            }
        }

        val rolIdentEvent =
            behandling.setROLIdent(
                newROLIdent = null,
                utfoerendeIdent = systembrukerIdent,
                utfoerendeNavn = systembrukerIdent,
            )
        applicationEventPublisher.publishEvent(rolIdentEvent)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    RolEvent(
                        actor =
                            Employee(
                                navIdent = systembrukerIdent,
                                navn = systembrukerIdent,
                            ),
                        timestamp = behandling.modified,
                        rol = null,
                        flowState = FlowState.NOT_SENT,
                        returnDate = null,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.ROL,
        )
    }

    fun getSaksbehandler(behandlingId: UUID): SaksbehandlerViewWrapped =
        getSaksbehandlerViewWrapped(getBehandlingAndCheckReadAccessToSak((behandlingId)))

    private fun getSaksbehandlerViewWrapped(behandling: Behandling): SaksbehandlerViewWrapped =
        SaksbehandlerViewWrapped(
            saksbehandler = getSaksbehandlerView(behandling),
            modified = behandling.modified,
        )

    private fun getSaksbehandlerView(behandling: Behandling): SaksbehandlerView? {
        val saksbehandlerView =
            if (behandling.tildeling?.saksbehandlerident == null) {
                null
            } else {
                SaksbehandlerView(
                    navIdent = behandling.tildeling?.saksbehandlerident!!,
                    navn = saksbehandlerService.getNameForIdentDefaultIfNull(behandling.tildeling?.saksbehandlerident!!),
                )
            }
        return saksbehandlerView
    }

    fun getMedunderskriver(behandlingId: UUID): MedunderskriverWrapped {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        return behandlingMapper.mapToMedunderskriverWrapped(behandling)
    }

    fun getMedunderskriverFlowState(behandlingId: UUID): FlowStateView {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        return behandlingMapper.mapToMedunderskriverFlowStateView(behandling)
    }

    fun setSattPaaVent(
        behandlingId: UUID,
        utfoerendeSaksbehandlerIdent: String,
        systemUserContext: Boolean = false,
        input: SattPaaVentInput?,
    ): LocalDateTime {
        val sattPaaVent =
            if (input != null) {
                SattPaaVent(
                    from = LocalDate.now(),
                    to = input.to,
                    reason = input.reason,
                    reasonId = input.reasonId,
                )
            } else {
                null
            }

        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                systemUserContext =
                    systemUserContext ||
                        saksbehandlerService.hasKabalOppgavestyringAlleEnheterRole(
                            utfoerendeSaksbehandlerIdent,
                        ),
            )

        if (sattPaaVent != null && typeToSattPaaVentReason[behandling.type]?.contains(SattPaaVentReason.of(sattPaaVent.reasonId)) != true) {
            throw SectionedValidationErrorWithDetailsException(
                title = "Validation error",
                sections =
                    listOf(
                        ValidationSection(
                            section = "behandling",
                            properties =
                                listOf(
                                    InvalidProperty(
                                        field = "sattPaaVent",
                                        reason = "Ugyldig grunn for å sette på vent for ${behandling.type}.",
                                    ),
                                ),
                        ),
                    ),
            )
        }

        val event =
            behandling.setSattPaaVent(
                nyVerdi = sattPaaVent,
                utfoerendeIdent = utfoerendeSaksbehandlerIdent,
                utfoerendeNavn = getUtfoerendeNavn(utfoerendeSaksbehandlerIdent),
            )
        applicationEventPublisher.publishEvent(event)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    SattPaaVentEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn =
                                    if (utfoerendeSaksbehandlerIdent == systembrukerIdent) {
                                        utfoerendeSaksbehandlerIdent
                                    } else {
                                        saksbehandlerService.getNameForIdentDefaultIfNull(
                                            utfoerendeSaksbehandlerIdent,
                                        )
                                    },
                            ),
                        timestamp = behandling.modified,
                        sattPaaVent =
                            behandling.sattPaaVent?.let {
                                SattPaaVentEvent.SattPaaVent(
                                    from = it.from,
                                    to = it.to,
                                    reason = it.reason,
                                    reasonId = it.reasonId,
                                )
                            },
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.SATT_PAA_VENT,
        )

        return behandling.modified
    }

    fun setFrist(
        behandlingId: UUID,
        frist: LocalDate,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        if (!innloggetSaksbehandlerService.isKabalOppgavestyringAlleEnheter()) {
            throw MissingTilgangException("$utfoerendeSaksbehandlerIdent does not have the right to modify frist")
        }

        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                ignoreCheckSkrivetilgang = true,
            )
        val event = behandling.setFrist(nyVerdi = frist, saksbehandlerident = utfoerendeSaksbehandlerIdent)

        applicationEventPublisher.publishEvent(event)
        return behandling.modified
    }

    fun setMottattKlageinstans(
        behandlingId: UUID,
        date: LocalDateTime,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling =
            if (innloggetSaksbehandlerService.isKabalOppgavestyringAlleEnheter()) {
                getBehandlingForUpdate(
                    behandlingId = behandlingId,
                    ignoreCheckSkrivetilgang = true,
                )
            } else {
                getBehandlingForUpdate(behandlingId)
            }

        val event = behandling.setMottattKlageinstans(nyVerdi = date, saksbehandlerident = utfoerendeSaksbehandlerIdent)
        applicationEventPublisher.publishEvent(event)
        return behandling.modified
    }

    fun setMottattVedtaksinstans(
        behandlingId: UUID,
        date: LocalDate,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId,
            )

        if (behandling is Klagebehandling) {
            val event =
                behandling.setMottattVedtaksinstans(nyVerdi = date, saksbehandlerident = utfoerendeSaksbehandlerIdent)
            applicationEventPublisher.publishEvent(event)

            publishInternalEvent(
                data =
                    jacksonObjectMapper.writeValueAsString(
                        MottattVedtaksinstansEvent(
                            actor =
                                Employee(
                                    navIdent = utfoerendeSaksbehandlerIdent,
                                    navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                                ),
                            timestamp = behandling.modified,
                            mottattVedtaksinstans = behandling.mottattVedtaksinstans,
                            traceparent = currentTraceparent(),
                        ),
                    ),
                behandlingId = behandlingId,
                type = InternalEventType.MOTTATT_VEDTAKSINSTANS,
            )

            return behandling.modified
        } else {
            throw IllegalOperation("Dette feltet kan bare settes i klagesaker")
        }
    }

    fun setSendtTilTrygderetten(
        behandlingId: UUID,
        date: LocalDateTime,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                ignoreCheckSkrivetilgang = innloggetSaksbehandlerService.isKabalOppgavestyringAlleEnheter(),
            )

        if (behandling is BehandlingITrygderetten) {
            val event =
                behandling.setSendtTilTrygderetten(nyVerdi = date, saksbehandlerident = utfoerendeSaksbehandlerIdent)
            applicationEventPublisher.publishEvent(event)
            return behandling.modified
        } else {
            throw IllegalOperation("Dette feltet kan bare settes i saker i Trygderetten")
        }
    }

    fun setTrygderettenSaksnummer(
        behandlingId: UUID,
        trygderettenSaksnummer: String?,
        utfoerendeSaksbehandlerIdent: String,
    ): TrygderettenSaksnummerEditedView {
        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                ignoreCheckSkrivetilgang = innloggetSaksbehandlerService.isKabalOppgavestyringAlleEnheter(),
            )

        if (behandling !is BehandlingWithEventualTrygderettenSaksnummer) {
            throw IllegalOperation("Dette feltet kan bare settes i behandlinger med valgfritt saksnummer i Trygderetten")
        }

        // Duplicates are allowed; the client only gets a warning.
        val isDuplicate =
            !trygderettenSaksnummer.isNullOrBlank() &&
                trygderettenSaksnummerIsDuplicate(
                    trygderettenSaksnummer = trygderettenSaksnummer,
                    excludeBehandlingId = behandling.id,
                )

        if (trygderettenSaksnummer == behandling.trygderettenSaksnummer) {
            return TrygderettenSaksnummerEditedView(
                modified = behandling.modified,
                trygderettenSaksnummerIsDuplicate = isDuplicate,
            )
        }
        val event =
            behandling.setTrygderettenSaksnummer(
                nyVerdi = trygderettenSaksnummer,
                saksbehandlerident = utfoerendeSaksbehandlerIdent,
            )

        if (behandling is BehandlingWithKantReference) {
            kantService.updateSaksdata(
                behandling = behandling,
            )
        } else if (behandling is BehandlingWithEventualKantReference) {
            kantService.updateSaksdata(
                behandling = behandling,
            )
        }

        if (event != null) {
            applicationEventPublisher.publishEvent(event)
        }
        return TrygderettenSaksnummerEditedView(
            modified = behandling.modified,
            trygderettenSaksnummerIsDuplicate = isDuplicate,
        )
    }

    fun setKjennelseMottatt(
        behandlingId: UUID,
        date: LocalDateTime?,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                ignoreCheckSkrivetilgang = innloggetSaksbehandlerService.isKabalOppgavestyringAlleEnheter(),
            )

        if (behandling is BehandlingITrygderetten) {
            val event =
                behandling.setKjennelseMottatt(nyVerdi = date, saksbehandlerident = utfoerendeSaksbehandlerIdent)
            applicationEventPublisher.publishEvent(event)
            return behandling.modified
        } else {
            throw IllegalOperation("Dette feltet kan bare settes i saker i Trygderetten")
        }
    }

    fun setNyBehandlingKAAndSetToAvsluttet(
        behandlingId: UUID,
        utfoerendeSaksbehandlerIdent: String,
    ): Behandling {
        val behandling = getBehandlingForUpdate(behandlingId = behandlingId)

        when (behandling) {
            is AnkeITrygderettenbehandlingFoer2027, is AnkeITrygderettenbehandlingEtter2027 -> {
                val eventNyBehandling =
                    behandling.setNyAnkebehandlingKA(
                        nyVerdi = LocalDateTime.now(),
                        saksbehandlerident = utfoerendeSaksbehandlerIdent,
                    )
                val eventAvsluttetAvSaksbehandler =
                    behandling.setAvsluttetAvSaksbehandler(
                        saksbehandlerident = utfoerendeSaksbehandlerIdent,
                        saksbehandlernavn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                    )
                val changeList =
                    eventNyBehandling.changeList + eventAvsluttetAvSaksbehandler.changeList

                applicationEventPublisher.publishEvent(
                    BehandlingChangedEvent(
                        behandling = behandling,
                        changeList = changeList,
                    ),
                )

                return behandling
            }

            is GjenopptakITrygderettenbehandlingFoer2027, is GjenopptakITrygderettenbehandlingEtter2027 -> {
                val eventNyBehandling =
                    behandling.setNyGjenopptaksbehandlingKA(
                        nyVerdi = LocalDateTime.now(),
                        saksbehandlerident = utfoerendeSaksbehandlerIdent,
                    )
                val eventAvsluttetAvSaksbehandler =
                    behandling.setAvsluttetAvSaksbehandler(
                        saksbehandlerident = utfoerendeSaksbehandlerIdent,
                        saksbehandlernavn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                    )
                val changeList =
                    eventNyBehandling.changeList + eventAvsluttetAvSaksbehandler.changeList

                applicationEventPublisher.publishEvent(
                    BehandlingChangedEvent(
                        behandling = behandling,
                        changeList = changeList,
                    ),
                )

                return behandling
            }

            else -> {
                throw IllegalOperation("Dette feltet kan bare settes i behandlinger i Trygderetten")
            }
        }
    }

    fun setNyBehandlingEtterTROpphevetAndSetToAvsluttet(
        behandlingId: UUID,
        utfoerendeSaksbehandlerIdent: String,
    ): Behandling {
        val behandling = getBehandlingForUpdate(behandlingId = behandlingId)

        if (behandling is BehandlingITrygderetten) {
            val eventNyBehandling =
                behandling.setNyBehandlingEtterTROpphevet(nyVerdi = LocalDateTime.now(), saksbehandlerident = utfoerendeSaksbehandlerIdent)
            val eventAvsluttetAvSaksbehandler =
                behandling.setAvsluttetAvSaksbehandler(
                    saksbehandlerident = utfoerendeSaksbehandlerIdent,
                    saksbehandlernavn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                )
            val changeList =
                eventNyBehandling.changeList + eventAvsluttetAvSaksbehandler.changeList

            applicationEventPublisher.publishEvent(
                BehandlingChangedEvent(
                    behandling = behandling,
                    changeList = changeList,
                ),
            )
            applicationEventPublisher.publishEvent(BehandlingReadyForAvslutningEvent(behandlingId = behandling.id))

            return behandling
        } else {
            throw IllegalOperation("Dette feltet kan bare settes i saker i Trygderetten")
        }
    }

    fun setInnsendingshjemler(
        behandlingId: UUID,
        hjemler: List<String>,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                ignoreCheckSkrivetilgang = true,
            )

        if (behandling.ferdigstilling != null) {
            throw BehandlingAvsluttetException("Kan ikke endre avsluttet behandling")
        }

        val event =
            behandling.setInnsendingshjemler(
                nyVerdi = hjemler.map { Hjemmel.of(it) }.toSet(),
                saksbehandlerident = utfoerendeSaksbehandlerIdent,
            )
        applicationEventPublisher.publishEvent(event)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    InnsendingshjemlerEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = behandling.modified,
                        hjemmelIdSet = behandling.hjemler.map { it.id }.toSet(),
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.INNSENDINGSHJEMLER,
        )

        return behandling.modified
    }

    fun setFullmektig(
        behandlingId: UUID,
        input: FullmektigInput,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId,
            )

        if (behandling.prosessfullmektig == null) {
            if (input.identifikator == null && input.address == null && input.name == null) {
                throw IllegalOperation("Fullmektig er allerede fjernet")
            }
        }

        if (behandling.prosessfullmektig?.partId?.value != null && behandling.prosessfullmektig?.partId?.value == input.identifikator) {
            throw IllegalOperation("Denne fullmektigen er allerede satt")
        }

        if (input.identifikator != null && (input.address != null || input.name != null)) {
            throw IllegalOperation("Address and name can only be set without id")
        }

        if ((input.address != null && input.name == null) || (input.address == null && input.name != null)) {
            throw IllegalOperation("Both address or name must be set")
        }

        if (input.address != null) {
            input.address.validateAddress()
        }

        if (input.identifikator != null && input.identifikator in
            listOf(
                behandling.sakenGjelder.partId.value,
            )
        ) {
            throw IllegalOperation("Fullmektig kan ikke være den samme som den saken gjelder.")
        }

        val partId: PartId? =
            if (input.identifikator == null) {
                null
            } else {
                getPartIdFromIdentifikator(input.identifikator)
            }

        val event =
            behandling.setFullmektig(
                partId = partId,
                name = input.name,
                address =
                    input.address?.let {
                        val poststed =
                            if (it.landkode == "NO") {
                                if (it.postnummer != null) {
                                    kodeverkService.getPoststed(it.postnummer)
                                } else {
                                    throw IllegalOperation("Postnummer must be set for Norwegian address")
                                }
                            } else {
                                null
                            }
                        Adresse(
                            adresselinje1 = it.adresselinje1,
                            adresselinje2 = it.adresselinje2,
                            adresselinje3 = it.adresselinje3,
                            postnummer = it.postnummer,
                            poststed = poststed,
                            landkode = it.landkode,
                        )
                    },
                utfoerendeIdent = utfoerendeSaksbehandlerIdent,
                utfoerendeNavn = getUtfoerendeNavn(utfoerendeSaksbehandlerIdent),
            )
        applicationEventPublisher.publishEvent(event)

        val partView =
            if (behandling.prosessfullmektig == null) {
                null
            } else if (behandling.prosessfullmektig!!.partId != null) {
                val searchPartViewWithUtsendingskanal =
                    partSearchService.searchPartWithUtsendingskanal(
                        identifikator = behandling.prosessfullmektig?.partId?.value!!,
                        systemUserContext = true,
                        sakenGjelderId = behandling.sakenGjelder.partId.value,
                        tema = behandling.ytelse.toTema(),
                        systemContext = false,
                    )

                BehandlingDetaljerView.PartViewWithUtsendingskanal(
                    id = behandling.prosessfullmektig!!.id,
                    identifikator = searchPartViewWithUtsendingskanal.identifikator,
                    name = searchPartViewWithUtsendingskanal.name,
                    type = searchPartViewWithUtsendingskanal.type,
                    available = searchPartViewWithUtsendingskanal.available,
                    language = searchPartViewWithUtsendingskanal.language,
                    statusList = searchPartViewWithUtsendingskanal.statusList,
                    address = searchPartViewWithUtsendingskanal.address,
                    utsendingskanal = searchPartViewWithUtsendingskanal.utsendingskanal,
                )
            } else {
                BehandlingDetaljerView.PartViewWithUtsendingskanal(
                    id = behandling.prosessfullmektig!!.id,
                    identifikator = null,
                    name = behandling.prosessfullmektig!!.navn!!,
                    type = null,
                    available = true,
                    language = null,
                    statusList = listOf(),
                    address =
                        BehandlingDetaljerView.Address(
                            adresselinje1 = behandling.prosessfullmektig!!.address!!.adresselinje1,
                            adresselinje2 = behandling.prosessfullmektig!!.address!!.adresselinje2,
                            adresselinje3 = behandling.prosessfullmektig!!.address!!.adresselinje3,
                            landkode = behandling.prosessfullmektig!!.address!!.landkode,
                            postnummer = behandling.prosessfullmektig!!.address!!.postnummer,
                            poststed = behandling.prosessfullmektig!!.address!!.poststed,
                        ),
                    utsendingskanal = BehandlingDetaljerView.Utsendingskanal.SENTRAL_UTSKRIFT,
                )
            }

        if (behandling is BehandlingWithVarsletBehandlingstid && behandling.forlengetBehandlingstidDraft != null) {
            behandling.forlengetBehandlingstidDraft!!.fullmektigFritekst = partView?.name
        }

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    FullmektigEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = behandling.modified,
                        part =
                            partView?.let {
                                Part(
                                    id = behandling.prosessfullmektig?.id!!,
                                    identifikator = partView.identifikator,
                                    type = partView.type,
                                    name = partView.name,
                                    statusList = partView.statusList,
                                    available = partView.available,
                                    address = partView.address,
                                    language = partView.language,
                                    utsendingskanal = partView.utsendingskanal,
                                )
                            },
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.FULLMEKTIG,
        )

        return behandling.modified
    }

    fun setKlager(
        behandlingId: UUID,
        identifikator: String,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId,
            )

        if (behandling.klager.partId.value == identifikator) {
            throw IllegalOperation("Denne klageparten er allerede satt")
        }

        val event =
            behandling.setKlager(
                nyVerdi = getPartIdFromIdentifikator(identifikator),
                utfoerendeIdent = utfoerendeSaksbehandlerIdent,
                utfoerendeNavn = getUtfoerendeNavn(utfoerendeSaksbehandlerIdent),
            )
        applicationEventPublisher.publishEvent(event)

        val partView =
            partSearchService.searchPartWithUtsendingskanal(
                identifikator = behandling.klager.partId.value,
                systemUserContext = true,
                sakenGjelderId = behandling.sakenGjelder.partId.value,
                tema = behandling.ytelse.toTema(),
                systemContext = false,
            )

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    KlagerEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = behandling.modified,
                        part =
                            Part(
                                id = behandling.klager.id,
                                identifikator = partView.identifikator,
                                type = partView.type,
                                name = partView.name,
                                statusList = partView.statusList,
                                available = partView.available,
                                language = partView.language,
                                address = partView.address,
                                utsendingskanal = partView.utsendingskanal,
                            ),
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.KLAGER,
        )

        return behandling.modified
    }

    fun setTilbakekreving(
        behandlingId: UUID,
        tilbakekreving: Boolean,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId,
            )

        val event =
            behandling.setTilbakekreving(
                nyVerdi = tilbakekreving,
                saksbehandlerident = utfoerendeSaksbehandlerIdent,
            )
        applicationEventPublisher.publishEvent(event)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    TilbakekrevingEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = behandling.modified,
                        tilbakekreving = behandling.tilbakekreving,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.TILBAKEKREVING,
        )

        return behandling.modified
    }

    fun setPaaanketVedtaksdato(
        behandlingId: UUID,
        paaanketVedtaksdato: LocalDate,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId,
            )

        if (behandling is BehandlingWithTrygderettenMetadata) {
            val event =
                behandling.setPaaanketVedtaksdato(
                    nyVerdi = paaanketVedtaksdato,
                    saksbehandlerident = utfoerendeSaksbehandlerIdent,
                )
            applicationEventPublisher.publishEvent(event)

            return behandling.modified
        } else {
            throw IllegalOperation("Dette feltet kan bare settes i forbindelse med anke- og gjenopptaksbehandlinger")
        }
    }

    fun setForsterketRett(
        behandlingId: UUID,
        forsterketRett: Boolean,
        utfoerendeSaksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId,
            )

        if (behandling is BehandlingWithTrygderettenMetadata) {
            val event =
                behandling.setForsterketRett(
                    nyVerdi = forsterketRett,
                    saksbehandlerident = utfoerendeSaksbehandlerIdent,
                )
            applicationEventPublisher.publishEvent(event)

            return behandling.modified
        } else {
            throw IllegalOperation("Dette feltet kan bare settes i forbindelse med anke- og gjenopptaksbehandlinger")
        }
    }

    fun setMedunderskriverFlowState(
        behandlingId: UUID,
        utfoerendeSaksbehandlerIdent: String,
        flowState: FlowState,
    ): MedunderskriverWrapped {
        val behandling =
            getBehandlingForWriteAllowROLAndMU(
                behandlingId = behandlingId,
                utfoerendeSaksbehandlerIdent = utfoerendeSaksbehandlerIdent,
            )

        val event =
            behandling.setMedunderskriverFlowState(
                nyMedunderskriverFlowState = flowState,
                utfoerendeIdent = utfoerendeSaksbehandlerIdent,
                utfoerendeNavn = getUtfoerendeNavn(utfoerendeSaksbehandlerIdent),
            )
        applicationEventPublisher.publishEvent(event)

        val medunderskriverWrapped = behandlingMapper.mapToMedunderskriverWrapped(behandling)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    MedunderskriverEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        medunderskriver =
                            if (medunderskriverWrapped.employee != null) {
                                Employee(
                                    navIdent = medunderskriverWrapped.employee.navIdent,
                                    navn = medunderskriverWrapped.employee.navn,
                                )
                            } else {
                                null
                            },
                        timestamp = medunderskriverWrapped.modified,
                        flowState = medunderskriverWrapped.flowState,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.MEDUNDERSKRIVER,
        )

        applicationEventPublisher.publishEvent(SmartDocumentAccessBehandlingEvent(behandling))

        return medunderskriverWrapped
    }

    fun setMedunderskriverNavIdent(
        behandlingId: UUID,
        utfoerendeSaksbehandlerIdent: String,
        navIdent: String?,
    ): MedunderskriverWrapped {
        val behandling = getBehandlingOrThrow(behandlingId)

        if (saksbehandlerService.hasKabalOppgavestyringAlleEnheterRole(utfoerendeSaksbehandlerIdent)) {
            checkReadAccessToSak(behandling)

            if (behandling.medunderskriverFlowState != FlowState.SENT &&
                behandling.tildeling?.saksbehandlerident != utfoerendeSaksbehandlerIdent
            ) {
                throw MissingTilgangException(
                    "OppgavestyringAlleEnheter har ikke lov til å endre medunderskriver når den ikke er sendt.",
                )
            }

            if (behandling.tildeling?.saksbehandlerident != utfoerendeSaksbehandlerIdent && navIdent == null) {
                throw MissingTilgangException("Kun saksbehandler har lov til å nullstille medunderskriver.")
            }

            checkBehandlingNotAvsluttet(behandling)
        } else {
            checkWriteAccessAllowROLAndMU(
                behandling = behandling,
                utfoerendeSaksbehandlerIdent = utfoerendeSaksbehandlerIdent,
            )
        }

        if (navIdent != null && behandling.tildeling?.saksbehandlerident == navIdent) {
            throw IllegalOperation("Medunderskriver kan ikke være lik saksbehandler")
        }

        val event =
            behandling.setMedunderskriverNavIdent(
                nyMedunderskriverNavIdent = navIdent,
                nyMedunderskriverEnhet = navIdent?.let { saksbehandlerService.getEnhetForSaksbehandler(navIdent = it).enhetId },
                utfoerendeIdent = utfoerendeSaksbehandlerIdent,
                utfoerendeNavn = getUtfoerendeNavn(utfoerendeSaksbehandlerIdent),
            )
        applicationEventPublisher.publishEvent(event)

        val medunderskriverWrapped = behandlingMapper.mapToMedunderskriverWrapped(behandling)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    MedunderskriverEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = medunderskriverWrapped.modified,
                        medunderskriver =
                            if (medunderskriverWrapped.employee != null) {
                                Employee(
                                    navIdent = medunderskriverWrapped.employee.navIdent,
                                    navn = medunderskriverWrapped.employee.navn,
                                )
                            } else {
                                null
                            },
                        flowState = medunderskriverWrapped.flowState,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.MEDUNDERSKRIVER,
        )

        applicationEventPublisher.publishEvent(SmartDocumentAccessBehandlingEvent(behandling))

        return medunderskriverWrapped
    }

    private fun publishInternalEvent(
        data: String,
        behandlingId: UUID,
        type: InternalEventType,
    ) {
        kafkaInternalEventService.publishInternalBehandlingEvent(
            InternalBehandlingEvent(
                behandlingId = behandlingId.toString(),
                type = type,
                data = data,
            ),
        )
    }

    fun fetchDokumentlisteForBehandling(
        behandlingId: UUID,
        temaer: List<Tema>,
    ): DokumenterResponse {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        return dokumentService.fetchDokumentlisteForBehandling(
            behandling = behandling,
            temaer = temaer,
        )
    }

    fun connectDocumentsFromPreviousBehandlingToBehandling(
        behandlingId: UUID,
        saksbehandlerIdent: String,
        systemUserContext: Boolean = false,
        ignoreCheckSkrivetilgang: Boolean,
    ) {
        val behandling = behandlingRepository.findById(behandlingId).get()
        if (behandling.previousBehandlingId != null) {
            val previousBehandling = behandlingRepository.findById(behandling.previousBehandlingId!!).get()
            val documentsFromPreviousBehandling = previousBehandling.saksdokumenter
            logger.debug(
                "Adding saksdokumenter from behandling {} to behandling {}",
                previousBehandling.id,
                behandlingId,
            )

            connectDocumentsToBehandling(
                behandlingId = behandlingId,
                journalfoertDokumentReferenceSet =
                    documentsFromPreviousBehandling
                        .map {
                            JournalfoertDokumentReference(
                                journalpostId = it.journalpostId,
                                dokumentInfoId = it.dokumentInfoId,
                            )
                        }.toSet(),
                saksbehandlerIdent = saksbehandlerIdent,
                systemUserContext = systemUserContext,
                ignoreCheckSkrivetilgang = ignoreCheckSkrivetilgang,
            )
        } else {
            logger.debug("No previous behandling found. Returning.")
        }
    }

    fun connectDocumentsToBehandling(
        behandlingId: UUID,
        journalfoertDokumentReferenceSet: Set<JournalfoertDokumentReference>,
        saksbehandlerIdent: String,
        systemUserContext: Boolean = false,
        ignoreCheckSkrivetilgang: Boolean,
    ): LocalDateTime {
        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                ignoreCheckSkrivetilgang = ignoreCheckSkrivetilgang,
                systemUserContext = systemUserContext,
            )

        val journalpostListForUser =
            safFacade.getJournalposter(
                journalpostIdSet = journalfoertDokumentReferenceSet.map { it.journalpostId }.toSet(),
                fnr = behandling.sakenGjelder.partId.value,
                saksbehandlerContext = !systemUserContext,
                skipMissing = true,
            )

        if (journalpostListForUser.any { it.journalstatus == Journalstatus.MOTTATT }) {
            throw DokumentValidationException(
                "Kan ikke legge til journalførte dokumenter med status 'Mottatt' som relevant for saken. Fullfør journalføring i Gosys for å gjøre dette.",
            )
        }

        addDokumentSet(
            behandling = behandling,
            journalfoertDokumentReferenceSet = journalfoertDokumentReferenceSet,
            saksbehandlerIdent = saksbehandlerIdent,
        )
        return behandling.modified
    }

    fun disconnectDokumentFromBehandling(
        behandlingId: UUID,
        journalpostId: String,
        dokumentInfoId: String,
        saksbehandlerIdent: String,
    ): LocalDateTime {
        val behandling = getBehandlingForUpdate(behandlingId)
        val saksdokument =
            behandling.saksdokumenter.find { it.journalpostId == journalpostId && it.dokumentInfoId == dokumentInfoId }

        if (saksdokument == null) {
            logger.warn("no saksdokument found based on id $journalpostId/$dokumentInfoId")
        } else {
            removeDokument(
                behandling,
                saksdokument,
                saksbehandlerIdent,
            )
        }
        return behandling.modified
    }

    fun disconnectDokumenterFromBehandling(
        behandlingId: UUID,
        saksbehandlerIdent: String,
        journalfoertDokumentReferenceSet: Set<JournalfoertDokumentReference>?,
    ): LocalDateTime {
        val behandling = getBehandlingForUpdate(behandlingId)

        if (journalfoertDokumentReferenceSet.isNullOrEmpty()) {
            try {
                val event =
                    behandling.clearSaksdokumenter(
                        saksbehandlerIdent,
                    )
                event.let { applicationEventPublisher.publishEvent(it) }

                publishInternalEvent(
                    data =
                        jacksonObjectMapper.writeValueAsString(
                            MinimalEvent(
                                actor =
                                    Employee(
                                        navIdent = saksbehandlerIdent,
                                        navn = saksbehandlerService.getNameForIdentDefaultIfNull(saksbehandlerIdent),
                                    ),
                                timestamp = LocalDateTime.now(),
                                traceparent = currentTraceparent(),
                            ),
                        ),
                    behandlingId = behandling.id,
                    type = InternalEventType.INCLUDED_DOCUMENTS_CLEARED,
                )

                return behandling.modified
            } catch (e: Exception) {
                logger.error("Error disconnecting all documents from behandling ${behandling.id}", e)
                throw e
            }
        } else {
            val saksdokumenter =
                journalfoertDokumentReferenceSet.map {
                    Saksdokument(
                        journalpostId = it.journalpostId,
                        dokumentInfoId = it.dokumentInfoId,
                    )
                }

            try {
                val event =
                    behandling.removeSaksdokumenter(
                        saksdokumentListForRemoval = saksdokumenter,
                        saksbehandlerident = saksbehandlerIdent,
                    )
                event.let { applicationEventPublisher.publishEvent(it) }

                publishInternalEvent(
                    data =
                        jacksonObjectMapper.writeValueAsString(
                            IncludedDocumentsChangedEvent(
                                actor =
                                    Employee(
                                        navIdent = saksbehandlerIdent,
                                        navn = saksbehandlerService.getNameForIdentDefaultIfNull(saksbehandlerIdent),
                                    ),
                                timestamp = LocalDateTime.now(),
                                journalfoertDokumentReferenceSet =
                                    saksdokumenter
                                        .map {
                                            JournalfoertDokument(
                                                journalpostId = it.journalpostId,
                                                dokumentInfoId = it.dokumentInfoId,
                                            )
                                        }.toSet(),
                                traceparent = currentTraceparent(),
                            ),
                        ),
                    behandlingId = behandling.id,
                    type = InternalEventType.INCLUDED_DOCUMENTS_REMOVED,
                )

                return behandling.modified
            } catch (e: Exception) {
                logger.error("Error disconnecting documents from behandling ${behandling.id}", e)
                throw e
            }
        }
    }

    fun getBehandlingForUpdate(
        behandlingId: UUID,
        ignoreCheckSkrivetilgang: Boolean = false,
        systemUserContext: Boolean = false,
    ): Behandling =
        behandlingRepository
            .findById(behandlingId)
            .get()
            .also { if (!systemUserContext) checkBehandlingNotAvsluttet(it) }
            .also { if (!systemUserContext) checkReadAccessToSak(it) }
            .also { if (!systemUserContext && !ignoreCheckSkrivetilgang) checkSkrivetilgang(it) }

    fun checkReadAccessToSak(behandling: Behandling) {
        tilgangService.verifyLoggedInUsersAccessToPersongalleriInBehandling(behandling)
    }

    private fun checkBehandlingNotAvsluttet(behandling: Behandling) {
        if (behandling.feilregistrering != null) {
            throw BehandlingAvsluttetException("Behandlingen er feilregistrert")
        }
        if (behandling.ferdigstilling != null) {
            throw BehandlingAvsluttetException("Behandlingen er avsluttet")
        }
    }

    private fun checkSkrivetilgang(behandling: Behandling) {
        tilgangService.verifyInnloggetSaksbehandlersSkrivetilgang(behandling)
    }

    @Transactional(readOnly = true)
    fun getBehandlingForReadWithoutCheckForAccess(behandlingId: UUID): Behandling =
        behandlingRepository
            .findById(behandlingId)
            .orElseThrow { BehandlingNotFoundException("Behandling med id $behandlingId ikke funnet") }

    fun resolvePaaanketVedtaksdatoFromPreviousBehandling(previousBehandlingId: UUID?): LocalDate? {
        val visited = mutableSetOf<UUID>()
        var currentBehandlingId = previousBehandlingId
        while (currentBehandlingId != null) {
            if (!visited.add(currentBehandlingId)) {
                logger.error(
                    "Cycle detected in previousBehandlingId chain starting from behandling {}. Revisited behandling {}. Chain so far: {}. Returning null.",
                    previousBehandlingId,
                    currentBehandlingId,
                    visited.joinToString(" -> "),
                )
                return null
            }
            val previousBehandling = getBehandlingForReadWithoutCheckForAccess(currentBehandlingId)
            if (previousBehandling is BehandlingWithTrygderettenMetadata && previousBehandling.paaanketVedtaksdato != null) {
                return previousBehandling.paaanketVedtaksdato
            }
            if (previousBehandling is Klagebehandling || previousBehandling is Omgjoeringskravbehandling) {
                return previousBehandling.ferdigstilling?.avsluttetAvSaksbehandler?.toLocalDate()
            }
            currentBehandlingId = previousBehandling.previousBehandlingId
        }
        return null
    }

    /**
     * Get behandling with eager loading of relations for read without checking access.
     */
    @Transactional(readOnly = true)
    fun getBehandlingEagerForReadWithoutCheckForAccess(behandlingId: UUID): Behandling = behandlingRepository.findByIdEager(behandlingId)

    private fun checkYtelseAccess(
        tildeltSaksbehandlerIdent: String,
        behandling: Behandling,
    ) {
        tilgangService.verifySaksbehandlersAccessToYtelse(
            saksbehandlerIdent = tildeltSaksbehandlerIdent,
            ytelse = behandling.ytelse,
        )
    }

    private fun checkAnkeTypeAfter2027Access(
        tildeltSaksbehandlerIdent: String,
        behandlingType: Type,
    ) {
        when (behandlingType) {
            Type.ANKE_ETTER_2027,
            Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
            Type.BEGJAERING_OM_GJENOPPTAK_ETTER_2027,
            Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_ETTER_2027,
            -> {
                tilgangService.verifySaksbehandlersIsAnketeam(saksbehandlerIdent = tildeltSaksbehandlerIdent)
            }

            else -> {}
        }
    }

    // TODO: Se om ansvar for sjekk av medunderskriver/rol og finalize kan deles opp.
    private fun verifyMedunderskriverStatusAndBehandlingNotFinalized(behandling: Behandling) {
        tilgangService.verifyInnloggetSaksbehandlerIsMedunderskriverOrROLAndNotFinalized(behandling)
    }

    private fun addDokumentSet(
        behandling: Behandling,
        journalfoertDokumentReferenceSet: Set<JournalfoertDokumentReference>,
        saksbehandlerIdent: String,
    ) {
        val (existingSaksdokuments, saksdokumentsToAdd) =
            journalfoertDokumentReferenceSet.partition { journalfoerDokumentReference ->
                behandling.saksdokumenter.any {
                    it.journalpostId == journalfoerDokumentReference.journalpostId &&
                        it.dokumentInfoId == journalfoerDokumentReference.dokumentInfoId
                }
            }

        if (existingSaksdokuments.isNotEmpty()) {
            logger.debug(
                "Already added documents in behandling {}: {}",
                behandling.id,
                existingSaksdokuments.joinToString(),
            )
        }

        if (saksdokumentsToAdd.isNotEmpty()) {
            val event =
                behandling.addSaksdokumenter(
                    saksdokumentList =
                        saksdokumentsToAdd.map {
                            Saksdokument(journalpostId = it.journalpostId, dokumentInfoId = it.dokumentInfoId)
                        },
                    saksbehandlerident = saksbehandlerIdent,
                )
            event.let { applicationEventPublisher.publishEvent(it) }

            publishInternalEvent(
                data =
                    jacksonObjectMapper.writeValueAsString(
                        IncludedDocumentsChangedEvent(
                            actor =
                                Employee(
                                    navIdent = saksbehandlerIdent,
                                    navn = saksbehandlerService.getNameForIdentDefaultIfNull(saksbehandlerIdent),
                                ),
                            timestamp = LocalDateTime.now(),
                            journalfoertDokumentReferenceSet =
                                saksdokumentsToAdd
                                    .map {
                                        JournalfoertDokument(
                                            journalpostId = it.journalpostId,
                                            dokumentInfoId = it.dokumentInfoId,
                                        )
                                    }.toSet(),
                            traceparent = currentTraceparent(),
                        ),
                    ),
                behandlingId = behandling.id,
                type = InternalEventType.INCLUDED_DOCUMENTS_ADDED,
            )
        }
    }

    private fun removeDokument(
        behandling: Behandling,
        saksdokument: Saksdokument,
        saksbehandlerIdent: String,
    ): Behandling {
        try {
            val event =
                behandling.removeSaksdokument(
                    saksdokument = saksdokument,
                    saksbehandlerident = saksbehandlerIdent,
                )
            event.let { applicationEventPublisher.publishEvent(it) }

            publishInternalEvent(
                data =
                    jacksonObjectMapper.writeValueAsString(
                        IncludedDocumentsChangedEvent(
                            actor =
                                Employee(
                                    navIdent = saksbehandlerIdent,
                                    navn = saksbehandlerService.getNameForIdentDefaultIfNull(saksbehandlerIdent),
                                ),
                            timestamp = LocalDateTime.now(),
                            journalfoertDokumentReferenceSet =
                                setOf(
                                    JournalfoertDokument(
                                        journalpostId = saksdokument.journalpostId,
                                        dokumentInfoId = saksdokument.dokumentInfoId,
                                    ),
                                ),
                            traceparent = currentTraceparent(),
                        ),
                    ),
                behandlingId = behandling.id,
                type = InternalEventType.INCLUDED_DOCUMENTS_REMOVED,
            )

            return behandling
        } catch (e: Exception) {
            logger.error("Error disconnecting document ${saksdokument.id} to behandling ${behandling.id}", e)
            throw e
        }
    }

    @Transactional(readOnly = true)
    fun getBehandlingForWriteAllowROLAndMU(
        behandlingId: UUID,
        utfoerendeSaksbehandlerIdent: String,
    ): Behandling =
        getBehandlingOrThrow(behandlingId)
            .also {
                checkWriteAccessAllowROLAndMU(
                    behandling = it,
                    utfoerendeSaksbehandlerIdent = utfoerendeSaksbehandlerIdent,
                )
            }

    private fun checkWriteAccessAllowROLAndMU(
        behandling: Behandling,
        utfoerendeSaksbehandlerIdent: String,
    ) {
        if (behandling.medunderskriver?.saksbehandlerident == utfoerendeSaksbehandlerIdent ||
            behandling.rolIdent == utfoerendeSaksbehandlerIdent
        ) {
            verifyMedunderskriverStatusAndBehandlingNotFinalized(behandling)
        } else {
            checkSkrivetilgang(behandling)
        }
    }

    fun getBehandlingDetaljerView(behandlingId: UUID): BehandlingDetaljerView =
        behandlingMapper.mapBehandlingToBehandlingDetaljerView(
            getBehandlingAndCheckReadAccessToSak(
                behandlingId,
            ),
        )

    fun getBehandlingROLView(behandlingId: UUID): RolView =
        behandlingMapper.mapToRolView(getBehandlingAndCheckReadAccessToSak(behandlingId))

    fun getBehandlingOppgaveView(behandlingId: UUID): OppgaveView =
        behandlingMapper.mapBehandlingToOppgaveView(
            getBehandlingAndCheckReadAccessToSak(
                behandlingId,
            ),
        )

    @Transactional(readOnly = true)
    fun getBehandlingAndCheckReadAccessToSak(behandlingId: UUID): Behandling =
        getBehandlingOrThrow(behandlingId)
            .also { checkReadAccessToSak(it) }

    private fun getBehandlingOrThrow(behandlingId: UUID): Behandling =
        behandlingRepository
            .findById(behandlingId)
            .orElseThrow { BehandlingNotFoundException("Behandling med id $behandlingId ikke funnet") }

    @Transactional(readOnly = true)
    fun findBehandlingerForAvslutning(): List<Behandling> =
        behandlingRepository
            .findByFerdigstillingAvsluttetIsNullAndFerdigstillingAvsluttetAvSaksbehandlerIsNotNullAndFeilregistreringIsNull()
            .sortedByDescending { it.ferdigstilling?.avsluttetAvSaksbehandler }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun getPotentialSaksbehandlereForBehandling(behandlingId: UUID): Saksbehandlere {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        return kabalInnstillingerService.getPotentialSaksbehandlere(behandling)
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun getPotentialMedunderskrivereForBehandling(behandlingId: UUID): Medunderskrivere {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        return kabalInnstillingerService.getPotentialMedunderskrivere(behandling)
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun getPotentialROLForBehandling(behandlingId: UUID): Rols {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        return Rols(
            rols =
                kabalInnstillingerService.getPotentialROL(behandling).saksbehandlere.map {
                    Rols.Rol(
                        navIdent = it.navIdent,
                        navn = it.navn,
                    )
                },
        )
    }

    fun getAllBehandlingerForEnhet(enhet: String): List<Behandling> =
        behandlingRepository.findByTildelingEnhetAndFerdigstillingIsNullAndFeilregistreringIsNull(
            enhet,
        )

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun getAInntektUrl(behandlingId: UUID): String {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId = behandlingId)
        return arbeidOgInntektClient.getAInntektUrl(behandling.sakenGjelder.partId.value)
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun getAARegisterUrl(behandlingId: UUID): String {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId = behandlingId)
        return arbeidOgInntektClient.getAARegisterUrl(behandling.sakenGjelder.partId.value)
    }

    fun feilregistrer(
        behandlingId: UUID,
        reason: String,
        fagsystem: Fagsystem,
    ): FeilregistreringResponse {
        val navIdent = innloggetSaksbehandlerService.getInnloggetIdent()
        val behandlingForCheck = getBehandlingAndCheckReadAccessToSak(behandlingId)

        val behandling =
            if (saksbehandlerService.hasKabalOppgavestyringAlleEnheterRole(navIdent) || behandlingForCheck.tildeling == null) {
                getBehandlingForUpdate(behandlingId = behandlingId, ignoreCheckSkrivetilgang = true)
            } else {
                getBehandlingForUpdate(behandlingId = behandlingId)
            }

        val modifiedBehandling =
            feilregistrer(behandling = behandling, navIdent = navIdent, reason = reason, fagsystem = fagsystem)

        return FeilregistreringResponse(
            feilregistrering =
                BehandlingDetaljerView.FeilregistreringView(
                    feilregistrertAv =
                        SaksbehandlerView(
                            navIdent = modifiedBehandling.feilregistrering!!.navIdent,
                            navn = saksbehandlerService.getNameForIdentDefaultIfNull(modifiedBehandling.feilregistrering!!.navIdent),
                        ),
                    registered = modifiedBehandling.feilregistrering!!.registered,
                    reason = modifiedBehandling.feilregistrering!!.reason,
                    fagsystemId = modifiedBehandling.feilregistrering!!.fagsystem.id,
                ),
            modified = modifiedBehandling.modified,
        )
    }

    fun feilregistrer(
        type: ExternalType,
        reason: String,
        fagsystem: Fagsystem,
        navIdent: String,
        kildereferanse: String,
    ): Behandling {
        logger.debug(
            "Fagsystem {} is attempting to feilregistrere behandling with kildereferanse: {}",
            fagsystem,
            kildereferanse,
        )
        teamLogger.debug(
            "Fagsystem {} is attempting to feilregistrere {}, due to {}, with kildereferanse: {} by saksbehandler: {}",
            fagsystem,
            type,
            reason,
            kildereferanse,
            navIdent,
        )

        var candidates =
            behandlingRepository.findByFagsystemAndKildeReferanseAndFeilregistreringIsNullAndTypeIn(
                fagsystem = fagsystem,
                kildeReferanse = kildereferanse,
                type = type.toTypes(),
            )
        if (candidates.isEmpty()) {
            throw FeilregistreringException("Fant ingen saker å feilføre")
        }

        candidates = candidates.filter { it.ferdigstilling == null }

        if (candidates.isEmpty()) {
            throw FeilregistreringException("Kan ikke feilføre fullført sak")
        }

        candidates = candidates.filter { it.tildeling == null }

        if (candidates.isEmpty()) {
            throw FeilregistreringException("Kan ikke feilføre tildelt sak. Kontakt KA for feilregistrering.")
        }

        if (candidates.size > 1) {
            throw RuntimeException("Ended up with more than one candidate for feilregistrering. Kildereferanse: $kildereferanse")
        }

        return feilregistrer(
            behandling = candidates.first(),
            navIdent = navIdent,
            reason = reason,
            fagsystem = fagsystem,
            systemUserContext = true,
        )
    }

    private fun feilregistrer(
        behandling: Behandling,
        navIdent: String,
        reason: String,
        fagsystem: Fagsystem,
        systemUserContext: Boolean = false,
    ): Behandling {
        validateFeilregistrering(behandling)

        val navn = saksbehandlerService.getNameForIdentDefaultIfNull(navIdent)

        setSaksbehandler(
            behandlingId = behandling.id,
            tildeltSaksbehandlerIdent = null,
            enhetId = null,
            fradelingReason = FradelingReason.ANNET,
            utfoerendeSaksbehandlerIdent = navIdent,
            fradelingWithChangedHjemmelIdList = null,
            systemUserContext = systemUserContext,
        )

        val event =
            behandling.setFeilregistrering(
                feilregistrering =
                    Feilregistrering(
                        navIdent = navIdent,
                        navn = navn,
                        registered = LocalDateTime.now(),
                        reason = reason,
                        fagsystem = fagsystem,
                    ),
                saksbehandlerident = navIdent,
            )
        applicationEventPublisher.publishEvent(event)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    FeilregistreringEvent(
                        actor =
                            Employee(
                                navIdent = navIdent,
                                navn = navn,
                            ),
                        timestamp = behandling.modified,
                        registered = behandling.feilregistrering!!.registered,
                        reason = behandling.feilregistrering!!.reason,
                        fagsystemId = behandling.feilregistrering!!.fagsystem.id,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandling.id,
            type = InternalEventType.FEILREGISTRERING,
        )

        return behandling
    }

    fun setUtfall(
        behandlingId: UUID,
        utfall: Utfall?,
        utfoerendeSaksbehandlerIdent: String,
    ): UtfallEditedView {
        logger.debug("Input utfall in setUtfall: {}", utfall)
        val behandling =
            getBehandlingForUpdate(
                behandlingId,
            )
        val changeList = mutableListOf<BehandlingChangedEvent.Change>()

        if (utfall != null) {
            if (utfall in behandling.extraUtfallSet) {
                val event =
                    behandling.setExtraUtfallSet(
                        nyVerdi = behandling.extraUtfallSet.minus(utfall),
                        saksbehandlerident = utfoerendeSaksbehandlerIdent,
                    )
                changeList += event.changeList
            }
        } else {
            val event =
                behandling.setExtraUtfallSet(
                    nyVerdi = setOf(),
                    saksbehandlerident = utfoerendeSaksbehandlerIdent,
                )
            changeList += event.changeList
        }

        val event =
            behandling.setUtfall(
                nyVerdi = utfall,
                saksbehandlerident = utfoerendeSaksbehandlerIdent,
            )
        changeList += event.changeList

        val groupedEvent =
            BehandlingChangedEvent(
                behandling = behandling,
                changeList = changeList,
            )
        applicationEventPublisher.publishEvent(groupedEvent)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    UtfallEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = behandling.modified,
                        utfallId = behandling.utfall?.id,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.UTFALL,
        )

        return UtfallEditedView(
            modified = behandling.modified,
            utfallId = behandling.utfall?.id,
            extraUtfallIdSet = behandling.extraUtfallSet.map { it.id }.toSet(),
        )
    }

    fun setExtraUtfallSet(
        behandlingId: UUID,
        extraUtfallSet: Set<Utfall>,
        utfoerendeSaksbehandlerIdent: String,
    ): ExtraUtfallEditedView {
        val behandling =
            getBehandlingForUpdate(
                behandlingId,
            )

        val curatedExtraUtfallSet =
            if (behandling.utfall != null && behandling.utfall in extraUtfallSet) {
                extraUtfallSet.minus(behandling.utfall!!)
            } else {
                extraUtfallSet
            }

        val event =
            behandling.setExtraUtfallSet(
                nyVerdi = curatedExtraUtfallSet,
                saksbehandlerident = utfoerendeSaksbehandlerIdent,
            )
        applicationEventPublisher.publishEvent(event)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    ExtraUtfallEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = behandling.modified,
                        utfallIdList = behandling.extraUtfallSet.map { it.id },
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.EXTRA_UTFALL,
        )

        return ExtraUtfallEditedView(
            modified = behandling.modified,
            extraUtfallIdSet = behandling.extraUtfallSet.map { it.id }.toSet(),
        )
    }

    fun washAndSetRegistreringshjemler(
        registreringsHjemmelSet: Set<Registreringshjemmel>?,
        ytelse: Ytelse,
        behandlingId: UUID,
    ) {
        if (registreringsHjemmelSet != null) {
            // TODO: Oppdater om det kommer ny versjon
            val washedRegistreringshjemmelSet =
                registreringsHjemmelSet
                    .filter {
                        ytelseToRegistreringshjemlerV2[ytelse]?.contains(it) ?: false
                    }.toSet()

            setRegistreringshjemler(
                behandlingId = behandlingId,
                registreringshjemler = washedRegistreringshjemmelSet,
                utfoerendeSaksbehandlerIdent = systembrukerIdent,
                systemUserContext = true,
            )
        }
    }

    fun setRegistreringshjemler(
        behandlingId: UUID,
        registreringshjemler: Set<Registreringshjemmel>,
        utfoerendeSaksbehandlerIdent: String,
        systemUserContext: Boolean = false,
    ): Behandling {
        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
                systemUserContext = systemUserContext,
            )
        // TODO: Versjonssjekk på input
        val event =
            behandling.setRegistreringshjemler(nyVerdi = registreringshjemler, saksbehandlerident = utfoerendeSaksbehandlerIdent)
        applicationEventPublisher.publishEvent(event)

        if (behandling is BehandlingWithKantReference) {
            kantService.updateSaksdata(
                behandling = behandling,
            )
        } else if (behandling is BehandlingWithEventualKantReference) {
            kantService.updateSaksdata(
                behandling = behandling,
            )
        }

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    RegistreringshjemlerEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn =
                                    if (utfoerendeSaksbehandlerIdent == systembrukerIdent) {
                                        utfoerendeSaksbehandlerIdent
                                    } else {
                                        saksbehandlerService.getNameForIdentDefaultIfNull(
                                            utfoerendeSaksbehandlerIdent,
                                        )
                                    },
                            ),
                        timestamp = behandling.modified,
                        hjemmelIdSet = behandling.registreringshjemler.map { it.id }.toSet(),
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.REGISTRERINGSHJEMLER,
        )

        return behandling
    }

    fun setROLFlowState(
        behandlingId: UUID,
        flowState: FlowState,
        utfoerendeSaksbehandlerIdent: String,
    ): RolView {
        val behandling =
            getBehandlingForWriteAllowROLAndMU(
                behandlingId = behandlingId,
                utfoerendeSaksbehandlerIdent = utfoerendeSaksbehandlerIdent,
            )

        val event1 =
            behandling.setROLFlowState(
                newROLFlowStateState = flowState,
                utfoerendeIdent = utfoerendeSaksbehandlerIdent,
                utfoerendeNavn = getUtfoerendeNavn(utfoerendeSaksbehandlerIdent),
            )
        applicationEventPublisher.publishEvent(event1)

        val event2 =
            behandling.setROLReturnedDate(
                setNull = flowState != FlowState.RETURNED,
                utfoerendeIdent = utfoerendeSaksbehandlerIdent,
            )
        applicationEventPublisher.publishEvent(event2)

        val rolView = behandlingMapper.mapToRolView(behandling)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    RolEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = rolView.modified,
                        rol =
                            if (rolView.employee != null) {
                                Employee(
                                    navIdent = rolView.employee.navIdent,
                                    navn = rolView.employee.navn,
                                )
                            } else {
                                null
                            },
                        flowState = rolView.flowState,
                        returnDate = behandling.rolReturnedDate,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.ROL,
        )

        applicationEventPublisher.publishEvent(SmartDocumentAccessBehandlingEvent(behandling))

        return rolView
    }

    fun setROLIdent(
        behandlingId: UUID,
        rolIdent: String?,
        utfoerendeSaksbehandlerIdent: String,
    ): RolView {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)

        if (saksbehandlerService.isKROL(utfoerendeSaksbehandlerIdent)) {
            if (behandling.rolFlowState == FlowState.RETURNED) {
                throw MissingTilgangException("KROL har ikke lov til å endre ROL når den er returnert.")
            }
            checkBehandlingNotAvsluttet(behandling)
        } else if (saksbehandlerService.hasKabalOppgavestyringAlleEnheterRole(utfoerendeSaksbehandlerIdent)) {
            if (behandling.rolFlowState != FlowState.SENT &&
                behandling.tildeling?.saksbehandlerident != utfoerendeSaksbehandlerIdent
            ) {
                throw MissingTilgangException("OppgavestyringAlleEnheter har ikke lov til å endre ROL når den ikke er sendt.")
            }
            checkBehandlingNotAvsluttet(behandling)
        } else if (behandling.rolFlowState == FlowState.SENT &&
            behandling.rolIdent == null &&
            innloggetSaksbehandlerService.isROL()
        ) {
            checkBehandlingNotAvsluttet(behandling)
        } else {
            checkWriteAccessAllowROLAndMU(
                behandling = behandling,
                utfoerendeSaksbehandlerIdent = utfoerendeSaksbehandlerIdent,
            )
        }

        val event =
            behandling.setROLIdent(
                newROLIdent = rolIdent,
                utfoerendeIdent = utfoerendeSaksbehandlerIdent,
                utfoerendeNavn = getUtfoerendeNavn(utfoerendeSaksbehandlerIdent),
            )
        applicationEventPublisher.publishEvent(event)

        val rolView = behandlingMapper.mapToRolView(behandling)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    RolEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = rolView.modified,
                        rol =
                            if (rolView.employee != null) {
                                Employee(
                                    navIdent = rolView.employee.navIdent,
                                    navn = rolView.employee.navn,
                                )
                            } else {
                                null
                            },
                        flowState = rolView.flowState,
                        returnDate = behandling.rolReturnedDate,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.ROL,
        )

        applicationEventPublisher.publishEvent(SmartDocumentAccessBehandlingEvent(behandling))

        return rolView
    }

    fun findCompletedBehandlingById(behandlingId: UUID): CompletedBehandling {
        val behandling = behandlingRepository.findByIdAndFerdigstillingAvsluttetIsNotNull(id = behandlingId)
        if (behandling != null) {
            checkReadAccessToSak(behandling)
            return behandling.toCompletedBehandling()
        } else {
            throw BehandlingNotFoundException("Completed behandling with id $behandlingId not found")
        }
    }

    private fun Behandling.toCompletedBehandling(): CompletedBehandling =
        CompletedBehandling(
            behandlingId = id,
            ytelseId = ytelse.id,
            hjemmelIdList = hjemler.map { it.id },
            vedtakDate = ferdigstilling!!.avsluttetAvSaksbehandler,
            sakenGjelder = behandlingMapper.getSakenGjelderViewWithUtsendingskanal(behandling = this).toKabinPartView(),
            klager =
                behandlingMapper
                    .getPartViewWithUtsendingskanal(
                        technicalPartId = klager.id,
                        partId = klager.partId,
                        behandling = this,
                        navn = null,
                        address = null,
                    ).toKabinPartView(),
            fullmektig =
                if (prosessfullmektig?.partId != null) {
                    behandlingMapper
                        .getPartViewWithUtsendingskanal(
                            technicalPartId = prosessfullmektig!!.id,
                            partId = prosessfullmektig!!.partId,
                            behandling = this,
                            navn = prosessfullmektig!!.navn,
                            address = prosessfullmektig!!.address,
                        ).toKabinPartView()
                } else {
                    null
                },
            fagsakId = fagsakId,
            arkivsaksnummer = arkivsaksnummer,
            fagsystem = fagsystem,
            fagsystemId = fagsystem.id,
            klageBehandlendeEnhet = tildeling!!.enhet!!,
            tildeltSaksbehandlerIdent = tildeling!!.saksbehandlerident!!,
            tildeltSaksbehandlerNavn = saksbehandlerService.getNameForIdentDefaultIfNull(tildeling!!.saksbehandlerident!!),
        )

    fun getHistory(behandlingId: UUID): HistoryResponse {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId = behandlingId)

        return HistoryResponse(
            tildeling =
                historyService.createTildelingHistory(
                    tildelingHistorikkSet = behandling.tildelingHistorikk,
                    behandlingCreated = behandling.created,
                    originalHjemmelIdList = behandling.hjemler.joinToString(","),
                ),
            medunderskriver =
                historyService.createMedunderskriverHistory(
                    medunderskriverHistorikkSet = behandling.medunderskriverHistorikk,
                    behandlingCreated = behandling.created,
                ),
            rol =
                historyService.createRolHistory(
                    rolHistorikk = behandling.rolHistorikk,
                ),
            klager =
                historyService.createKlagerHistory(
                    klagerHistorikk = behandling.klagerHistorikk,
                ),
            fullmektig =
                historyService.createFullmektigHistory(
                    fullmektigHistorikk = behandling.fullmektigHistorikk,
                ),
            sattPaaVent =
                historyService.createSattPaaVentHistory(
                    sattPaaVentHistorikk = behandling.sattPaaVentHistorikk,
                ),
            ferdigstilt = historyService.createFerdigstiltHistory(behandling),
            feilregistrert =
                historyService.createFeilregistrertHistory(
                    feilregistrering = behandling.feilregistrering,
                    behandlingCreated = behandling.created,
                ),
            varsletBehandlingstid =
                historyService.createVarsletBehandlingstidHistory(
                    varsletBehandlingstidHistorikk = behandling.varsletBehandlingstidHistorikk,
                    behandlingCreated = behandling.created,
                ),
            forlengetBehandlingstid =
                historyService.createForlengetBehandlingstidHistory(
                    varsletBehandlingstidHistorikk = behandling.varsletBehandlingstidHistorikk,
                    behandlingCreated = behandling.created,
                ),
        )
    }

    fun findRelevantBehandlinger(behandlingId: UUID): List<Behandling> {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        return behandlingRepository.findBySakenGjelderPartIdValueAndFerdigstillingIsNullAndFeilregistreringIsNull(
            partIdValue = behandling.sakenGjelder.partId.value,
        )
    }

    fun findRelevantGosysOppgaver(behandlingId: UUID): List<GosysOppgaveView> {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)
        return gosysOppgaveService
            .getGosysOppgaveList(
                fnr = behandling.sakenGjelder.partId.value,
                tema = behandling.ytelse.toTema(),
                onlyIncludeAapenKategori = false,
            ).map {
                it.copy(
                    alreadyUsedBy = findOpenBehandlingUsingGosysOppgave(it.id),
                )
            }
    }

    @Transactional(readOnly = true)
    fun isBehandlingActive(behandlingId: UUID): Boolean =
        !getBehandlingAndCheckReadAccessToSak(behandlingId).isFerdigstiltOrFeilregistrert()

    // No transaction: the view only needs sakenGjelder (embedded columns), but the mapping calls PDL, KRR and
    // regoppslag, which can be slow. findById uses the repository's own short transaction.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun getSakenGjelderView(behandlingId: UUID): BehandlingDetaljerView.SakenGjelderView =
        behandlingMapper.getSakenGjelderView(getBehandlingAndCheckReadAccessToSak(behandlingId))

    fun getFradelingReason(behandlingId: UUID): WithPrevious<no.nav.klage.oppgave.api.view.TildelingEvent>? {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId)

        val tildelingHistory =
            historyService.createTildelingHistory(
                tildelingHistorikkSet = behandling.tildelingHistorikk,
                behandlingCreated = behandling.created,
                originalHjemmelIdList = behandling.hjemler.joinToString(","),
            )

        return if (behandling.tildeling == null) {
            val fradelingerBySaksbehandler =
                tildelingHistory.filter {
                    it.event?.fradelingReasonId != null &&
                        it.previous.event
                            ?.saksbehandler
                            ?.navIdent == innloggetSaksbehandlerService.getInnloggetIdent()
                }

            if (fradelingerBySaksbehandler.isNotEmpty()) {
                // return most recent fradeling if there are multiple
                fradelingerBySaksbehandler.last()
            } else {
                null
            }
        } else {
            null
        }
    }

    fun getFradeltSaksbehandlerViewWrapped(behandlingId: UUID): FradeltSaksbehandlerViewWrapped {
        val behandling = getBehandlingForReadWithoutCheckForAccess(behandlingId)
        return FradeltSaksbehandlerViewWrapped(
            modified = behandling.modified,
            hjemmelIdList = behandling.hjemler.map { it.id },
        )
    }

    fun trygderettenSaksnummerIsDuplicate(
        trygderettenSaksnummer: String,
        excludeBehandlingId: UUID? = null,
    ): Boolean =
        behandlingRepository
            .findIdsByTrygderettenSaksnummerAndFeilregistreringIsNull(trygderettenSaksnummer)
            .any { it != excludeBehandlingId }

    fun gosysOppgaveIsDuplicate(gosysOppgaveId: Long): Boolean =
        behandlingRepository
            .findByGosysOppgaveIdAndFeilregistreringIsNullAndFerdigstillingIsNull(
                gosysOppgaveId = gosysOppgaveId,
            ).isNotEmpty()

    fun findOpenBehandlingUsingGosysOppgave(gosysOppgaveId: Long): UUID? {
        val behandlingList =
            behandlingRepository.findByGosysOppgaveIdAndFeilregistreringIsNullAndFerdigstillingIsNull(
                gosysOppgaveId = gosysOppgaveId,
            )

        return if (behandlingList.isEmpty()) {
            null
        } else if (behandlingList.size != 1) {
            throw RuntimeException("Found more than one behandling for gosysOppgaveId $gosysOppgaveId, investigate")
        } else {
            behandlingList.first().id
        }
    }

    fun getAnkemuligheterFoer2027ByPartIdValue(partIdValue: String): List<Behandling> =
        behandlingRepository
            .getAnkemuligheter(
                partIdValue = partIdValue,
                excludedFagsystems = listOf(Fagsystem.IT01),
                ytelserExemptFromFagsystemExclusion = ytelserNoLongerInInfotrygd,
                utfallWithoutAnkemulighet =
                    listOf(
                        Utfall.INNSTILLING_AVVIST,
                        Utfall.INNSTILLING_STADFESTELSE,
                        Utfall.INNSTILLING_GJENOPPTAS_IKKE,
                        Utfall.INNSTILLING_GJENOPPTAS_KAS_VEDTAK_STADFESTES,
                    ),
                excludedTypes =
                    listOf(
                        Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                        Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
                        Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                        Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_ETTER_2027,
                        Type.ANKE_ETTER_2027,
                    ),
            ).filter {
                try {
                    checkReadAccessToSak(
                        behandling = it,
                    )
                    true
                } catch (_: MissingTilgangException) {
                    false
                }
            }

    fun getAnkemuligheterEtter2027ByPartIdValue(partIdValue: String): List<Behandling> =
        behandlingRepository
            .getAnkemuligheter(
                partIdValue = partIdValue,
                excludedFagsystems = listOf(Fagsystem.IT01),
                ytelserExemptFromFagsystemExclusion = ytelserNoLongerInInfotrygd,
                utfallWithoutAnkemulighet =
                    listOf(
                        Utfall.INNSTILLING_AVVIST,
                        Utfall.INNSTILLING_STADFESTELSE,
                        Utfall.INNSTILLING_GJENOPPTAS_IKKE,
                        Utfall.INNSTILLING_GJENOPPTAS_KAS_VEDTAK_STADFESTES,
                    ),
                excludedTypes =
                    listOf(
                        Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                        Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
                        Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                        Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_ETTER_2027,
                    ),
            ).filter {
                try {
                    checkReadAccessToSak(
                        behandling = it,
                    )
                    true
                } catch (_: MissingTilgangException) {
                    false
                }
            }

    fun getAnkeMuligheterBasedOnInfotrygdByPartIdValueAndTema(
        partIdValue: String,
        tema: Tema,
    ): List<Behandling> {
        val ytelseList = tema.toYtelserCurrentlyInUse() - ytelserNoLongerInInfotrygd.toSet()
        if (ytelseList.isEmpty()) {
            return emptyList()
        }
        return behandlingRepository
            .getAnkeMuligheterBasedOnInfotrygd(
                partIdValue = partIdValue,
                ytelseList = ytelseList,
            ).filter {
                try {
                    checkReadAccessToSak(
                        behandling = it,
                    )
                    true
                } catch (_: MissingTilgangException) {
                    false
                }
            }
    }

    fun getOmgjoeringskravmuligheterByPartIdValue(partIdValue: String): List<Behandling> =
        behandlingRepository.getOmgjoeringskravmuligheter(partIdValue).filter {
            try {
                checkReadAccessToSak(
                    behandling = it,
                )
                true
            } catch (e: MissingTilgangException) {
                false
            }
        }

    fun getGjenopptaksmuligheterFoer2027ByPartIdValue(partIdValue: String): List<Behandling> =
        behandlingRepository
            .getGjenopptaksmuligheter(
                partIdValue = partIdValue,
                includedTypes =
                    listOf(
                        Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                        Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                    ),
            ).filter {
                try {
                    checkReadAccessToSak(
                        behandling = it,
                    )
                    true
                } catch (_: MissingTilgangException) {
                    false
                }
            }

    fun getGjenopptaksmuligheterEtter2027ByPartIdValue(partIdValue: String): List<Behandling> =
        behandlingRepository
            .getGjenopptaksmuligheter(
                partIdValue = partIdValue,
                includedTypes =
                    listOf(
                        Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                        Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
                        Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                        Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_ETTER_2027,
                    ),
            ).filter {
                try {
                    checkReadAccessToSak(
                        behandling = it,
                    )
                    true
                } catch (_: MissingTilgangException) {
                    false
                }
            }

    private fun getUtfoerendeNavn(utfoerendeSaksbehandlerIdent: String): String {
        val name =
            if (utfoerendeSaksbehandlerIdent == systembrukerIdent) {
                systembrukerIdent
            } else {
                saksbehandlerService.getNameForIdentDefaultIfNull(
                    navIdent = utfoerendeSaksbehandlerIdent,
                )
            }
        return name
    }

    fun setGosysOppgaveId(
        behandlingId: UUID,
        gosysOppgaveId: Long,
        utfoerendeSaksbehandlerIdent: String,
    ): GosysOppgaveEditedView {
        logger.debug("Input utfall in setGosysOppgaveId: {}", gosysOppgaveId)

        val behandling =
            getBehandlingForUpdate(
                behandlingId = behandlingId,
            )

        val gosysOppgave =
            gosysOppgaveService
                .getGosysOppgave(
                    gosysOppgaveId = gosysOppgaveId,
                    fnrToValidate = behandling.sakenGjelder.partId.value,
                ).copy(
                    alreadyUsedBy = findOpenBehandlingUsingGosysOppgave(gosysOppgaveId),
                )

        if (behandling.gosysOppgaveId == gosysOppgave.id) {
            return GosysOppgaveEditedView(
                modified = behandling.modified,
                gosysOppgave = gosysOppgave,
            )
        }

        if (gosysOppgave.alreadyUsedBy != null) {
            throw DuplicateGosysOppgaveIdException("Gosysoppgave med id $gosysOppgaveId er allerede i bruk")
        }

        val event =
            behandling.setGosysOppgaveId(
                nyVerdi = gosysOppgaveId,
                saksbehandlerident = utfoerendeSaksbehandlerIdent,
            )
        applicationEventPublisher.publishEvent(event)

        publishInternalEvent(
            data =
                jacksonObjectMapper.writeValueAsString(
                    GosysoppgaveEvent(
                        actor =
                            Employee(
                                navIdent = utfoerendeSaksbehandlerIdent,
                                navn = saksbehandlerService.getNameForIdentDefaultIfNull(utfoerendeSaksbehandlerIdent),
                            ),
                        timestamp = behandling.modified,
                        gosysOppgave = gosysOppgave,
                        traceparent = currentTraceparent(),
                    ),
                ),
            behandlingId = behandlingId,
            type = InternalEventType.GOSYSOPPGAVE,
        )

        return GosysOppgaveEditedView(
            modified = behandling.modified,
            gosysOppgave = gosysOppgave,
        )
    }

    fun getGosysOppgave(behandlingId: UUID): GosysOppgaveView {
        val behandling = getBehandlingAndCheckReadAccessToSak(behandlingId = behandlingId)

        if (behandling.gosysOppgaveId == null) {
            throw GosysOppgaveNotFoundException("Behandlingen har ingen gosysoppgave")
        }

        val gosysOppgave =
            gosysOppgaveService.getGosysOppgave(
                gosysOppgaveId = behandling.gosysOppgaveId!!,
                fnrToValidate = behandling.sakenGjelder.partId.value,
            )

        return gosysOppgave.copy(
            alreadyUsedBy = findOpenBehandlingUsingGosysOppgave(gosysOppgave.id),
        )
    }

    fun getBehandlingerWithPreviousBehandlingId(previousBehandlingId: UUID): List<Behandling> =
        behandlingRepository.findByPreviousBehandlingIdAndFeilregistreringIsNull(previousBehandlingId = previousBehandlingId)

    /**
     * Returns true if the given behandling is connected (through the previousBehandlingId chain) to a
     * previous *ITrygderettenbehandling that was opphevet or henvist by Trygderetten.
     */
    @Transactional(readOnly = true)
    fun isConnectedToPreviousITrygderettenbehandlingThatWasOpphevetOrHenvist(behandling: Behandling): Boolean {
        val visited = mutableSetOf<UUID>()
        var currentPreviousBehandlingId = behandling.previousBehandlingId

        while (currentPreviousBehandlingId != null && visited.add(currentPreviousBehandlingId)) {
            val previousBehandling = behandlingRepository.findById(currentPreviousBehandlingId).orElse(null) ?: break

            if (previousBehandling is BehandlingITrygderetten &&
                previousBehandling.utfall in utfallITrygderettenOpphevetEllerHenvist
            ) {
                return true
            }

            currentPreviousBehandlingId = previousBehandling.previousBehandlingId
        }

        return false
    }
}
