package no.nav.klage.search.api.controller

import jakarta.servlet.http.HttpServletRequest
import no.nav.klage.auth.AzureTokenType
import no.nav.klage.oppgave.api.view.BehandlingerListResponse
import no.nav.klage.oppgave.exceptions.MissingTilgangException
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.logMethodDetails
import no.nav.klage.search.api.view.Rekkefoelge
import no.nav.klage.search.api.view.Sortering
import no.nav.klage.search.service.OppgaveListe
import no.nav.klage.search.service.OppgaveSearch
import no.nav.klage.search.service.OppgaveSearchComparisonService
import org.slf4j.Logger

/** Access depends on the saksbehandler's ident, groups and innstillinger, so a machine token is never enough. */
internal fun TokenUtil.requireInnloggetSaksbehandler(
    methodName: String,
    logger: Logger,
) {
    if (getCurrentTokenType() != AzureTokenType.OBO) {
        throw MissingTilgangException("Oppgavelister krever innlogget saksbehandler.")
    }
    logMethodDetails(
        methodName = methodName,
        innloggetIdent = getIdent(),
        logger = logger,
    )
}

private val ENHET_REGEX = Regex("^\\d{4}$")

/** Throws IllegalArgumentException (400), so the path variable never reaches a query or another service unchecked. */
internal fun requireEnhet(enhet: String) {
    require(enhet.matches(ENHET_REGEX)) { "Ugyldig enhet" }
}

/**
 * Compares [search] with the same [path] in kabal-search, with the request's own query parameters, and returns the response.
 * TODO(kabal-search-sammenligning): erstatt med search.response i hvert endepunkt, og fjern request-parameteren.
 */
@Suppress("LongParameterList")
internal fun OppgaveSearchComparisonService.compared(
    search: OppgaveSearch,
    liste: OppgaveListe,
    path: String,
    request: HttpServletRequest,
    sortering: Sortering,
    rekkefoelge: Rekkefoelge?,
): BehandlingerListResponse {
    compareBehandlinger(
        liste = liste,
        path = path,
        query = request.parameterMap.mapValues { (_, values) -> values.toList() },
        search = search,
        sortering = sortering,
        rekkefoelge = rekkefoelge,
    )
    return search.response
}
