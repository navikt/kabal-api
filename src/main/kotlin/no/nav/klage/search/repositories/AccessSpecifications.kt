package no.nav.klage.search.repositories

import jakarta.persistence.criteria.CommonAbstractCriteria
import jakarta.persistence.criteria.CriteriaBuilder
import jakarta.persistence.criteria.Expression
import jakarta.persistence.criteria.Predicate
import jakarta.persistence.criteria.Root
import jakarta.persistence.criteria.Subquery
import no.nav.klage.kodeverk.PartIdType
import no.nav.klage.kodeverk.Sakstype
import no.nav.klage.oppgave.domain.PersonProtection
import no.nav.klage.oppgave.domain.SakPersongalleri
import no.nav.klage.oppgave.domain.behandling.Behandling
import no.nav.klage.oppgave.domain.behandling.embedded.PartId
import no.nav.klage.oppgave.domain.behandling.embedded.SakenGjelder
import org.springframework.data.jpa.domain.Specification

/** What the saksbehandler may see, from Entra ID group memberships. */
data class AccessRights(
    val egenAnsatt: Boolean,
    val fortrolig: Boolean,
    val strengtFortrolig: Boolean,
)

/*
 * The persons in a behandling are saken gjelder (when it is a person) and the persongalleri of the sak.
 * This mirrors how the flags sent to kabal-search are computed in BehandlingEndretKafkaProducer.
 */

/**
 * Every person in the behandling has a person_protection row, and the saksbehandler may see all of them.
 * Address protection takes precedence over skjerming:
 * strengt fortrolig requires [AccessRights.strengtFortrolig], fortrolig requires [AccessRights.fortrolig],
 * and skjermet requires [AccessRights.egenAnsatt]. A missing row hides the behandling.
 */
fun beVisibleFor(accessRights: AccessRights): Specification<Behandling> =
    Specification { root, query, builder ->
        val criteriaQuery = requireNotNull(query)
        val visibleProtection = { personProtection: Root<PersonProtection> ->
            visibleProtectionPredicate(personProtection = personProtection, accessRights = accessRights, builder = builder)
        }

        val sakenGjelderVisible =
            builder.or(
                builder.notEqual(root.sakenGjelderType(), PartIdType.PERSON),
                builder.exists(
                    criteriaQuery.personProtectionSubquery(
                        foedselsnummer = root.sakenGjelderValue(),
                        builder = builder,
                        extraPredicate = visibleProtection,
                    ),
                ),
            )

        val persongalleriVisible =
            builder.not(
                builder.exists(
                    criteriaQuery.persongalleriSubquery(root = root, builder = builder) { subquery, persongalleri ->
                        builder.not(
                            builder.exists(
                                subquery.personProtectionSubquery(
                                    foedselsnummer = persongalleri.get(SakPersongalleri::foedselsnummer.name),
                                    builder = builder,
                                    extraPredicate = visibleProtection,
                                ),
                            ),
                        )
                    },
                ),
            )

        builder.and(sakenGjelderVisible, persongalleriVisible)
    }

/** At least one person in the behandling lacks a person_protection row. */
fun haveMissingPersonProtection(): Specification<Behandling> =
    Specification { root, query, builder ->
        val criteriaQuery = requireNotNull(query)

        val sakenGjelderMissing =
            builder.and(
                builder.equal(root.sakenGjelderType(), PartIdType.PERSON),
                builder.not(
                    builder.exists(
                        criteriaQuery.personProtectionSubquery(foedselsnummer = root.sakenGjelderValue(), builder = builder),
                    ),
                ),
            )

        val persongalleriMissing =
            builder.exists(
                criteriaQuery.persongalleriSubquery(root = root, builder = builder) { subquery, persongalleri ->
                    builder.not(
                        builder.exists(
                            subquery.personProtectionSubquery(
                                foedselsnummer = persongalleri.get(SakPersongalleri::foedselsnummer.name),
                                builder = builder,
                            ),
                        ),
                    )
                },
            )

        builder.or(sakenGjelderMissing, persongalleriMissing)
    }

private fun visibleProtectionPredicate(
    personProtection: Root<PersonProtection>,
    accessRights: AccessRights,
    builder: CriteriaBuilder,
): Predicate {
    val strengtFortrolig = personProtection.get<Boolean>(PersonProtection::strengtFortrolig.name)
    val fortrolig = personProtection.get<Boolean>(PersonProtection::fortrolig.name)
    val skjermet = personProtection.get<Boolean>(PersonProtection::skjermet.name)

    val restrictions = mutableListOf<Predicate>()
    if (!accessRights.strengtFortrolig) {
        restrictions += builder.isFalse(strengtFortrolig)
    }
    if (!accessRights.fortrolig) {
        restrictions += builder.or(builder.isTrue(strengtFortrolig), builder.isFalse(fortrolig))
    }
    if (!accessRights.egenAnsatt) {
        restrictions += builder.or(builder.isTrue(strengtFortrolig), builder.isTrue(fortrolig), builder.isFalse(skjermet))
    }
    return builder.and(*restrictions.toTypedArray())
}

private fun CommonAbstractCriteria.personProtectionSubquery(
    foedselsnummer: Expression<String>,
    builder: CriteriaBuilder,
    extraPredicate: ((Root<PersonProtection>) -> Predicate)? = null,
): Subquery<Int> {
    val subquery = subquery(Int::class.java)
    val personProtection = subquery.from(PersonProtection::class.java)
    val predicates =
        listOfNotNull(
            builder.equal(personProtection.get<String>(PersonProtection::foedselsnummer.name), foedselsnummer),
            extraPredicate?.invoke(personProtection),
        )
    return subquery.select(builder.literal(1)).where(*predicates.toTypedArray())
}

/** Persons in the persongalleri of the behandling's sak that match [predicate]. Generell sak has no persongalleri. */
private fun CommonAbstractCriteria.persongalleriSubquery(
    root: Root<Behandling>,
    builder: CriteriaBuilder,
    predicate: (Subquery<Int>, Root<SakPersongalleri>) -> Predicate,
): Subquery<Int> {
    val subquery = subquery(Int::class.java)
    val persongalleri = subquery.from(SakPersongalleri::class.java)
    return subquery.select(builder.literal(1)).where(
        builder.notEqual(root.path(Behandling::sakstype), Sakstype.GENERELL_SAK),
        builder.equal(persongalleri.get<Any>(SakPersongalleri::fagsystem.name), root.path(Behandling::fagsystem)),
        builder.equal(persongalleri.get<String>(SakPersongalleri::fagsakId.name), root.get<String>(Behandling::fagsakId.name)),
        predicate(subquery, persongalleri),
    )
}

private fun Root<Behandling>.sakenGjelderType(): Expression<PartIdType> =
    path(Behandling::sakenGjelder).path(SakenGjelder::partId).path(PartId::type)

private fun Root<Behandling>.sakenGjelderValue(): Expression<String> =
    path(Behandling::sakenGjelder).path(SakenGjelder::partId).path(PartId::value)
