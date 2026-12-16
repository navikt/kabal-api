package no.nav.klage.oppgave.clients.kabalsearch

import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.logErrorResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatusCode
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.bodyToMono
import org.springframework.web.util.UriBuilder
import java.time.Duration
import java.time.LocalDate

// TODO(kabal-search-sammenligning): slett hele filen når sammenligningen ikke trengs lenger.
data class KabalSearchLedigeOppgaverQuery(
    val typer: List<String>,
    val ytelser: List<String>,
    val hjemler: List<String>,
    val rekkefoelge: String?,
    val sortering: String?,
    val fristFrom: LocalDate?,
    val fristTo: LocalDate?,
    val varsletFristFrom: LocalDate?,
    val varsletFristTo: LocalDate?,
)

data class KabalSearchBehandlingerListResponse(
    val antallTreffTotalt: Int,
    val behandlinger: List<String>,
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

    /** Uses the caller's OBO token, so kabal-search applies the logged-in saksbehandler's own access. */
    fun getLedigeOppgaver(query: KabalSearchLedigeOppgaverQuery): KabalSearchBehandlingerListResponse =
        kabalSearchWebClient
            .get()
            .uri { it.path("/oppgaver/ledige").addQuery(query).build() }
            .header(HttpHeaders.AUTHORIZATION, "Bearer ${tokenUtil.getUserAccessTokenWithKabalSearchScope()}")
            .retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::getLedigeOppgaver.name,
                    classLogger = logger,
                )
            }.bodyToMono<KabalSearchBehandlingerListResponse>()
            .block(TIMEOUT) ?: throw RuntimeException("Empty response from kabal-search /oppgaver/ledige")

    private fun UriBuilder.addQuery(query: KabalSearchLedigeOppgaverQuery): UriBuilder {
        query.typer.forEach { queryParam("typer", it) }
        query.ytelser.forEach { queryParam("ytelser", it) }
        query.hjemler.forEach { queryParam("hjemler", it) }
        mapOf(
            "rekkefoelge" to query.rekkefoelge,
            "sortering" to query.sortering,
            "fristFrom" to query.fristFrom?.toString(),
            "fristTo" to query.fristTo?.toString(),
            "varsletFristFrom" to query.varsletFristFrom?.toString(),
            "varsletFristTo" to query.varsletFristTo?.toString(),
        ).forEach { (name, value) ->
            if (value != null) {
                queryParam(name, value)
            }
        }
        return this
    }
}
