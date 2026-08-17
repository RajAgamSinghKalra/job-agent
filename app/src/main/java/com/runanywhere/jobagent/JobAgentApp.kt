package com.runanywhere.jobagent

import android.app.Application
import com.runanywhere.jobagent.agent.AgentKernel
import com.runanywhere.jobagent.data.JobAgentStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class JobAgentApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        store = JobAgentStore(this)
        agent = AgentKernel(store)
    }

    companion object {
        private lateinit var instance: JobAgentApp
        lateinit var store: JobAgentStore
            private set
        lateinit var agent: AgentKernel
            private set
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val app: JobAgentApp get() = instance
    }
}
