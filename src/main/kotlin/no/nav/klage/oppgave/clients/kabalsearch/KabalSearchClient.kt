package no.nav.klage.oppgave.clients.kabalsearch

import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.logErrorResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatusCode
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.bodyToMono
import java.time.Duration

// TODO(kabal-search-sammenligning): slett hele filen når sammenligningen ikke trengs lenger.
data class KabalSearchBehandlingerListResponse(
    val antallTreffTotalt: Int,
    val behandlinger: List<String>,
)

data class KabalSearchAntallUtgaatteFristerResponse(
    val antall: Int,
)

data class KabalSearchOppgaverOmPersonResponse(
    val aapneBehandlinger: List<String>,
    val avsluttedeBehandlinger: List<String>,
    val feilregistrerteBehandlinger: List<String>,
    val paaVentBehandlinger: List<String>,
)

data class KabalSearchSaksbehandlerView(
    val navIdent: String,
    val navn: String,
)

/** Temporary client, used to compare oppgave searches in kabal-api with kabal-search. */
@Component
class KabalSearchClient(
    private val kabalSearchWebClient: WebClient,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)

        private val TIMEOUT: Duration = Duration.ofSeconds(10)
    }

    /** A behandling list such as /oppgaver/ledige. Query parameters with an empty list are left out. */
    fun getBehandlinger(
        path: String,
        query: Map<String, List<String>>,
    ): KabalSearchBehandlingerListResponse = get(path = path, query = query)

    fun getAntallUtgaatteFrister(query: Map<String, List<String>>): KabalSearchAntallUtgaatteFristerResponse =
        get(path = "/antalloppgavermedutgaattefrister", query = query)

    /** kabal-search writes its own audit log entry for this search. */
    fun searchOppgaverOmPerson(fnr: String): KabalSearchOppgaverOmPersonResponse =
        kabalSearchWebClient
            .post()
            .uri("/search/oppgaver")
            .bodyValue(mapOf("query" to fnr))
            .header(HttpHeaders.AUTHORIZATION, "Bearer ${tokenUtil.getUserAccessTokenWithKabalSearchScope()}")
            .retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::searchOppgaverOmPerson.name,
                    classLogger = logger,
                )
            }.bodyToMono<KabalSearchOppgaverOmPersonResponse>()
            .block(TIMEOUT) ?: throw RuntimeException("Empty response from kabal-search /search/oppgaver")

    /** A dropdown such as /rol-list. The response has a single field with the list, named differently per endpoint. */
    fun getSaksbehandlere(path: String): List<KabalSearchSaksbehandlerView> =
        get<Map<String, List<KabalSearchSaksbehandlerView>>>(path = path, query = emptyMap()).values.single()

    /** Uses the caller's OBO token, so kabal-search applies the logged-in saksbehandler's own access. */
    private inline fun <reified T : Any> get(
        path: String,
        query: Map<String, List<String>>,
    ): T =
        kabalSearchWebClient
            .get()
            .uri { builder ->
                builder.path(path)
                query.forEach { (name, values) -> values.forEach { builder.queryParam(name, it) } }
                builder.build()
            }.header(HttpHeaders.AUTHORIZATION, "Bearer ${tokenUtil.getUserAccessTokenWithKabalSearchScope()}")
            .retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = path,
                    classLogger = logger,
                )
            }.bodyToMono<T>()
            .block(TIMEOUT) ?: throw RuntimeException("Empty response from kabal-search $path")
}
