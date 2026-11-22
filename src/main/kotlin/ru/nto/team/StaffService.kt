package ru.nto.team

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service

@Service
class StaffService(private val staffRepository: StaffRepository) {

    fun getProfile(code: String): ProfileDto {
        // Проверка формата кода
        if (!code.matches(Regex("^[A-Za-z0-9]{4}$"))) {
            throw ApiException(HttpStatus.BAD_REQUEST, mapOf("error" to "Invalid code format"))
        }

        // Поиск сотрудника
        val staff = staffRepository.findByCode(code)
            ?: throw ApiException(HttpStatus.UNAUTHORIZED, mapOf("error" to "Unauthorized"))

        return ProfileDto(staff.fullName)
    }
}