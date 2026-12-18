package no.nav.klage.oppgave.domain.behandling

import jakarta.persistence.AttributeOverride
import jakarta.persistence.AttributeOverrides
import jakarta.persistence.CascadeType
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.Convert
import jakarta.persistence.DiscriminatorColumn
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embedded
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.Inheritance
import jakarta.persistence.InheritanceType
import jakarta.persistence.JoinColumn
import jakarta.persistence.NamedAttributeNode
import jakarta.persistence.NamedEntityGraph
import jakarta.persistence.NamedEntityGraphs
import jakarta.persistence.OneToMany
import jakarta.persistence.Table
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.FagsystemConverter
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.FlowStateConverter
import no.nav.klage.kodeverk.Sakstype
import no.nav.klage.kodeverk.SakstypeConverter
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.TypeConverter
import no.nav.klage.kodeverk.Utfall
import no.nav.klage.kodeverk.UtfallConverter
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.hjemmel.HjemmelConverter
import no.nav.klage.kodeverk.hjemmel.Registreringshjemmel
import no.nav.klage.kodeverk.hjemmel.RegistreringshjemmelConverter
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.kodeverk.ytelse.YtelseConverter
import no.nav.klage.oppgave.domain.behandling.embedded.Feilregistrering
import no.nav.klage.oppgave.domain.behandling.embedded.Ferdigstilling
import no.nav.klage.oppgave.domain.behandling.embedded.GosysOppgaveUpdate
import no.nav.klage.oppgave.domain.behandling.embedded.Klager
import no.nav.klage.oppgave.domain.behandling.embedded.MedunderskriverTildeling
import no.nav.klage.oppgave.domain.behandling.embedded.Prosessfullmektig
import no.nav.klage.oppgave.domain.behandling.embedded.SakenGjelder
import no.nav.klage.oppgave.domain.behandling.embedded.SattPaaVent
import no.nav.klage.oppgave.domain.behandling.embedded.Tildeling
import no.nav.klage.oppgave.domain.behandling.embedded.VarsletBehandlingstid
import no.nav.klage.oppgave.domain.behandling.historikk.FullmektigHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.KlagerHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.MedunderskriverHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.RolHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.SattPaaVentHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.TildelingHistorikk
import no.nav.klage.oppgave.domain.behandling.historikk.VarsletBehandlingstidHistorikk
import no.nav.klage.oppgave.domain.behandling.subentities.ForlengetBehandlingstidDraft
import no.nav.klage.oppgave.domain.behandling.subentities.MottakDokument
import no.nav.klage.oppgave.domain.behandling.subentities.MottakDokumentDTO
import no.nav.klage.oppgave.domain.behandling.subentities.Saksdokument
import no.nav.klage.oppgave.domain.kafka.ExternalUtfall
import org.hibernate.annotations.BatchSize
import org.hibernate.annotations.DynamicUpdate
import org.hibernate.annotations.Fetch
import org.hibernate.annotations.FetchMode
import org.hibernate.envers.Audited
import org.hibernate.envers.NotAudited
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

