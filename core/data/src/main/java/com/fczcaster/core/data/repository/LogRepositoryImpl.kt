package com.fczcaster.core.data.repository

import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.domain.repository.LogRepository
import com.fczcaster.core.model.LogEntry
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LogRepositoryImpl @Inject constructor() : LogRepository {
    override val logs: StateFlow<List<LogEntry>> = AppLogger.logs

    override fun clear() = AppLogger.clear()
}
