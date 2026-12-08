package no.nav.klage.oppgave.service

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.klage.kodeverk.Fagsystem
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.clients.kant.KantSaksdata
import no.nav.klage.oppgave.config.SchedulerHealthGate
import no.nav.klage.oppgave.domain.behandling.AnkeITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.AnkebehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualKantReference
import no.nav.klage.oppgave.domain.behandling.GjenopptakITrygderettenbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.GjenopptaksbehandlingFoer2027
import no.nav.klage.oppgave.domain.behandling.embedded.Feilregistrering
import no.nav.klage.oppgave.domain.behandling.embedded.Ferdigstilling
import no.nav.klage.oppgave.repositories.BehandlingRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.SimpleTransactionStatus
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

class KantBackfillServiceTest {
    private val repository = mockk<BehandlingRepository>(relaxed = true)
    private val kantService = mockk<KantService>()
    private val schedulerHealthGate = mockk<SchedulerHealthGate>()
    private val transactionManager = mockTransactionManager()
    private val service =
        KantBackfillService(
            behandlingRepository = repository,
            kantService = kantService,
            kantActivationService = KantActivationService("2000-01-01T00:00:00Z"),
            schedulerHealthGate = schedulerHealthGate,
            transactionManager = transactionManager,
        )

    @Test
    fun `does not query candidates while activation is disabled`() {
        val inactiveService =
            KantBackfillService(
                behandlingRepository = repository,
                kantService = kantService,
                kantActivationService = KantActivationService(""),
                schedulerHealthGate = schedulerHealthGate,
                transactionManager = transactionManager,
            )
        every { schedulerHealthGate.isReady() } returns true

        inactiveService.runBackfill(ACTIVE_NOW)

        verify(exactly = 0) { repository.findKantBackfillCandidateIds(any()) }
    }

    @Test
    fun `does not query candidates before activation cutoff`() {
        val futureService =
            KantBackfillService(
                behandlingRepository = repository,
                kantService = kantService,
                kantActivationService = KantActivationService("2099-01-01T00:00:00Z"),
                schedulerHealthGate = schedulerHealthGate,
                transactionManager = transactionManager,
            )
        every { schedulerHealthGate.isReady() } returns true

        futureService.runBackfill(ACTIVE_NOW)

        verify(exactly = 0) { repository.findKantBackfillCandidateIds(any()) }
    }

    @Test
    fun `does not query candidates before scheduler readiness`() {
        every { schedulerHealthGate.isReady() } returns false

        service.runBackfill(ACTIVE_NOW)

        verify(exactly = 0) { repository.findKantBackfillCandidateIds(any()) }
    }

    @Test
    fun `rechecks Kant reference feilregistration and completion before creating`() {
        every { schedulerHealthGate.isReady() } returns true
        val cases =
            listOf(
                mockBehandling(type = Type.ANKE_FOER_2027, kantReferenceId = UUID.randomUUID()),
                mockBehandling(type = Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027, feilregistrert = true),
                mockBehandling(type = Type.ANKE_I_TRYGDERETTEN_FOER_2027, completed = true),
            )
        every { repository.findKantBackfillCandidateIds(any()) } returns cases.map { it.id }
        cases.forEach { case ->
            every { repository.findByIdEager(case.id) } returns case.behandling
        }

        service.runBackfill(ACTIVE_NOW)

        cases.forEach { case ->
            verify(exactly = 0) {
                kantService.createSaksdataInKant(
                    kabalReference = case.id,
                    sakstype = case.type,
                    ytelse = case.ytelse,
                )
            }
        }
        verify(exactly = 0) { repository.save(any<Behandling>()) }
        verify(exactly = 0) { kantService.updateSaksdata(any<BehandlingWithEventualKantReference>()) }
        cases.forEach { case ->
            verify(exactly = 1) { repository.findByIdEager(case.id) }
        }
    }