@Entity
@DynamicUpdate
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@Table(name = "behandling", schema = "klage")
@DiscriminatorColumn(name = "behandling_type")
@NamedEntityGraphs(
    NamedEntityGraph(
        name = "Behandling.commonProperties",
        attributeNodes = [
            NamedAttributeNode("saksdokumenter"),
            NamedAttributeNode("hjemler"),
            NamedAttributeNode("registreringshjemler"),
        ],
    ),
    NamedEntityGraph(
        name = "Behandling.kapteinProperties",
        attributeNodes = [
            NamedAttributeNode("registreringshjemler"),
        ],
    ),
    NamedEntityGraph(
        name = "Behandling.oppgaveProperties",
        attributeNodes = [
            NamedAttributeNode("hjemler"),
            NamedAttributeNode("registreringshjemler"),
            NamedAttributeNode("varsletBehandlingstidHistorikk"),
        ],
    ),
)
@Audited
abstract class Behandling(
    @Id
    open val id: UUID = UUID.randomUUID(),
    /** If this behandling is created due to a "continuation" of a previous behandling, this is the id of that behandling. */
    @Column(name = "previous_behandling_id")
    @NotAudited
    open var previousBehandlingId: UUID?,
    @Embedded
    @AttributeOverrides(
        value = [
            AttributeOverride(name = "id", column = Column(name = "klager_id", nullable = false)),
            AttributeOverride(name = "partId.type", column = Column(name = "klager_type", nullable = false)),
            AttributeOverride(name = "partId.value", column = Column(name = "klager_value", nullable = false)),
        ],
    )
    open var klager: Klager,
    @Embedded
    @AttributeOverrides(
        value = [
            AttributeOverride(name = "id", column = Column(name = "saken_gjelder_id", nullable = false)),
            AttributeOverride(name = "partId.type", column = Column(name = "saken_gjelder_type", nullable = false)),
            AttributeOverride(name = "partId.value", column = Column(name = "saken_gjelder_value", nullable = false)),
        ],
    )
    open var sakenGjelder: SakenGjelder,
    @Embedded
    @AttributeOverrides(
        value = [
            AttributeOverride(name = "navn", column = Column(name = "prosessfullmektig_navn")),
        ],
    )
    open var prosessfullmektig: Prosessfullmektig?,
    @Column(name = "ytelse_id", nullable = false)
    @Convert(converter = YtelseConverter::class)
    open val ytelse: Ytelse,
    @Column(name = "type_id", nullable = false)
    @Convert(converter = TypeConverter::class)
    open var type: Type,
    @Column(name = "kilde_referanse", nullable = false)
    open val kildeReferanse: String,
    @Column(name = "dato_mottatt_klageinstans", nullable = false)
    open var mottattKlageinstans: LocalDateTime,
    @Column(name = "created", nullable = false)
    open val created: LocalDateTime = LocalDateTime.now(),
    @Column(name = "modified", nullable = false)
    open var modified: LocalDateTime = created,
    @OneToMany(cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)
    @Fetch(FetchMode.SELECT)
    @BatchSize(size = 100)
    @NotAudited
    open val tildelingHistorikk: MutableSet<TildelingHistorikk> = mutableSetOf(),
    @Embedded
    @AttributeOverrides(
        value = [
            AttributeOverride(name = "saksbehandlerident", column = Column(name = "tildelt_saksbehandlerident")),
            AttributeOverride(name = "enhet", column = Column(name = "tildelt_enhet")),
            AttributeOverride(name = "tidspunkt", column = Column(name = "dato_behandling_tildelt")),
        ],
    )
    open var tildeling: Tildeling? = null,
    @Column(name = "frist")
    open var frist: LocalDate? = null,
    @Column(name = "sak_fagsak_id")
    open val fagsakId: String?,
    @Column(name = "sak_fagsystem", nullable = false)
    @Convert(converter = FagsystemConverter::class)
    open val fagsystem: Fagsystem,
    @Column(name = "sak_sakstype_id", nullable = false)
    @Convert(converter = SakstypeConverter::class)
    open val sakstype: Sakstype,
    @Column(name = "sak_arkivsaksnummer")
    open val arkivsaksnummer: String?,
    @Column(name = "dvh_referanse")
    open val dvhReferanse: String? = null,
    // Liste med dokumenter fra Joark. De dokumentene saksbehandler krysser av for havner her. Kopierer fra forrige når ny behandling opprettes.
    @OneToMany(cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)
    @Fetch(FetchMode.SELECT)
    @BatchSize(size = 100)
    open val saksdokumenter: MutableSet<Saksdokument> = mutableSetOf(),
    // Dette er søkehjemler, input fra førsteinstans.
    @ElementCollection(targetClass = Hjemmel::class, fetch = FetchType.LAZY)
    @CollectionTable(
        name = "behandling_hjemmel",
        schema = "klage",
        joinColumns = [JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)],
    )
    @Convert(converter = HjemmelConverter::class)
    @Column(name = "id", nullable = false)
    open var hjemler: Set<Hjemmel> = emptySet(),
    @Embedded
    @AttributeOverrides(
        value = [
            AttributeOverride(name = "from", column = Column(name = "satt_paa_vent_from")),
            AttributeOverride(name = "to", column = Column(name = "satt_paa_vent_to")),
            AttributeOverride(name = "reason", column = Column(name = "satt_paa_vent_reason")),
            AttributeOverride(name = "reasonId", column = Column(name = "satt_paa_vent_reason_id")),
        ],
    )
    open var sattPaaVent: SattPaaVent?,
    @Embedded
    @AttributeOverrides(
        value = [
            AttributeOverride(name = "navIdent", column = Column(name = "feilregistrering_nav_ident")),
            AttributeOverride(name = "navn", column = Column(name = "feilregistrering_navn")),
            AttributeOverride(name = "registered", column = Column(name = "feilregistrering_registered")),
            AttributeOverride(name = "reason", column = Column(name = "feilregistrering_reason")),
            AttributeOverride(name = "fagsystem", column = Column(name = "feilregistrering_fagsystem_id")),
        ],
    )
    open var feilregistrering: Feilregistrering?,
    @Column(name = "utfall_id")
    @Convert(converter = UtfallConverter::class)
    open var utfall: Utfall? = null,
    @ElementCollection(targetClass = Utfall::class, fetch = FetchType.LAZY)
    @CollectionTable(
        name = "behandling_extra_utfall",
        schema = "klage",
        joinColumns = [JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)],
    )
    @Convert(converter = UtfallConverter::class)
    @Column(name = "id", nullable = false)
    open var extraUtfallSet: Set<Utfall> = setOf(),
    // Overføres til neste behandling.
    @ElementCollection(targetClass = Registreringshjemmel::class, fetch = FetchType.LAZY)
    @CollectionTable(
        name = "behandling_registreringshjemmel",
        schema = "klage",
        joinColumns = [JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)],
    )
    @Convert(converter = RegistreringshjemmelConverter::class)
    @Column(name = "id", nullable = false)
    open var registreringshjemler: MutableSet<Registreringshjemmel> = mutableSetOf(),
    @Embedded
    @AttributeOverrides(
        value = [
            AttributeOverride(name = "saksbehandlerident", column = Column(name = "medunderskriverident")),
            AttributeOverride(name = "tidspunkt", column = Column(name = "dato_sendt_medunderskriver")),
            AttributeOverride(name = "enhet", column = Column(name = "medunderskriver_enhet")),
        ],
    )
    open var medunderskriver: MedunderskriverTildeling? = null,
    @Column(name = "medunderskriver_flow_state_id")
    @Convert(converter = FlowStateConverter::class)
    open var medunderskriverFlowState: FlowState = FlowState.NOT_SENT,
    @OneToMany(cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)
    @Fetch(FetchMode.SELECT)
    @BatchSize(size = 100)
    @NotAudited
    open val medunderskriverHistorikk: MutableSet<MedunderskriverHistorikk> = mutableSetOf(),
    @Embedded
    @AttributeOverrides(
        value = [
            AttributeOverride(name = "avsluttet", column = Column(name = "dato_behandling_avsluttet")),
            AttributeOverride(
                name = "avsluttetAvSaksbehandler",
                column = Column(name = "dato_behandling_avsluttet_av_saksbehandler"),
            ),
            AttributeOverride(name = "navIdent", column = Column(name = "ferdigstilling_nav_ident")),
            AttributeOverride(name = "navn", column = Column(name = "ferdigstilling_navn")),
        ],
    )
    open var ferdigstilling: Ferdigstilling?,
    @Column(name = "rol_ident")
    open var rolIdent: String?,
    @Column(name = "rol_flow_state_id", nullable = false)
    @Convert(converter = FlowStateConverter::class)
    open var rolFlowState: FlowState = FlowState.NOT_SENT,
    @Column(name = "rol_returned_date")
    open var rolReturnedDate: LocalDateTime?,
    @OneToMany(cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)
    @Fetch(FetchMode.SELECT)
    @BatchSize(size = 100)
    @NotAudited
    open val rolHistorikk: MutableSet<RolHistorikk> = mutableSetOf(),
    @OneToMany(cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)
    @Fetch(FetchMode.SELECT)
    @BatchSize(size = 100)
    @NotAudited
    open val klagerHistorikk: MutableSet<KlagerHistorikk> = mutableSetOf(),
    @OneToMany(cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)
    @Fetch(FetchMode.SELECT)
    @BatchSize(size = 100)
    @NotAudited
    open val fullmektigHistorikk: MutableSet<FullmektigHistorikk> = mutableSetOf(),
    @OneToMany(cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)
    @Fetch(FetchMode.SELECT)
    @BatchSize(size = 100)
    @NotAudited
    open val sattPaaVentHistorikk: MutableSet<SattPaaVentHistorikk> = mutableSetOf(),
    @OneToMany(cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "behandling_id", referencedColumnName = "id", nullable = false)
    @Fetch(FetchMode.SELECT)
    @BatchSize(size = 100)
    @NotAudited
    open val varsletBehandlingstidHistorikk: MutableSet<VarsletBehandlingstidHistorikk> = mutableSetOf(),
    @Column(name = "previous_saksbehandlerident")
    open val previousSaksbehandlerident: String?,
    @Column(name = "gosys_oppgave_id")
    open var gosysOppgaveId: Long?,
    @Embedded
    open var gosysOppgaveUpdate: GosysOppgaveUpdate?,
    @Column(name = "ignore_gosys_oppgave", nullable = false)
    open var ignoreGosysOppgave: Boolean,
    @Column(name = "avslutt_gosys_oppgave", nullable = false)
    open var avsluttGosysOppgave: Boolean = false,
    @Column(name = "avslutt_gosys_oppgave_kommentar")
    open var avsluttGosysOppgaveKommentar: String? = null,
    @Column(name = "tilbakekreving", nullable = false)
    var tilbakekreving: Boolean,
    @Column(name = "opprettet_sendt", nullable = false)
    @NotAudited
    var opprettetSendt: Boolean = false,
    // Only set once, when instance of behandling is created.
    @Column(name = "gosys_oppgave_required", nullable = false)
    @NotAudited
    val gosysOppgaveRequired: Boolean,
    @Column(name = "initiating_system", nullable = false)
    @Enumerated(EnumType.STRING)
    @NotAudited
    val initiatingSystem: InitiatingSystem,
) {
    enum class InitiatingSystem {
        FAGSYSTEM,
        KABIN,
        KABAL,
    }

    enum class Status {
        IKKE_TILDELT,
        TILDELT,
        MEDUNDERSKRIVER_VALGT,
        SENDT_TIL_MEDUNDERSKRIVER,
        RETURNERT_TIL_SAKSBEHANDLER,
        AVSLUTTET_AV_SAKSBEHANDLER,
        SATT_PAA_VENT,
        FULLFOERT,
        UKJENT,
        FEILREGISTRERT,
    }

    fun shouldBeSentToTrygderetten(): Boolean =
        (
            this is AnkebehandlingFoer2027 ||
                this is AnkebehandlingEtter2027 ||
                this is GjenopptaksbehandlingFoer2027 ||
                this is GjenopptaksbehandlingEtter2027
        ) &&
            utfall in utfallToTrygderetten

    fun shouldNotifyVedtaksinstans(): Boolean = this is Klagebehandling || utfall in utfallToNotifyVedtaksinstans

    fun isFerdigstiltOrFeilregistrert(): Boolean = ferdigstilling != null || feilregistrering != null

    fun getRoleInBehandling(innloggetIdent: String): BehandlingRole {
        if (isFerdigstiltOrFeilregistrert()) {
            return BehandlingRole.NONE
        }

        return if (rolIdent == innloggetIdent) {
            BehandlingRole.KABAL_ROL
        } else if (tildeling?.saksbehandlerident == innloggetIdent) {
            BehandlingRole.KABAL_SAKSBEHANDLING
        } else if (medunderskriver?.saksbehandlerident == innloggetIdent) {
            BehandlingRole.KABAL_MEDUNDERSKRIVER
        } else {
            BehandlingRole.NONE
        }
    }

    fun shouldUpdateInfotrygd(): Boolean =
        fagsystem == Fagsystem.IT01 && type !in
            listOf(
                Type.OMGJOERINGSKRAV,
                Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_ETTER_2027,
                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_ETTER_2027,
            ) && !isSakNoLongerInInfotrygd()

    // Disse sakene finnes ikke lenger i Infotrygd.
    fun isSakNoLongerInInfotrygd(): Boolean =
        fagsystem == Fagsystem.IT01 &&
            ytelse in ytelserNoLongerInInfotrygd &&
            type in
            listOf(
                Type.ANKE_FOER_2027,
                Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                Type.ANKE_ETTER_2027,
                Type.ANKE_I_TRYGDERETTEN_ETTER_2027,
                Type.BEHANDLING_ETTER_TRYGDERETTEN_OPPHEVET,
            )

    fun getTimesPreviouslyExtended(): Int =
        varsletBehandlingstidHistorikk.count {
            it.varsletBehandlingstid?.varselType == VarsletBehandlingstid.VarselType.FORLENGET
        }

    fun getTechnicalIdFromPart(identifikator: String?): UUID =
        when (identifikator) {
            sakenGjelder.partId.value -> {
                sakenGjelder.id
            }

            klager.partId.value -> {
                klager.id
            }

            prosessfullmektig?.partId?.value -> {
                prosessfullmektig!!.id
            }

            else -> {
                UUID.randomUUID()
            }
        }

    open fun shouldBeCompletedInKA(): Boolean =
        when (this) {
            is Klagebehandling -> false
            is AnkeITrygderettenbehandlingFoer2027, is AnkeITrygderettenbehandlingEtter2027 -> false
            is AnkebehandlingFoer2027, is AnkebehandlingEtter2027 -> false
            is BehandlingEtterTrygderettenOpphevet -> false
            is GjenopptakITrygderettenbehandlingFoer2027, is GjenopptakITrygderettenbehandlingEtter2027 -> shouldBeCompletedInKA()
            is GjenopptaksbehandlingFoer2027, is GjenopptaksbehandlingEtter2027 -> shouldBeCompletedInKA()
            is Omgjoeringskravbehandling -> shouldBeCompletedInKA()
            else -> error("Unknown Behandling subtype: ${this::class.java.name}")
        }

    fun getAgeStartDate(): LocalDateTime =
        when (this) {
            is BehandlingITrygderetten -> this.sendtTilTrygderetten
            else -> mottattKlageinstans
        }

    fun toAgeInDays(): Int {
        val startDate = getAgeStartDate()
        return ChronoUnit.DAYS.between(startDate.toLocalDate(), LocalDate.now()).toInt()
    }

    /** Fagsak bruker fagsakId. Generell sak og arkivsak bruker arkivsaksnummer. */
    fun getSaksnummer(): String =
        when (sakstype) {
            Sakstype.FAGSAK -> fagsakId!!
            Sakstype.GENERELL_SAK, Sakstype.ARKIVSAK -> arkivsaksnummer!!
        }

    fun createAnkeITrygderettenbehandlingFoer2027Input(): AnkeITrygderettenbehandlingFoer2027Input =
        AnkeITrygderettenbehandlingFoer2027Input(
            klager = klager,
            sakenGjelder = sakenGjelder,
            prosessfullmektig = prosessfullmektig,
            ytelse = ytelse,
            type = Type.ANKE_I_TRYGDERETTEN_FOER_2027,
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
        )

    fun createGjenopptakITrygderettenbehandlingFoer2027Input(): GjenopptakITrygderettenbehandlingFoer2027Input =
        GjenopptakITrygderettenbehandlingFoer2027Input(
            klager = klager,
            sakenGjelder = sakenGjelder,
            prosessfullmektig = prosessfullmektig,
            ytelse = ytelse,
            type = Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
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
            gjenopptakbehandlingUtfall = ExternalUtfall.valueOf(utfall!!.name),
            previousSaksbehandlerident = tildeling!!.saksbehandlerident,
            gosysOppgaveId = gosysOppgaveId,
            tilbakekreving = tilbakekreving,
            gosysOppgaveRequired = gosysOppgaveRequired,
            previousBehandlingId = id,
        )
}

