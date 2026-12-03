package ru.nto.team

package ru.nto.team

import com.fasterxml.jackson.annotation.JsonFormat
import java.time.LocalDateTime

data class ProfileDto(val name: String)

data class RequestCreateDto(
    val fullName: String?,
    val phone: String?,
    val organization: String?,
    val purpose: String?,
    val validFrom: String?,
    val validTo: String?
)

data class AdminDecisionDto(
    val status: String?,
    val comment: String?
)

data class RequestListDto(
    val id: Long,
    val fullName: String,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") val validFrom: LocalDateTime,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") val validTo: LocalDateTime,
    val status: RequestStatus
)

data class RequestDetailsDto(
    val id: Long,
    val fullName: String,
    val phone: String,
    val organization: String?,
    val purpose: String,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") val validFrom: LocalDateTime,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") val validTo: LocalDateTime,
    val status: RequestStatus,
    val comment: String?,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") val createdAt: LocalDateTime,
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") val updatedAt: LocalDateTime
)