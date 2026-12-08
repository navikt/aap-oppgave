package no.nav.aap.oppgave.klienter.nom.ansattinfo

import no.nav.aap.oppgave.klienter.graphql.GraphQLError

data class AnsattInfoBatchRespons (
    val data: AnsattInfoBatchData?,
    val errors: List<GraphQLError>?,
)

data class AnsattInfoBatchData(
    val ressurser: List<NomBatchData>,
)

data class NomRessurs(
    val visningsnavn: String,
)

data class NomBatchData(
    val id: String,
    val code: NomResultCode,
    val ressurs: NomBatchRessurs?,
)

data class NomBatchRessurs(
    val navident: String,
    val sluttdato: String?,
)

enum class NomResultCode {
    OK,
    ERROR,
    NOT_FOUND,
    NOT_IN_FILTER,
}