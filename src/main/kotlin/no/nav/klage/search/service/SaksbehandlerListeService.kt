package no.nav.klage.search.service

import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.oppgave.api.view.SaksbehandlerView
import no.nav.klage.oppgave.clients.klagelookup.KlageLookupGateway
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.service.SaksbehandlerService
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.search.repositories.IdentField
import no.nav.klage.search.repositories.beAssignedToROL
import no.nav.klage.search.repositories.beAvsluttetAvSaksbehandler
import no.nav.klage.search.repositories.beFeilregistrert
import no.nav.klage.search.repositories.beTildeltSaksbehandler
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Service

/**
 * The saksbehandlere, medunderskrivere and ROL a list can be filtered on: everyone on an open behandling
 * the saksbehandler may see, plus the members of the relevant group. Replaces the dropdown endpoints in kabal-search.
 *
 * kabal-search only read the first ten behandlinger, so it often listed fewer idents than this.
 */
@Service
class SaksbehandlerListeService(
    private val oppgaveSearchSupport: OppgaveSearchSupport,
    private val klageLookupGateway: KlageLookupGateway,
    private val saksbehandlerService: SaksbehandlerService,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        const val UKJENT_NAVN = "Ukjent navn"
    }

    fun getSaksbehandlereIEnhet(enhet: String): List<SaksbehandlerView> =
        getForEnhet(liste = OppgaveListe.SAKSBEHANDLERE_I_ENHET, enhet = enhet, identField = IdentField.SAKSBEHANDLER)

    fun getMedunderskrivereIEnhet(enhet: String): List<SaksbehandlerView> =
        getForEnhet(liste = OppgaveListe.MEDUNDERSKRIVERE_I_ENHET, enhet = enhet, identField = IdentField.MEDUNDERSKRIVER)

    /** Not limited to an enhet, as in kabal-search. */
    fun getRolList(): List<SaksbehandlerView> {
        val liste = OppgaveListe.ROL_LISTE
        return oppgaveSearchSupport.timed(liste = liste, step = "totalt") {
            val accessRights =
                oppgaveSearchSupport.timed(liste = liste, step = "grupper") {
                    oppgaveSearchSupport.getAccessRightsForInnloggetSaksbehandler()
                }
            val idents =
                oppgaveSearchSupport.findDistinctIdents(
                    liste = liste,
                    criteria = openCriteria() + mapOf("tildelt ROL" to beAssignedToROL()),
                    accessRights = accessRights,
                    identField = IdentField.ROL,
                )
            val groupMembers =
                oppgaveSearchSupport.timed(liste = liste, step = "gruppemedlemmer") {
                    klageLookupGateway
                        .getUsersInGroup(
                            AzureGroup.KABAL_ROL,
                        ).map { SaksbehandlerView(navIdent = it.navIdent, navn = it.sammensattNavn) }
                }
            merge(liste = liste, idents = idents, known = groupMembers)
        }
    }

    /** Throws [MissingTilgangException] (403) unless [enhet] is the saksbehandler's own, as in kabal-search. */
    private fun getForEnhet(
        liste: OppgaveListe,
        enhet: String,
        identField: IdentField,
    ): List<SaksbehandlerView> =
        oppgaveSearchSupport.timed(liste = liste, step = "totalt") {
            val navIdent = tokenUtil.getIdent()
            val egenEnhet =
                oppgaveSearchSupport.timed(liste = liste, step = "egen_enhet") {
                    saksbehandlerService.getEnhetForSaksbehandler(navIdent = navIdent).enhetId
                }
            if (egenEnhet != enhet) {
                throw MissingTilgangException("$navIdent har ikke tilgang til enhet $enhet")
            }
            val accessRights =
                oppgaveSearchSupport.timed(liste = liste, step = "grupper") {
                    oppgaveSearchSupport.getAccessRightsForInnloggetSaksbehandler()
                }
            val ansatteIEnhet =
                oppgaveSearchSupport.timed(liste = liste, step = "enhetens_ansatte") {
                    klageLookupGateway.getUsersInEnhet(enhetsnummer = enhet)
                }
            val idents =
                oppgaveSearchSupport.findDistinctIdents(
                    liste = liste,
                    criteria =
                        openCriteria() +
                            mapOf(
                                "tildelt enhet eller sendt til medunderskriver i enhet" to
                                    beTildeltEnhetOrSentToMedunderskriverIn(
                                        enhet = enhet,
                                        ansatteIEnhet = ansatteIEnhet.map { it.navIdent },
                                    ),
                            ),
                    accessRights = accessRights,
                    identField = identField,
                )
            val saksbehandlereIEnhet =
                oppgaveSearchSupport.timed(liste = liste, step = "gruppemedlemmer") {
                    val saksbehandlere = klageLookupGateway.getUsersInGroup(AzureGroup.KABAL_SAKSBEHANDLING).map { it.navIdent }.toSet()
                    ansatteIEnhet
                        .filter { it.navIdent in saksbehandlere }
                        .map { SaksbehandlerView(navIdent = it.navIdent, navn = it.sammensattNavn) }
                }
            merge(liste = liste, idents = idents, known = saksbehandlereIEnhet)
        }

    /** Open, tildelt and not feilregistrert, as in kabal-search. */
    private fun openCriteria(): Map<String, Specification<Behandling>> =
        linkedMapOf(
            "ikke avsluttet av saksbehandler" to Specification.not(beAvsluttetAvSaksbehandler()),
            "tildelt saksbehandler" to beTildeltSaksbehandler(),
            "ikke feilregistrert" to Specification.not(beFeilregistrert()),
        )

    /** [known] plus [idents], one per navIdent, sorted by name. Names for the rest come from klage-lookup. */
    private fun merge(
        liste: OppgaveListe,
        idents: Set<String>,
        known: List<SaksbehandlerView>,
    ): List<SaksbehandlerView> {
        val knownByIdent = known.associateBy { it.navIdent }
        val unknownIdents = idents.filter { it !in knownByIdent }
        val names =
            if (unknownIdents.isEmpty()) {
                emptyMap()
            } else {
                oppgaveSearchSupport.timed(liste = liste, step = "navn") {
                    klageLookupGateway
                        .getUserInfoForNavIdentList(
                            navIdentList = unknownIdents,
                        ).associate { it.navIdent to it.sammensattNavn }
                }
            }
        val fromBehandlinger = unknownIdents.map { SaksbehandlerView(navIdent = it, navn = names[it] ?: UKJENT_NAVN) }
        return (knownByIdent.values + fromBehandlinger).sortedWith(compareBy({ it.navn }, { it.navIdent }))
    }
}