    @Test
    fun `creates and stores a Kant reference for all four legacy types`() {
        every { schedulerHealthGate.isReady() } returns true
        val cases =
            listOf(
                mockBehandling(type = Type.ANKE_FOER_2027),
                mockBehandling(
                    type = Type.ANKE_I_TRYGDERETTEN_FOER_2027,
                    trygderettenSaksnummer = "2026-101",
                ),
                mockBehandling(type = Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027),
                mockBehandling(
                    type = Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027,
                    trygderettenSaksnummer = "2026-202",
                ),
            )
        every { repository.findKantBackfillCandidateIds(any()) } returns cases.map { it.id }
        cases.forEach { case ->
            every { repository.findByIdEager(case.id) } returns case.behandling
            assertThat(case.kantReference.kantReference).isNull()
            assertThat(case.behandling.feilregistrering).isNull()
            assertThat(case.behandling.ferdigstilling).isNull()
        }
        cases.forEach { case ->
            every { repository.save(case.behandling) } returns case.behandling
            every { kantService.updateSaksdata(case.kantReference) } returns Unit
            every {
                kantService.createSaksdataInKant(
                    kabalReference = case.id,
                    sakstype = case.type,
                    ytelse = case.ytelse,
                )
            } returns
                KantSaksdata(
                    id = UUID.nameUUIDFromBytes(case.id.toString().toByteArray()),
                    kabalReference = case.id,
                    sakstype = case.type,
                    ytelse = case.ytelse,
                )
        }

        service.runBackfill(ACTIVE_NOW)

        cases.forEach { case ->
            val kantId = UUID.nameUUIDFromBytes(case.id.toString().toByteArray())
            verify(exactly = 1) {
                kantService.createSaksdataInKant(
                    kabalReference = case.id,
                    sakstype = case.type,
                    ytelse = case.ytelse,
                )
            }
            verify { case.kantReference.kantReference = kantId }
            verify { repository.save(case.behandling) }
            verify(exactly = 1) { kantService.updateSaksdata(case.kantReference) }
            verify(exactly = 1) { repository.findByIdEager(case.id) }
            verifyOrder {
                kantService.createSaksdataInKant(
                    kabalReference = case.id,
                    sakstype = case.type,
                    ytelse = case.ytelse,
                )
                case.kantReference.kantReference = kantId
                repository.save(case.behandling)
                kantService.updateSaksdata(case.kantReference)
            }
        }
        verify(exactly = 1) { repository.findKantBackfillCandidateIds(25) }
        verify(exactly = 0) { repository.findById(any()) }
    }

    @Test
    fun `does not recreate Kant data for an already referenced case on a later run`() {
        every { schedulerHealthGate.isReady() } returns true
        val case = mockBehandling(type = Type.ANKE_FOER_2027)
        val kantId = UUID.randomUUID()
        every { repository.findKantBackfillCandidateIds(any()) } returns listOf(case.id)
        every { repository.findByIdEager(case.id) } returns case.behandling
        every { repository.save(case.behandling) } returns case.behandling
        every { kantService.updateSaksdata(case.kantReference) } returns Unit
        every { case.kantReference.kantReference } returnsMany listOf(null, kantId)
        every {
            kantService.createSaksdataInKant(
                kabalReference = case.id,
                sakstype = case.type,
                ytelse = case.ytelse,
            )
        } returns
            KantSaksdata(
                id = kantId,
                kabalReference = case.id,
                sakstype = case.type,
                ytelse = case.ytelse,
            )

        service.runBackfill(ACTIVE_NOW)
        service.runBackfill(ACTIVE_NOW)

        verify(exactly = 1) {
            kantService.createSaksdataInKant(
                kabalReference = case.id,
                sakstype = case.type,
                ytelse = case.ytelse,
            )
        }
        verify(exactly = 1) { repository.save(case.behandling) }
        verify(exactly = 2) { repository.findKantBackfillCandidateIds(25) }
        verify(exactly = 2) { repository.findByIdEager(case.id) }
        verify(exactly = 1) { kantService.updateSaksdata(case.kantReference) }
    }

