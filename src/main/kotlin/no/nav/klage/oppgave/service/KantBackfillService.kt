package no.nav.klage.oppgave.service

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock
import no.nav.klage.oppgave.config.SchedulerHealthGate
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualKantReference
import no.nav.klage.oppgave.domain.behandling.BehandlingWithEventualTrygderettenSaksnummer
import no.nav.klage.oppgave.repositories.BehandlingRepository
import no.nav.klage.oppgave.util.getLogger
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant

@Service
class KantBackfillService(
    private val behandlingRepository: BehandlingRepository,
    private val kantService: KantService,
    private val kantActivationService: KantActivationService,
    private val schedulerHealthGate: SchedulerHealthGate,
    transactionManager: PlatformTransactionManager,
) {
    companion object {
        @Suppress("JAVA_CLASS_ON_COMPANION")
        private val logger = getLogger(javaClass.enclosingClass)
        private const val BATCH_SIZE = 25
    }

    private val caseTransactionTemplate =
        TransactionTemplate(transactionManager).apply {
            propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
        }

    @Scheduled(cron = "0 * * * * *")
    @SchedulerLock(name = "backfillKantReferences", lockAtMostFor = "PT30M")
    fun backfillKantReferences() {
        runBackfill()
    }

    internal fun runBackfill(now: Instant = Instant.now()) {
        if (!kantActivationService.isActive(now) || !schedulerHealthGate.isReady()) return

        val candidateIds = behandlingRepository.findKantBackfillCandidateIds(BATCH_SIZE)
        if (candidateIds.isEmpty()) return

        var succeeded = 0
        var failed = 0
        var skipped = 0

        candidateIds.forEach { id ->
            try {
                val processed =
                    caseTransactionTemplate.execute {
                        val behandling = behandlingRepository.findByIdEager(id)
                        val eventualKantReference = behandling as? BehandlingWithEventualKantReference
                        if (
                            eventualKantReference == null ||
                            eventualKantReference.kantReference != null ||
                            behandling.feilregistrering != null ||
                            behandling.ferdigstilling != null
                        ) {
                            return@execute false
                        }

                        val kantSaksdata =
                            kantService.createSaksdataInKant(
                                kabalReference = behandling.id,
                                sakstype = behandling.type,
                                ytelse = behandling.ytelse,
                                trygderettenSaksnummer =
                                    (behandling as? BehandlingWithEventualTrygderettenSaksnummer)
                                        ?.trygderettenSaksnummer,
                            )
                        eventualKantReference.kantReference = kantSaksdata.id
                        behandlingRepository.save(behandling)
                        true
                    }

                if (processed == true) {
                    succeeded++
                } else {
                    skipped++
                }
            } catch (exception: Exception) {
                failed++
                logger.warn("Kant backfill failed for behandling {} ({})", id, exception.javaClass.simpleName)
            }
        }

        logger.info("Kant backfill batch completed: succeeded={}, failed={}, skipped={}", succeeded, failed, skipped)
    }
}
