package ru.nto.team

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/{code}/auth")
class StaffController(private val staffService: StaffService) {

    @GetMapping
    fun getProfile(@PathVariable code: String): ProfileDto =
        staffService.getProfile(code)
}
