package no.nav.klage.search.service

import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.Type
import no.nav.klage.oppgave.clients.klagelookup.KlageLookupGateway
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.service.KabalInnstillingerService
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.search.api.view.OppgavestyringLedigeOppgaverQueryParams
import no.nav.klage.search.api.view.Rekkefoelge
import no.nav.klage.search.api.view.ReturnerteRolOppgaverQueryParams
import no.nav.klage.search.api.view.RolOppgaverQueryParams
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.api.view.TildelteOppgaverPaaVentQueryParams
import no.nav.klage.search.api.view.TildelteOppgaverQueryParams
import no.nav.klage.search.repositories.AccessRights
import no.nav.klage.search.repositories.beAssignedToROL
import no.nav.klage.search.repositories.beAssignedToROLIn
import no.nav.klage.search.repositories.beAvsluttetAvSaksbehandler
import no.nav.klage.search.repositories.beSattPaaVent
import no.nav.klage.search.repositories.beSentToMedunderskriver
import no.nav.klage.search.repositories.beSentToROL
import no.nav.klage.search.repositories.beTildeltEnhet
import no.nav.klage.search.repositories.beTildeltSaksbehandler
import no.nav.klage.search.repositories.beTildeltSaksbehandlerIn
import no.nav.klage.search.repositories.haveMedunderskriverIn
import no.nav.klage.search.repositories.haveRolFlowState
import no.nav.klage.search.repositories.haveRolReturnedDateBetween
import no.nav.klage.search.repositories.haveSattPaaVentReasonIn
import no.nav.klage.search.repositories.haveTypeIn
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Service
import java.time.LocalDate

/**
 * Oppgave lists across saksbehandlere, for enhet, KROL, Trygderetten and anketeamet, straight from the kabal-api database.
 * Each list requires the same group as in kabal-search, and throws MissingTilgangException (403) without it.
 */
