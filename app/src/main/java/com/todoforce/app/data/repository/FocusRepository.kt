package com.todoforce.app.data.repository

import com.todoforce.app.data.local.FocusSessionDao
import com.todoforce.app.data.model.FocusSession
import com.todoforce.app.data.model.FocusState
import com.todoforce.app.domain.time.AppClock
import kotlinx.coroutines.flow.Flow

class FocusRepository(
    private val dao: FocusSessionDao,
    private val clock: AppClock,
) {
    fun observeRecent(): Flow<List<FocusSession>> = dao.observeRecent()

    suspend fun start(taskName: String, durationSec: Int, presetMinutes: Int?): FocusSession {
        val session = FocusSession(
            taskName = taskName.ifBlank { "专注" },
            durationSec = durationSec,
            presetMinutes = presetMinutes,
            startedAt = clock.nowMillis(),
            state = FocusState.RUNNING,
        )
        dao.upsert(session)
        return session
    }

    suspend fun finish(id: String, state: FocusState) {
        val session = dao.getById(id) ?: return
        dao.upsert(session.copy(state = state))
    }

    suspend fun latest(): FocusSession? = dao.latest()

    suspend fun finishedCount(): Int = dao.finishedCount()
}
