package no.nav.klage.oppgave.domain.behandling

import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.DiscriminatorValue
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.OneToMany
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.Sakstype
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.Utfall
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.hjemmel.Registreringshjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.domain.behandling.embedded.Feilregistrering
import no.nav.klage.oppgave.domain.behandling.embedded.Ferdigstilling
import no.nav.klage.oppgave.domain.behandling.embedded.GosysOppgaveUpdate
import no.nav.klage.oppgave.domain.behandling.embedded.Klager
import no.nav.klage.oppgave.domain.behandling.embedded.MedunderskriverTildeling
import no.nav.klage.oppgave.domain.behandling.embedded.Prosessfullmektig
import no.nav.klage.oppgave.domain.behandling.embedded.SakenGjelder
import no.nav.klage.oppgave.domain.behandling.embedded.SattPaaVent
import no.nav.klage.oppgave.domain.behandling.embedded.Tildeling
import no.nav.klage.oppgave.domain.behandling.historikk.FullmektigHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.KlagerHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.MedunderskriverHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.RolHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.SattPaaVentHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.TildelingHistorikk
import no.nav.klage.oppgave.domain.behandling.subentities.MottakDokument
import no.nav.klage.oppgave.domain.behandling.subentities.Saksdokument
import no.nav.klage.oppgave.domain.kafka.ExternalUtfall
import org.hibernate.annotations.DynamicUpdate
import org.hibernate.envers.Audited
import org.hibernate.envers.NotAudited
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@Entity
@DiscriminatorValue("anke_etter_2027")
@DynamicUpdate
@Audited
class AnkebehandlingEtter2027(
    @Column(name = "klage_vedtaks_dato")
    val klageVedtaksDato: LocalDate? = null,
    @Column(name = "paaanket_vedtaks_dato")
    override var paaanketVedtaksdato: LocalDate? = null,
    @Column(name = "forsterket_rett")
    override var forsterketRett: Boolean? = null,
    @Column(name = "trygderetten_saksnummer", nullable = false)
    override var trygderettenSaksnummer: String,
    @Column(name = "klage_behandlende_enhet", nullable = false)
    override val klageBehandlendeEnhet: String,
    @Column(name = "kaka_kvalitetsvurdering_id")
    override var kakaKvalitetsvurderingId: UUID?,
    @Column(name = "kaka_kvalitetsvurdering_version", nullable = false)
    override var kakaKvalitetsvurderingVersion: Int,
    @OneToMany(
        mappedBy = "behandling",
        cascade = [CascadeType.ALL],
        orphanRemoval = true,
        fetch = FetchType.LAZY,
    )
    @NotAudited
    override val mottakDokument: MutableSet<MottakDokument> = mutableSetOf(),
    @Column(name = "kant_reference")
    override var kantReference: UUID,
//    Finn ut hvordan dette skal fungere i anker etter hvert
//    @Column(name = "dato_behandling_avsluttet_av_saksbehandler")
//    var avsluttetAvSaksbehandler: LocalDateTime? = null,
    // Common properties
    id: UUID = UUID.randomUUID(),
    previousBehandlingId: UUID?,
    klager: Klager,
    sakenGjelder: SakenGjelder,
    prosessfullmektig: Prosessfullmektig?,
    ytelse: Ytelse,
    type: Type,
    kildeReferanse: String,
    dvhReferanse: String? = null,
    fagsystem: Fagsystem,
    fagsakId: String?,
    sakstype: Sakstype,
    arkivsaksnummer: String?,
    mottattKlageinstans: LocalDateTime,
    frist: LocalDate,
    tildeling: Tildeling? = null,
    created: LocalDateTime = LocalDateTime.now(),
    modified: LocalDateTime = created,
    saksdokumenter: MutableSet<Saksdokument> = mutableSetOf(),
    hjemler: Set<Hjemmel> = emptySet(),
    sattPaaVent: SattPaaVent? = null,
    feilregistrering: Feilregistrering? = null,
    utfall: Utfall? = null,
    extraUtfallSet: Set<Utfall> = emptySet(),
    registreringshjemler: MutableSet<Registreringshjemmel> = mutableSetOf(),
    medunderskriver: MedunderskriverTildeling? = null,
    medunderskriverFlowState: FlowState = FlowState.NOT_SENT,
    ferdigstilling: Ferdigstilling? = null,
    rolIdent: String? = null,
    rolFlowState: FlowState = FlowState.NOT_SENT,
    rolReturnedDate: LocalDateTime? = null,
    tildelingHistorikk: MutableSet<TildelingHistorikk> = mutableSetOf(),
    medunderskriverHistorikk: MutableSet<MedunderskriverHistorikk> = mutableSetOf(),
    rolHistorikk: MutableSet<RolHistorikk> = mutableSetOf(),
    klagerHistorikk: MutableSet<KlagerHistorikk> = mutableSetOf(),
    fullmektigHistorikk: MutableSet<FullmektigHistorikk> = mutableSetOf(),
    sattPaaVentHistorikk: MutableSet<SattPaaVentHistorikk> = mutableSetOf(),
    previousSaksbehandlerident: String?,
    gosysOppgaveId: Long?,
    gosysOppgaveUpdate: GosysOppgaveUpdate? = null,
    tilbakekreving: Boolean = false,
    ignoreGosysOppgave: Boolean = false,
    gosysOppgaveRequired: Boolean,
    initiatingSystem: InitiatingSystem,
) : Behandling(
        id = id,
        previousBehandlingId = previousBehandlingId,
        klager = klager,
        sakenGjelder = sakenGjelder,
        prosessfullmektig = prosessfullmektig,
        ytelse = ytelse,
        type = type,
        kildeReferanse = kildeReferanse,
        mottattKlageinstans = mottattKlageinstans,
        modified = modified,
        created = created,
        tildeling = tildeling,
        frist = frist,
        fagsakId = fagsakId,
        sakstype = sakstype,
        arkivsaksnummer = arkivsaksnummer,
        fagsystem = fagsystem,
        dvhReferanse = dvhReferanse,
        saksdokumenter = saksdokumenter,
        hjemler = hjemler,
        sattPaaVent = sattPaaVent,
        feilregistrering = feilregistrering,
        utfall = utfall,
        extraUtfallSet = extraUtfallSet,
        registreringshjemler = registreringshjemler,
        medunderskriver = medunderskriver,
        medunderskriverFlowState = medunderskriverFlowState,
        ferdigstilling = ferdigstilling,
        rolIdent = rolIdent,
        rolFlowState = rolFlowState,
        rolReturnedDate = rolReturnedDate,
        tildelingHistorikk = tildelingHistorikk,
        medunderskriverHistorikk = medunderskriverHistorikk,
        rolHistorikk = rolHistorikk,
        klagerHistorikk = klagerHistorikk,
        fullmektigHistorikk = fullmektigHistorikk,
        sattPaaVentHistorikk = sattPaaVentHistorikk,
        previousSaksbehandlerident = previousSaksbehandlerident,
        gosysOppgaveId = gosysOppgaveId,
        gosysOppgaveUpdate = gosysOppgaveUpdate,
        tilbakekreving = tilbakekreving,
        ignoreGosysOppgave = ignoreGosysOppgave,
        gosysOppgaveRequired = gosysOppgaveRequired,
        initiatingSystem = initiatingSystem,
    ),
    BehandlingWithMottakDokument,
    BehandlingWithKvalitetsvurdering,
    BehandlingWithKlageBehandlendeEnhet,
    BehandlingWithTrygderettenMetadata,
    BehandlingWithTrygderettenSaksnummer,
    BehandlingWithKantReference {
    override fun toString(): String =
        "AnkebehandlingEtter2027(id=$id, " +
            "modified=$modified, " +
            "created=$created)"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as AnkebehandlingEtter2027

        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()

    fun createAnkeITrygderettenbehandlingEtter2027Input(): AnkeITrygderettenbehandlingEtter2027Input =
        AnkeITrygderettenbehandlingEtter2027Input(
            klager = klager,
            sakenGjelder = sakenGjelder,
            prosessfullmektig = prosessfullmektig,
            ytelse = ytelse,
            type = Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
            kildeReferanse = kildeReferanse,
            dvhReferanse = dvhReferanse,
            fagsystem = fagsystem,
            fagsakId = fagsakId,
            sakstype = sakstype,
            arkivsaksnummer = arkivsaksnummer,
            sakMottattKlageinstans = mottattKlageinstans,
            saksdokumenter = saksdokumenter,
            innsendingsHjemler = hjemler,
            sendtTilTrygderetten = ferdigstilling!!.avsluttetAvSaksbehandler,
            paaanketVedtaksdato = (this as BehandlingWithTrygderettenMetadata).paaanketVedtaksdato,
            forsterketRett = this.forsterketRett,
            registreringsHjemmelSet = registreringshjemler,
            ankebehandlingUtfall = ExternalUtfall.valueOf(utfall!!.name),
            previousSaksbehandlerident = tildeling!!.saksbehandlerident,
            gosysOppgaveId = gosysOppgaveId,
            tilbakekreving = tilbakekreving,
            gosysOppgaveRequired = gosysOppgaveRequired,
            initiatingSystem = InitiatingSystem.KABAL,
            previousBehandlingId = id,
            trygderettenSaksnummer = trygderettenSaksnummer,
        )
}
