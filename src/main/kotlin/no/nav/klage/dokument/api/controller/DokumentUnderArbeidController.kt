package no.nav.klage.dokument.api.controller

import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import no.nav.klage.dokument.api.view.AvsenderInput
import no.nav.klage.dokument.api.view.DatoMottattInput
import no.nav.klage.dokument.api.view.DocumentCompleted
import no.nav.klage.dokument.api.view.DocumentModified
import no.nav.klage.dokument.api.view.DocumentValidationResponse
import no.nav.klage.dokument.api.view.DokumentTitleInput
import no.nav.klage.dokument.api.view.DokumentTypeInput
import no.nav.klage.dokument.api.view.DokumentView
import no.nav.klage.dokument.api.view.DokumentViewWithList
import no.nav.klage.dokument.api.view.InngaaendeKanalInput
import no.nav.klage.dokument.api.view.JournalfoerteDokumenterInput
import no.nav.klage.dokument.api.view.JournalfoerteDokumenterResponse
import no.nav.klage.dokument.api.view.LanguageInput
import no.nav.klage.dokument.api.view.MottakerInput
import no.nav.klage.dokument.api.view.OptionalParentDokumentIdInput
import no.nav.klage.dokument.domain.dokumenterunderarbeid.Language
import no.nav.klage.dokument.service.DokumentUnderArbeidService
import no.nav.klage.kodeverk.DokumentType
import no.nav.klage.oppgave.api.view.DokumentReferanse
import no.nav.klage.oppgave.api.view.DokumentUnderArbeidMetadata
import no.nav.klage.oppgave.service.InnloggetSaksbehandlerService
import no.nav.klage.oppgave.util.buildFilename
import no.nav.klage.oppgave.util.contentDispositionHeaderValue
import no.nav.klage.oppgave.util.getLogger
import no.nav.klage.oppgave.util.getResourceThatWillBeDeleted
import no.nav.klage.oppgave.util.logMethodDetails
import org.springframework.core.io.Resource
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.ModelAndView
import java.util.UUID

