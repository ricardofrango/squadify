package com.sportssoftw.squadcall.data.remote

import com.sportssoftw.squadcall.domain.config.AppConfig
import com.sportssoftw.squadcall.domain.config.NoConnectionException
import com.sportssoftw.squadcall.domain.repository.FeatureFlagsRepository
import com.sportssoftw.squadcall.model.FeatureFlags
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.CancellationException

class FeatureFlagsRepositoryImpl(
    private val httpClient: HttpClient,
    private val appConfig: AppConfig
) : FeatureFlagsRepository {

    override suspend fun load(): FeatureFlags {
        try {
            return httpClient.get("${appConfig.baseUrl}/feature-flags").handleResponse()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only a request that got no answer at all is "no connection"; anything else stays what it was.
            throw if (e.isNoConnection()) NoConnectionException(e) else e
        }
    }
}
