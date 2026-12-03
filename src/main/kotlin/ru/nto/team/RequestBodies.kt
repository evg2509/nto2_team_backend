package ru.nto.team

data class AdminDecisionDto(
    val status: String?,
    val comment: String?
)
data class RequestCreateDto(
    val fullName: String?,
    val phone: String?,
    val organization: String?,
    val purpose: String?,
    val validFrom: String?,
    val validTo: String?
)

