package no.nav.klage.search.repositories

import jakarta.persistence.criteria.Path
import no.nav.klage.kodeverk.FlowState
import no.nav.klage.kodeverk.PartIdType
import no.nav.klage.kodeverk.Type
import no.nav.klage.kodeverk.hjemmel.Hjemmel
import no.nav.klage.kodeverk.ytelse.Ytelse
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.BehandlingWithVarsletBehandlingstid
import no.nav.klage.oppgave.domain.behandling.embedded.Feilregistrering
import no.nav.klage.oppgave.domain.behandling.embedded.Ferdigstilling
import no.nav.klage.oppgave.domain.behandling.embedded.MedunderskriverTildeling
import no.nav.klage.oppgave.domain.behandling.embedded.PartId
import no.nav.klage.oppgave.domain.behandling.embedded.SakenGjelder
import no.nav.klage.oppgave.domain.behandling.embedded.SattPaaVent
import no.nav.klage.oppgave.domain.behandling.embedded.Tildeling
import no.nav.klage.oppgave.domain.behandling.embedded.VarsletBehandlingstid
import org.hibernate.query.sqm.tree.domain.SqmPath
import org.springframework.data.jpa.domain.Specification
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.reflect.KProperty1

/*
 * Building blocks for oppgave searches.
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

fun beTildeltSaksbehandler(navIdent: String): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.equal(root.path(Behandling::tildeling).path(Tildeling::saksbehandlerident), navIdent)
    }

fun beTildeltSaksbehandlerIn(navIdents: Collection<String>): Specification<Behandling> =
    Specification { root, _, _ ->
        root.path(Behandling::tildeling).path(Tildeling::saksbehandlerident).`in`(navIdents)
    }

fun beTildeltEnhet(enhet: String): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.equal(root.path(Behandling::tildeling).path(Tildeling::enhet), enhet)
    }

fun beSentToMedunderskriver(): Specification<Behandling> = haveMedunderskriverFlowState(FlowState.SENT)

fun haveMedunderskriverFlowState(flowState: FlowState): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.equal(root.path(Behandling::medunderskriverFlowState), flowState)
    }

/** The behandling is sent to [navIdent] as medunderskriver. */
fun beTildeltMedunderskriver(navIdent: String): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.equal(root.medunderskriverident(), navIdent)
    }.and(beSentToMedunderskriver())

/** The medunderskriver is one of [navIdents], whatever the flow state. */
fun haveMedunderskriverEnhet(enhet: String): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.equal(root.path(Behandling::medunderskriver).path(MedunderskriverTildeling::enhet), enhet)
    }

fun haveMedunderskriverIn(navIdents: Collection<String>): Specification<Behandling> =
    Specification { root, _, _ ->
        root.medunderskriverident().`in`(navIdents)
    }

fun beTildeltSaksbehandlerOrMedunderskriver(navIdent: String): Specification<Behandling> =
    beTildeltSaksbehandler(navIdent).or(beTildeltMedunderskriver(navIdent))

/** Another medunderskriver than [navIdent], or none. */
fun haveMedunderskriverOtherThan(navIdent: String): Specification<Behandling> =
    Specification { root, _, builder ->
        val medunderskriverident = root.medunderskriverident()
        builder.or(builder.isNull(medunderskriverident), builder.notEqual(medunderskriverident, navIdent))
    }

fun beSentToROL(): Specification<Behandling> = haveRolFlowState(FlowState.SENT)

fun haveRolFlowState(flowState: FlowState): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.equal(root.path(Behandling::rolFlowState), flowState)
    }

fun beAssignedToROL(): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.isNotNull(root.rolIdent())
    }

fun beAssignedToROL(navIdent: String): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.equal(root.rolIdent(), navIdent)
    }

fun beAssignedToROLIn(navIdents: Collection<String>): Specification<Behandling> =
    Specification { root, _, _ ->
        root.rolIdent().`in`(navIdents)
    }

/** Returned from ROL on a day within the inclusive range. */
fun haveRolReturnedDateBetween(
    from: LocalDate,
    to: LocalDate,
): Specification<Behandling> =
    Specification { root, _, builder ->
        val rolReturnedDate = root.get<LocalDateTime>(Behandling::rolReturnedDate.name)
        builder.and(
            builder.greaterThanOrEqualTo(rolReturnedDate, from.atStartOfDay()),
            builder.lessThan(rolReturnedDate, to.plusDays(1).atStartOfDay()),
        )
    }

/** Saken gjelder the person with [fnr]. */
fun haveSakenGjelderPerson(fnr: String): Specification<Behandling> =
    Specification { root, _, builder ->
        val partId = root.path(Behandling::sakenGjelder).path(SakenGjelder::partId)
        builder.and(
            builder.equal(partId.path(PartId::value), fnr),
            builder.equal(partId.path(PartId::type), PartIdType.PERSON),
        )
    }

/** Assigned to a ROL other than [navIdent]. */
fun beAssignedToROLOtherThan(navIdent: String): Specification<Behandling> =
    Specification { root, _, builder ->
        val rolIdent = root.rolIdent()
        builder.and(builder.isNotNull(rolIdent), builder.notEqual(rolIdent, navIdent))
    }

fun beSattPaaVent(): Specification<Behandling> =
    Specification { root, _, builder ->
        builder.isNotNull(root.path(Behandling::sattPaaVent).path(SattPaaVent::from))
    }

fun haveSattPaaVentReasonIn(reasonIds: Collection<String>): Specification<Behandling> =
    Specification { root, _, _ ->
        root.path(Behandling::sattPaaVent).path(SattPaaVent::reasonId).`in`(reasonIds)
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

private fun Path<out Behandling>.medunderskriverident(): Path<String> =
    path(Behandling::medunderskriver).get(MedunderskriverTildeling::saksbehandlerident.name)

private fun Path<out Behandling>.rolIdent(): Path<String> = get(Behandling::rolIdent.name)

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
