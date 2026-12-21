package no.nav.klage.oppgave.config

import no.nav.klage.oppgave.clients.klanke.KlankeClient
import no.nav.klage.oppgave.util.TokenUtil
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.reactive.function.client.WebClient

@Configuration
class KlankeClientConfiguration(
    private val webClientBuilder: WebClient.Builder,
    private val tokenUtil: TokenUtil,
) {
    @Bean
    fun klankeClient(
        @Value($$"${KLANKE_URL}") klankeUrl: String,
    ): KlankeClient =
        KlankeClient(
            klankeWebClient = webClientBuilder.clone().baseUrl(klankeUrl).build(),
            tokenUtil = tokenUtil,
            sendTokens = true,
        )

    // Only in dev. Without KLANKE_MOCK_URL there is no mock client, so prod always uses the real Klanke.
    @Bean
    @ConditionalOnProperty("KLANKE_MOCK_URL")
    fun klankeMockClient(
        @Value($$"${KLANKE_MOCK_URL}") klankeMockUrl: String,
    ): KlankeClient =
        KlankeClient(
            klankeWebClient = webClientBuilder.clone().baseUrl(klankeMockUrl).build(),
            tokenUtil = tokenUtil,
            sendTokens = false,
        )
}