@RestController
@Tag(name = "kabal-api-dokumenter")
@RequestMapping("/behandlinger/{behandlingId}/dokumenter")
class DokumentUnderArbeidController(
    private val dokumentUnderArbeidService: DokumentUnderArbeidService,
    private val innloggetSaksbehandlerService: InnloggetSaksbehandlerService,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }

    @GetMapping
    fun findDokumenter(
        @PathVariable("behandlingId") behandlingId: UUID,
    ): List<DokumentView> = dokumentUnderArbeidService.getDokumenterUnderArbeidViewList(behandlingId = behandlingId)

    @PostMapping("/fil")
    fun createAndUploadDokument(
        @PathVariable("behandlingId") behandlingId: UUID,
        request: HttpServletRequest,
    ): DokumentView {
        logger.debug("Kall mottatt på createAndUploadDokument")

        return dokumentUnderArbeidService.createOpplastetDokumentUnderArbeid(
            behandlingId = behandlingId,
            innloggetIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
            uploadRequest = request,
        )
    }

    @PostMapping("/journalfoertedokumenter")
    fun addJournalfoerteDokumenterAsVedlegg(
        @PathVariable("behandlingId") behandlingId: UUID,
        @RequestBody input: JournalfoerteDokumenterInput,
    ): JournalfoerteDokumenterResponse {
        logger.debug("Kall mottatt på addJournalfoerteDokumenterAsVedlegg")
        return dokumentUnderArbeidService.addJournalfoerteDokumenterAsVedlegg(
            behandlingId = behandlingId,
            journalfoerteDokumenterInput = input,
            innloggetIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
        )
    }

    @PutMapping("/{dokumentId}/dokumenttype")
    fun endreDokumentType(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
        @RequestBody input: DokumentTypeInput,
    ): DocumentModified =
        DocumentModified(
            modified =
                dokumentUnderArbeidService
                    .updateDokumentType(
                        behandlingId = behandlingId,
                        dokumentId = dokumentId,
                        newDokumentType = DokumentType.of(input.dokumentTypeId),
                        innloggetIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
                    ).modified,
        )

    @PutMapping("/{dokumentId}/datomottatt")
    fun setDatoMottatt(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
        @RequestBody input: DatoMottattInput,
    ): DocumentModified =
        DocumentModified(
            modified =
                dokumentUnderArbeidService
                    .updateDatoMottatt(
                        behandlingId = behandlingId,
                        dokumentId = dokumentId,
                        datoMottatt = input.datoMottatt,
                        innloggetIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
                    ).modified,
        )

    @PutMapping("/{dokumentId}/inngaaendekanal")
    fun setInngaaendeKanal(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
        @RequestBody input: InngaaendeKanalInput,
    ): DocumentModified =
        DocumentModified(
            modified =
                dokumentUnderArbeidService
                    .updateInngaaendeKanal(
                        behandlingId = behandlingId,
                        dokumentId = dokumentId,
                        inngaaendeKanal = input.kanal,
                        innloggetIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
                    ).modified,
        )

    @PutMapping("/{dokumentId}/avsender")
    fun setAvsender(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
        @RequestBody input: AvsenderInput,
    ): DocumentModified =
        DocumentModified(
            modified =
                dokumentUnderArbeidService
                    .updateAvsender(
                        behandlingId = behandlingId,
                        dokumentId = dokumentId,
                        avsenderInput = input,
                        innloggetIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
                    ).modified,
        )

    @PutMapping("/{dokumentId}/mottakere")
    fun setMottakere(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
        @RequestBody input: MottakerInput,
    ): DocumentModified =
        DocumentModified(
            modified =
                dokumentUnderArbeidService
                    .updateMottakere(
                        behandlingId = behandlingId,
                        dokumentId = dokumentId,
                        mottakerInput = input,
                        utfoerendeIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
                        systemContext = false,
                    ).modified,
        )

    @ResponseBody
    @GetMapping("/{dokumentId}/pdf", "/{dokumentId}/pdf/{download}")
    fun getPdf(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
        @PathVariable(value = "download", required = false) download: String?,
        @RequestParam(
            value = "format",
            required = false,
            defaultValue = "ARKIV",
        ) variantFormat: DokumentReferanse.Variant.Format = DokumentReferanse.Variant.Format.ARKIV,
    ): Any {
        logger.debug("Kall mottatt på getPdf for {}", dokumentId)

        val contentDisposition = if (download != null) "attachment" else "inline"

        val (title, resourceOrUrl, mediaType) =
            dokumentUnderArbeidService.getFysiskDokumentAsResourceOrUrl(
                behandlingId = behandlingId,
                dokumentId = dokumentId,
                variantFormat = variantFormat,
                innloggetIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
                contentDisposition = contentDisposition,
            )

        return if (resourceOrUrl is Resource) {
            val filename = buildFilename(title = title, mediaType = mediaType ?: MediaType.APPLICATION_PDF)

            ResponseEntity
                .ok()
                .headers(
                    HttpHeaders().apply {
                        contentType = mediaType
                        add(
                            HttpHeaders.CONTENT_DISPOSITION,
                            contentDispositionHeaderValue(filename = filename, inline = download == null),
                        )
                    },
                ).contentLength(resourceOrUrl.contentLength())
                .body(getResourceThatWillBeDeleted(resourceOrUrl))
        } else {
            ModelAndView("redirect:$resourceOrUrl")
        }
    }

    @GetMapping("/{dokumentId}/title")
    fun getTitle(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
    ): DokumentUnderArbeidMetadata {
        logger.debug("Kall mottatt på getMetadata for {}", dokumentId)

        return DokumentUnderArbeidMetadata(
            behandlingId = behandlingId,
            documentId = dokumentId,
            title =
                dokumentUnderArbeidService.getDokumentUnderArbeidTitle(
                    behandlingId = behandlingId,
                    dokumentId = dokumentId,
                ),
        )
    }

    @GetMapping("/{dokumentId}")
    fun getDokument(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
    ): DokumentView {
        logger.debug("Kall mottatt på getDokument for {}", dokumentId)

        return dokumentUnderArbeidService.getDokumentUnderArbeidView(
            dokumentUnderArbeidId = dokumentId,
            behandlingId = behandlingId,
        )
    }

    @GetMapping("/{dokumentId}/vedleggsoversikt")
    fun getMetadataForInnholdsfortegnelse(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
    ): DokumentUnderArbeidMetadata {
        logger.debug("Kall mottatt på getMetadataForInnholdsfortegnelse for {}", dokumentId)

        return dokumentUnderArbeidService.getInnholdsfortegnelseMetadata(
            behandlingId = behandlingId,
            dokumentId = dokumentId,
        )
    }

    @GetMapping("/{hoveddokumentId}/vedleggsoversikt/pdf")
    @ResponseBody
    fun getInnholdsfortegnelsePdf(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("hoveddokumentId") hoveddokumentId: UUID,
    ): ResponseEntity<ByteArray> {
        logger.debug("Kall mottatt på getInnholdsfortegnelsePdf for {}", hoveddokumentId)
        return dokumentUnderArbeidService.getInnholdsfortegnelseAsFysiskDokument(
            behandlingId = behandlingId,
            hoveddokumentId = hoveddokumentId,
            innloggetIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
        )
    }

    @DeleteMapping("/{dokumentId}")
    fun deleteDokument(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
    ) {
        logger.debug("Kall mottatt på deleteDokument for {}", dokumentId)
        dokumentUnderArbeidService.slettDokument(
            dokumentId = dokumentId,
            innloggetIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
        )
    }

    @PutMapping("/{dokumentId}/parent")
    fun kobleEllerFrikobleVedlegg(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") persistentDokumentId: UUID,
        @RequestBody input: OptionalParentDokumentIdInput,
    ): DokumentViewWithList {
        logger.debug("Kall mottatt på kobleEllerFrikobleVedlegg for {}", persistentDokumentId)
        try {
            return dokumentUnderArbeidService.kobleEllerFrikobleVedlegg(
                behandlingId = behandlingId,
                persistentDokumentId = persistentDokumentId,
                optionalParentDocumentId = input.dokumentId,
            )
        } catch (e: Exception) {
            logger.error("Feilet under kobling av dokument $persistentDokumentId med ${input.dokumentId}", e)
            throw e
        }
    }

    @PostMapping("/{dokumentid}/ferdigstill")
    fun idempotentOpprettOgFerdigstillDokumentEnhetFraHovedDokument(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentid") dokumentId: UUID,
    ): DocumentCompleted {
        val ident = innloggetSaksbehandlerService.getInnloggetIdent()

        return dokumentUnderArbeidService.ferdigstillHoveddokument(
            dokumentId = dokumentId,
            utfoerendeIdent = ident,
        )
    }

    @GetMapping("/{dokumentid}/validate")
    fun validateDokument(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentid") dokumentId: UUID,
    ): List<DocumentValidationResponse> {
        // Only called for hoveddokumenter
        return dokumentUnderArbeidService.validateDokumentUnderArbeidAndVedlegg(
            behandlingId = behandlingId,
            dokumentUnderArbeidId = dokumentId,
        )
    }

    @PutMapping("/{dokumentid}/tittel")
    fun changeDocumentTitle(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentid") dokumentId: UUID,
        @RequestBody input: DokumentTitleInput,
    ): DocumentModified {
        val ident = innloggetSaksbehandlerService.getInnloggetIdent()
        return DocumentModified(
            modified =
                dokumentUnderArbeidService
                    .updateDokumentTitle(
                        dokumentId = dokumentId,
                        dokumentTitle = input.title,
                        innloggetIdent = ident,
                    ).modified,
        )
    }

    @PutMapping("/{dokumentid}/language")
    fun changeLanguageOnSmartdokument(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentid") dokumentId: UUID,
        @RequestBody input: LanguageInput,
    ): DocumentModified {
        val ident = innloggetSaksbehandlerService.getInnloggetIdent()
        return DocumentModified(
            modified =
                dokumentUnderArbeidService
                    .updateSmartdokumentLanguage(
                        behandlingId = behandlingId,
                        dokumentId = dokumentId,
                        language = Language.valueOf(input.language.name),
                        innloggetIdent = ident,
                    ).modified,
        )
    }

    @GetMapping("/mergedocuments/{dokumentUnderArbeidId}/pdf")
    fun getMergedDocuments(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable dokumentUnderArbeidId: UUID,
    ): ResponseEntity<Resource> {
        logMethodDetails(
            methodName = ::getMergedDocuments.name,
            innloggetIdent = innloggetSaksbehandlerService.getInnloggetIdent(),
            logger = logger,
        )

        val (fileResource, title) =
            dokumentUnderArbeidService.mergeDUAAndCreatePDF(
                behandlingId = behandlingId,
                dokumentUnderArbeidId = dokumentUnderArbeidId,
            )
        val responseHeaders = HttpHeaders()
        responseHeaders.contentType = MediaType.APPLICATION_PDF
        responseHeaders.add(
            HttpHeaders.CONTENT_DISPOSITION,
            contentDispositionHeaderValue(filename = buildFilename(title = title), inline = true),
        )

        return ResponseEntity
            .ok()
            .headers(responseHeaders)
            .contentLength(fileResource.file.length())
            .body(getResourceThatWillBeDeleted(fileResource))
    }

    @GetMapping("/ekspedisjonsbrev-til-trygderetten-is-sent")
    fun ekspedisjonsbrevTilTrygderettenIsSent(
        @PathVariable("behandlingId") behandlingId: UUID,
    ): Boolean = dokumentUnderArbeidService.ekspedisjonsbrevTilTrygderettenIsSent(behandlingId = behandlingId)

    @GetMapping("/ekspedisjonsbrev-til-trygderetten-should-be-sent-but-is-not")
    fun ekspedisjonsbrevTilTrygderettenShouldBeSentButIsNot(
        @PathVariable("behandlingId") behandlingId: UUID,
    ): Boolean = dokumentUnderArbeidService.ekspedisjonsbrevTilTrygderettenShouldBeSentButIsNot(behandlingId = behandlingId)
}
