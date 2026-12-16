package no.nav.klage.search.service

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.DistributionSummary
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.api.view.BehandlingerListResponse
import no.nav.klage.oppgave.clients.kabalinnstillinger.KabalInnstillingerClient
import no.nav.klage.oppgave.clients.klagelookup.KlageLookupGateway
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.search.api.view.LedigeOppgaverQueryParams
import no.nav.klage.search.api.view.Rekkefoelge
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.repositories.AccessRights
import no.nav.klage.search.repositories.OppgaveSearchRepository
import no.nav.klage.search.repositories.SortField
import no.nav.klage.search.repositories.SortOrder
import no.nav.klage.search.repositories.beAvsluttetAvSaksbehandler
import no.nav.klage.search.repositories.beFeilregistrert
import no.nav.klage.search.repositories.beTildeltSaksbehandler
import no.nav.klage.search.repositories.beVisibleFor
import no.nav.klage.search.repositories.haveAnyHjemmelIn
import no.nav.klage.search.repositories.haveFristBetween
import no.nav.klage.search.repositories.haveMissingPersonProtection
import no.nav.klage.search.repositories.haveOnlyHjemlerIn
import no.nav.klage.search.repositories.haveTypeIn
import no.nav.klage.search.repositories.haveVarsletFristBetween
import no.nav.klage.search.repositories.haveYtelseIn
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Service
import java.time.LocalDate

// TODO(kabal-search-sammenligning): criteria, emptyBecauseOfInnstillinger og sortField trengs bare til sammenligningen.
// Uten den kan searchLedigeOppgaver returnere BehandlingerListResponse direkte.
data class LedigeOppgaverSearch(
    val response: BehandlingerListResponse,
    val criteria: Map<String, Specification<Behandling>>,
    val emptyBecauseOfInnstillinger: Boolean,
    val sortField: SortField,
)

/**
 * Ledige oppgaver straight from the kabal-api database, as a replacement for the kabal-search endpoint.
 * Durations per step are published as the timer search.ledige_oppgaver with the tag steg.
 */
