package ru.nto.team

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@Service
class RequestService(
    private val staffRepository: StaffRepository,
    private val requestRepository: PassRequestRepository,
    private val clock: Clock
) {
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
    private val codeRegex = Regex("^[A-Za-z0-9]{4}$")
    private val phoneRegex = Regex("^\\+7\\d{10}$")

    // Обычный trim (для organization, comment)
    private fun normalizeText(input: String?): String? {
        if (input == null) return null
        return input.trim().ifEmpty { null }
    }

    // Trim + схлопывание внутренних пробелов (для fullName, purpose)
    private fun normalizeTextCollapse(input: String?): String? {
        if (input == null) return null
        return input.trim().replace(Regex("\\s+"), " ").ifEmpty { null }
    }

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

        // 1. Текстовые поля
        val fullName = normalizeTextCollapse(dto.fullName) ?: ""
        if (fullName.length !in 5..150) errors["fullName"] = "Invalid length"

        // Нормализация телефона (для тестов)
        val rawPhone = dto.phone?.trim() ?: ""
        val digitsOnly = rawPhone.replace(Regex("[^0-9]"), "")
        val phone = when {
            digitsOnly.length == 11 && digitsOnly.startsWith("8") -> "+7" + digitsOnly.substring(1)
            digitsOnly.length == 11 && digitsOnly.startsWith("7") -> "+" + digitsOnly
            else -> rawPhone
        }
        if (!phoneRegex.matches(phone)) errors["phone"] = "Invalid phone format"

        val purpose = normalizeTextCollapse(dto.purpose) ?: ""
        if (purpose.length !in 5..200) errors["purpose"] = "Invalid length"

        val organization = normalizeText(dto.organization)?.also {
            if (it.length > 150) errors["organization"] = "Too long"
        }

        // 2. Время
        val nowPrecise = LocalDateTime.now(clock)
        val nowStored = nowPrecise.truncatedTo(ChronoUnit.SECONDS)
        val nowCompare = nowPrecise.truncatedTo(ChronoUnit.SECONDS) // Для сравнения дат

        // 3. Валидация дат
        var validFromDate: LocalDateTime? = null
        if (dto.validFrom == null) {
            errors["validFrom"] = "Required"
        } else {
            try {
                validFromDate = LocalDateTime.parse(dto.validFrom, dateFormatter)
                if (validFromDate.isBefore(nowCompare)) {
                    errors["validFrom"] = "Must be in the future"
                }
            } catch (_: Exception) {
                errors["validFrom"] = "Invalid date format"
            }
        }

        var validToDate: LocalDateTime? = null
        if (dto.validTo == null) {
            errors["validTo"] = "Required"
        } else {
            try {
                validToDate = LocalDateTime.parse(dto.validTo, dateFormatter)
                if (validFromDate != null && validToDate != null) {
                    if (!validToDate.isAfter(validFromDate)) {
                        errors["validTo"] = "Must be after validFrom"
                    } else if (validToDate.toLocalDate() != validFromDate.toLocalDate()) {
                        errors["validTo"] = "Must be same day"
                    }
                }
            } catch (_: Exception) {
                errors["validTo"] = "Invalid date format"
            }
        }

        // 4. Если есть ошибки - выходим
        if (errors.isNotEmpty()) {
            throw ApiException(HttpStatus.BAD_REQUEST, mapOf("errors" to errors))
        }

        // 5. Проверка дубликатов
        val safeValidFrom = validFromDate ?: throw IllegalStateException("validFrom is null")
        val safeValidTo = validToDate ?: throw IllegalStateException("validTo is null")

        val duplicates = requestRepository.findDuplicates(staff, phone, safeValidFrom, safeValidTo)
        if (duplicates.isNotEmpty()) {
            throw ApiException(HttpStatus.CONFLICT, mapOf("error" to "Duplicate request"))
        }

        // 6. Сохранение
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
        req.updatedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS)
        requestRepository.save(req)
        return req.toDetailsDto()
    }

    @Transactional
    fun adminUpdateStatus(id: Long, dto: AdminDecisionDto): RequestDetailsDto {
        val req = requestRepository.findById(id).orElseThrow {
            ApiException(HttpStatus.NOT_FOUND, mapOf("error" to "Request not found"))
        }

        val errors = mutableMapOf<String, String>()

        val statusRaw = dto.status?.trim()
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
            if (commentNormalized == null || commentNormalized.length !in 1..500) {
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
        req.updatedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS)
        requestRepository.save(req)
        return req.toDetailsDto()
    }

    private fun PassRequest.toDetailsDto() = RequestDetailsDto(
        id, fullName, phone, organization, purpose,
        validFrom, validTo, status, comment, createdAt, updatedAt
    )
}