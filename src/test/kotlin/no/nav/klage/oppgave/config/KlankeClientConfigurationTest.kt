package no.nav.klage.oppgave.config

import io.mockk.mockk
import no.nav.klage.oppgave.clients.klageunleashproxy.KlageUnleashProxyClient
import no.nav.klage.oppgave.service.KlankeService
import no.nav.klage.oppgave.util.TokenUtil
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.web.reactive.function.client.WebClient

class KlankeClientConfigurationTest {
    private val contextRunner =
        ApplicationContextRunner()
            .withBean(WebClient.Builder::class.java, { WebClient.builder() })
            .withBean(TokenUtil::class.java, { mockk<TokenUtil>() })
            .withBean(KlageUnleashProxyClient::class.java, { mockk<KlageUnleashProxyClient>() })
            .withUserConfiguration(KlankeClientConfiguration::class.java, KlankeService::class.java)
            .withPropertyValues("KLANKE_URL=http://klanke")

    @Test
    fun `without KLANKE_MOCK_URL, as in prod, there is no mock client`() {
        contextRunner.run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).hasBean("klankeClient")
            assertThat(context).doesNotHaveBean("klankeMockClient")
            assertThat(context).hasSingleBean(KlankeService::class.java)
        }
    }

    @Test
    fun `with KLANKE_MOCK_URL, as in dev, there is a mock client`() {
        contextRunner.withPropertyValues("KLANKE_MOCK_URL=http://klanke-mock").run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).hasBean("klankeClient")
            assertThat(context).hasBean("klankeMockClient")
            assertThat(context).hasSingleBean(KlankeService::class.java)
        }
    }
}
