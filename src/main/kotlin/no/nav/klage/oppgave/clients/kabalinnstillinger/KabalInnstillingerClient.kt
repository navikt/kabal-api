package no.nav.klage.oppgave.clients.kabalinnstillinger

import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.HjemmelKonfigurasjon
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.InnstillingerResponse
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.Medunderskrivere
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.MedunderskrivereInput
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.SakInput
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.SaksbehandlerAccess
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.Saksbehandlere
import no.nav.klage.oppgave.clients.kabalinnstillinger.model.TildelteYtelserResponse
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.logErrorResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.resilience.annotation.Retryable
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.bodyToMono

@Component
class KabalInnstillingerClient(
    private val kabalInnstillingerWebClient: WebClient,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }

    @Retryable
    fun getTildelteYtelserForEnhet(enhet: String): TildelteYtelserResponse {
        logger.debug("Getting tildelte ytelser for enhet $enhet in kabal-innstillinger")
        return kabalInnstillingerWebClient
            .get()
            .uri { it.path("/enhet/$enhet/tildelteytelser").build() }
            .header(
                HttpHeaders.AUTHORIZATION,
                "Bearer ${tokenUtil.getUserAccessTokenWithKabalInnstillingerScope()}",
            ).retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::getTildelteYtelserForEnhet.name,
                    classLogger = logger,
                )
            }.bodyToMono<TildelteYtelserResponse>()
            .block() ?: throw RuntimeException("Could not get tildelte ytelser for enhet $enhet")
    }

    /** Uses the caller's OBO token, so it can only return the logged-in saksbehandler's own settings. */
    @Retryable
    fun getInnloggetSaksbehandlersInnstillinger(): InnstillingerResponse {
        logger.debug("Getting innstillinger for innlogget saksbehandler in kabal-innstillinger")
        return kabalInnstillingerWebClient
            .get()
            .uri { it.path("/me/innstillinger").build() }
            .header(
                HttpHeaders.AUTHORIZATION,
                "Bearer ${tokenUtil.getUserAccessTokenWithKabalInnstillingerScope()}",
            ).retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::getInnloggetSaksbehandlersInnstillinger.name,
                    classLogger = logger,
                )
            }.bodyToMono<InnstillingerResponse>()
            .block() ?: throw RuntimeException("Could not get innstillinger for innlogget saksbehandler")
    }

    @Retryable
    fun getSaksbehandlersAccess(navIdent: String): SaksbehandlerAccess {
        logger.debug("Getting access info for $navIdent in kabal-innstillinger")
        return kabalInnstillingerWebClient
            .get()
            .uri { it.path("/ansatte/$navIdent/access").build() }
            .header(
                HttpHeaders.AUTHORIZATION,
                "Bearer ${tokenUtil.getUserAccessTokenWithKabalInnstillingerScope()}",
            ).retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::getSaksbehandlersAccess.name,
                    classLogger = logger,
                )
            }.bodyToMono<SaksbehandlerAccess>()
            .block() ?: throw RuntimeException("Could not get access info for $navIdent")
    }

    @Retryable
    fun getSaksbehandlersAccessAppAccess(navIdent: String): SaksbehandlerAccess {
        logger.debug("Getting access info for $navIdent in kabal-innstillinger through app access")
        return kabalInnstillingerWebClient
            .get()
            .uri { it.path("/ansatte/$navIdent/access").build() }
            .header(
                HttpHeaders.AUTHORIZATION,
                "Bearer ${tokenUtil.getAppAccessTokenWithKabalInnstillingerScope()}",
            ).retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::getSaksbehandlersAccessAppAccess.name,
                    classLogger = logger,
                )
            }.bodyToMono<SaksbehandlerAccess>()
            .block() ?: throw RuntimeException("Could not get access info for $navIdent")
    }

    @Retryable
    fun getHjemmelIdsForYtelse(
        ytelse: Ytelse,
        includeSE: Boolean,
        onlyAnketeam: Boolean,
    ): Set<String> {
        logger.debug("Getting all registered hjemler in kabal-innstillinger for ytelse $ytelse")
        return kabalInnstillingerWebClient
            .get()
            .uri { uriBuilder ->
                uriBuilder
                    .path("/hjemler")
                    .queryParam("ytelseId", ytelse.id)
                    .queryParam("includeSE", includeSE)
                    .queryParam("onlyAnketeam", onlyAnketeam)
                    .build()
            }.header(
                HttpHeaders.AUTHORIZATION,
                "Bearer ${tokenUtil.getAppAccessTokenWithKabalInnstillingerScope()}",
            ).retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::getHjemmelIdsForYtelse.name,
                    classLogger = logger,
                )
            }.bodyToMono<Set<String>>()
            .block() ?: throw RuntimeException("Could not get hjemler for ytelse")
    }

    @Retryable
    fun getHjemmelKonfigurasjonerForYtelse(
        ytelse: Ytelse,
        includeSE: Boolean,
        onlyAnketeam: Boolean,
    ): List<HjemmelKonfigurasjon> =
        kabalInnstillingerWebClient
            .get()
            .uri { uriBuilder ->
                uriBuilder
                    .path("/hjemler/konfigurasjoner")
                    .queryParam("ytelseId", ytelse.id)
                    .queryParam("includeSE", includeSE)
                    .queryParam("onlyAnketeam", onlyAnketeam)
                    .build()
            }.header(
                HttpHeaders.AUTHORIZATION,
                "Bearer ${tokenUtil.getAppAccessTokenWithKabalInnstillingerScope()}",
            ).retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::getHjemmelKonfigurasjonerForYtelse.name,
                    classLogger = logger,
                )
            }.bodyToMono<List<HjemmelKonfigurasjon>>()
            .block() ?: throw RuntimeException("Could not get hjemmelkonfigurasjoner for ytelse")

    @Retryable
    fun searchMedunderskrivere(input: MedunderskrivereInput): Medunderskrivere {
        logger.debug("Searching medunderskrivere in kabal-innstillinger")
        return kabalInnstillingerWebClient
            .post()
            .uri { it.path("/search/medunderskrivere").build() }
            .header(
                HttpHeaders.AUTHORIZATION,
                "Bearer ${tokenUtil.getUserAccessTokenWithKabalInnstillingerScope()}",
            ).contentType(MediaType.APPLICATION_JSON)
            .bodyValue(input)
            .retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::searchMedunderskrivere.name,
                    classLogger = logger,
                )
            }.bodyToMono<Medunderskrivere>()
            .block() ?: throw RuntimeException("Could not search medunderskrivere")
    }

    @Retryable
    fun searchSaksbehandlere(input: SakInput): Saksbehandlere {
        logger.debug("Searching saksbehandlere in kabal-innstillinger")
        return kabalInnstillingerWebClient
            .post()
            .uri { it.path("/search/saksbehandlere").build() }
            .header(
                HttpHeaders.AUTHORIZATION,
                "Bearer ${tokenUtil.getUserAccessTokenWithKabalInnstillingerScope()}",
            ).contentType(MediaType.APPLICATION_JSON)
            .bodyValue(input)
            .retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::searchSaksbehandlere.name,
                    classLogger = logger,
                )
            }.bodyToMono<Saksbehandlere>()
            .block() ?: throw RuntimeException("Could not search saksbehandlere")
    }

    @Retryable
    fun searchROL(input: SakInput): Saksbehandlere {
        logger.debug("Searching rol in kabal-innstillinger")
        return kabalInnstillingerWebClient
            .post()
            .uri { it.path("/search/rol").build() }
            .header(
                HttpHeaders.AUTHORIZATION,
                "Bearer ${tokenUtil.getUserAccessTokenWithKabalInnstillingerScope()}",
            ).contentType(MediaType.APPLICATION_JSON)
            .bodyValue(input)
            .retrieve()
            .onStatus(HttpStatusCode::isError) { response ->
                logErrorResponse(
                    response = response,
                    functionName = ::searchROL.name,
                    classLogger = logger,
                )
            }.bodyToMono<Saksbehandlere>()
            .block() ?: throw RuntimeException("Could not search rol")
    }
}
