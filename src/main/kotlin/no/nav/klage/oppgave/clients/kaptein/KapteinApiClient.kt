package no.nav.klage.oppgave.clients.kaptein

import no.nav.klage.oppgave.util.TokenUtil
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatusCode
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import java.time.Duration
import java.util.UUID

@Component
@Profile("dev")
class KapteinApiClient(
    private val kapteinApiWebClient: WebClient,
    private val tokenUtil: TokenUtil,
) {
    fun deleteBehandling(behandlingId: UUID): HttpStatusCode =
        kapteinApiWebClient
            .delete()
            .uri("/behandlinger/{id}", behandlingId)
            .header(
                HttpHeaders.AUTHORIZATION,
                "Bearer ${tokenUtil.getAppAccessTokenWithKapteinApiScope()}",
            ).exchangeToMono { response ->
                response.releaseBody().thenReturn(response.statusCode())
            }.block(Duration.ofSeconds(5)) ?: error("Missing Kaptein response")
}
