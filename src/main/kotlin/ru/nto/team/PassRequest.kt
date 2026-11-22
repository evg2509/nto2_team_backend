package ru.nto.team

import jakarta.persistence.*
import java.time.LocalDateTime

@Entity
@Table(name = "pass_request")
class PassRequest(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "host_id", nullable = false)
    val host: Staff = Staff(),

    @Column(name = "full_name", nullable = false)
    var fullName: String = "",

    @Column(nullable = false)
    var phone: String = "",

    @Column(nullable = true)
    var organization: String? = null,

    @Column(nullable = false)
    var purpose: String = "",

    @Column(name = "valid_from", nullable = false)
    var validFrom: LocalDateTime = LocalDateTime.MIN,

    @Column(name = "valid_to", nullable = false)
    var validTo: LocalDateTime = LocalDateTime.MIN,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: RequestStatus = RequestStatus.PENDING,

    @Column(nullable = true)
    var comment: String? = null,

    @Column(name = "created_at", nullable = false)
    val createdAt: LocalDateTime = LocalDateTime.MIN,

    @Column(name = "updated_at", nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.MIN
)