enum class BehandlingRole {
    KABAL_SAKSBEHANDLING,
    KABAL_ROL,
    KABAL_MEDUNDERSKRIVER,
    NONE,
}

val utfallToNewAnkebehandling =
    setOf(
        Utfall.HENVIST,
    )

val utfallITrygderettenOpphevetEllerHenvist =
    setOf(
        Utfall.OPPHEVET,
        Utfall.GJENOPPTATT_OPPHEVET,
        Utfall.HENVIST,
    )

val utfallToTrygderetten =
    setOf(
        Utfall.DELVIS_MEDHOLD,
        Utfall.INNSTILLING_AVVIST,
        Utfall.INNSTILLING_STADFESTELSE,
        Utfall.INNSTILLING_GJENOPPTAS_KAS_VEDTAK_STADFESTES,
        Utfall.INNSTILLING_GJENOPPTAS_IKKE,
    )

// Utfall som skal formidles til modernisert fagsystem. Klagebehandling formidles alltid, uavhengig av utfall.
val utfallToNotifyVedtaksinstans =
    setOf(
        Utfall.OPPHEVET,
        Utfall.MEDHOLD,
        Utfall.DELVIS_MEDHOLD,
        Utfall.UGUNST,
        Utfall.RETUR,
        Utfall.MEDHOLD_ETTER_FVL_35,
        Utfall.GJENOPPTATT_DELVIS_ELLER_FULLT_MEDHOLD,
        Utfall.GJENOPPTATT_OPPHEVET,
    )

