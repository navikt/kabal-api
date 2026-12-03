package no.nav.klage.oppgave.service

import no.nav.klage.kodeverk.Enhet
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.clients.kant.KantApiClient
import no.nav.klage.oppgave.clients.kant.KantAvslutningInput
import no.nav.klage.oppgave.clients.kant.KantSaksdata
import no.nav.klage.oppgave.clients.kant.KantSaksdataInput
import no.nav.klage.oppgave.clients.kant.KantUpdateInput
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingWithKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithTrygderettenSaksnummer
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingEtter2027
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingEtter2027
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
        trygderettenSaksnummer: String?,
    ): KantSaksdata {
        val response =
            kantApiClient.createSaksdata(
                KantSaksdataInput(
                    kabalReference = kabalReference,
                    sakstype = sakstype,
                    ytelse = ytelse,
                    trygderettenSaksnummer = trygderettenSaksnummer,
                ),
            )
        return response
    }

    fun finalizeSaksdata(behandling: BehandlingWithKantReference) {
        behandling as Behandling
        check(behandling.feilregistrering == null) { "Cannot finalize Kant for feilregistrert behandling" }
        val tilknyttetEnhet = Enhet.entries.find { it.navn == behandling.tildeling?.enhet!! }
        val sakITrygderettenOpprettet =
            if (behandling is AnkeITrygderettenbehandlingEtter2027 || behandling is GjenopptakITrygderettenbehandlingEtter2027) {
                behandling.sendtTilTrygderetten.toLocalDate()
            } else {
                null
            }
        val mottattKlageinstans =
            if (behandling is AnkebehandlingEtter2027 || behandling is GjenopptaksbehandlingEtter2027) {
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
                trygderettenSaksnummer =
                    if (behandling is BehandlingWithTrygderettenSaksnummer) behandling.trygderettenSaksnummer else null,
            )

        kantApiClient.finalizeSaksdata(id = behandling.kantReference, input = input)
    }

    fun updateSaksdata(behandling: BehandlingWithKantReference) {
        behandling as Behandling
        val input =
            KantUpdateInput(
                registreringshjemmelIdSet = behandling.registreringshjemler.map { it.id }.toSet(),
                trygderettenSaksnummer =
                    if (behandling is BehandlingWithTrygderettenSaksnummer) behandling.trygderettenSaksnummer else null,
            )
        kantApiClient.updateSaksdata(id = behandling.kantReference, input = input)
    }

    fun deleteSaksdata(behandling: BehandlingWithKantReference) {
        kantApiClient.deleteSaksdata(id = behandling.kantReference)
    }

    fun getValidationErrors(behandling: BehandlingWithKantReference): List<InvalidProperty> =
        kantApiClient.getValidationErrors(kantId = behandling.kantReference).validationErrors.map {
            InvalidProperty(
                field = it.field,
                reason = it.reason,
            )
        }
}