@Service
class OppgavestyringService(
    private val oppgaveSearchSupport: OppgaveSearchSupport,
    private val klageLookupGateway: KlageLookupGateway,
    private val kabalInnstillingerService: KabalInnstillingerService,
    private val ledigeOppgaverService: LedigeOppgaverService,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        val DEFAULT_I_TR_TYPER =
            listOf(
                Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_ETTER_2027,
            )

        val ANKETEAM_LEDIGE_TYPER =
            listOf(
                Type.ANKE_FOER_2027,
                Type.ANKE_ETTER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_ETTER_2027,
            )

        val ANKETEAM_TILLATTE_TYPER =
            listOf(
                Type.ANKE_FOER_2027,
                Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                Type.ANKE_ETTER_2027,
                Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_ETTER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_ETTER_2027,
                Type.BEHANDLING_ETTER_TRYGDERETTEN_OPPHEVET,
            )

        val ENHETENS_OPPGAVER_TILLATTE_TYPER_OLD =
            listOf(
                Type.KLAGE,
                Type.ANKE_FOER_2027,
                Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                Type.BEHANDLING_ETTER_TRYGDERETTEN_OPPHEVET,
                Type.OMGJOERINGSKRAV,
                Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
            )

        val ENHETENS_OPPGAVER_TILLATTE_TYPER_NEW =
            listOf(
                Type.KLAGE,
                Type.OMGJOERINGSKRAV,
            )
    }

    /**
     * The enhet's tildelte uferdige oppgaver. Like kabal-search, this includes behandlinger sent to a medunderskriver
     * in the enhet, and it does not check that [enhet] is the saksbehandler's own.
     */
    fun searchEnhetensUferdigeOppgaver(
        enhet: String,
        queryParams: TildelteOppgaverQueryParams,
    ): OppgaveSearch =
        searchWithGroup(
            liste = OppgaveListe.ENHET_UFERDIGE,
            requiredGroup = AzureGroup.KABAL_INNSYN_EGEN_ENHET,
            sortering = queryParams.sortering ?: Sortering.FRIST,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            val enhetCriteria = enhetCriteria(liste = OppgaveListe.ENHET_UFERDIGE, enhet = enhet)
            tildelteUferdigeCriteria(
                typer = resolveEnhetensTyper(queryParams.typer),
                queryParams = queryParams,
                forEnhet = true,
            ) + enhetCriteria
        }

    fun searchEnhetensOppgaverPaaVent(
        enhet: String,
        queryParams: TildelteOppgaverPaaVentQueryParams,
    ): OppgaveSearch =
        searchWithGroup(
            liste = OppgaveListe.ENHET_PAA_VENT,
            requiredGroup = AzureGroup.KABAL_INNSYN_EGEN_ENHET,
            sortering = queryParams.sortering ?: Sortering.PAA_VENT_TO,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            val enhetCriteria = enhetCriteria(liste = OppgaveListe.ENHET_PAA_VENT, enhet = enhet)
            paaVentCriteria(
                typer = resolveEnhetensTyper(queryParams.typer),
                ytelser = queryParams.ytelser,
                queryParams = queryParams,
            ) + enhetCriteria
        }

    fun searchKrolsUferdigeOppgaver(queryParams: RolOppgaverQueryParams): OppgaveSearch =
        searchWithGroup(
            liste = OppgaveListe.KROL_UFERDIGE,
            requiredGroup = AzureGroup.KABAL_KROL,
            sortering = queryParams.sortering ?: Sortering.FRIST,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            rolBasicCriteria(queryParams) +
                linkedMapOf(
                    "ikke avsluttet av saksbehandler" to Specification.not(beAvsluttetAvSaksbehandler()),
                    "sendt til ROL" to beSentToROL(),
                    "tildelt ROL" to beAssignedToROL(),
                ).apply {
                    if (queryParams.tildelteRol.isNotEmpty()) {
                        put("valgt ROL", beAssignedToROLIn(queryParams.tildelteRol))
                    }
                }
        }

    fun searchKrolsReturnerteOppgaver(queryParams: ReturnerteRolOppgaverQueryParams): OppgaveSearch =
        searchWithGroup(
            liste = OppgaveListe.KROL_RETURNERTE,
            requiredGroup = AzureGroup.KABAL_KROL,
            sortering = queryParams.sortering ?: Sortering.RETURNERT_FRA_ROL,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            returnerteRolCriteria(queryParams) + mapOf("tildelt ROL" to beAssignedToROL())
        }

    fun searchTildelteOppgaverITR(queryParams: TildelteOppgaverQueryParams): OppgaveSearch =
        searchWithGroup(
            liste = OppgaveListe.TR_TILDELTE,
            requiredGroup = AzureGroup.KABAL_OPPGAVESTYRING_ALLE_ENHETER,
            sortering = queryParams.sortering ?: Sortering.ALDER,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            val ytelser =
                ytelserWithAccess(liste = OppgaveListe.TR_TILDELTE, requested = queryParams.ytelser) ?: return@searchWithGroup null
            tildelteUferdigeCriteria(
                typer = resolveITRTyper(queryParams.typer),
                queryParams = queryParams.copy(ytelser = ytelser),
                forEnhet = false,
            )
        }

    fun searchLedigeOppgaverITR(queryParams: OppgavestyringLedigeOppgaverQueryParams): OppgaveSearch =
        searchWithGroup(
            liste = OppgaveListe.TR_LEDIGE,
            requiredGroup = AzureGroup.KABAL_OPPGAVESTYRING_ALLE_ENHETER,
            sortering = queryParams.sortering ?: Sortering.ALDER,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            val ytelser = ytelserWithAccess(liste = OppgaveListe.TR_LEDIGE, requested = queryParams.ytelser) ?: return@searchWithGroup null
            ledigeCriteria(typer = resolveITRTyper(queryParams.typer), ytelser = ytelser, queryParams = queryParams)
        }

    fun searchOppgaverPaaVentITR(queryParams: TildelteOppgaverPaaVentQueryParams): OppgaveSearch =
        searchWithGroup(
            liste = OppgaveListe.TR_PAA_VENT,
            requiredGroup = AzureGroup.KABAL_OPPGAVESTYRING_ALLE_ENHETER,
            sortering = queryParams.sortering ?: Sortering.PAA_VENT_TO,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            val ytelser =
                ytelserWithAccess(liste = OppgaveListe.TR_PAA_VENT, requested = queryParams.ytelser) ?: return@searchWithGroup null
            paaVentCriteria(typer = resolveITRTyper(queryParams.typer), ytelser = ytelser, queryParams = queryParams)
        }

    fun searchAnketeamLedigeOppgaver(queryParams: OppgavestyringLedigeOppgaverQueryParams): OppgaveSearch =
        searchWithGroup(
            liste = OppgaveListe.ANKETEAM_LEDIGE,
            requiredGroup = AzureGroup.KABAL_OPPGAVESTYRING_ANKETEAM,
            sortering = queryParams.sortering ?: Sortering.FRIST,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            ledigeCriteria(
                typer = ANKETEAM_LEDIGE_TYPER.restrictTo(queryParams.typer),
                ytelser = queryParams.ytelser,
                queryParams = queryParams,
            )
        }

    fun searchAnketeamUferdigeOppgaver(queryParams: TildelteOppgaverQueryParams): OppgaveSearch =
        searchWithGroup(
            liste = OppgaveListe.ANKETEAM_UFERDIGE,
            requiredGroup = AzureGroup.KABAL_OPPGAVESTYRING_ANKETEAM,
            sortering = queryParams.sortering ?: Sortering.FRIST,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            tildelteUferdigeCriteria(
                typer = ANKETEAM_TILLATTE_TYPER.restrictTo(queryParams.typer),
                queryParams = queryParams,
                forEnhet = false,
            )
        }

    fun searchAnketeamOppgaverPaaVent(queryParams: TildelteOppgaverPaaVentQueryParams): OppgaveSearch =
        searchWithGroup(
            liste = OppgaveListe.ANKETEAM_PAA_VENT,
            requiredGroup = AzureGroup.KABAL_OPPGAVESTYRING_ANKETEAM,
            sortering = queryParams.sortering ?: Sortering.PAA_VENT_TO,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            paaVentCriteria(
                typer = ANKETEAM_TILLATTE_TYPER.restrictTo(queryParams.typer),
                ytelser = queryParams.ytelser,
                queryParams = queryParams,
            )
        }

    /**
     * Checks [requiredGroup] before anything else. [criteria] returns null when the result is empty anyway,
     * for instance when the saksbehandler has none of the requested ytelser.
     */
    private fun searchWithGroup(
        liste: OppgaveListe,
        requiredGroup: AzureGroup,
        sortering: Sortering,
        rekkefoelge: Rekkefoelge?,
        criteria: () -> Map<String, Specification<Behandling>>?,
    ): OppgaveSearch =
        oppgaveSearchSupport.timed(liste = liste, step = "totalt") {
            val accessRights: AccessRights =
                oppgaveSearchSupport.timed(liste = liste, step = "grupper") {
                    oppgaveSearchSupport.getAccessRightsForInnloggetSaksbehandler(requiredGroup = requiredGroup)
                }
            val resolvedCriteria = criteria() ?: return@timed oppgaveSearchSupport.emptySearch(liste = liste, sortering = sortering)
            oppgaveSearchSupport.search(
                liste = liste,
                criteria = resolvedCriteria,
                accessRights = accessRights,
                sortering = sortering,
                rekkefoelge = rekkefoelge,
            )
        }

    private fun enhetCriteria(
        liste: OppgaveListe,
        enhet: String,
    ): Map<String, Specification<Behandling>> {
        val ansatteIEnhet =
            oppgaveSearchSupport.timed(liste = liste, step = "enhetens_ansatte") {
                klageLookupGateway.getUsersInEnhet(enhetsnummer = enhet).map { it.navIdent }
            }
        return mapOf(
            "tildelt enhet eller sendt til medunderskriver i enhet" to beTildeltEnhetOrSentToMedunderskriverIn(enhet, ansatteIEnhet),
        )
    }

    /**
     * TildelteOppgaverSearchCriteria in kabal-search, or EnhetensUferdigeOppgaverSearchCriteria [forEnhet].
     * The enhet list does not require a tildelt saksbehandler, and medunderskrivere only count when the behandling is sent to them.
     * Ytelser and hjemler filter only when given.
     */
    private fun tildelteUferdigeCriteria(
        typer: List<Type>,
        queryParams: TildelteOppgaverQueryParams,
        forEnhet: Boolean,
    ): Map<String, Specification<Behandling>> =
        basicCriteria(
            typer = emptyList(),
            ytelser = queryParams.ytelser,
            hjemler = queryParams.hjemler,
            fristFrom = queryParams.fristFrom,
            fristTo = queryParams.fristTo,
            varsletFristFrom = queryParams.varsletFristFrom,
            varsletFristTo = queryParams.varsletFristTo,
        ) +
            linkedMapOf(
                "type" to haveTypeIn(typer),
                "ikke avsluttet av saksbehandler" to Specification.not(beAvsluttetAvSaksbehandler()),
                "ikke satt på vent" to Specification.not(beSattPaaVent()),
            ).apply {
                if (!forEnhet) {
                    put("tildelt saksbehandler", beTildeltSaksbehandler())
                }
                if (queryParams.tildelteSaksbehandlere.isNotEmpty()) {
                    put("valgt saksbehandler", beTildeltSaksbehandlerIn(queryParams.tildelteSaksbehandlere))
                }
                if (queryParams.medunderskrivere.isNotEmpty()) {
                    val medunderskriver = haveMedunderskriverIn(queryParams.medunderskrivere)
                    put(
                        "valgt medunderskriver",
                        if (forEnhet) beSentToMedunderskriver().and(medunderskriver) else medunderskriver,
                    )
                }
            } +
            helperStatusCriteria(statuses = queryParams.helperStatusList, navIdent = null)

    /** OppgaverPaaVentSearchCriteria in kabal-search. Medunderskrivere only count when the behandling is sent to them. */
    private fun paaVentCriteria(
        typer: List<Type>,
        ytelser: List<String>,
        queryParams: TildelteOppgaverPaaVentQueryParams,
    ): Map<String, Specification<Behandling>> =
        basicCriteria(
            typer = emptyList(),
            ytelser = ytelser,
            hjemler = queryParams.hjemler,
            fristFrom = queryParams.fristFrom,
            fristTo = queryParams.fristTo,
            varsletFristFrom = queryParams.varsletFristFrom,
            varsletFristTo = queryParams.varsletFristTo,
        ) +
            linkedMapOf(
                "type" to haveTypeIn(typer),
                "ikke avsluttet av saksbehandler" to Specification.not(beAvsluttetAvSaksbehandler()),
                "satt på vent" to beSattPaaVent(),
            ).apply {
                if (queryParams.tildelteSaksbehandlere.isNotEmpty()) {
                    put("valgt saksbehandler", beTildeltSaksbehandlerIn(queryParams.tildelteSaksbehandlere))
                }
                if (queryParams.medunderskrivere.isNotEmpty()) {
                    put("valgt medunderskriver", beSentToMedunderskriver().and(haveMedunderskriverIn(queryParams.medunderskrivere)))
                }
                if (queryParams.sattPaaVentReasonIds.isNotEmpty()) {
                    put("grunn for å sette på vent", haveSattPaaVentReasonIn(queryParams.sattPaaVentReasonIds))
                }
            }

    /** LedigeOppgaverSearchCriteria in kabal-search, without innstillinger. */
    private fun ledigeCriteria(
        typer: List<Type>,
        ytelser: List<String>,
        queryParams: OppgavestyringLedigeOppgaverQueryParams,
    ): Map<String, Specification<Behandling>> =
        basicCriteria(
            typer = emptyList(),
            ytelser = ytelser,
            hjemler = queryParams.hjemler,
            fristFrom = queryParams.fristFrom,
            fristTo = queryParams.fristTo,
            varsletFristFrom = queryParams.varsletFristFrom,
            varsletFristTo = queryParams.varsletFristTo,
        ) +
            linkedMapOf(
                "type" to haveTypeIn(typer),
                "ikke avsluttet av saksbehandler" to Specification.not(beAvsluttetAvSaksbehandler()),
                "ikke tildelt" to Specification.not(beTildeltSaksbehandler()),
            )

    private fun rolBasicCriteria(queryParams: RolOppgaverQueryParams): Map<String, Specification<Behandling>> =
        basicCriteria(
            typer = queryParams.typer,
            ytelser = queryParams.ytelser,
            hjemler = queryParams.hjemler,
            fristFrom = queryParams.fristFrom,
            fristTo = queryParams.fristTo,
            varsletFristFrom = queryParams.varsletFristFrom,
            varsletFristTo = queryParams.varsletFristTo,
        )

    /** The saksbehandler's ytelser from kabal-innstillinger, narrowed to [requested]. Null when nothing is left. */
    private fun ytelserWithAccess(
        liste: OppgaveListe,
        requested: List<String>,
    ): List<String>? {
        val ytelserForSaksbehandler =
            oppgaveSearchSupport.timed(liste = liste, step = "innstillinger") {
                kabalInnstillingerService.getTildelteYtelserForSaksbehandler(navIdent = tokenUtil.getIdent()).map { it.id }
            }
        val ytelser = if (requested.isEmpty()) ytelserForSaksbehandler else ytelserForSaksbehandler.filter { it in requested }
        return ytelser.ifEmpty { null }
    }

    /** As kabal-search: the requested types, or the Trygderetten types when none are requested. */
    private fun resolveITRTyper(requested: List<String>): List<Type> = if (requested.isEmpty()) DEFAULT_I_TR_TYPER else requested.toTyper()

    private fun resolveEnhetensTyper(requested: List<String>): List<Type> =
        if (ledigeOppgaverService.shouldUseNewDefaultTypes()) {
            ENHETENS_OPPGAVER_TILLATTE_TYPER_NEW.restrictTo(requested)
        } else {
            ENHETENS_OPPGAVER_TILLATTE_TYPER_OLD.restrictTo(requested)
        }

    /** Unknown or disallowed types are ignored. With none left, all allowed types are used. */
    private fun List<Type>.restrictTo(requested: List<String>): List<Type> = filter { it.id in requested }.ifEmpty { this }
}

