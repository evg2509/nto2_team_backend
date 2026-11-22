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
            } catch (e: IllegalArgumentException) {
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

        val fullName = dto.fullName?.trim() ?: ""
        if (fullName.length !in 5..150) errors["fullName"] = "Invalid length"

        val phone = dto.phone?.trim() ?: ""
        if (!phone.matches(Regex("^\\+7\\d{10}$"))) errors["phone"] = "Invalid phone format"

        val purpose = dto.purpose?.trim() ?: ""
        if (purpose.length !in 5..200) errors["purpose"] = "Invalid length"

        val orgRaw = dto.organization?.trim()
        val organization = if (orgRaw.isNullOrEmpty()) null else {
            if (orgRaw.length > 150) errors["organization"] = "Too long"
            orgRaw
        }

        var validFromDate: LocalDateTime? = null
        var validToDate: LocalDateTime? = null

        try {
            validFromDate = LocalDateTime.parse(dto.validFrom, dateFormatter)
            val now = LocalDateTime.now(clock)
            if (validFromDate.isBefore(now)) {
                errors["validFrom"] = "Must be in the future"
            }
        } catch (e: Exception) {
            errors["validFrom"] = "Invalid date format"
        }

        try {
            validToDate = LocalDateTime.parse(dto.validTo, dateFormatter)
            if (validFromDate != null) {
                if (!validToDate.isAfter(validFromDate)) {
                    errors["validTo"] = "Must be after validFrom"
                } else if (validToDate.toLocalDate() != validFromDate.toLocalDate()) {
                    errors["validTo"] = "Must be same day"
                }
            }
        } catch (e: Exception) {
            errors["validTo"] = "Invalid date format"
        }

        if (errors.isNotEmpty()) {
            throw ApiException(HttpStatus.BAD_REQUEST, mapOf("errors" to errors))
        }

        val duplicates = requestRepository.findDuplicates(staff, phone, validFromDate!!, validToDate!!)
        if (duplicates.isNotEmpty()) {
            throw ApiException(HttpStatus.CONFLICT, mapOf("error" to "Duplicate request"))
        }

        val now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS)
        val req = PassRequest(
            host = staff, fullName = fullName, phone = phone, organization = organization,
            purpose = purpose, validFrom = validFromDate, validTo = validToDate,
            status = RequestStatus.PENDING, comment = null, createdAt = now, updatedAt = now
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
            throw ApiException(HttpStatus.NOT_FOUND, mapOf("error" to "Request not found"))
        }

        if (req.status != RequestStatus.PENDING) {
            throw ApiException(HttpStatus.CONFLICT, mapOf("error" to "Invalid status transition"))
        }

        val targetStatusStr = dto.status?.trim()
        val targetStatus = try {
            RequestStatus.valueOf(targetStatusStr ?: "")
        } catch (e: Exception) {
            throw ApiException(HttpStatus.BAD_REQUEST, mapOf("errors" to mapOf("status" to "Invalid status")))
        }

        if (targetStatus !in listOf(RequestStatus.APPROVED, RequestStatus.REJECTED)) {
            throw ApiException(HttpStatus.BAD_REQUEST, mapOf("errors" to mapOf("status" to "Invalid target status")))
        }

        if (targetStatus == RequestStatus.REJECTED) {
            val comment = dto.comment?.trim() ?: ""
            if (comment.length !in 1..500) {
                throw ApiException(HttpStatus.BAD_REQUEST, mapOf("errors" to mapOf("comment" to "Comment required (1-500 chars)")))
            }
            req.comment = comment
        } else {
            req.comment = null
        }

        req.status = targetStatus
        req.updatedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS)
        requestRepository.save(req)
        return req.toDetailsDto()
    }

    private fun PassRequest.toDetailsDto() = RequestDetailsDto(
        id, fullName, phone, organization, purpose, validFrom, validTo, status, comment, createdAt, updatedAt
    )
}