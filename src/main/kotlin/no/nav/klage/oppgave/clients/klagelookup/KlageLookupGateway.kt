package no.nav.klage.oppgave.clients.klagelookup

import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.oppgave.domain.person.Person
import no.nav.klage.oppgave.domain.representasjon.Fullmaktsforhold
import no.nav.klage.oppgave.domain.representasjon.Representasjonsforhold
import no.nav.klage.oppgave.domain.representasjon.Vergemaalsforhold
import no.nav.klage.oppgave.domain.saksbehandler.SaksbehandlerEnhet
import no.nav.klage.oppgave.domain.saksbehandler.SaksbehandlerEnheter
import no.nav.klage.oppgave.domain.saksbehandler.SaksbehandlerGroups
import no.nav.klage.oppgave.domain.saksbehandler.SaksbehandlerPersonligInfo
import no.nav.klage.oppgave.domain.saksbehandler.SaksbehandlerSluttdato
import no.nav.klage.oppgave.service.TilgangService
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.getTeamLogger
import org.springframework.stereotype.Service

@Service
class KlageLookupGateway(
    private val klageLookupClient: KlageLookupClient,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
        private val teamLogger = getTeamLogger()
    }

    fun getUserInfoForGivenNavIdent(navIdent: String): SaksbehandlerPersonligInfo {
        logger.debug("Getting user info for $navIdent from KlageLookup")
        val data = klageLookupClient.getUserInfo(navIdent = navIdent)
        return data.toSaksbehandlerPersonligInfo()
    }

    fun getSluttdatoForGivenNavIdent(navIdent: String): SaksbehandlerSluttdato {
        logger.debug("Getting sluttdato for $navIdent from KlageLookup")
        val data = klageLookupClient.getUserSluttdato(navIdent = navIdent)
        return data.toSaksbehandlerSluttdato()
    }

    fun getUserInfoForNavIdentList(navIdentList: List<String>): List<SaksbehandlerPersonligInfo> {
        logger.debug("Getting user info for $navIdentList from KlageLookup")
        val data = klageLookupClient.getUserInfoBatched(navIdentList = navIdentList)
        if (data.misses.isNotEmpty()) {
            logger.warn("Did not find user info for ${data.misses} from KlageLookup")
        }
        return data.hits.map { it.toSaksbehandlerPersonligInfo() }
    }

    /**
     * All enheter each user is a member of, as opposed to the single primary enhet in
     * [getUserInfoForNavIdentList]. Users we could not look up are left out of the result.
     */
    fun getEnheterForNavIdentList(navIdentList: List<String>): List<SaksbehandlerEnheter> {
        logger.debug("Getting enheter for {} from KlageLookup", navIdentList)
        val data = klageLookupClient.getEnheterBatched(navIdentList = navIdentList)
        if (data.misses.isNotEmpty()) {
            logger.warn("Did not find enheter for ${data.misses} from KlageLookup")
        }
        return data.hits.map { it.toSaksbehandlerEnheter() }
    }

    fun getSluttdatoForNavIdentList(navIdentList: List<String>): List<SaksbehandlerSluttdato> {
        logger.debug("Getting sluttdato for $navIdentList from KlageLookup")
        val data = klageLookupClient.getSluttdatoBatched(navIdentList = navIdentList)
        return data.toSaksbehandlerSluttdatoList()
    }

    fun getGroupsForGivenNavIdent(navIdent: String): SaksbehandlerGroups {
        logger.debug("Getting group memberships for $navIdent from KlageLookup")
        val data = klageLookupClient.getUserGroups(navIdent = navIdent)
        return data.toSaksbehandlerGroups()
    }

    /** Everyone with [enhetsnummer] as their enhet in Entra ID, not only saksbehandlere. */
    fun getUsersInEnhet(enhetsnummer: String): List<UserResponse> {
        logger.debug("Getting users in enhet {} from KlageLookup", enhetsnummer)
        return klageLookupClient.getUsersInEnhet(enhetsnummer = enhetsnummer).users
    }

    fun getUsersInGroup(azureGroup: AzureGroup): List<UserResponse> {
        logger.debug("Getting users in group $azureGroup from KlageLookup")
        val data = klageLookupClient.getUsersInGroup(azureGroup = azureGroup)
        return data.users
    }

    fun getAccess(
        /** fnr, dnr or aktorId */
        brukerId: String,
        navIdent: String? = null,
    ): TilgangService.Access =
        klageLookupClient.getAccess(
            brukerId = brukerId,
            navIdent = navIdent,
        )

    fun getPersongalleri(sak: Sak): List<String> = klageLookupClient.getPersongalleri(sak = sak).foedselsnummerList

    fun getPerson(fnr: String): Person = klageLookupClient.getPerson(fnr = fnr).toPerson()

    fun getPersonBulk(fnrList: List<String>): List<Person> {
        val response = klageLookupClient.getPersonBulk(fnrList = fnrList)
        if (response.misses.isNotEmpty()) {
            logger.warn("PDL did not return data for ${response.misses.size} of ${fnrList.size} requested fnr. See team-logs for details.")
            teamLogger.warn("PDL did not return data for the following fnr: ${response.misses.joinToString(", ")}")
        }
        return response.hits.map { it.toPerson() }
    }

    fun getFoedselsnummerFromIdent(ident: String): String = klageLookupClient.getFoedselsnummerFromIdent(ident = ident)

    fun getAktoerIdFromIdent(ident: String): String = klageLookupClient.getAktoerIdFromIdent(ident = ident)

    fun getRepresentasjonsforhold(ident: String): Representasjonsforhold {
        logger.debug("Getting representasjonsforhold for ident from KlageLookup")
        return klageLookupClient.getRepresentasjonsforhold(ident = ident).toRepresentasjonsforhold()
    }

    private fun RepresentasjonsforholdResponse.toRepresentasjonsforhold(): Representasjonsforhold =
        Representasjonsforhold(
            fullmakt = fullmakt.map { it.toFullmaktsforhold() },
            vergemaal = vergemaal.map { it.toVergemaalsforhold() },
        )

    private fun FullmaktsforholdResponse.toFullmaktsforhold(): Fullmaktsforhold =
        Fullmaktsforhold(
            fullmaktsgiver = fullmaktsgiver,
            fullmektig = fullmektig,
            leserettigheter = leserettigheter,
            skriverettigheter = skriverettigheter,
        )

    private fun VergemaalsforholdResponse.toVergemaalsforhold(): Vergemaalsforhold =
        Vergemaalsforhold(
            vergehaver = vergehaver,
            verge = verge,
            leserettigheter = leserettigheter,
            skriverettigheter = skriverettigheter,
        )

    private fun EnheterResponse.toSaksbehandlerEnheter(): SaksbehandlerEnheter =
        SaksbehandlerEnheter(
            navIdent = this.navIdent,
            enheter =
                this.enheter.map {
                    SaksbehandlerEnhet(
                        enhetId = it.enhetNr,
                        navn = it.enhetNavn,
                    )
                },
        )

    private fun ExtendedUserResponse.toSaksbehandlerPersonligInfo(): SaksbehandlerPersonligInfo =
        SaksbehandlerPersonligInfo(
            navIdent = this.navIdent,
            fornavn = this.fornavn,
            etternavn = this.etternavn,
            sammensattNavn = this.sammensattNavn,
            enhet =
                SaksbehandlerEnhet(
                    enhetId = this.enhet.enhetNr,
                    navn = this.enhet.enhetNavn,
                ),
        )

    private fun SluttdatoResponse.toSaksbehandlerSluttdato(): SaksbehandlerSluttdato =
        SaksbehandlerSluttdato(
            navIdent = this.navIdent,
            sluttdato = this.sluttdato,
        )

    private fun BatchedSluttdatoResponse.toSaksbehandlerSluttdatoList(): List<SaksbehandlerSluttdato> {
        val resultList = mutableListOf<SaksbehandlerSluttdato>()
        hits.forEach {
            resultList.add(
                SaksbehandlerSluttdato(
                    navIdent = it.navIdent,
                    sluttdato = it.sluttdato,
                ),
            )
        }
        misses.forEach {
            resultList.add(
                SaksbehandlerSluttdato(
                    navIdent = it,
                    sluttdato = null,
                ),
            )
        }
        return resultList
    }

    private fun GroupsResponse.toSaksbehandlerGroups(): SaksbehandlerGroups =
        SaksbehandlerGroups(
            groups =
                this.groupIds.mapNotNull { groupId ->
                    try {
                        AzureGroup.of(groupId)
                    } catch (_: IllegalArgumentException) {
                        logger.warn("No AzureGroup with id {} exists, skipping group from KlageLookup", groupId)
                        null
                    }
                },
        )

    private fun PersonResponse.toPerson(): Person =
        Person(
            foedselsnr = foedselsnr,
            fornavn = fornavn,
            mellomnavn = mellomnavn,
            etternavn = etternavn,
            sammensattNavn = sammensattNavn,
            kjoenn = kjoenn,
            doed = doed,
            strengtFortrolig = strengtFortrolig,
            strengtFortroligUtland = strengtFortroligUtland,
            fortrolig = fortrolig,
            egenAnsatt = egenAnsatt,
            vergemaalEllerFremtidsfullmakt = vergemaalEllerFremtidsfullmakt,
            sikkerhetstiltak = sikkerhetstiltak?.toSikkerhetstiltak(),
            falskId = falskId,
        )

    private fun PersonResponse.SikkerhetstiltakResponse.toSikkerhetstiltak(): Person.Sikkerhetstiltak =
        Person.Sikkerhetstiltak(
            tiltakstype = Person.Sikkerhetstiltak.Tiltakstype.valueOf(tiltakstype),
            beskrivelse = beskrivelse,
            gyldigFraOgMed = gyldigFraOgMed,
            gyldigTilOgMed = gyldigTilOgMed,
        )

    fun getAddressForPerson(fnr: String): PostadresseResponse? {
        val response = klageLookupClient.getPostadresse(ident = fnr)
        return response
    }
}
