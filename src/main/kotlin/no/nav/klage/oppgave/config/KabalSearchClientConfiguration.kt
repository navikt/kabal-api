package no.nav.klage.oppgave.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.reactive.function.client.WebClient

// TODO(kabal-search-sammenligning): slett hele filen når sammenligningen ikke trengs lenger.
@Configuration
class KabalSearchClientConfiguration(
    private val webClientBuilder: WebClient.Builder,
) {
    @Value($$"${KABAL_SEARCH_BASE_URL}")
    private lateinit var kabalSearchURL: String

    @Bean
    fun kabalSearchWebClient(): WebClient =
        webClientBuilder
            .baseUrl(kabalSearchURL)
            .build()
}