    @Test
    fun `continues after one case fails and preserves successful case transactions`() {
        every { schedulerHealthGate.isReady() } returns true
        val first = mockBehandling(type = Type.ANKE_FOER_2027)
        val failed = mockBehandling(type = Type.ANKE_I_TRYGDERETTEN_FOER_2027)
        val last = mockBehandling(type = Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027)
        val cases = listOf(first, failed, last)
        every { repository.findKantBackfillCandidateIds(any()) } returns cases.map { it.id }
        cases.forEach { case ->
            every { repository.findByIdEager(case.id) } returns case.behandling
            every { repository.save(case.behandling) } returns case.behandling
            every {
                kantService.createSaksdataInKant(
                    kabalReference = case.id,
                    sakstype = case.type,
                    ytelse = case.ytelse,
                )
            } returns
                KantSaksdata(
                    id = case.id,
                    kabalReference = case.id,
                    sakstype = case.type,
                    ytelse = case.ytelse,
                )
            every { kantService.updateSaksdata(case.kantReference) } answers {
                if (case.id == failed.id) {
                    throw IllegalStateException("synthetic failure")
                }
            }
        }

        service.runBackfill(ACTIVE_NOW)

        verify { repository.save(first.behandling) }
        verify { repository.save(failed.behandling) }
        verify { repository.save(last.behandling) }
        verify(exactly = 1) { kantService.updateSaksdata(first.kantReference) }
        verify(exactly = 1) { kantService.updateSaksdata(failed.kantReference) }
        verify(exactly = 1) { kantService.updateSaksdata(last.kantReference) }
        cases.forEach { case ->
            verify(exactly = 1) { repository.findByIdEager(case.id) }
        }
        verifyOrder {
            transactionManager.getTransaction(
                match { it.propagationBehavior == TransactionDefinition.PROPAGATION_REQUIRES_NEW },
            )
            repository.findByIdEager(failed.id)
            kantService.createSaksdataInKant(
                kabalReference = failed.id,
                sakstype = failed.type,
                ytelse = failed.ytelse,
            )
            repository.save(failed.behandling)
            kantService.updateSaksdata(failed.kantReference)
        }
        verify(exactly = 3) {
            transactionManager.getTransaction(
                match { it.propagationBehavior == TransactionDefinition.PROPAGATION_REQUIRES_NEW },
            )
        }
        verify(exactly = 2) { transactionManager.commit(any()) }
        verify(exactly = 1) { transactionManager.rollback(any()) }
        verifyOrder {
            transactionManager.commit(any())
            transactionManager.rollback(any())
            transactionManager.commit(any())
        }
    }

    private fun mockBehandling(
        type: Type,
        kantReferenceId: UUID? = null,
        feilregistrert: Boolean = false,
        completed: Boolean = false,
        trygderettenSaksnummer: String? = null,
    ): BackfillCase {
        val id = UUID.randomUUID()
        val behandling =
            when (type) {
                Type.ANKE_FOER_2027 -> {
                    mockk<AnkebehandlingFoer2027>(relaxed = true)
                }

                Type.ANKE_I_TRYGDERETTEN_FOER_2027 -> {
                    mockk<AnkeITrygderettenbehandlingFoer2027>(relaxed = true)
                }

                Type.BEGJAERING_OM_GJENOPPTAK_FOER_2027 -> {
                    mockk<GjenopptaksbehandlingFoer2027>(relaxed = true)
                }

                Type.BEGJAERING_OM_GJENOPPTAK_I_TRYGDERETTEN_FOER_2027 -> {
                    mockk<GjenopptakITrygderettenbehandlingFoer2027>(relaxed = true)
                }

                else -> {
                    error("Unsupported test type")
                }
            }
        val eventualKantReference =
            behandling as? BehandlingWithEventualKantReference
                ?: error("Test behandling must support eventual Kant references")
        every { behandling.id } returns id
        every { behandling.type } returns type
        every { behandling.ytelse } returns Ytelse.OMS_OMP
        every { behandling.feilregistrering } returns
            if (feilregistrert) {
                Feilregistrering(
                    navIdent = "TEST",
                    navn = "Test",
                    registered = LocalDateTime.now(),
                    reason = "synthetic",
                    fagsystem = Fagsystem.K9,
                )
            } else {
                null
            }
        every { behandling.ferdigstilling } returns
            if (completed) {
                Ferdigstilling(
                    avsluttetAvSaksbehandler = LocalDateTime.now(),
                    navIdent = "TEST",
                    navn = "Test",
                )
            } else {
                null
            }
        every { eventualKantReference.kantReference } returns kantReferenceId
        if (behandling is AnkeITrygderettenbehandlingFoer2027) {
            every { behandling.trygderettenSaksnummer } returns trygderettenSaksnummer
        }
        if (behandling is GjenopptakITrygderettenbehandlingFoer2027) {
            every { behandling.trygderettenSaksnummer } returns trygderettenSaksnummer
        }
        return BackfillCase(
            id = id,
            type = type,
            ytelse = Ytelse.OMS_OMP,
            behandling = behandling,
            kantReference = eventualKantReference,
            trygderettenSaksnummer = trygderettenSaksnummer,
        )
    }

    private fun mockTransactionManager(): PlatformTransactionManager =
        mockk {
            every { getTransaction(any()) } answers { SimpleTransactionStatus() }
            every { commit(any()) } just Runs
            every { rollback(any()) } just Runs
        }

    private data class BackfillCase(
        val id: UUID,
        val type: Type,
        val ytelse: Ytelse,
        val behandling: Behandling,
        val kantReference: BehandlingWithEventualKantReference,
        val trygderettenSaksnummer: String?,
    )

    private companion object {
        val ACTIVE_NOW: Instant = Instant.parse("2026-12-04T12:00:00Z")
    }
}
