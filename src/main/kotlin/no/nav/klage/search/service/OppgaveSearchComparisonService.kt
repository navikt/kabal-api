package no.nav.klage.search.service

import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import no.nav.klage.oppgave.api.view.SaksbehandlerView
import no.nav.klage.oppgave.clients.kabalsearch.KabalSearchBehandlingerListResponse
import no.nav.klage.oppgave.clients.kabalsearch.KabalSearchClient
import no.nav.klage.oppgave.clients.kabalsearch.KabalSearchOppgaverOmPersonResponse
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.search.api.view.LedigeOppgaverQueryParams
import no.nav.klage.search.api.view.MineOppgaverPaaVentQueryParams
import no.nav.klage.search.api.view.MineUferdigeOppgaverQueryParams
import no.nav.klage.search.api.view.Rekkefoelge
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.api.view.UtgaatteFristerQueryParams
import no.nav.klage.search.repositories.OppgaveSearchRepository
import no.nav.klage.search.repositories.SortField
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

// TODO(kabal-search-sammenligning): slett hele filen når sammenligningen ikke trengs lenger.
data class OppgaveSearchComparison(
    val result: String,
    /** Why kabal-api left out each behandling, for the first [OppgaveSearchComparisonService.MAX_EXPLAINED_BEHANDLINGER]. */
    val onlyInKabalSearch: Map<UUID, String> = emptyMap(),
    val onlyInKabalApi: List<UUID> = emptyList(),
)

/**
 * Temporary: compares oppgave lists from kabal-api with kabal-search for the same saksbehandler and query,
 * and logs why behandlinger differ. Only behandlingIds are logged. Failures here never fail the request.
 * Results are counted as [OppgaveListe.metric].sammenligning, tagged resultat.
 * Turn off with SEARCH_COMPARE_WITH_KABAL_SEARCH=false.
 */