val noRegistringshjemmelNeeded = listOf(Utfall.TRUKKET, Utfall.RETUR, Utfall.HENLAGT)
val noKvalitetsvurderingNeeded = listOf(Utfall.TRUKKET, Utfall.RETUR, Utfall.HENLAGT)

/**
 * Anker for disse ytelsene fra Infotrygd behandles ikke lenger i Infotrygd.
 * De opprettes i Kabin basert på tidligere klagebehandling i Kabal, og Infotrygd skal ikke oppdateres.
 */
val ytelserNoLongerInInfotrygd: List<Ytelse> = listOf(Ytelse.BAR_BAR)

interface BehandlingWithVarsletBehandlingstid {
    val id: UUID
    val created: LocalDateTime
    var varsletBehandlingstid: VarsletBehandlingstid?
    val varsletBehandlingstidHistorikk: MutableSet<VarsletBehandlingstidHistorikk>
    var forlengetBehandlingstidDraft: ForlengetBehandlingstidDraft?
}

interface BehandlingWithMottakDokument {
    val mottakDokument: MutableSet<MottakDokument>

    fun addMottakDokument(mottakDokumentSet: Set<MottakDokumentDTO>) {
        mottakDokumentSet.forEach { mottakDokumentDTO ->
            mottakDokument.add(
                MottakDokument(
                    type = mottakDokumentDTO.type,
                    journalpostId = mottakDokumentDTO.journalpostId,
                    behandling = this as Behandling,
                ),
            )
        }
    }
}

