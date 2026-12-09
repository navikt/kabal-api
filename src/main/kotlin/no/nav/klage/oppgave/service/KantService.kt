package no.nav.klage.oppgave.service

import no.nav.klage.kodeverk.Enhet
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.clients.kant.KantApiClient
import no.nav.klage.oppgave.clients.kant.KantAvslutningInput
import no.nav.klage.oppgave.clients.kant.KantSaksdata
import no.nav.klage.oppgave.clients.kant.KantSaksdataInput
import no.nav.klage.oppgave.clients.kant.KantUpdateInput
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingITrygderetten
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualTrygderettenSaksnummer
import no.nav.klage.oppgave.domain.behandling.BehandlingWithKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithTrygderettenSaksnummer
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingFoer2027
import no.nav.klage.oppgave.exceptions.InvalidProperty
import no.nav.klage.oppgave.util.getLogger
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class KantService(
    private val kantApiClient: KantApiClient,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }

    fun createSaksdataInKant(
        kabalReference: UUID,
        sakstype: Type,
        ytelse: Ytelse,
    ): KantSaksdata {
        val response =
            kantApiClient.createSaksdata(
                KantSaksdataInput(
                    kabalReference = kabalReference,
                    sakstype = sakstype,
                    ytelse = ytelse,
                ),
            )
        return response
    }

    fun finalizeSaksdata(behandling: BehandlingWithKantReference) {
        finalizeSaksdata(
            behandling = behandling as Behandling,
            kantReference = behandling.kantReference,
        )
    }

    fun finalizeSaksdata(behandling: BehandlingWithEventualKantReference) {
        val kantReference = behandling.kantReference ?: return
        finalizeSaksdata(
            behandling = behandling as Behandling,
            kantReference = kantReference,
        )
    }

    private fun finalizeSaksdata(
        behandling: Behandling,
        kantReference: UUID,
    ) {
        check(behandling.feilregistrering == null) { "Cannot finalize Kant for feilregistrert behandling" }
        val tilknyttetEnhet = Enhet.entries.find { it.navn == behandling.tildeling?.enhet!! }
        val sakITrygderettenOpprettet =
            if (behandling is BehandlingITrygderetten) {
                behandling.sendtTilTrygderetten.toLocalDate()
            } else {
                null
            }
        val mottattKlageinstans =
            if (behandling is AnkebehandlingFoer2027 ||
                behandling is AnkebehandlingEtter2027 ||
                behandling is GjenopptaksbehandlingFoer2027 ||
                behandling is GjenopptaksbehandlingEtter2027
            ) {
                behandling.mottattKlageinstans.toLocalDate()
            } else {
                null
            }
        val input =
            KantAvslutningInput(
                utfall = checkNotNull(behandling.utfall) { "Cannot finalize Kant without utfall" },
                registreringshjemmelIdSet = behandling.registreringshjemler.map { it.id }.toSet(),
                avsluttetAvSaksbehandler =
                    checkNotNull(behandling.ferdigstilling) {
                        "Cannot finalize Kant before user completion"
                    }.avsluttetAvSaksbehandler,
                sakITrygderettenOpprettet = sakITrygderettenOpprettet,
                mottattKlageinstans = mottattKlageinstans,
                tilknyttetEnhetId = tilknyttetEnhet!!.id,
                tilbakekreving = behandling.tilbakekreving,
                trygderettenSaksnummer = getTrygderettenSaksnummer(behandling),
            )

        kantApiClient.finalizeSaksdata(id = kantReference, input = input)
    }

    fun updateSaksdata(behandling: BehandlingWithKantReference) {
        behandling as Behandling
        val input =
            KantUpdateInput(
                registreringshjemmelIdSet = behandling.registreringshjemler.map { it.id }.toSet(),
                trygderettenSaksnummer = getTrygderettenSaksnummer(behandling),
            )
        kantApiClient.updateSaksdata(id = behandling.kantReference, input = input)
    }

    fun updateSaksdata(behandling: BehandlingWithEventualKantReference) {
        if (behandling.kantReference == null) return
        behandling as Behandling
        val input =
            KantUpdateInput(
                registreringshjemmelIdSet = behandling.registreringshjemler.map { it.id }.toSet(),
                trygderettenSaksnummer = getTrygderettenSaksnummer(behandling),
            )
        kantApiClient.updateSaksdata(id = behandling.kantReference!!, input = input)
    }

    fun deleteSaksdata(behandling: BehandlingWithKantReference) {
        kantApiClient.deleteSaksdata(id = behandling.kantReference)
    }

    fun deleteSaksdata(behandling: BehandlingWithEventualKantReference) {
        behandling.kantReference?.let { kantApiClient.deleteSaksdata(id = it) }
    }

    fun getValidationErrors(behandling: BehandlingWithKantReference): List<InvalidProperty> = getValidationErrors(behandling.kantReference)

    fun getValidationErrors(behandling: BehandlingWithEventualKantReference): List<InvalidProperty> =
        behandling.kantReference?.let(::getValidationErrors) ?: emptyList()

    private fun getValidationErrors(kantReference: UUID): List<InvalidProperty> =
        kantApiClient.getValidationErrors(kantId = kantReference).validationErrors.map {
            InvalidProperty(
                field = it.field,
                reason = it.reason,
            )
        }

    private fun getTrygderettenSaksnummer(behandling: Behandling): String? =
        when (behandling) {
            is BehandlingWithTrygderettenSaksnummer -> behandling.trygderettenSaksnummer
            is BehandlingWithEventualTrygderettenSaksnummer -> behandling.trygderettenSaksnummer
            else -> null
        }
}
