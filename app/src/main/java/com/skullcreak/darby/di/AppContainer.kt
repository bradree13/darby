package com.skullcreak.darby.di

import android.content.Context
import com.skullcreak.darby.BuildConfig
import com.skullcreak.darby.data.local.SecurePreferences
import com.skullcreak.darby.data.model.DarbyJson
import com.skullcreak.darby.data.network.AuthInterceptor
import com.skullcreak.darby.data.network.DynamicBaseUrlInterceptor
import com.skullcreak.darby.data.network.GotabotApi
import com.skullcreak.darby.data.network.MeetingWebSocketClient
import com.skullcreak.darby.data.network.SecureCookieJar
import com.skullcreak.darby.data.network.SessionEventBus
import com.skullcreak.darby.data.network.TofuTlsManager
import com.skullcreak.darby.data.repository.MeetingRepository
import com.skullcreak.darby.data.repository.SessionRepository
import com.skullcreak.darby.data.repository.TaskRepository
import com.skullcreak.darby.data.repository.TeamRepository
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val securePreferences: SecurePreferences = SecurePreferences(appContext)
    val sessionEventBus: SessionEventBus = SessionEventBus()
    val tofuTlsManager: TofuTlsManager = TofuTlsManager(pinStore = securePreferences)
    val cookieJar: SecureCookieJar = SecureCookieJar(securePreferences)

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .sslSocketFactory(tofuTlsManager.sslSocketFactory, tofuTlsManager.trustManager)
        .hostnameVerifier(tofuTlsManager.hostnameVerifier)
        .cookieJar(cookieJar)
        .addInterceptor(DynamicBaseUrlInterceptor(securePreferences, tofuTlsManager))
        .addInterceptor(AuthInterceptor(securePreferences, sessionEventBus))
        .apply {
            if (BuildConfig.DEBUG) {
                val logger = HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                    redactHeader("Authorization")
                    redactHeader("Cookie")
                    redactHeader("Set-Cookie")
                }
                addInterceptor(logger)
            }
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl("https://placeholder.gotabot.local/")
        .client(okHttpClient)
        .addConverterFactory(DarbyJson.asConverterFactory("application/json".toMediaType()))
        .build()

    val gotabotApi: GotabotApi = retrofit.create(GotabotApi::class.java)

    val meetingWebSocketClient: MeetingWebSocketClient = MeetingWebSocketClient(
        okHttpClient = okHttpClient,
        preferences = securePreferences
    )

    val sessionRepository: SessionRepository = SessionRepository(
        api = gotabotApi,
        preferences = securePreferences,
        sessionEventBus = sessionEventBus
    )

    val teamRepository: TeamRepository = TeamRepository(
        api = gotabotApi,
        preferences = securePreferences
    )

    val meetingRepository: MeetingRepository = MeetingRepository(
        api = gotabotApi,
        webSocketClient = meetingWebSocketClient
    )

    val taskRepository: TaskRepository = TaskRepository(
        api = gotabotApi
    )
}
