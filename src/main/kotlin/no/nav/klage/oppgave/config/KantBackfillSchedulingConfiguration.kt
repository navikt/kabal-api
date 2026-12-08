package no.nav.klage.oppgave.config

import no.nav.klage.oppgave.service.KantActivationService
import no.nav.klage.oppgave.service.KantBackfillService
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.Trigger
import org.springframework.scheduling.annotation.SchedulingConfigurer
import org.springframework.scheduling.config.ScheduledTaskRegistrar
import org.springframework.scheduling.support.CronTrigger

@Configuration
class KantBackfillSchedulingConfiguration(
    private val kantActivationService: KantActivationService,
    private val kantBackfillService: KantBackfillService,
) : SchedulingConfigurer {
    override fun configureTasks(taskRegistrar: ScheduledTaskRegistrar) {
        val activationInstant = kantActivationService.activationInstant ?: return
        val cronTrigger = CronTrigger("0 * * * * *")

        taskRegistrar.addTriggerTask(
            kantBackfillService::backfillKantReferences,
            Trigger { triggerContext ->
                maxOf(
                    a = activationInstant,
                    b = cronTrigger.nextExecution(triggerContext) ?: activationInstant,
                )
            },
        )
    }
}
