package ru.nto.team

import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/admin/requests")
class AdminRequestController(private val service: RequestService) {

    @PatchMapping("/{id}")
    fun updateStatus(@PathVariable id: Long, @RequestBody dto: AdminDecisionDto): RequestDetailsDto {
        return service.adminUpdateStatus(id, dto)
    }
}