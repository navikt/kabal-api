package no.nav.klage.oppgave.clients.klagelookup

import no.nav.klage.auth.AzureTokenType
import no.nav.klage.kodeverk.AzureGroup
import no.nav.klage.oppgave.exceptions.GroupNotFoundException
import no.nav.klage.oppgave.exceptions.UserNotFoundException
import no.nav.klage.oppgave.service.TilgangService
import no.nav.klage.oppgave.util.TokenUtil
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.getSecureLogger
import no.nav.klage.oppgave.util.logErrorResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.resilience.annotation.Retryable
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientResponseException
import org.springframework.web.reactive.function.client.bodyToMono
import reactor.core.publisher.Mono

@Component
class KlageLookupClient(
    private val klageLookupWebClient: WebClient,
    private val tokenUtil: TokenUtil,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
        private val teamLogger = getSecureLogger()
    }

    @Retryable
    fun getAccess(
        /** fnr, dnr or aktorId */
        brukerId: String,
        navIdent: String?,
    ): TilgangService.Access =
        runWithTimingAndLogging {
            val token =
                if (navIdent != null) {
                    "Bearer ${tokenUtil.getAppAccessTokenWithKlageLookupScope()}"
                } else {
                    "Bearer ${tokenUtil.getSaksbehandlerAccessTokenWithKlageLookupScope()}"
                }

            val accessRequest =
                AccessRequest(
                    brukerId = brukerId,
                    navIdent = navIdent,
                    sak = null,
                )

            klageLookupWebClient
                .post()
                .uri("/access-to-person")
                .bodyValue(accessRequest)
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).retrieve()
                .onStatus(HttpStatusCode::isError) { response ->
                    logErrorResponse(
                        response = response,
                        functionName = ::getAccess.name,
                        classLogger = logger,
                    )
                }.bodyToMono<TilgangService.Access>()
                .block() ?: throw RuntimeException("Could not get access")
        }

    @Retryable(
        excludes = [UserNotFoundException::class],
    )
    fun getUserInfo(navIdent: String): ExtendedUserResponse =
        runWithTimingAndLogging {
            val token = getCorrectBearerToken()
            klageLookupWebClient
                .get()
                .uri("/users/$navIdent")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).exchangeToMono { response ->
                    if (response.statusCode().value() == 404) {
                        logger.debug("User $navIdent not found")
                        Mono.error(UserNotFoundException("User $navIdent not found"))
                    } else if (response.statusCode().isError) {
                        logErrorResponse(
                            response = response,
                            functionName = ::getUserInfo.name,
                            classLogger = logger,
                        )
                        response.createError()
                    } else {
                        response.bodyToMono<ExtendedUserResponse>()
                    }
                }.block() ?: throw RuntimeException("Could not get user info for $navIdent")
        }

    @Retryable(
        excludes = [UserNotFoundException::class],
    )
    fun getUserSluttdato(navIdent: String): SluttdatoResponse =
        runWithTimingAndLogging {
            val token = getCorrectBearerToken()
            klageLookupWebClient
                .get()
                .uri("/users/$navIdent/sluttdato")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).exchangeToMono { response ->
                    if (response.statusCode().value() == 404) {
                        logger.debug("User $navIdent not found")
                        Mono.error(UserNotFoundException("User $navIdent not found"))
                    } else if (response.statusCode().isError) {
                        logErrorResponse(
                            response = response,
                            functionName = ::getUserSluttdato.name,
                            classLogger = logger,
                        )
                        response.createError()
                    } else {
                        response.bodyToMono<SluttdatoResponse>()
                    }
                }.block() ?: throw RuntimeException("Could not get sluttdato for $navIdent")
        }

    @Retryable
    fun getUserInfoBatched(navIdentList: List<String>): ExtendedUsersResponse =
        runWithTimingAndLogging {
            val token = getCorrectBearerToken()
            klageLookupWebClient
                .post()
                .uri("/users")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(
                    BatchedUserRequest(
                        navIdentList = navIdentList,
                    ),
                ).exchangeToMono { response ->
                    if (response.statusCode().isError) {
                        logErrorResponse(
                            response = response,
                            functionName = ::getUserInfoBatched.name,
                            classLogger = logger,
                        )
                        response.createError()
                    } else {
                        response.bodyToMono<ExtendedUsersResponse>()
                    }
                }.block() ?: throw RuntimeException("Could not get user info for input $navIdentList")
        }

    @Retryable
    fun getSluttdatoBatched(navIdentList: List<String>): BatchedSluttdatoResponse =
        runWithTimingAndLogging {
            val token = getCorrectBearerToken()
            klageLookupWebClient
                .post()
                .uri("/users/sluttdato")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(
                    BatchedUserRequest(
                        navIdentList = navIdentList,
                    ),
                ).exchangeToMono { response ->
                    if (response.statusCode().isError) {
                        logErrorResponse(
                            response = response,
                            functionName = ::getSluttdatoBatched.name,
                            classLogger = logger,
                        )
                        response.createError()
                    } else {
                        response.bodyToMono<BatchedSluttdatoResponse>()
                    }
                }.block() ?: throw RuntimeException("Could not get sluttdato for input $navIdentList")
        }

    @Retryable
    fun getEnheterBatched(navIdentList: List<String>): BatchedEnheterResponse =
        runWithTimingAndLogging {
            val token = getCorrectBearerToken()
            klageLookupWebClient
                .post()
                .uri("/users/enheter")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(
                    BatchedUserRequest(
                        navIdentList = navIdentList,
                    ),
                ).exchangeToMono { response ->
                    if (response.statusCode().isError) {
                        logErrorResponse(
                            response = response,
                            functionName = ::getEnheterBatched.name,
                            classLogger = logger,
                        )
                        response.createError()
                    } else {
                        response.bodyToMono<BatchedEnheterResponse>()
                    }
                }.block() ?: throw RuntimeException("Could not get enheter for input $navIdentList")
        }

    @Retryable(
        excludes = [UserNotFoundException::class],
    )
    fun getUserGroups(navIdent: String): GroupsResponse =
        runWithTimingAndLogging {
            val token = getCorrectBearerToken()
            klageLookupWebClient
                .get()
                .uri("/users/$navIdent/groups")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).exchangeToMono { response ->
                    if (response.statusCode().value() == 404) {
                        logger.debug("User $navIdent not found")
                        Mono.error(UserNotFoundException("User $navIdent not found"))
                    } else if (response.statusCode().isError) {
                        logErrorResponse(
                            response = response,
                            functionName = ::getUserGroups.name,
                            classLogger = logger,
                        )
                        response.createError()
                    } else {
                        response.bodyToMono<GroupsResponse>()
                    }
                }.block() ?: throw RuntimeException("Could not get user groups for navIdent $navIdent")
        }

    @Retryable
    fun getUsersInEnhet(enhetsnummer: String): UsersResponse =
        runWithTimingAndLogging {
            val token = getCorrectBearerToken()
            klageLookupWebClient
                .get()
                .uri("/enheter/{enhetsnummer}/users", enhetsnummer)
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).retrieve()
                .onStatus(HttpStatusCode::isError) { response ->
                    logErrorResponse(
                        response = response,
                        functionName = ::getUsersInEnhet.name,
                        classLogger = logger,
                    )
                }.bodyToMono<UsersResponse>()
                .block() ?: throw RuntimeException("Could not get users in enhet $enhetsnummer")
        }

    @Retryable(
        excludes = [GroupNotFoundException::class],
    )
    fun getUsersInGroup(azureGroup: AzureGroup): UsersResponse =
        runWithTimingAndLogging {
            val token = getCorrectBearerToken()
            klageLookupWebClient
                .get()
                .uri("/groups/${azureGroup.id}/users")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).exchangeToMono { response ->
                    if (response.statusCode().value() == 404) {
                        logger.debug("Group $azureGroup not found")
                        Mono.error(GroupNotFoundException("Group $azureGroup not found"))
                    } else if (response.statusCode().isError) {
                        logErrorResponse(
                            response = response,
                            functionName = ::getUsersInGroup.name,
                            classLogger = logger,
                        )
                        response.createError()
                    } else {
                        response.bodyToMono<UsersResponse>()
                    }
                }.block() ?: throw RuntimeException("Could not get users information for azureGroup $azureGroup")
        }

    @Retryable(excludes = [WebClientResponseException.NotFound::class])
    fun getPerson(fnr: String): PersonResponse =
        runWithTimingAndLogging {
            klageLookupWebClient
                .post()
                .uri("/person")
                .bodyValue(
                    GetPersonRequest(
                        fnr = fnr,
                    ),
                ).header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer ${tokenUtil.getAppAccessTokenWithKlageLookupScope()}",
                ).retrieve()
                .onStatus(HttpStatusCode::isError) { response ->
                    logErrorResponse(
                        response = response,
                        functionName = ::getPerson.name,
                        classLogger = logger,
                    )
                }.bodyToMono<PersonResponse>()
                .block() ?: throw RuntimeException("Could not get person. Response was null.")
        }

    @Retryable
    fun getPersonBulk(fnrList: List<String>): PersonBulkResponse =
        runWithTimingAndLogging {
            klageLookupWebClient
                .post()
                .uri("/person-bulk")
                .bodyValue(
                    GetPersonBulkRequest(
                        fnrList = fnrList,
                    ),
                ).header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer ${tokenUtil.getAppAccessTokenWithKlageLookupScope()}",
                ).retrieve()
                .onStatus(HttpStatusCode::isError) { response ->
                    logErrorResponse(
                        response = response,
                        functionName = ::getPersonBulk.name,
                        classLogger = logger,
                    )
                }.bodyToMono<PersonBulkResponse>()
                .block() ?: throw RuntimeException("Could not get person-bulk. Response was null.")
        }

    @Retryable
    fun getPersongalleri(sak: Sak): PersongalleriResponse =
        runWithTimingAndLogging {
            klageLookupWebClient
                .post()
                .uri("/persongalleri")
                .bodyValue(sak)
                .header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer ${tokenUtil.getAppAccessTokenWithKlageLookupScope()}",
                ).retrieve()
                .onStatus(HttpStatusCode::isError) { response ->
                    logErrorResponse(
                        response = response,
                        functionName = ::getPersongalleri.name,
                        classLogger = logger,
                    )
                }.bodyToMono<PersongalleriResponse>()
                .block() ?: throw RuntimeException("Could not get persongalleri. Response was null.")
        }

    @Retryable
    fun getFoedselsnummerFromIdent(ident: String): String =
        runWithTimingAndLogging {
            klageLookupWebClient
                .post()
                .uri("/foedselsnummer")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer ${tokenUtil.getAppAccessTokenWithKlageLookupScope()}",
                ).bodyValue(IdentRequest(ident = ident))
                .retrieve()
                .onStatus(HttpStatusCode::isError) { response ->
                    logErrorResponse(
                        response = response,
                        functionName = ::getFoedselsnummerFromIdent.name,
                        classLogger = logger,
                    )
                }.bodyToMono<FnrResponse>()
                .block()
                ?.fnr ?: throw RuntimeException("Could not get fødselsnummer from ident. Response was null.")
        }

    @Retryable
    fun getAktoerIdFromIdent(ident: String): String =
        runWithTimingAndLogging {
            klageLookupWebClient
                .post()
                .uri("/aktoerid")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer ${tokenUtil.getAppAccessTokenWithKlageLookupScope()}",
                ).bodyValue(IdentRequest(ident = ident))
                .retrieve()
                .onStatus(HttpStatusCode::isError) { response ->
                    logErrorResponse(
                        response = response,
                        functionName = ::getAktoerIdFromIdent.name,
                        classLogger = logger,
                    )
                }.bodyToMono<AktoerIdResponse>()
                .block()
                ?.aktoerId ?: throw RuntimeException("Could not get aktoerId from ident. Response was null.")
        }

    @Retryable
    fun getRepresentasjonsforhold(ident: String): RepresentasjonsforholdResponse =
        runWithTimingAndLogging {
            val token = getCorrectBearerToken()
            klageLookupWebClient
                .post()
                .uri("/internal/representasjon/representasjonsforhold")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(IdentRequest(ident = ident))
                .exchangeToMono { response ->
                    if (response.statusCode().isError) {
                        logErrorResponse(
                            response = response,
                            functionName = ::getRepresentasjonsforhold.name,
                            classLogger = logger,
                        )
                        response.createError()
                    } else {
                        response.bodyToMono<RepresentasjonsforholdResponse>()
                    }
                }.block() ?: throw RuntimeException("Could not get representasjonsforhold. Response was null.")
        }

    @Retryable
    fun getPostadresse(ident: String): PostadresseResponse? {
        val token = getCorrectBearerToken()
        return runWithTimingAndLogging {
            klageLookupWebClient
                .post()
                .uri("/postadresse")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    token,
                ).bodyValue(IdentRequest(ident = ident))
                .retrieve()
                .onStatus(HttpStatusCode::isError) { response ->
                    response.bodyToMono(String::class.java).flatMap {
                        val errorString = "Got ${response.statusCode()} when requesting ${::getPostadresse.name}"
                        // Debug is enough because this is not always an error
                        logger.debug("$errorString. See team-logs for more details.")
                        teamLogger.warn("$errorString - response body: '$it'")
                        Mono.error(RuntimeException(errorString))
                    }
                }.bodyToMono<PostadresseResponse>()
                .onErrorResume { Mono.empty() }
                .block()
        }
    }

    private fun <T> runWithTimingAndLogging(block: () -> T): T {
        val start = System.currentTimeMillis()
        try {
            return block.invoke()
        } finally {
            val end = System.currentTimeMillis()
            logger.debug("Time it took to call klage-lookup: ${end - start} millis")
        }
    }

    private fun getCorrectBearerToken(): String =
        when (tokenUtil.getCurrentTokenType()) {
            AzureTokenType.OBO -> "Bearer ${tokenUtil.getSaksbehandlerAccessTokenWithKlageLookupScope()}"
            AzureTokenType.CC, AzureTokenType.UNAUTHENTICATED -> "Bearer ${tokenUtil.getAppAccessTokenWithKlageLookupScope()}"
        }
}
