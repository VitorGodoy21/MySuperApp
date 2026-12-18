package com.vfdeginformatica.mysuperapp.presentation.common

import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** `false` assim que a conta muda ou o cofre de [owner] bloqueia: o conteúdo decifrado deve sair da tela. */
internal fun VaultRepository.availabilityFor(owner: String?): Flow<Boolean> =
    combine(observeUserId(), unlockedUserId) { account, unlocked ->
        owner != null && account == owner && unlocked == owner
    }.distinctUntilChanged()
