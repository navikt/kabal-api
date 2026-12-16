package no.nav.klage.search.service

import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import no.nav.klage.oppgave.clients.kabalsearch.KabalSearchClient
import no.nav.klage.oppgave.clients.kabalsearch.KabalSearchLedigeOppgaverQuery
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.search.api.view.LedigeOppgaverQueryParams
import no.nav.klage.search.repositories.OppgaveSearchRepository
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.util.UUID

// TODO(kabal-search-sammenligning): slett hele filen når sammenligningen ikke trengs lenger.
data class LedigeOppgaverComparison(
    val result: String,
    /** Why kabal-api left out each behandling, for the first [LedigeOppgaverComparisonService.MAX_EXPLAINED_BEHANDLINGER]. */
    val onlyInKabalSearch: Map<UUID, String> = emptyMap(),
    val onlyInKabalApi: List<UUID> = emptyList(),
)

/**
 * Temporary: compares ledige oppgaver from kabal-api with kabal-search for the same saksbehandler and query,
 * and logs why behandlinger differ. Only behandlingIds are logged. Failures here never fail the request.
 * Turn off with SEARCH_COMPARE_WITH_KABAL_SEARCH=false.
 */
@Service
class LedigeOppgaverComparisonService(
    private val kabalSearchClient: KabalSearchClient,
    private val oppgaveSearchRepository: OppgaveSearchRepository,
    private val meterRegistry: MeterRegistry,
    @Value($$"${SEARCH_COMPARE_WITH_KABAL_SEARCH:true}")
    private val enabled: Boolean,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)

        const val MAX_EXPLAINED_BEHANDLINGER = 20
        private const val TIMER_NAME = "search.ledige_oppgaver"
        private const val COMPARISON_COUNTER_NAME = "search.ledige_oppgaver.sammenligning"
    }

    fun compareWithKabalSearch(
        queryParams: LedigeOppgaverQueryParams,
        search: LedigeOppgaverSearch,
    ) {
        if (!enabled) {
            return
        }
        val result =
            try {
                compare(queryParams = queryParams, search = search).result
            } catch (e: Exception) {
                logger.warn("Kunne ikke sammenligne ledige oppgaver med kabal-search", e)
                "feil"
            }
        meterRegistry.counter(COMPARISON_COUNTER_NAME, "resultat", result).increment()
    }

    internal fun compare(
        queryParams: LedigeOppgaverQueryParams,
        search: LedigeOppgaverSearch,
    ): LedigeOppgaverComparison {
        val kabalSearchResponse = timed("kabal_search") { kabalSearchClient.getLedigeOppgaver(queryParams.toKabalSearchQuery()) }
        val kabalSearchIds = kabalSearchResponse.behandlinger.map(UUID::fromString)
        val kabalApiIds = search.response.behandlinger

        val onlyInKabalSearch = kabalSearchIds - kabalApiIds.toSet()
        val onlyInKabalApi = kabalApiIds - kabalSearchIds.toSet()

        if (onlyInKabalSearch.isEmpty() && onlyInKabalApi.isEmpty()) {
            if (kabalSearchIds == kabalApiIds) {
                logger.debug("Ledige oppgaver er like i kabal-api og kabal-search ({} treff)", kabalApiIds.size)
                return LedigeOppgaverComparison(result = "lik")
            }
            return compareOrder(queryParams = queryParams, search = search, kabalApiIds = kabalApiIds, kabalSearchIds = kabalSearchIds)
        }

        logger.warn(
            "Ledige oppgaver avviker fra kabal-search. Treff totalt: kabal-api {}, kabal-search {}. Bare i kabal-search: {}. Bare i kabal-api: {}.",
            search.response.antallTreffTotalt,
            kabalSearchResponse.antallTreffTotalt,
            onlyInKabalSearch.size,
            onlyInKabalApi.size,
        )
        return timed("sammenligning") {
            LedigeOppgaverComparison(
                result = "ulik",
                onlyInKabalSearch = explainOnlyInKabalSearch(ids = onlyInKabalSearch.take(MAX_EXPLAINED_BEHANDLINGER), search = search),
                onlyInKabalApi = explainOnlyInKabalApi(ids = onlyInKabalApi.take(MAX_EXPLAINED_BEHANDLINGER)),
            )
        }
    }

    /**
     * Same hits in another order. kabal-search has no tie-breaker, so behandlinger with the same sort value
     * can come in any order there. That only counts as a real difference when the sort values differ at a position.
     */
    private fun compareOrder(
        queryParams: LedigeOppgaverQueryParams,
        search: LedigeOppgaverSearch,
        kabalApiIds: List<UUID>,
        kabalSearchIds: List<UUID>,
    ): LedigeOppgaverComparison {
        val sortValues = timed("sammenligning") { oppgaveSearchRepository.findSortValues(ids = kabalApiIds, sortField = search.sortField) }
        val firstDifference = kabalApiIds.indices.firstOrNull { sortValues[kabalApiIds[it]] != sortValues[kabalSearchIds[it]] }

        if (firstDifference == null) {
            logger.debug(
                "Ledige oppgaver har samme treff og samme sortering, men ulik rekkefølge blant like verdier av {} ({} treff)",
                search.sortField,
                kabalApiIds.size,
            )
            return LedigeOppgaverComparison(result = "lik_ved_like_verdier")
        }

        val kabalApiId = kabalApiIds[firstDifference]
        val kabalSearchId = kabalSearchIds[firstDifference]
        logger.warn(
            "Ledige oppgaver har samme treff, men ulik rekkefølge. Sortering {} {}. Første avvik på plass {}: kabal-api {} ({}), kabal-search {} ({})",
            queryParams.sortering,
            queryParams.rekkefoelge,
            firstDifference,
            kabalApiId,
            sortValues[kabalApiId],
            kabalSearchId,
            sortValues[kabalSearchId],
        )
        return LedigeOppgaverComparison(result = "ulik_rekkefoelge")
    }

    /** Names every kabal-api criterion the behandling fails. One query per criterion for the whole sample. */
    private fun explainOnlyInKabalSearch(
        ids: List<UUID>,
        search: LedigeOppgaverSearch,
    ): Map<UUID, String> {
        if (ids.isEmpty()) {
            return emptyMap()
        }
        val modified = oppgaveSearchRepository.findModified(ids)
        val matchesPerCriterion =
            search.criteria.mapValues { (_, specification) ->
                oppgaveSearchRepository.findMatchingIds(specification = specification, ids = ids)
            }

        return ids.associateWith { id ->
            val reason =
                when {
                    id !in modified -> {
                        "finnes ikke i kabal-api"
                    }

                    search.emptyBecauseOfInnstillinger -> {
                        "tomt snitt mot innstillinger i kabal-api"
                    }

                    else -> {
                        val failed = matchesPerCriterion.filterValues { id !in it }.keys
                        if (failed.isEmpty()) {
                            "oppfyller alle kriterier i kabal-api (endret etter søket, eller utenfor grensen på treff)"
                        } else {
                            "oppfyller ikke: ${failed.joinToString()}"
                        }
                    }
                }
            logger.warn("Bare i kabal-search: behandlingId {}, endret {}, {}", id, modified[id], reason)
            reason
        }
    }

    /** kabal-search does not say why it left these out. The modified time shows whether the index can be behind. */
    private fun explainOnlyInKabalApi(ids: List<UUID>): List<UUID> {
        if (ids.isEmpty()) {
            return ids
        }
        val modified = oppgaveSearchRepository.findModified(ids)
        ids.forEach { id ->
            logger.warn("Bare i kabal-api: behandlingId {}, endret {}", id, modified[id])
        }
        return ids
    }

    private fun LedigeOppgaverQueryParams.toKabalSearchQuery() =
        KabalSearchLedigeOppgaverQuery(
            typer = typer,
            ytelser = ytelser,
            hjemler = hjemler,
            rekkefoelge = rekkefoelge?.name,
            sortering = sortering?.name,
            fristFrom = fristFrom,
            fristTo = fristTo,
            varsletFristFrom = varsletFristFrom,
            varsletFristTo = varsletFristTo,
        )

    private fun <T> timed(
        step: String,
        block: () -> T,
    ): T =
        Timer
            .builder(TIMER_NAME)
            .tag("steg", step)
            .publishPercentileHistogram()
            .register(meterRegistry)
            .recordCallable(block)!!
}
