package ru.nto.team

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface StaffRepository : JpaRepository<Staff, Long> {
    fun findByCode(code: String): Staff?
}

interface PassRequestRepository : JpaRepository<PassRequest, Long> {
    fun findByIdAndHost(id: Long, host: Staff): PassRequest?
    fun findByHostOrderByValidFromAscIdAsc(host: Staff): List<PassRequest>
    fun findByHostAndStatusOrderByValidFromAscIdAsc(host: Staff, status: RequestStatus): List<PassRequest>

    @Query("""
        SELECT r FROM PassRequest r 
        WHERE r.host = :host 
          AND r.phone = :phone 
          AND r.status IN (ru.nto.team.RequestStatus.PENDING, ru.nto.team.RequestStatus.APPROVED)
          AND r.validFrom < :newTo 
          AND r.validTo > :newFrom
    """)
    fun findDuplicates(
        @Param("host") host: Staff,
        @Param("phone") phone: String,
        @Param("newFrom") newFrom: LocalDateTime?,
        @Param("newTo") newTo: LocalDateTime
    ): List<PassRequest>
}