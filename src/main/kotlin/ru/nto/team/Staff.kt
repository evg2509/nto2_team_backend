package ru.nto.team

import jakarta.persistence.*

@Entity
@Table(name = "staff")
class Staff(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @Column(nullable = false, unique = true, length = 4)
    val code: String = "",

    @Column(name = "full_name", nullable = false)
    val fullName: String = ""
)