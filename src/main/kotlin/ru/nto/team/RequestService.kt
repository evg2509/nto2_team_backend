package ru.nto.team

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit

@Service
class RequestService(
    private val staffRepository: StaffRepository,
    private val requestRepository: PassRequestRepository,
    private val clock: Clock
) {
    private val dateFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss")
        .withResolverStyle(ResolverStyle.STRICT)

    private val codeRegex = Regex("^[A-Za-z0-9]{4}$")
    private val phoneRegex = Regex("^\\+7[0-9]{10}$")
    private val moscowZone = ZoneId.of("Europe/Moscow")

    // Удаляет ТОЛЬКО обычный пробел ' ' (не \t, \n, \r).
    private fun trimSpaces(input: String?): String? {
        if (input == null) return null
        return input.trim(' ')
    }

    // Trim только пробелы + пустое → null
    private fun normalizeText(input: String?): String? {
        if (input == null) return null
        return input.trim(' ').ifEmpty { null }
    }

    private fun lengthCp(s: String): Int = s.codePointCount(0, s.length)

    private fun getStaffByCode(code: String): Staff {
        if (!codeRegex.matches(code)) {
            throw ApiException(HttpStatus.BAD_REQUEST, mapOf("error" to "Invalid code format"))
        }
        return staffRepository.findByCode(code)
            ?: throw ApiException(HttpStatus.UNAUTHORIZED, mapOf("error" to "Unauthorized"))
    }

    fun auth(code: String): ProfileDto {
        val staff = getStaffByCode(code)
        return ProfileDto(staff.fullName)
    }

    fun getRequests(code: String, statusStr: String?): List<RequestListDto> {
        val staff = getStaffByCode(code)
        val requests = if (statusStr != null) {
            val status = try {
                RequestStatus.valueOf(statusStr)
            } catch (_: IllegalArgumentException) {
                throw ApiException(HttpStatus.BAD_REQUEST, mapOf("error" to "Invalid status"))
            }
            requestRepository.findByHostAndStatusOrderByValidFromAscIdAsc(staff, status)
        } else {
            requestRepository.findByHostOrderByValidFromAscIdAsc(staff)
        }
        return requests.map {
            RequestListDto(it.id, it.fullName, it.validFrom, it.validTo, it.status)
        }
    }

    fun getRequestDetails(code: String, id: Long): RequestDetailsDto {
        val staff = getStaffByCode(code)
        val req = requestRepository.findByIdAndHost(id, staff)
            ?: throw ApiException(HttpStatus.NOT_FOUND, mapOf("error" to "Request not found"))
        return req.toDetailsDto()
    }

    @Transactional
    fun createRequest(code: String, dto: RequestCreateDto): RequestDetailsDto {
        val staff = getStaffByCode(code)
        val errors = mutableMapOf<String, String>()

        // 1. Текстовые поля — trim(' ') везде
        val fullName = normalizeText(dto.fullName) ?: ""
        if (lengthCp(fullName) !in 5..150) errors["fullName"] = "Invalid length"

        val phone = dto.phone?.trim(' ') ?: ""
        if (!phoneRegex.matches(phone)) errors["phone"] = "Invalid phone format"

        val purpose = normalizeText(dto.purpose) ?: ""
        if (lengthCp(purpose) !in 5..200) errors["purpose"] = "Invalid length"

        val organization = normalizeText(dto.organization)?.also {
            if (lengthCp(it) > 150) errors["organization"] = "Too long"
        }

        // 2. Время (Europe/Moscow)
        val nowPrecise = LocalDateTime.now(clock.withZone(moscowZone))
        val nowStored = nowPrecise.truncatedTo(ChronoUnit.SECONDS)

        // 3. Даты — trim(' ')
        var validFromDate: LocalDateTime? = null
        val validFromRaw = dto.validFrom?.trim(' ')
        if (validFromRaw.isNullOrEmpty()) {
            errors["validFrom"] = "Required"
        } else {
            try {
                val parsedFrom = LocalDateTime.parse(validFromRaw, dateFormatter)
                validFromDate = parsedFrom
                if (parsedFrom.isBefore(nowPrecise)) {
                    errors["validFrom"] = "Must be in the future"
                }
            } catch (_: Exception) {
                errors["validFrom"] = "Invalid date format"
            }
        }

        var validToDate: LocalDateTime? = null
        val validToRaw = dto.validTo?.trim(' ')
        if (validToRaw.isNullOrEmpty()) {
            errors["validTo"] = "Required"
        } else {
            try {
                val parsedTo = LocalDateTime.parse(validToRaw, dateFormatter)
                validToDate = parsedTo
                if (validFromDate != null) {
                    if (!parsedTo.isAfter(validFromDate)) {
                        errors["validTo"] = "Must be after validFrom"
                    } else if (parsedTo.toLocalDate() != validFromDate.toLocalDate()) {
                        errors["validTo"] = "Must be same day"
                    }
                }
            } catch (_: Exception) {
                errors["validTo"] = "Invalid date format"
            }
        }

        if (errors.isNotEmpty()) {
            throw ApiException(HttpStatus.BAD_REQUEST, mapOf("errors" to errors))
        }

        val safeValidFrom = validFromDate ?: throw IllegalStateException("validFrom is null")
        val safeValidTo = validToDate ?: throw IllegalStateException("validTo is null")

        val duplicates = requestRepository.findDuplicates(staff, phone, safeValidFrom, safeValidTo)
        if (duplicates.isNotEmpty()) {
            throw ApiException(HttpStatus.CONFLICT, mapOf("error" to "Duplicate request"))
        }

        val req = PassRequest(
            host = staff,
            fullName = fullName,
            phone = phone,
            organization = organization,
            purpose = purpose,
            validFrom = safeValidFrom,
            validTo = safeValidTo,
            status = RequestStatus.PENDING,
            comment = null,
            createdAt = nowStored,
            updatedAt = nowStored
        )
        requestRepository.save(req)
        return req.toDetailsDto()
    }

    @Transactional
    fun cancelRequest(code: String, id: Long): RequestDetailsDto {
        val staff = getStaffByCode(code)
        val req = requestRepository.findByIdAndHost(id, staff)
            ?: throw ApiException(HttpStatus.NOT_FOUND, mapOf("error" to "Request not found"))

        if (req.status != RequestStatus.PENDING) {
            throw ApiException(HttpStatus.CONFLICT, mapOf("error" to "Invalid status transition"))
        }

        req.status = RequestStatus.CANCELLED
        req.updatedAt = LocalDateTime.now(clock.withZone(moscowZone)).truncatedTo(ChronoUnit.SECONDS)
        requestRepository.save(req)
        return req.toDetailsDto()
    }

    @Transactional
    fun adminUpdateStatus(id: Long, dto: AdminDecisionDto): RequestDetailsDto {
        val req = requestRepository.findById(id).orElseThrow {
            ApiException(HttpStatus.NOT_FOUND, mapOf("error" to "Request not found"))
        }

        val errors = mutableMapOf<String, String>()

        val statusRaw = dto.status?.trim(' ')
        val targetStatus: RequestStatus? = when (statusRaw) {
            "APPROVED" -> RequestStatus.APPROVED
            "REJECTED" -> RequestStatus.REJECTED
            else -> {
                errors["status"] = "Invalid status"
                null
            }
        }

        val commentNormalized = normalizeText(dto.comment)
        if (targetStatus == RequestStatus.REJECTED) {
            if (commentNormalized == null || lengthCp(commentNormalized) !in 1..500) {
                errors["comment"] = "Comment required (1-500 chars)"
            }
        }

        if (errors.isNotEmpty()) {
            throw ApiException(HttpStatus.BAD_REQUEST, mapOf("errors" to errors))
        }

        if (req.status != RequestStatus.PENDING) {
            throw ApiException(HttpStatus.CONFLICT, mapOf("error" to "Invalid status transition"))
        }

        req.status = targetStatus ?: throw IllegalStateException("targetStatus is null")
        req.comment = if (targetStatus == RequestStatus.REJECTED) commentNormalized else null
        req.updatedAt = LocalDateTime.now(clock.withZone(moscowZone)).truncatedTo(ChronoUnit.SECONDS)
        requestRepository.save(req)
        return req.toDetailsDto()
    }

    private fun PassRequest.toDetailsDto() = RequestDetailsDto(
        id = id,
        fullName = fullName,
        phone = phone,
        organization = organization,
        purpose = purpose,
        validFrom = validFrom,
        validTo = validTo,
        status = status,
        comment = comment,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}