@Service
class LedigeOppgaverService(
    private val kabalInnstillingerClient: KabalInnstillingerClient,
    private val klageLookupGateway: KlageLookupGateway,
    private val oppgaveSearchRepository: OppgaveSearchRepository,
    private val tokenUtil: TokenUtil,
    private val meterRegistry: MeterRegistry,
    @Value($$"#{T(java.time.LocalDate).parse('${LAST_DATE_FOR_OLD_DEFAULT_TYPES}')}")
    private val lastDateForOldDefaultTypes: LocalDate,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)

        const val MAX_RESULTS = 9999
        const val MAX_LOGGED_BEHANDLING_IDS = 20
        private const val DAYS_IN_OPEN_RANGE = 36500L

        private const val TIMER_NAME = "search.ledige_oppgaver"
        private const val STEP_TAG = "steg"
    }

    private val hitsSummary: DistributionSummary =
        DistributionSummary
            .builder("$TIMER_NAME.treff")
            .description("Antall treff per søk etter ledige oppgaver")
            .publishPercentileHistogram()
            .register(meterRegistry)

    private val missingPersonProtectionCounter: Counter =
        Counter
            .builder("$TIMER_NAME.mangler_person_protection")
            .description("Ledige behandlinger som er skjult fordi en person mangler rad i person_protection")
            .register(meterRegistry)

    fun getLedigeOppgaverForInnloggetSaksbehandler(queryParams: LedigeOppgaverQueryParams): BehandlingerListResponse =
        searchLedigeOppgaver(queryParams).response

    /** The response, and the criteria behind it so a caller can explain why a behandling is not included. */
    fun searchLedigeOppgaver(queryParams: LedigeOppgaverQueryParams): LedigeOppgaverSearch =
        timed("totalt") {
            val innstillinger = timed("innstillinger") { kabalInnstillingerClient.getInnloggetSaksbehandlersInnstillinger() }
            val accessRights = timed("grupper") { getAccessRightsForInnloggetSaksbehandler() }

            val sortField = queryParams.sortering.toSortField()
            val ytelseIds = queryParams.ytelser.restrictTo(innstillinger.ytelser)
            val hjemmelIds = queryParams.hjemler.restrictTo(innstillinger.hjemler)

            if (ytelseIds.isEmpty() || hjemmelIds.isEmpty()) {
                hitsSummary.record(0.0)
                return@timed LedigeOppgaverSearch(
                    response = BehandlingerListResponse(antallTreffTotalt = 0, behandlinger = emptyList()),
                    criteria = emptyMap(),
                    emptyBecauseOfInnstillinger = true,
                    sortField = sortField,
                )
            }

            val baseCriteria =
                ledigeOppgaverCriteria(
                    queryParams = queryParams,
                    ytelser = ytelseIds.mapNotNull { id -> Ytelse.entries.find { it.id == id } },
                    hjemler = hjemmelIds.mapNotNull { id -> Hjemmel.entries.find { it.id == id } },
                    allowedHjemler = innstillinger.hjemler.mapNotNull { id -> Hjemmel.entries.find { it.id == id } },
                )
            val baseSpecification = Specification.allOf(baseCriteria.values)
            val specification = baseSpecification.and(beVisibleFor(accessRights))

            val ids =
                timed("sql") {
                    oppgaveSearchRepository.findIds(
                        specification = specification,
                        sortField = sortField,
                        sortOrder = toSortOrder(sortering = queryParams.sortering, rekkefoelge = queryParams.rekkefoelge),
                        limit = MAX_RESULTS,
                    )
                }
            val total =
                if (ids.size < MAX_RESULTS) {
                    ids.size
                } else {
                    timed("sql_count") { oppgaveSearchRepository.count(specification).toInt() }
                }

            timed("mangler_beskyttelse") { reportMissingPersonProtection(baseSpecification) }

            hitsSummary.record(total.toDouble())
            LedigeOppgaverSearch(
                response = BehandlingerListResponse(antallTreffTotalt = total, behandlinger = ids),
                criteria =
                    baseCriteria +
                        mapOf(
                            "har person_protection" to Specification.not(haveMissingPersonProtection()),
                            "tilgang" to beVisibleFor(accessRights),
                        ),
                emptyBecauseOfInnstillinger = false,
                sortField = sortField,
            )
        }

    fun shouldUseNewDefaultTypes(): Boolean = LocalDate.now().isAfter(lastDateForOldDefaultTypes)

    /**
     * Named, so a missing behandling can be explained criterion by criterion.
     *
     * TODO(kabal-search-sammenligning): navnene trengs bare for å forklare avvik. Kan bli en liste, men gjør ingen skade.
     */
    private fun ledigeOppgaverCriteria(
        queryParams: LedigeOppgaverQueryParams,
        ytelser: List<Ytelse>,
        hjemler: List<Hjemmel>,
        allowedHjemler: List<Hjemmel>,
    ): Map<String, Specification<Behandling>> {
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
            "ytelse" to haveYtelseIn(ytelser),
            "valgt hjemmel" to haveAnyHjemmelIn(hjemler),
            "bare hjemler fra innstillinger" to haveOnlyHjemlerIn(allowedHjemler),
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

    /** Throws when klage-lookup is down, so the caller gets 5xx instead of a filtered list. */
    private fun getAccessRightsForInnloggetSaksbehandler(): AccessRights {
        val groups = klageLookupGateway.getGroupsForGivenNavIdent(navIdent = tokenUtil.getIdent()).groups
        return AccessRights(
            egenAnsatt = AzureGroup.EGEN_ANSATT in groups,
            fortrolig = AzureGroup.FORTROLIG in groups,
            strengtFortrolig = AzureGroup.STRENGT_FORTROLIG in groups,
        )
    }

    /**
     * Behandlinger with a person missing from person_protection are hidden for everyone.
     * Logged as error so they can be backfilled. Only behandling IDs are logged.
     */
    private fun reportMissingPersonProtection(baseSpecification: Specification<Behandling>) {
        val missingIds =
            oppgaveSearchRepository.findIds(
                specification = baseSpecification.and(haveMissingPersonProtection()),
                sortField = SortField.FRIST,
                sortOrder = SortOrder.ASC,
                limit = MAX_LOGGED_BEHANDLING_IDS + 1,
            )
        if (missingIds.isEmpty()) {
            return
        }
        val missingCount =
            if (missingIds.size <= MAX_LOGGED_BEHANDLING_IDS) {
                missingIds.size.toLong()
            } else {
                oppgaveSearchRepository.count(baseSpecification.and(haveMissingPersonProtection()))
            }
        missingPersonProtectionCounter.increment(missingCount.toDouble())
        logger.error(
            "{} ledige behandlinger er skjult fordi en person mangler i person_protection. Første behandlingIds: {}",
            missingCount,
            missingIds.take(MAX_LOGGED_BEHANDLING_IDS),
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

    private fun Sortering?.toSortField(): SortField =
        when (this) {
            Sortering.MOTTATT -> SortField.MOTTATT
            Sortering.ALDER -> SortField.ALDER
            Sortering.PAA_VENT_FROM -> SortField.PAA_VENT_FROM
            Sortering.PAA_VENT_TO -> SortField.PAA_VENT_TO
            Sortering.AVSLUTTET_AV_SAKSBEHANDLER -> SortField.AVSLUTTET_AV_SAKSBEHANDLER
            Sortering.RETURNERT_FRA_ROL -> SortField.RETURNERT_FRA_ROL
            Sortering.VARSLET_FRIST -> SortField.VARSLET_FRIST
            Sortering.SENDT_TIL_TRYGDERETTEN -> SortField.SENDT_TIL_TRYGDERETTEN
            Sortering.FRIST, null -> SortField.FRIST
        }

    /** Alder sorts on the start date, so the oldest behandling comes first in descending order. */
    private fun toSortOrder(
        sortering: Sortering?,
        rekkefoelge: Rekkefoelge?,
    ): SortOrder {
        val descending = rekkefoelge == Rekkefoelge.SYNKENDE
        val reversed = sortering == Sortering.ALDER
        return if (descending != reversed) SortOrder.DESC else SortOrder.ASC
    }

    private fun <T> timed(
        step: String,
        block: () -> T,
    ): T =
        Timer
            .builder(TIMER_NAME)
            .tag(STEP_TAG, step)
            .publishPercentileHistogram()
            .register(meterRegistry)
            .recordCallable(block)!!
}
