package no.nav.klage.oppgave.config

import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.oppgave.service.KantActivationService
import no.nav.klage.oppgave.service.KantBackfillService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.scheduling.config.ScheduledTaskRegistrar
import org.springframework.scheduling.support.SimpleTriggerContext
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class KantBackfillSchedulingConfigurationTest {
    @Test
    fun `does not register task when activation is disabled`() {
        val registrar = configure(activation = "")

        assertThat(registrar.triggerTaskList).isEmpty()
    }

    @Test
    fun `defers execution to future activation then schedules the following minute`() {
        val registrar = configure(activation = "2026-12-08T11:40:00+02:00")
        val trigger = registrar.triggerTaskList.single().trigger
        val context = SimpleTriggerContext(CLOCK)

        val firstExecution = trigger.nextExecution(context)

        assertThat(firstExecution).isEqualTo(Instant.parse("2026-12-08T09:40:00Z"))

        context.update(firstExecution, firstExecution, firstExecution?.plusSeconds(30))

        assertThat(trigger.nextExecution(context)).isEqualTo(Instant.parse("2026-12-08T09:41:00Z"))
    }

    @Test
    fun `uses minute cron when already active and after a completed execution`() {
        val registrar = configure(activation = "2000-01-01T00:00:00Z")
        val trigger = registrar.triggerTaskList.single().trigger
        val context = SimpleTriggerContext(CLOCK)

        val firstExecution = trigger.nextExecution(context)

        assertThat(firstExecution).isEqualTo(Instant.parse("2026-12-08T09:38:00Z"))

        context.update(firstExecution, firstExecution, firstExecution?.plusSeconds(10))

        assertThat(trigger.nextExecution(context)).isEqualTo(Instant.parse("2026-12-08T09:39:00Z"))
    }

    @Test
    fun `registered task invokes the injected backfill service`() {
        val backfillService = mockk<KantBackfillService>(relaxed = true)
        val registrar =
            configure(
                activation = "2000-01-01T00:00:00Z",
                backfillService = backfillService,
            )

        val task = registrar.triggerTaskList.single()
        task.runnable.run()

        verify(exactly = 1) { backfillService.backfillKantReferences() }
    }

    private fun configure(
        activation: String,
        backfillService: KantBackfillService = mockk(relaxed = true),
    ): ScheduledTaskRegistrar =
        ScheduledTaskRegistrar().apply {
            val configuration =
                KantBackfillSchedulingConfiguration(
                    kantActivationService = KantActivationService(activation),
                    kantBackfillService = backfillService,
                )
            configuration.configureTasks(this)
        }

    private companion object {
        val CLOCK: Clock = Clock.fixed(Instant.parse("2026-12-08T09:37:30Z"), ZoneOffset.UTC)
    }
}
