package no.nav.klage.search.repositories

import jakarta.persistence.criteria.Path
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingWithVarsletBehandlingstid
import no.nav.klage.oppgave.domain.behandling.embedded.Feilregistrering
import no.nav.klage.oppgave.domain.behandling.embedded.Ferdigstilling
import no.nav.klage.oppgave.domain.behandling.embedded.Tildeling
import no.nav.klage.oppgave.domain.behandling.embedded.VarsletBehandlingstid
import org.hibernate.query.sqm.tree.domain.SqmPath
import org.springframework.data.jpa.domain.Specification
import java.time.LocalDate
import kotlin.reflect.KProperty1

/*
 * Building blocks for oppgave searches, named like the query helpers in kabal-search.
 * Combine them with Specification.allOf and Specification.not.
 */

fun beAvsluttetAvSaksbehandler(): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.isNotNull(root.path(Behandling::ferdigstilling).path(Ferdigstilling::avsluttetAvSaksbehandler))
    }

fun beTildeltSaksbehandler(): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.isNotNull(root.path(Behandling::tildeling).path(Tildeling::saksbehandlerident))
    }

fun beFeilregistrert(): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.isNotNull(root.path(Behandling::feilregistrering).path(Feilregistrering::registered))
    }

fun haveTypeIn(typer: Collection<Type>): Specification<Behandling> =
    Specification { root, _, _ ->
        root.path(Behandling::type).`in`(typer)
    }

fun haveYtelseIn(ytelser: Collection<Ytelse>): Specification<Behandling> =
    Specification { root, _, _ ->
        root.path(Behandling::ytelse).`in`(ytelser)
    }

/** At least one of the behandling's hjemler is in [hjemler]. */
fun haveAnyHjemmelIn(hjemler: Collection<Hjemmel>): Specification<Behandling> =
    Specification { root, query, builder ->
        val subquery = requireNotNull(query).subquery(Int::class.java)
        val hjemmel = subquery.correlate(root).join<Behandling, Hjemmel>(Behandling::hjemler.name)
        subquery.select(builder.literal(1)).where(hjemmel.`in`(hjemler))
        builder.exists(subquery)
    }

/** None of the behandling's hjemler is outside [allowedHjemler]. Also true for a behandling without hjemler. */
fun haveOnlyHjemlerIn(allowedHjemler: Collection<Hjemmel>): Specification<Behandling> =
    Specification { root, query, builder ->
        val subquery = requireNotNull(query).subquery(Int::class.java)
        val hjemmel = subquery.correlate(root).join<Behandling, Hjemmel>(Behandling::hjemler.name)
        subquery.select(builder.literal(1)).where(builder.not(hjemmel.`in`(allowedHjemler)))
        builder.not(builder.exists(subquery))
    }

/** Frist within the inclusive range, or no frist. */
fun haveFristBetween(
    fristFom: LocalDate,
    fristTom: LocalDate,
): Specification<Behandling> =
    Specification { root, _, builder ->
        val frist = root.path(Behandling::frist)
        builder.or(builder.between(frist, fristFom, fristTom), builder.isNull(frist))
    }

/** Varslet frist within the inclusive range, or no varslet frist. */
fun haveVarsletFristBetween(
    varsletFristFom: LocalDate,
    varsletFristTom: LocalDate,
): Specification<Behandling> =
    Specification { root, _, builder ->
        val varsletFrist = root.varsletFrist()
        builder.or(builder.between(varsletFrist, varsletFristFom, varsletFristTom), builder.isNull(varsletFrist))
    }

/** Null for subtypes without varslet behandlingstid. */
internal fun Path<out Behandling>.varsletFrist(): Path<LocalDate> =
    subtypeAttribute<VarsletBehandlingstid>(BehandlingWithVarsletBehandlingstid::varsletBehandlingstid.name)
        .get(VarsletBehandlingstid::varsletFrist.name)

/**
 * An attribute declared on some of the Behandling subtypes. All subtypes share the table klage.behandling,
 * so this reads the column without restricting the type, unlike treat(). Hibernate-specific.
 */
@Suppress("UNCHECKED_CAST")
internal fun <Y> Path<out Behandling>.subtypeAttribute(name: String): Path<Y> = (this as SqmPath<*>).get(name, true) as Path<Y>

/**
 * Typed criteria path from a Kotlin property reference, used instead of the
 * generated JPA metamodel. A misspelt or removed property fails at compile time.
 */
internal fun <X : Any, Y> Path<out X?>.path(property: KProperty1<X, Y>): Path<Y & Any> = get(property.name)
