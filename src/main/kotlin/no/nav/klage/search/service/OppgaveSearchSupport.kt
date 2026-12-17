package no.nav.klage.search.service

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.DistributionSummary
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.oppgave.api.view.BehandlingerListResponse
import no.nav.klage.oppgave.clients.klagelookup.KlageLookupGateway
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.search.api.view.Rekkefoelge
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.repositories.AccessRights
import no.nav.klage.search.repositories.OppgaveSearchRepository
import no.nav.klage.search.repositories.SortField
import no.nav.klage.search.repositories.SortOrder
import no.nav.klage.search.repositories.beVisibleFor
import no.nav.klage.search.repositories.haveMissingPersonProtection
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Component

/**
 * An oppgave list moved from kabal-search. Durations per step are published as the timer [metric] with the tag steg,
 * hits as [metric].treff, and hidden behandlinger as [metric].mangler_person_protection.
 */
enum class OppgaveListe(
    val metric: String,
    val label: String,
) {
    LEDIGE(metric = "search.ledige_oppgaver", label = "Ledige oppgaver"),
    UFERDIGE(metric = "search.uferdige_oppgaver", label = "Uferdige oppgaver"),
    PAA_VENT(metric = "search.oppgaver_paa_vent", label = "Oppgaver på vent"),
    UTGAATTE_FRISTER(metric = "search.utgaatte_frister", label = "Ledige oppgaver med utgått frist"),
}

data class OppgaveSearch(
    val response: BehandlingerListResponse,
    // TODO(kabal-search-sammenligning): criteria, emptyBecauseOfInnstillinger og sortField trengs bare til sammenligningen.
    // Uten den kan søkene returnere BehandlingerListResponse direkte.
    val criteria: Map<String, Specification<Behandling>>,
    val emptyBecauseOfInnstillinger: Boolean,
    val sortField: SortField,
)

/** What the oppgave searches share: access rights, the query with access applied, and metrics. */
@Component
class OppgaveSearchSupport(
    private val klageLookupGateway: KlageLookupGateway,
    private val tokenUtil: TokenUtil,
    private val oppgaveSearchRepository: OppgaveSearchRepository,
    private val meterRegistry: MeterRegistry,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)

        const val MAX_RESULTS = 9999
        const val MAX_LOGGED_BEHANDLING_IDS = 20
        private const val STEP_TAG = "steg"
    }

    /** Throws when klage-lookup is down, so the caller gets 5xx instead of a filtered list. */
    fun getAccessRightsForInnloggetSaksbehandler(): AccessRights {
        val groups = klageLookupGateway.getGroupsForGivenNavIdent(navIdent = tokenUtil.getIdent()).groups
        return AccessRights(
            egenAnsatt = AzureGroup.EGEN_ANSATT in groups,
            fortrolig = AzureGroup.FORTROLIG in groups,
            strengtFortrolig = AzureGroup.STRENGT_FORTROLIG in groups,
        )
    }

    /** Runs [criteria] with access applied, and reports behandlinger hidden because of missing person_protection. */
    fun search(
        liste: OppgaveListe,
        criteria: Map<String, Specification<Behandling>>,
        accessRights: AccessRights,
        sortering: Sortering?,
        rekkefoelge: Rekkefoelge?,
    ): OppgaveSearch {
        val baseSpecification = Specification.allOf(criteria.values)
        val specification = baseSpecification.and(beVisibleFor(accessRights))
        val sortField = sortering.toSortField()

        val ids =
            timed(liste = liste, step = "sql") {
                oppgaveSearchRepository.findIds(
                    specification = specification,
                    sortField = sortField,
                    sortOrder = toSortOrder(sortering = sortering, rekkefoelge = rekkefoelge),
                    limit = MAX_RESULTS,
                )
            }
        val total =
            if (ids.size < MAX_RESULTS) {
                ids.size
            } else {
                timed(liste = liste, step = "sql_count") { oppgaveSearchRepository.count(specification).toInt() }
            }

        timed(liste = liste, step = "mangler_beskyttelse") {
            reportMissingPersonProtection(liste = liste, baseSpecification = baseSpecification)
        }

        recordHits(liste = liste, hits = total)
        return OppgaveSearch(
            response = BehandlingerListResponse(antallTreffTotalt = total, behandlinger = ids),
            criteria = criteria + accessCriteria(accessRights),
            emptyBecauseOfInnstillinger = false,
            sortField = sortField,
        )
    }

    fun count(
        liste: OppgaveListe,
        criteria: Map<String, Specification<Behandling>>,
        accessRights: AccessRights,
    ): Int {
        val total =
            timed(liste = liste, step = "sql_count") {
                oppgaveSearchRepository.count(Specification.allOf(criteria.values).and(beVisibleFor(accessRights))).toInt()
            }
        recordHits(liste = liste, hits = total)
        return total
    }

    /** Named like the criteria, so the comparison with kabal-search can say which one a behandling fails. */
    fun accessCriteria(accessRights: AccessRights): Map<String, Specification<Behandling>> =
        mapOf(
            "har person_protection" to Specification.not(haveMissingPersonProtection()),
            "tilgang" to beVisibleFor(accessRights),
        )

    fun recordHits(
        liste: OppgaveListe,
        hits: Int,
    ) {
        DistributionSummary
            .builder("${liste.metric}.treff")
            .description("Antall treff per søk: ${liste.label}")
            .publishPercentileHistogram()
            .register(meterRegistry)
            .record(hits.toDouble())
    }

    fun <T> timed(
        liste: OppgaveListe,
        step: String,
        block: () -> T,
    ): T =
        Timer
            .builder(liste.metric)
            .tag(STEP_TAG, step)
            .publishPercentileHistogram()
            .register(meterRegistry)
            .recordCallable(block)!!

    /**
     * Behandlinger with a person missing from person_protection are hidden for everyone.
     * Logged as error so they can be backfilled. Only behandling IDs are logged.
     */
    private fun reportMissingPersonProtection(
        liste: OppgaveListe,
        baseSpecification: Specification<Behandling>,
    ) {
        val missingSpecification = baseSpecification.and(haveMissingPersonProtection())
        val missingIds =
            oppgaveSearchRepository.findIds(
                specification = missingSpecification,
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
                oppgaveSearchRepository.count(missingSpecification)
            }
        Counter
            .builder("${liste.metric}.mangler_person_protection")
            .description("Behandlinger som er skjult fordi en person mangler rad i person_protection: ${liste.label}")
            .register(meterRegistry)
            .increment(missingCount.toDouble())
        logger.error(
            "{}: {} behandlinger er skjult fordi en person mangler i person_protection. Første behandlingIds: {}",
            liste.label,
            missingCount,
            missingIds.take(MAX_LOGGED_BEHANDLING_IDS),
        )
    }
}

fun Sortering?.toSortField(): SortField =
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
