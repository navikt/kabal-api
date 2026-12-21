package no.nav.klage.oppgave.service

import no.nav.klage.oppgave.clients.klageunleashproxy.KlageUnleashProxyClient
import no.nav.klage.oppgave.clients.klanke.FeilregistrertInKabalInput
import no.nav.klage.oppgave.clients.klanke.GetSakAppAccessInput
import no.nav.klage.oppgave.clients.klanke.HandledInKabalInput
import no.nav.klage.oppgave.clients.klanke.KlankeClient
import no.nav.klage.oppgave.clients.klanke.SakAssignedInput
import no.nav.klage.oppgave.clients.klanke.SakFinishedInput
import no.nav.klage.oppgave.clients.klanke.SakFromKlanke
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service

@Service
class KlankeService(
    @Qualifier("klankeClient")
    private val klankeClient: KlankeClient,
    // Only present in dev, see KlankeClientConfiguration
    @Qualifier("klankeMockClient")
    private val klankeMockClient: KlankeClient?,
    private val klageUnleashProxyClient: KlageUnleashProxyClient,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)

        private const val USE_KLANKE_MOCK = "use-klanke-mock"
    }

    private fun clientFor(navIdent: String): KlankeClient {
        if (klankeMockClient != null && klageUnleashProxyClient.isEnabled(feature = USE_KLANKE_MOCK, navIdent = navIdent)) {
            logger.debug("Using klanke-mock for navident {}", navIdent)
            return klankeMockClient
        }
        return klankeClient
    }

    fun getSakWithAppAccess(
        sakId: String,
        input: GetSakAppAccessInput,
    ): SakFromKlanke = clientFor(navIdent = input.saksbehandlerIdent).getSakWithAppAccess(sakId = sakId, input = input)

    fun setToHandledInKabal(
        sakId: String,
        input: HandledInKabalInput,
    ) {
        clientFor(navIdent = tokenUtil.getIdent()).setToHandledInKabal(sakId = sakId, input = input)
    }

    fun setToFinishedWithAppAccess(
        sakId: String,
        input: SakFinishedInput,
    ) {
        clientFor(navIdent = input.saksbehandlerIdent).setToFinishedWithAppAccess(sakId = sakId, input = input)
    }

    fun setToAssigned(
        sakId: String,
        input: SakAssignedInput,
    ) {
        clientFor(navIdent = input.saksbehandlerIdent).setToAssigned(sakId = sakId, input = input)
    }

    fun setToFeilregistrertInKabal(
        sakId: String,
        input: FeilregistrertInKabalInput,
    ) {
        clientFor(navIdent = input.saksbehandlerIdent).setToFeilregistrertInKabal(sakId = sakId, input = input)
    }
}
