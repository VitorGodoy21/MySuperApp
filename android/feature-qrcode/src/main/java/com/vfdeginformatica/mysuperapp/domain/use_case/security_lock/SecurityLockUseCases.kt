package com.vfdeginformatica.mysuperapp.domain.use_case.security_lock

import com.vfdeginformatica.mysuperapp.domain.model.SecurityLockStatus
import com.vfdeginformatica.mysuperapp.domain.model.SecurityUnlockResult
import com.vfdeginformatica.mysuperapp.domain.repository.SecurityLockRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveSecurityLockUseCase @Inject constructor(private val repository: SecurityLockRepository) {
    operator fun invoke(): Flow<SecurityLockStatus> = repository.observe()
}

class UnlockSecurityLockUseCase @Inject constructor(private val repository: SecurityLockRepository) {
    suspend operator fun invoke(password: String): SecurityUnlockResult = repository.unlock(password)
}

/** Consulta o servidor agora. @return `false` quando ele não respondeu. */
class RefreshSecurityLockUseCase @Inject constructor(private val repository: SecurityLockRepository) {
    suspend operator fun invoke(): Boolean = repository.refresh()
}
