package no.nav.klage.dokument.service

import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.dokument.api.view.PatchSmartHovedDokumentInput
import no.nav.klage.dokument.clients.kabalsmarteditorapi.model.request.CommentInput
import no.nav.klage.dokument.clients.kabalsmarteditorapi.model.request.ModifyCommentInput
import no.nav.klage.dokument.exceptions.DocumentDoesNotExistException
import no.nav.klage.dokument.gateway.DefaultKabalSmartEditorApiGateway
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.databind.node.JsonNodeFactory
import java.util.UUID

/**
 * Smart document endpoints must look up the document through the behandlingId in the URL,
 * so that a document in another behandling is treated as if it does not exist.
 */
class SmartDocumentServiceBehandlingOwnershipTest {
    private val dokumentUnderArbeidService = mockk<DokumentUnderArbeidService>()
    private val kabalSmartEditorApiGateway = mockk<DefaultKabalSmartEditorApiGateway>()

    private lateinit var service: SmartDocumentService

    private val accessibleBehandlingId = UUID.randomUUID()
    private val documentInOtherBehandlingId = UUID.randomUUID()
    private val commentId = UUID.randomUUID()

    @BeforeEach
    fun setup() {
        service =
            SmartDocumentService(
                kabalSmartEditorApiGateway = kabalSmartEditorApiGateway,
                dokumentUnderArbeidService = dokumentUnderArbeidService,
                innloggetSaksbehandlerService = mockk(relaxed = true),
                kafkaInternalEventService = mockk(),
                smartDokumentUnderArbeidAsHoveddokumentRepository = mockk(),
                smartDokumentUnderArbeidAsVedleggRepository = mockk(),
                behandlingService = mockk(),
                dokumentMapper = mockk(),
                saksbehandlerService = mockk(),
                documentPolicyService = mockk(),
                applicationEventPublisher = mockk(),
            )

        every {
            dokumentUnderArbeidService.getDokumentUnderArbeidInBehandling(
                dokumentId = documentInOtherBehandlingId,
                behandlingId = accessibleBehandlingId,
            )
        } throws DocumentDoesNotExistException("Dokumentet med id $documentInOtherBehandlingId finnes ikke.")
    }

    @AfterEach
    fun verifySmartEditorNotCalled() {
        verify { kabalSmartEditorApiGateway wasNot Called }
    }

    @Test
    fun `rejects patching document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.patchSmartDocument(
                behandlingId = accessibleBehandlingId,
                dokumentId = documentInOtherBehandlingId,
                input = PatchSmartHovedDokumentInput(content = JsonNodeFactory.instance.objectNode(), data = null, version = 1),
            )
        }
    }

    @Test
    fun `rejects getting document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.getSmartDocument(behandlingId = accessibleBehandlingId, documentId = documentInOtherBehandlingId)
        }
    }

    @Test
    fun `rejects getting version of document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.getSmartDocumentVersion(
                behandlingId = accessibleBehandlingId,
                documentId = documentInOtherBehandlingId,
                version = 1,
            )
        }
    }

    @Test
    fun `rejects listing versions of document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.findSmartDocumentVersions(behandlingId = accessibleBehandlingId, documentId = documentInOtherBehandlingId)
        }
    }

    @Test
    fun `rejects creating comment on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.createComment(
                behandlingId = accessibleBehandlingId,
                documentId = documentInOtherBehandlingId,
                commentInput = commentInput(),
            )
        }
    }

    @Test
    fun `rejects modifying comment on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.modifyComment(
                behandlingId = accessibleBehandlingId,
                documentId = documentInOtherBehandlingId,
                commentId = commentId,
                modifyCommentInput = ModifyCommentInput(text = "Endret kommentar"),
            )
        }
    }

    @Test
    fun `rejects getting comments on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.getAllCommentsWithPossibleThreads(
                behandlingId = accessibleBehandlingId,
                documentId = documentInOtherBehandlingId,
            )
        }
    }

    @Test
    fun `rejects replying to comment on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.replyToComment(
                behandlingId = accessibleBehandlingId,
                documentId = documentInOtherBehandlingId,
                commentId = commentId,
                commentInput = commentInput(),
            )
        }
    }

    @Test
    fun `rejects getting comment on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.getCommentWithPossibleThreads(
                behandlingId = accessibleBehandlingId,
                documentId = documentInOtherBehandlingId,
                commentId = commentId,
            )
        }
    }

    @Test
    fun `rejects deleting comment on document in other behandling`() {
        assertThrows<DocumentDoesNotExistException> {
            service.deleteCommentWithPossibleThread(
                behandlingId = accessibleBehandlingId,
                documentId = documentInOtherBehandlingId,
                commentId = commentId,
            )
        }
    }

    private fun commentInput() =
        CommentInput(
            text = "Kommentar",
            author = CommentInput.Author(name = "Test Testesen", ident = "Z999999"),
        )
}
