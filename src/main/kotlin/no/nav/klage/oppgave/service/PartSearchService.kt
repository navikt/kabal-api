package no.nav.klage.oppgave.service

import no.nav.klage.kodeverk.PartIdType
import no.nav.klage.kodeverk.Tema
import no.nav.klage.oppgave.api.mapper.BehandlingMapper
import no.nav.klage.oppgave.api.view.BehandlingDetaljerView
import no.nav.klage.oppgave.clients.ereg.EregClient
import no.nav.klage.oppgave.clients.klagelookup.KlageLookupGateway
import no.nav.klage.oppgave.clients.klagelookup.PostadresseResponse
import no.nav.klage.oppgave.clients.krrproxy.KrrProxyClient
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.getPartIdFromIdentifikator
import org.springframework.resilience.annotation.Retryable
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClientResponseException

@Service
class PartSearchService(
    private val eregClient: EregClient,
    private val personService: PersonService,
    private val tilgangService: TilgangService,
    private val behandlingMapper: BehandlingMapper,
    private val krrProxyClient: KrrProxyClient,
    private val klageLookupGateway: KlageLookupGateway,
    private val dokDistKanalService: DokDistKanalService,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }

    fun searchPart(
        identifikator: String,
        systemUserContext: Boolean = false,
    ): BehandlingDetaljerView.SearchPartView =
        when (getPartIdFromIdentifikator(identifikator).type) {
            PartIdType.PERSON -> {
                if (systemUserContext || tilgangService.getSaksbehandlerAccessToPerson(identifikator).access) {
                    val person = personService.getPerson(fnr = identifikator)
                    val krrInfo =
                        if (systemUserContext) {
                            krrProxyClient.getDigitalKontaktinformasjonForFnrAppAccess(identifikator)
                        } else {
                            krrProxyClient.getDigitalKontaktinformasjonForFnrOnBehalfOf(identifikator)
                        }
                    BehandlingDetaljerView.SearchPartView(
                        identifikator = person.foedselsnr,
                        name = person.sammensattNavn,
                        type = BehandlingDetaljerView.IdType.FNR,
                        available = person.doed == null,
                        language = krrInfo?.spraak,
                        statusList = behandlingMapper.getStatusList(person, krrInfo),
                        address = klageLookupGateway.getAddressForPerson(fnr = person.foedselsnr)?.getViewAddress(),
                    )
                } else {
                    val access = tilgangService.getSaksbehandlerAccessToPerson(identifikator)
                    logger.warn("Saksbehandler does not have access to view person due to: {}", access.reason)
                    throw MissingTilgangException(access.reason)
                }
            }

            PartIdType.VIRKSOMHET -> {
                val organisasjon = eregClient.hentNoekkelInformasjonOmOrganisasjon(identifikator)
                BehandlingDetaljerView.SearchPartView(
                    identifikator = organisasjon.organisasjonsnummer,
                    name = organisasjon.navn.sammensattnavn,
                    type = BehandlingDetaljerView.IdType.ORGNR,
                    available = organisasjon.isActive(),
                    language = null,
                    statusList = behandlingMapper.getStatusList(organisasjon),
                    address = behandlingMapper.getAddress(organisasjon),
                )
            }
        }

    @Retryable(
        excludes = [
            WebClientResponseException.NotFound::class,
            MissingTilgangException::class,
        ],
    )
    fun searchPartWithUtsendingskanal(
        identifikator: String,
        systemUserContext: Boolean = false,
        sakenGjelderId: String,
        tema: Tema,
        systemContext: Boolean,
    ): BehandlingDetaljerView.SearchPartViewWithUtsendingskanal =
        when (getPartIdFromIdentifikator(identifikator).type) {
            PartIdType.PERSON -> {
                if (systemUserContext || tilgangService.getSaksbehandlerAccessToPerson(identifikator).access) {
                    val person = personService.getPerson(fnr = identifikator)
                    val krrInfo =
                        if (systemUserContext) {
                            krrProxyClient.getDigitalKontaktinformasjonForFnrAppAccess(identifikator)
                        } else {
                            krrProxyClient.getDigitalKontaktinformasjonForFnrOnBehalfOf(identifikator)
                        }
                    BehandlingDetaljerView.SearchPartViewWithUtsendingskanal(
                        identifikator = person.foedselsnr,
                        name = person.sammensattNavn,
                        type = BehandlingDetaljerView.IdType.FNR,
                        available = person.doed == null,
                        language = krrInfo?.spraak,
                        statusList = behandlingMapper.getStatusList(person, krrInfo),
                        address = klageLookupGateway.getAddressForPerson(fnr = person.foedselsnr)?.getViewAddress(),
                        utsendingskanal =
                            dokDistKanalService.getUtsendingskanal(
                                mottakerId = identifikator,
                                brukerId = sakenGjelderId,
                                tema = tema,
                                saksbehandlerContext = !systemContext,
                            ),
                    )
                } else {
                    val access = tilgangService.getSaksbehandlerAccessToPerson(identifikator)
                    logger.warn("Saksbehandler does not have access to view person due to: {}", access.reason)
                    throw MissingTilgangException(access.reason)
                }
            }

            PartIdType.VIRKSOMHET -> {
                val organisasjon = eregClient.hentNoekkelInformasjonOmOrganisasjon(identifikator)
                BehandlingDetaljerView.SearchPartViewWithUtsendingskanal(
                    identifikator = organisasjon.organisasjonsnummer,
                    name = organisasjon.navn.sammensattnavn,
                    type = BehandlingDetaljerView.IdType.ORGNR,
                    available = organisasjon.isActive(),
                    language = null,
                    statusList = behandlingMapper.getStatusList(organisasjon),
                    address = behandlingMapper.getAddress(organisasjon),
                    utsendingskanal =
                        dokDistKanalService.getUtsendingskanal(
                            mottakerId = identifikator,
                            brukerId = sakenGjelderId,
                            tema = tema,
                            saksbehandlerContext = !systemContext,
                        ),
                )
            }
        }

    fun searchPerson(
        identifikator: String,
        systemUserContext: Boolean = false,
    ): BehandlingDetaljerView.SearchPersonView =
        when (getPartIdFromIdentifikator(identifikator).type) {
            PartIdType.PERSON -> {
                if (systemUserContext || tilgangService.getSaksbehandlerAccessToPerson(identifikator).access) {
                    val person = personService.getPerson(fnr = identifikator)
                    val krrInfo = krrProxyClient.getDigitalKontaktinformasjonForFnrOnBehalfOf(identifikator)
                    BehandlingDetaljerView.SearchPersonView(
                        identifikator = person.foedselsnr,
                        name = person.sammensattNavn,
                        type = BehandlingDetaljerView.IdType.FNR,
                        available = person.doed == null,
                        sex =
                            person.kjoenn?.let { BehandlingDetaljerView.Sex.valueOf(it) }
                                ?: BehandlingDetaljerView.Sex.UKJENT,
                        language = krrInfo?.spraak,
                        statusList = behandlingMapper.getStatusList(person, krrInfo),
                        address = klageLookupGateway.getAddressForPerson(fnr = person.foedselsnr)?.getViewAddress(),
                    )
                } else {
                    val access = tilgangService.getSaksbehandlerAccessToPerson(identifikator)
                    logger.warn("Saksbehandler does not have access to view person due to: {}", access.reason)
                    throw MissingTilgangException(access.reason)
                }
            }

            else -> {
                throw RuntimeException(
                    "Invalid part type: " +
                        getPartIdFromIdentifikator(
                            identifikator,
                        ).type,
                )
            }
        }

    private fun PostadresseResponse.getViewAddress(): BehandlingDetaljerView.Address =
        BehandlingDetaljerView.Address(
            adresselinje1 = adresse?.adresselinje1 ?: "Mangler",
            adresselinje2 = adresse?.adresselinje2,
            adresselinje3 = adresse?.adresselinje3,
            landkode = adresse?.landkode ?: "Mangler",
            postnummer = adresse?.postnummer,
            poststed = adresse?.poststed ?: "Mangler",
        )
}
