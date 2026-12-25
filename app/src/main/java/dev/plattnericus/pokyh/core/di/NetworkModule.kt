package dev.plattnericus.pokyh.core.di

import dev.plattnericus.pokyh.data.network.SharedAnswers
import okhttp3.Dispatcher
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.plattnericus.pokyh.core.status.ServiceHealthInterceptor
import dev.plattnericus.pokyh.data.backend.DeviceInterceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * Network-Layer DI. [dev.plattnericus.pokyh.data.backend.BackendClient],
 * [dev.plattnericus.pokyh.data.backend.SseClient] and the WebUntis client are
 * constructor-injected directly (`@Inject constructor`) — this module only supplies the
 * single shared [OkHttpClient] all of them are built on, matching `BackendClient.swift`'s
 * one ephemeral `URLSession` with a 20s request timeout.
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(healthInterceptor: ServiceHealthInterceptor, deviceInterceptor: DeviceInterceptor): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            // The same question asked twice at once goes out once. First of all, so nothing below
            // counts it twice.
            .addInterceptor(SharedAnswers)
            // Every call to either host is a reachability observation, and putting that here
            // rather than in the clients means no request can forget to make one. See
            // [ServiceHealthInterceptor].
            .addInterceptor(healthInterceptor)
            // Backend requests only: which device this is, for the account's device list.
            .addInterceptor(deviceInterceptor)
            // Five at once (OkHttp's default) is less than one page asks for.
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = 16 })
            .build()
}