@Service
class OppgaveSearchComparisonService(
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
    }

    fun compareLedigeOppgaver(
        queryParams: LedigeOppgaverQueryParams,
        search: OppgaveSearch,
    ) = record(OppgaveListe.LEDIGE) {
        compareLedigeOppgaverOrThrow(queryParams = queryParams, search = search).result
    }

    fun compareUferdigeOppgaver(
        queryParams: MineUferdigeOppgaverQueryParams,
        search: OppgaveSearch,
    ) = record(OppgaveListe.UFERDIGE) {
        compareUferdigeOppgaverOrThrow(queryParams = queryParams, search = search).result
    }

    fun compareOppgaverPaaVent(
        queryParams: MineOppgaverPaaVentQueryParams,
        search: OppgaveSearch,
    ) = record(OppgaveListe.PAA_VENT) {
        compareOppgaverPaaVentOrThrow(queryParams = queryParams, search = search).result
    }

    fun compareUtgaatteFrister(
        queryParams: UtgaatteFristerQueryParams,
        antall: Int,
    ) = record(OppgaveListe.UTGAATTE_FRISTER) {
        compareUtgaatteFristerOrThrow(queryParams = queryParams, antall = antall).result
    }

    /**
     * The lists moved after the first four. [query] is the request's own query parameters, sent unchanged
     * to the same [path] in kabal-search.
     */
    @Suppress("LongParameterList")
    fun compareBehandlinger(
        liste: OppgaveListe,
        path: String,
        query: Map<String, List<String>>,
        search: OppgaveSearch,
        sortering: Sortering?,
        rekkefoelge: Rekkefoelge?,
    ) = record(liste) {
        compareBehandlingerOrThrow(
            liste = liste,
            path = path,
            query = query,
            search = search,
            sortering = sortering,
            rekkefoelge = rekkefoelge,
        ).result
    }

    /**
     * Returns true when kabal-search answered. kabal-search then wrote its own audit log entry for the search,
     * so kabal-api must not write one too.
     */
    fun compareOppgaverOmPerson(
        fnr: String,
        result: OppgaverForPersonService.Result,
    ): Boolean {
        if (!enabled) {
            return false
        }
        val liste = OppgaveListe.OPPGAVER_OM_PERSON
        val kabalSearchResponse =
            try {
                timed(liste = liste, step = "kabal_search") { kabalSearchClient.searchOppgaverOmPerson(fnr) }
            } catch (e: Exception) {
                logger.warn("Kunne ikke hente {} fra kabal-search", liste.label.lowercase(), e)
                meterRegistry.counter("${liste.metric}.sammenligning", "resultat", "feil").increment()
                return false
            }
        record(liste) { compareOppgaverOmPersonOrThrow(kabalSearchResponse = kabalSearchResponse, result = result).result }
        return true
    }

    fun compareSaksbehandlerListe(
        liste: OppgaveListe,
        path: String,
        kabalApiListe: List<SaksbehandlerView>,
    ) = record(liste) {
        compareSaksbehandlerListeOrThrow(liste = liste, path = path, kabalApiListe = kabalApiListe).result
    }

    @Suppress("LongParameterList")
    internal fun compareBehandlingerOrThrow(
        liste: OppgaveListe,
        path: String,
        query: Map<String, List<String>>,
        search: OppgaveSearch,
        sortering: Sortering?,
        rekkefoelge: Rekkefoelge?,
    ): OppgaveSearchComparison =
        compare(liste = liste, search = search, sortering = sortering, rekkefoelge = rekkefoelge) {
            kabalSearchClient.getBehandlinger(path = path, query = query)
        }

    /**
     * Same behandlinger, then the same group for each. kabal-search has no tie-breaker on mottatt,
     * so the order within a group is not compared.
     */
    internal fun compareOppgaverOmPersonOrThrow(
        kabalSearchResponse: KabalSearchOppgaverOmPersonResponse,
        result: OppgaverForPersonService.Result,
    ): OppgaveSearchComparison {
        val liste = OppgaveListe.OPPGAVER_OM_PERSON
        val kabalSearchGroups =
            mapOf(
                "aapne" to kabalSearchResponse.aapneBehandlinger,
                "avsluttede" to kabalSearchResponse.avsluttedeBehandlinger,
                "feilregistrerte" to kabalSearchResponse.feilregistrerteBehandlinger,
                "paaVent" to kabalSearchResponse.paaVentBehandlinger,
            ).mapValues { (_, ids) -> ids.map(UUID::fromString).toSet() }
        val kabalApiGroups =
            mapOf(
                "aapne" to result.response.aapneBehandlinger,
                "avsluttede" to result.response.avsluttedeBehandlinger,
                "feilregistrerte" to result.response.feilregistrerteBehandlinger,
                "paaVent" to result.response.paaVentBehandlinger,
            ).mapValues { (_, ids) -> ids.toSet() }

        val kabalSearchIds = kabalSearchGroups.values.flatten().toSet()
        val kabalApiIds = kabalApiGroups.values.flatten().toSet()
        val onlyInKabalSearch = (kabalSearchIds - kabalApiIds).toList()
        val onlyInKabalApi = (kabalApiIds - kabalSearchIds).toList()

        if (onlyInKabalSearch.isEmpty() && onlyInKabalApi.isEmpty()) {
            val differentGroups = kabalApiGroups.keys.filter { kabalApiGroups[it] != kabalSearchGroups[it] }
            if (differentGroups.isEmpty()) {
                logger.debug("{} er like i kabal-api og kabal-search ({} treff)", liste.label, kabalApiIds.size)
                return OppgaveSearchComparison(result = "lik")
            }
            logger.warn("{} har samme treff, men ulik gruppering i: {}", liste.label, differentGroups.joinToString())
            return OppgaveSearchComparison(result = "ulik_gruppe")
        }

        logger.warn(
            "{} avviker fra kabal-search. Treff: kabal-api {}, kabal-search {}. Bare i kabal-search: {}. Bare i kabal-api: {}.",
            liste.label,
            kabalApiIds.size,
            kabalSearchIds.size,
            onlyInKabalSearch.size,
            onlyInKabalApi.size,
        )
        return timed(liste = liste, step = "sammenligning") {
            OppgaveSearchComparison(
                result = "ulik",
                onlyInKabalSearch =
                    explainOnlyInKabalSearch(
                        liste = liste,
                        ids = onlyInKabalSearch.take(MAX_EXPLAINED_BEHANDLINGER),
                        search = result.search,
                    ),
                onlyInKabalApi = explainOnlyInKabalApi(liste = liste, ids = onlyInKabalApi.take(MAX_EXPLAINED_BEHANDLINGER)),
            )
        }
    }

    /**
     * Compares navIdents only. kabal-search reads just the first ten behandlinger, so kabal-api listing more
     * is expected, and counted as kabal_api_har_flere.
     */
    internal fun compareSaksbehandlerListeOrThrow(
        liste: OppgaveListe,
        path: String,
        kabalApiListe: List<SaksbehandlerView>,
    ): OppgaveSearchComparison {
        val kabalSearchIdents =
            timed(liste = liste, step = "kabal_search") { kabalSearchClient.getSaksbehandlere(path) }.map { it.navIdent }.toSet()
        val kabalApiIdents = kabalApiListe.map { it.navIdent }.toSet()
        val onlyInKabalSearch = kabalSearchIdents - kabalApiIdents
        val onlyInKabalApi = kabalApiIdents - kabalSearchIdents

        return when {
            onlyInKabalSearch.isEmpty() && onlyInKabalApi.isEmpty() -> {
                logger.debug("{} er like i kabal-api og kabal-search ({})", liste.label, kabalApiIdents.size)
                OppgaveSearchComparison(result = "lik")
            }

            onlyInKabalSearch.isEmpty() -> {
                logger.info("{}: kabal-api har {} flere enn kabal-search", liste.label, onlyInKabalApi.size)
                OppgaveSearchComparison(result = "kabal_api_har_flere")
            }

            else -> {
                logger.warn(
                    "{} avviker fra kabal-search. Bare i kabal-search: {}. Bare i kabal-api: {}.",
                    liste.label,
                    onlyInKabalSearch.size,
                    onlyInKabalApi.size,
                )
                OppgaveSearchComparison(result = "ulik")
            }
        }
    }

    internal fun compareLedigeOppgaverOrThrow(
        queryParams: LedigeOppgaverQueryParams,
        search: OppgaveSearch,
    ): OppgaveSearchComparison =
        compare(
            liste = OppgaveListe.LEDIGE,
            search = search,
            sortering = queryParams.sortering,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            kabalSearchClient.getBehandlinger(
                path = "/oppgaver/ledige",
                query =
                    commonQuery(
                        typer = queryParams.typer,
                        ytelser = queryParams.ytelser,
                        hjemler = queryParams.hjemler,
                        rekkefoelge = queryParams.rekkefoelge,
                        sortering = queryParams.sortering,
                        fristFrom = queryParams.fristFrom,
                        fristTo = queryParams.fristTo,
                        varsletFristFrom = queryParams.varsletFristFrom,
                        varsletFristTo = queryParams.varsletFristTo,
                    ),
            )
        }

    internal fun compareUferdigeOppgaverOrThrow(
        queryParams: MineUferdigeOppgaverQueryParams,
        search: OppgaveSearch,
    ): OppgaveSearchComparison =
        compare(
            liste = OppgaveListe.UFERDIGE,
            search = search,
            sortering = queryParams.sortering,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            kabalSearchClient.getBehandlinger(
                path = "/oppgaver/uferdige",
                query =
                    commonQuery(
                        typer = queryParams.typer,
                        ytelser = queryParams.ytelser,
                        hjemler = queryParams.hjemler,
                        rekkefoelge = queryParams.rekkefoelge,
                        sortering = queryParams.sortering,
                        fristFrom = queryParams.fristFrom,
                        fristTo = queryParams.fristTo,
                        varsletFristFrom = queryParams.varsletFristFrom,
                        varsletFristTo = queryParams.varsletFristTo,
                    ) + ("helperStatusList" to queryParams.helperStatusList.map { it.name }),
            )
        }

    internal fun compareOppgaverPaaVentOrThrow(
        queryParams: MineOppgaverPaaVentQueryParams,
        search: OppgaveSearch,
    ): OppgaveSearchComparison =
        compare(
            liste = OppgaveListe.PAA_VENT,
            search = search,
            sortering = queryParams.sortering,
            rekkefoelge = queryParams.rekkefoelge,
        ) {
            kabalSearchClient.getBehandlinger(
                path = "/oppgaver/paavent",
                query =
                    commonQuery(
                        typer = queryParams.typer,
                        ytelser = queryParams.ytelser,
                        hjemler = queryParams.hjemler,
                        rekkefoelge = queryParams.rekkefoelge,
                        sortering = queryParams.sortering,
                        fristFrom = queryParams.fristFrom,
                        fristTo = queryParams.fristTo,
                        varsletFristFrom = queryParams.varsletFristFrom,
                        varsletFristTo = queryParams.varsletFristTo,
                    ) + ("sattPaaVentReasonIds" to queryParams.sattPaaVentReasonIds),
            )
        }

    /** kabal-search returns only the number, so that is all there is to compare. */
    internal fun compareUtgaatteFristerOrThrow(
        queryParams: UtgaatteFristerQueryParams,
        antall: Int,
    ): OppgaveSearchComparison {
        val liste = OppgaveListe.UTGAATTE_FRISTER
        val kabalSearchAntall =
            timed(liste = liste, step = "kabal_search") {
                kabalSearchClient
                    .getAntallUtgaatteFrister(
                        query =
                            mapOf(
                                "typer" to queryParams.typer,
                                "ytelser" to queryParams.ytelser,
                                "hjemler" to queryParams.hjemler,
                            ),
                    ).antall
            }
        if (kabalSearchAntall == antall) {
            logger.debug("{} er like i kabal-api og kabal-search ({})", liste.label, antall)
            return OppgaveSearchComparison(result = "lik")
        }
        logger.warn("{} avviker fra kabal-search: kabal-api {}, kabal-search {}", liste.label, antall, kabalSearchAntall)
        return OppgaveSearchComparison(result = "ulik")
    }

    private fun record(
        liste: OppgaveListe,
        comparison: () -> String,
    ) {
        if (!enabled) {
            return
        }
        val result =
            try {
                comparison()
            } catch (e: Exception) {
                logger.warn("Kunne ikke sammenligne {} med kabal-search", liste.label.lowercase(), e)
                "feil"
            }
        meterRegistry.counter("${liste.metric}.sammenligning", "resultat", result).increment()
    }

    private fun compare(
        liste: OppgaveListe,
        search: OppgaveSearch,
        sortering: Sortering?,
        rekkefoelge: Rekkefoelge?,
        fetch: () -> KabalSearchBehandlingerListResponse,
    ): OppgaveSearchComparison {
        val kabalSearchResponse = timed(liste = liste, step = "kabal_search", block = fetch)
        val kabalSearchIds = kabalSearchResponse.behandlinger.map(UUID::fromString)
        val kabalApiIds = search.response.behandlinger

        val onlyInKabalSearch = kabalSearchIds - kabalApiIds.toSet()
        val onlyInKabalApi = kabalApiIds - kabalSearchIds.toSet()

        if (onlyInKabalSearch.isEmpty() && onlyInKabalApi.isEmpty()) {
            if (kabalSearchIds == kabalApiIds) {
                logger.debug("{} er like i kabal-api og kabal-search ({} treff)", liste.label, kabalApiIds.size)
                return OppgaveSearchComparison(result = "lik")
            }
            return compareOrder(
                liste = liste,
                search = search,
                sortering = sortering,
                rekkefoelge = rekkefoelge,
                kabalApiIds = kabalApiIds,
                kabalSearchIds = kabalSearchIds,
            )
        }

        logger.warn(
            "{} avviker fra kabal-search. Treff totalt: kabal-api {}, kabal-search {}. Bare i kabal-search: {}. Bare i kabal-api: {}.",
            liste.label,
            search.response.antallTreffTotalt,
            kabalSearchResponse.antallTreffTotalt,
            onlyInKabalSearch.size,
            onlyInKabalApi.size,
        )
        return timed(liste = liste, step = "sammenligning") {
            OppgaveSearchComparison(
                result = "ulik",
                onlyInKabalSearch =
                    explainOnlyInKabalSearch(
                        liste = liste,
                        ids = onlyInKabalSearch.take(MAX_EXPLAINED_BEHANDLINGER),
                        search = search,
                    ),
                onlyInKabalApi = explainOnlyInKabalApi(liste = liste, ids = onlyInKabalApi.take(MAX_EXPLAINED_BEHANDLINGER)),
            )
        }
    }

    /**
     * Same hits in another order. kabal-search has no tie-breaker, so behandlinger with the same sort value
     * can come in any order there. That only counts as a real difference when the sort values differ at a position.
     * kabal-search stores the start date for ALDER without time, so ALDER values are compared by date.
     */
    @Suppress("LongParameterList")
    private fun compareOrder(
        liste: OppgaveListe,
        search: OppgaveSearch,
        sortering: Sortering?,
        rekkefoelge: Rekkefoelge?,
        kabalApiIds: List<UUID>,
        kabalSearchIds: List<UUID>,
    ): OppgaveSearchComparison {
        val sortValues =
            timed(liste = liste, step = "sammenligning") {
                oppgaveSearchRepository
                    .findSortValues(ids = kabalApiIds, sortField = search.sortField)
                    .mapValues { (_, value) -> if (search.sortField == SortField.ALDER) value.toDate() else value }
            }
        val firstDifference = kabalApiIds.indices.firstOrNull { sortValues[kabalApiIds[it]] != sortValues[kabalSearchIds[it]] }

        if (firstDifference == null) {
            logger.debug(
                "{} har samme treff og samme sortering, men ulik rekkefølge blant like verdier av {} ({} treff)",
                liste.label,
                search.sortField,
                kabalApiIds.size,
            )
            return OppgaveSearchComparison(result = "lik_ved_like_verdier")
        }

        val kabalApiId = kabalApiIds[firstDifference]
        val kabalSearchId = kabalSearchIds[firstDifference]
        logger.warn(
            "{} har samme treff, men ulik rekkefølge. Sortering {} {}. Første avvik på plass {}: kabal-api {} ({}), kabal-search {} ({})",
            liste.label,
            sortering,
            rekkefoelge,
            firstDifference,
            kabalApiId,
            sortValues[kabalApiId],
            kabalSearchId,
            sortValues[kabalSearchId],
        )
        return OppgaveSearchComparison(result = "ulik_rekkefoelge")
    }

    /** Names every kabal-api criterion the behandling fails. One query per criterion for the whole sample. */
    private fun explainOnlyInKabalSearch(
        liste: OppgaveListe,
        ids: List<UUID>,
        search: OppgaveSearch,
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
            logger.warn("{}, bare i kabal-search: behandlingId {}, endret {}, {}", liste.label, id, modified[id], reason)
            reason
        }
    }

    /** kabal-search does not say why it left these out. The modified time shows whether the index can be behind. */
    private fun explainOnlyInKabalApi(
        liste: OppgaveListe,
        ids: List<UUID>,
    ): List<UUID> {
        if (ids.isEmpty()) {
            return ids
        }
        val modified = oppgaveSearchRepository.findModified(ids)
        ids.forEach { id ->
            logger.warn("{}, bare i kabal-api: behandlingId {}, endret {}", liste.label, id, modified[id])
        }
        return ids
    }

    @Suppress("LongParameterList")
    private fun commonQuery(
        typer: List<String>,
        ytelser: List<String>,
        hjemler: List<String>,
        rekkefoelge: Rekkefoelge?,
        sortering: Sortering?,
        fristFrom: LocalDate?,
        fristTo: LocalDate?,
        varsletFristFrom: LocalDate?,
        varsletFristTo: LocalDate?,
    ): Map<String, List<String>> =
        mapOf(
            "typer" to typer,
            "ytelser" to ytelser,
            "hjemler" to hjemler,
            "rekkefoelge" to listOfNotNull(rekkefoelge?.name),
            "sortering" to listOfNotNull(sortering?.name),
            "fristFrom" to listOfNotNull(fristFrom?.toString()),
            "fristTo" to listOfNotNull(fristTo?.toString()),
            "varsletFristFrom" to listOfNotNull(varsletFristFrom?.toString()),
            "varsletFristTo" to listOfNotNull(varsletFristTo?.toString()),
        )

    private fun <T> timed(
        liste: OppgaveListe,
        step: String,
        block: () -> T,
    ): T =
        Timer
            .builder(liste.metric)
            .tag("steg", step)
            .publishPercentileHistogram()
            .register(meterRegistry)
            .recordCallable(block)!!
}

private fun Any?.toDate(): Any? = if (this is LocalDateTime) toLocalDate() else this