/** Returned from ROL within the date range. Without dates, everything returned up to and including today. */
internal fun returnerteRolCriteria(queryParams: ReturnerteRolOppgaverQueryParams): Map<String, Specification<Behandling>> =
    basicCriteria(
        typer = queryParams.typer,
        ytelser = queryParams.ytelser,
        hjemler = queryParams.hjemler,
        fristFrom = queryParams.fristFrom,
        fristTo = queryParams.fristTo,
        varsletFristFrom = queryParams.varsletFristFrom,
        varsletFristTo = queryParams.varsletFristTo,
    ) +
        mapOf(
            "returnert fra ROL" to haveRolFlowState(FlowState.RETURNED),
            "returnert i perioden" to
                haveRolReturnedDateBetween(
                    from = queryParams.returnertFrom ?: LocalDate.now().minusDays(LedigeOppgaverService.DAYS_IN_OPEN_RANGE),
                    to = queryParams.returnertTo ?: LocalDate.now(),
                ),
        )

/**
 * Tildelt [enhet], or sent to a medunderskriver among [ansatteIEnhet]. kabal-search stored the medunderskriver's
 * enhet when the behandling was indexed. Here the caller looks it up now, so a medunderskriver who changed enhet
 * counts for the new one.
 */
internal fun beTildeltEnhetOrSentToMedunderskriverIn(
    enhet: String,
    ansatteIEnhet: Collection<String>,
): Specification<Behandling> =
    if (ansatteIEnhet.isEmpty()) {
        beTildeltEnhet(enhet)
    } else {
        beTildeltEnhet(enhet).or(beSentToMedunderskriver().and(haveMedunderskriverIn(ansatteIEnhet)))
    }
