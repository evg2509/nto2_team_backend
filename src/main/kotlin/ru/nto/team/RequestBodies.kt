package ru.nto.team

import com.fasterxml.jackson.annotation.JsonFormat

data class AuthResponse(val name: String)

data class RequestCreateDto(
    val fullName: String?,
    val phone: String?,
    val organization: String?,
    val purpose: String?,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    val validFrom: String?,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    val validTo: String?
)

data class AdminDecisionDto(
    val status: String?,
    val comment: String?
)
