package ru.nto.team

import org.springframework.http.HttpStatus

class ApiException(val status: HttpStatus, val body: Any) : RuntimeException()