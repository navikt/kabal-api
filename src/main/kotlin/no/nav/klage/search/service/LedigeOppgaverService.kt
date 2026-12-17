package no.nav.klage.search.service

import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.api.view.BehandlingerListResponse
import no.nav.klage.oppgave.clients.kabalinnstillinger.KabalInnstillingerClient
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.InnstillingerResponse
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.search.api.view.LedigeOppgaverQueryParams
import no.nav.klage.search.api.view.UtgaatteFristerQueryParams
import no.nav.klage.search.repositories.beAvsluttetAvSaksbehandler
import no.nav.klage.search.repositories.beFeilregistrert
import no.nav.klage.search.repositories.beTildeltSaksbehandler
import no.nav.klage.search.repositories.haveAnyHjemmelIn
import no.nav.klage.search.repositories.haveFristBetween
import no.nav.klage.search.repositories.haveOnlyHjemlerIn
import no.nav.klage.search.repositories.haveTypeIn
import no.nav.klage.search.repositories.haveVarsletFristBetween
import no.nav.klage.search.repositories.haveYtelseIn
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Service
import java.time.LocalDate

/** Ledige oppgaver straight from the kabal-api database, as a replacement for the kabal-search endpoints. */
@Service
class LedigeOppgaverService(
    private val kabalInnstillingerClient: KabalInnstillingerClient,
    private val oppgaveSearchSupport: OppgaveSearchSupport,
    @Value($$"#{T(java.time.LocalDate).parse('${LAST_DATE_FOR_OLD_DEFAULT_TYPES}')}")
    private val lastDateForOldDefaultTypes: LocalDate,
) {
    companion object {
        const val DAYS_IN_OPEN_RANGE = 36500L
        private const val YEARS_IN_UTGAATTE_FRISTER_RANGE = 15L
    }

    fun getLedigeOppgaverForInnloggetSaksbehandler(queryParams: LedigeOppgaverQueryParams): BehandlingerListResponse =
        searchLedigeOppgaver(queryParams).response

    /** The response, and the criteria behind it so a caller can explain why a behandling is not included. */
    fun searchLedigeOppgaver(queryParams: LedigeOppgaverQueryParams): OppgaveSearch {
        val liste = OppgaveListe.LEDIGE
        return oppgaveSearchSupport.timed(liste = liste, step = "totalt") {
            val innstillinger =
                oppgaveSearchSupport.timed(liste = liste, step = "innstillinger") {
                    kabalInnstillingerClient.getInnloggetSaksbehandlersInnstillinger()
                }
            val accessRights =
                oppgaveSearchSupport.timed(liste = liste, step = "grupper") {
                    oppgaveSearchSupport.getAccessRightsForInnloggetSaksbehandler()
                }

            val criteria = ledigeOppgaverCriteria(queryParams = queryParams, innstillinger = innstillinger)
            if (criteria == null) {
                oppgaveSearchSupport.recordHits(liste = liste, hits = 0)
                return@timed OppgaveSearch(
                    response = BehandlingerListResponse(antallTreffTotalt = 0, behandlinger = emptyList()),
                    criteria = emptyMap(),
                    emptyBecauseOfInnstillinger = true,
                    sortField = queryParams.sortering.toSortField(),
                )
            }

            oppgaveSearchSupport.search(
                liste = liste,
                criteria = criteria,
                accessRights = accessRights,
                sortering = queryParams.sortering,
                rekkefoelge = queryParams.rekkefoelge,
            )
        }
    }

    /**
     * Ledige oppgaver with frist before today, as /antalloppgavermedutgaattefrister in kabal-search.
     * Like kabal-search, behandlinger without frist are counted too.
     */
    fun countLedigeOppgaverMedUtgaattFrist(queryParams: UtgaatteFristerQueryParams): Int {
        val liste = OppgaveListe.UTGAATTE_FRISTER
        return oppgaveSearchSupport.timed(liste = liste, step = "totalt") {
            val innstillinger =
                oppgaveSearchSupport.timed(liste = liste, step = "innstillinger") {
                    kabalInnstillingerClient.getInnloggetSaksbehandlersInnstillinger()
                }
            val accessRights =
                oppgaveSearchSupport.timed(liste = liste, step = "grupper") {
                    oppgaveSearchSupport.getAccessRightsForInnloggetSaksbehandler()
                }

            val today = LocalDate.now()
            val criteria =
                ledigeOppgaverCriteria(
                    queryParams =
                        LedigeOppgaverQueryParams(
                            typer = queryParams.typer,
                            ytelser = queryParams.ytelser,
                            hjemler = queryParams.hjemler,
                            fristFrom = today.minusYears(YEARS_IN_UTGAATTE_FRISTER_RANGE),
                            fristTo = today.minusDays(1),
                            varsletFristFrom = today.minusYears(YEARS_IN_UTGAATTE_FRISTER_RANGE),
                            varsletFristTo = today.plusYears(YEARS_IN_UTGAATTE_FRISTER_RANGE),
                        ),
                    innstillinger = innstillinger,
                )
            if (criteria == null) {
                oppgaveSearchSupport.recordHits(liste = liste, hits = 0)
                return@timed 0
            }
            oppgaveSearchSupport.count(liste = liste, criteria = criteria, accessRights = accessRights)
        }
    }

    fun shouldUseNewDefaultTypes(): Boolean = LocalDate.now().isAfter(lastDateForOldDefaultTypes)

    /**
     * Named, so a missing behandling can be explained criterion by criterion.
     * Null when the query has nothing in common with the saksbehandler's innstillinger.
     *
     * TODO(kabal-search-sammenligning): navnene trengs bare for å forklare avvik. Kan bli en liste, men gjør ingen skade.
     */
    private fun ledigeOppgaverCriteria(
        queryParams: LedigeOppgaverQueryParams,
        innstillinger: InnstillingerResponse,
    ): Map<String, Specification<Behandling>>? {
        val ytelseIds = queryParams.ytelser.restrictTo(innstillinger.ytelser)
        val hjemmelIds = queryParams.hjemler.restrictTo(innstillinger.hjemler)
        if (ytelseIds.isEmpty() || hjemmelIds.isEmpty()) {
            return null
        }

        val typer =
            if (queryParams.typer.isEmpty()) {
                getDefaultSearchTypes()
            } else {
                queryParams.typer.mapNotNull { id -> Type.entries.find { it.id == id } }
            }
        val today = LocalDate.now()
        val openFrom = today.minusDays(DAYS_IN_OPEN_RANGE)
        val openTo = today.plusDays(DAYS_IN_OPEN_RANGE)

        return linkedMapOf(
            "ikke avsluttet av saksbehandler" to Specification.not(beAvsluttetAvSaksbehandler()),
            "ikke tildelt" to Specification.not(beTildeltSaksbehandler()),
            "ikke feilregistrert" to Specification.not(beFeilregistrert()),
            "type" to haveTypeIn(typer),
            "ytelse" to haveYtelseIn(ytelseIds.mapNotNull { id -> Ytelse.entries.find { it.id == id } }),
            "valgt hjemmel" to haveAnyHjemmelIn(hjemmelIds.mapNotNull { id -> Hjemmel.entries.find { it.id == id } }),
            "bare hjemler fra innstillinger" to
                haveOnlyHjemlerIn(innstillinger.hjemler.mapNotNull { id -> Hjemmel.entries.find { it.id == id } }),
            "frist" to
                haveFristBetween(
                    fristFom = queryParams.fristFrom ?: openFrom,
                    fristTom = queryParams.fristTo ?: openTo,
                ),
            "varslet frist" to
                haveVarsletFristBetween(
                    varsletFristFom = queryParams.varsletFristFrom ?: openFrom,
                    varsletFristTom = queryParams.varsletFristTo ?: openTo,
                ),
        )
    }

    private fun getDefaultSearchTypes(): List<Type> =
        if (shouldUseNewDefaultTypes()) {
            listOf(
                Type.KLAGE,
                Type.BEHANDLING_ETTER_TRYGDERETTEN_OPPHEVET,
                Type.OMGJOERINGSKRAV,
            )
        } else {
            listOf(
                Type.KLAGE,
                Type.ANKE_FOER_2027,
                Type.BEHANDLING_ETTER_TRYGDERETTEN_OPPHEVET,
                Type.OMGJOERINGSKRAV,
                Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
            )
        }

    /** Empty query means everything in innstillinger, otherwise the intersection. */
    private fun List<String>.restrictTo(allowed: List<String>): List<String> =
        if (isEmpty()) {
            allowed
        } else {
            filter { it in allowed }
        }
}
