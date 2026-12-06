package com.minis.aiautomationhub.script

import android.content.Context
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.ListenableWorker

class TestWorkerFactory(private val repository: ScriptRepository) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters
    ): ListenableWorker? {
        return ScriptRunnerWorker.createWithRepository(appContext, workerParameters, repository)
    }
}
