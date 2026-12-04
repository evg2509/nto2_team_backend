package ru.nto.team

import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/{code}/requests")
class RequestController(private val service: RequestService) {

    @GetMapping
    fun list(@PathVariable code: String, @RequestParam(required = false) status: String?): List<RequestListDto> =
        service.getRequests(code, status)

    @GetMapping("/{id}")
    fun details(@PathVariable code: String, @PathVariable id: Long): RequestDetailsDto =
        service.getRequestDetails(code, id)

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@PathVariable code: String, @RequestBody dto: CreateRequestBody): RequestDetailsDto =
        service.createRequest(code, dto)

    @PostMapping("/{id}/cancel")
    fun cancel(@PathVariable code: String, @PathVariable id: Long): RequestDetailsDto =
        service.cancelRequest(code, id)
}