interface BehandlingITrygderetten {
    var sendtTilTrygderetten: LocalDateTime
    var kjennelseMottatt: LocalDateTime?
    var nyBehandlingEtterTROpphevet: LocalDateTime?
}

interface AnkeITrygderettenbehandling {
    var nyAnkebehandlingKA: LocalDateTime?
}

interface GjenopptakITrygderettenbehandling {
    var nyGjenopptaksbehandlingKA: LocalDateTime?
}

interface BehandlingWithKvalitetsvurdering {
    var kakaKvalitetsvurderingId: UUID?
    var kakaKvalitetsvurderingVersion: Int
}

interface BehandlingWithKantReference {
    var kantReference: UUID
}

interface BehandlingWithEventualKantReference {
    var kantReference: UUID?
}

interface BehandlingWithKlageBehandlendeEnhet {
    val klageBehandlendeEnhet: String
}

interface BehandlingWithTrygderettenMetadata {
    var paaanketVedtaksdato: LocalDate?
    var forsterketRett: Boolean?
}

/**
 * Anke and gjenopptak after 2027 retain the saksnummer received from Trygderetten.
 */
interface BehandlingWithTrygderettenSaksnummer {
    /**
     * Year + counter, e.g. 2027123. Kabal-document uses it as saksaar and sakssekvensnummer in the avtalemelding.
     */
    var trygderettenSaksnummer: String
}

interface BehandlingWithEventualTrygderettenSaksnummer {
    /**
     * Year + counter, e.g. 2027123. Kabal-document uses it as saksaar and sakssekvensnummer in the avtalemelding.
     */
    var trygderettenSaksnummer: String?
}
