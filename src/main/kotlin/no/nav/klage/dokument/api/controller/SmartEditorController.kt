package no.nav.klage.dokument.api.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import no.nav.klage.dokument.api.view.DokumentView
import no.nav.klage.dokument.api.view.PatchSmartHovedDokumentInput
import no.nav.klage.dokument.api.view.SmartDocumentModified
import no.nav.klage.dokument.api.view.SmartDocumentVersionView
import no.nav.klage.dokument.api.view.SmartHovedDokumentInput
import no.nav.klage.dokument.clients.kabalsmarteditorapi.model.request.CommentInput
import no.nav.klage.dokument.clients.kabalsmarteditorapi.model.request.ModifyCommentInput
import no.nav.klage.dokument.clients.kabalsmarteditorapi.model.response.CommentOutput
import no.nav.klage.dokument.service.SmartDocumentService
import no.nav.klage.oppgave.util.getLogger
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode
import java.util.UUID

@RestController
@Tag(name = "kabal-api-smartdokumenter")
@RequestMapping("/behandlinger/{behandlingId}/smartdokumenter")
class SmartEditorController(
    private val smartDocumentService: SmartDocumentService,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
    }

    @PostMapping
    fun createSmartHoveddokument(
        @PathVariable("behandlingId") behandlingId: UUID,
        @RequestBody input: SmartHovedDokumentInput,
    ): DokumentView {
        logger.debug("Kall mottatt på createSmartHoveddokument")

        return smartDocumentService.createSmartDocument(
            behandlingId = behandlingId,
            input = input,
        )
    }

    @Operation(
        summary = "Update document",
        description = "Update document",
    )
    @PatchMapping("/{dokumentId}")
    fun patchDocument(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") dokumentId: UUID,
        @RequestBody input: PatchSmartHovedDokumentInput,
    ): SmartDocumentModified =
        smartDocumentService.patchSmartDocument(
            behandlingId = behandlingId,
            dokumentId = dokumentId,
            input = input,
        )

    @Operation(
        summary = "Get document",
        description = "Get document",
    )
    @GetMapping("/{dokumentId}")
    fun getDocument(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") documentId: UUID,
    ): DokumentView =
        smartDocumentService.getSmartDocument(
            behandlingId = behandlingId,
            documentId = documentId,
        )

    @Operation(
        summary = "Get document with specific version",
        description = "Get document with version",
    )
    @GetMapping("/{dokumentId}/versions/{version}")
    fun getDocumentVersion(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") documentId: UUID,
        @PathVariable("version") version: Int,
    ): JsonNode =
        smartDocumentService.getSmartDocumentVersion(
            behandlingId = behandlingId,
            documentId = documentId,
            version = version,
        )

    @GetMapping("/{dokumentId}/versions")
    fun findSmartDocumentVersions(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") documentId: UUID,
    ): List<SmartDocumentVersionView> =
        smartDocumentService.findSmartDocumentVersions(
            behandlingId = behandlingId,
            documentId = documentId,
        )

    @Operation(
        summary = "Create comment for a given document",
        description = "Create comment for a given document",
    )
    @PostMapping("/{dokumentId}/comments")
    fun createComment(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") documentId: UUID,
        @RequestBody commentInput: CommentInput,
    ): CommentOutput =
        smartDocumentService.createComment(
            behandlingId = behandlingId,
            documentId = documentId,
            commentInput = commentInput,
        )

    @Operation(
        summary = "Modify comment for a given document",
        description = "Modify comment for a given document",
    )
    @PatchMapping("/{dokumentId}/comments/{commentId}")
    fun modifyComment(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") documentId: UUID,
        @PathVariable("commentId") commentId: UUID,
        @RequestBody modifyCommentInput: ModifyCommentInput,
    ): CommentOutput =
        smartDocumentService.modifyComment(
            behandlingId = behandlingId,
            documentId = documentId,
            commentId = commentId,
            modifyCommentInput = modifyCommentInput,
        )

    @Operation(
        summary = "Get all comments for a given document",
        description = "Get all comments for a given document",
    )
    @GetMapping("/{dokumentId}/comments")
    fun getAllCommentsWithPossibleThreads(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") documentId: UUID,
    ): List<CommentOutput> =
        smartDocumentService.getAllCommentsWithPossibleThreads(
            behandlingId = behandlingId,
            documentId = documentId,
        )

    @Operation(
        summary = "Reply to a given comment",
        description = "Reply to a given comment",
    )
    @PostMapping("/{dokumentId}/comments/{commentId}/replies")
    fun replyToComment(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") documentId: UUID,
        @PathVariable("commentId") commentId: UUID,
        @RequestBody commentInput: CommentInput,
    ): CommentOutput =
        smartDocumentService.replyToComment(
            behandlingId = behandlingId,
            documentId = documentId,
            commentId = commentId,
            commentInput = commentInput,
        )

    @Operation(
        summary = "Get a given comment",
        description = "Get a given comment",
    )
    @GetMapping("/{dokumentId}/comments/{commentId}")
    fun getCommentWithPossibleThread(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") documentId: UUID,
        @PathVariable("commentId") commentId: UUID,
    ): CommentOutput =
        smartDocumentService.getCommentWithPossibleThreads(
            behandlingId = behandlingId,
            documentId = documentId,
            commentId = commentId,
        )

    @Operation(
        summary = "Delete a given comment (includes possible thread)",
        description = "Delete a given comment (includes possible thread)",
    )
    @DeleteMapping("/{dokumentId}/comments/{commentId}")
    fun deleteCommentWithPossibleThread(
        @PathVariable("behandlingId") behandlingId: UUID,
        @PathVariable("dokumentId") documentId: UUID,
        @PathVariable("commentId") commentId: UUID,
    ) {
        smartDocumentService.deleteCommentWithPossibleThread(
            behandlingId = behandlingId,
            documentId = documentId,
            commentId = commentId,
        )
    }
}
