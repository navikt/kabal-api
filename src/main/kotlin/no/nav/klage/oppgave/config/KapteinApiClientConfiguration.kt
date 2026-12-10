package no.nav.klage.oppgave.config

import io.netty.channel.ChannelOption
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.http.client.reactive.ReactorClientHttpConnector
import org.springframework.web.reactive.function.client.WebClient
import reactor.netty.http.client.HttpClient
import java.time.Duration

@Configuration
@Profile("dev")
class KapteinApiClientConfiguration(
    private val webClientBuilder: WebClient.Builder,
) {
    @Value($$"${KAPTEIN_API_BASE_URL}")
    private lateinit var kapteinApiBaseUrl: String

    @Bean
    fun kapteinApiWebClient(): WebClient {
        val httpClient =
            HttpClient
                .create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 2_000)
                .responseTimeout(Duration.ofSeconds(5))
                .disableRetry(true)

        return webClientBuilder
            .clone()
            .clientConnector(ReactorClientHttpConnector(httpClient))
            .baseUrl(kapteinApiBaseUrl)
            .build()
    }
}
