package com.karanavi.app.data.api

import com.karanavi.app.data.api.model.BiliBaseResponse
import com.karanavi.app.data.api.model.BuvidSpiData
import com.karanavi.app.data.api.model.CollectedFavListData
import com.karanavi.app.data.api.model.CreatedFavListData
import com.karanavi.app.data.api.model.FavResourceListData
import com.karanavi.app.data.api.model.NavData
import com.karanavi.app.data.api.model.PlayUrlData
import com.karanavi.app.data.api.model.SearchTypeResponseData
import com.karanavi.app.data.api.model.TagItem
import com.karanavi.app.data.api.model.VideoDetailBundleData
import com.karanavi.app.data.api.model.VideoViewData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.QueryMap
import java.util.concurrent.TimeUnit

interface BilibiliApi {
    /**
     * 获取收藏夹视频列表（公开收藏夹支持无需 Cookie）
     */
    @GET("x/v3/fav/resource/list")
    suspend fun getFavoriteList(
        @Query("media_id") mediaId: Long,
        @Query("pn") pageNum: Int = 1,
        @Query("ps") pageSize: Int = 20,
        @Query("platform") platform: String = "web"
    ): BiliBaseResponse<FavResourceListData>

    /**
     * 获取当前用户创建的全部收藏夹（登录态下包含私密收藏夹）
     */
    @GET("x/v3/fav/folder/created/list-all")
    suspend fun getCreatedFavFolders(
        @Query("up_mid") upMid: Long
    ): BiliBaseResponse<CreatedFavListData>

    /**
     * 获取当前用户订阅/收藏的公开收藏夹与合集列表
     */
    @GET("x/v3/fav/folder/collected/list")
    suspend fun getCollectedFavFolders(
        @Query("up_mid") upMid: Long,
        @Query("pn") pageNum: Int = 1,
        @Query("ps") pageSize: Int = 20,
        @Query("platform") platform: String = "web"
    ): BiliBaseResponse<CollectedFavListData>

    /**
     * 获取单个视频详情（含 pages 多P分P列表）
     */
    @GET("x/web-interface/view")
    suspend fun getVideoDetail(
        @Query("bvid") bvid: String
    ): BiliBaseResponse<VideoViewData>

    /**
     * 单次请求同时获取视频详情（含多P）与稿件标签，多P视频请求数减半
     */
    @GET("x/web-interface/view/detail")
    suspend fun getVideoViewDetailBundle(
        @Query("bvid") bvid: String
    ): BiliBaseResponse<VideoDetailBundleData>

    /**
     * 获取稿件标签 Tags
     */
    @GET("x/tag/archive/tags")
    suspend fun getVideoTags(
        @Query("aid") aid: Long
    ): BiliBaseResponse<List<TagItem>>

    /**
     * 获取 Wbi 密钥与当前登录态信息
     */
    @GET("x/web-interface/nav")
    suspend fun getNavInfo(): BiliBaseResponse<NavData>

    /**
     * 获取 buvid3 浏览器指纹，配合 WBI 搜索降低 -412 / -352 风控概率
     */
    @GET("x/frontend/finger/spi")
    suspend fun getBuvidSpi(): BiliBaseResponse<BuvidSpiData>

    /**
     * Wbi 签名全站分类搜索（search_type=video）
     */
    @GET("x/web-interface/wbi/search/type")
    suspend fun searchByType(
        @QueryMap(encoded = false) params: Map<String, String>
    ): BiliBaseResponse<SearchTypeResponseData>

    /**
     * 收藏 / 移出本人创建的 B 站收藏夹（需要登录态与 bili_jct CSRF Token）
     */
    @FormUrlEncoded
    @POST("x/v3/fav/resource/deal")
    suspend fun dealFavoriteResource(
        @Field("rid") aid: Long,
        @Field("type") type: Int = 2,
        @Field("add_media_ids") addMediaIds: String = "",
        @Field("del_media_ids") delMediaIds: String = "",
        @Field("csrf") csrf: String
    ): BiliBaseResponse<JsonElement>

    /**
     * 仿 PiliNara `VideoHttp.tvPlayUrl` 的 TV 投屏专用取流接口，返回带 `ua=tvproj` 的直连 MP4 流
     */
    @Headers(
        "User-Agent: Mozilla/5.0 BiliDroid/8.43.0 (bbcallen@gmail.com) os/android model/android mobi_app/android build/8430300 channel/master innerVer/8430300 osVer/15 network/2",
        "env: prod",
        "app-key: android64",
        "x-bili-aurora-zone: sh001"
    )
    @GET("x/tv/playurl")
    suspend fun getTvPlayUrl(
        @QueryMap(encoded = false) params: Map<String, String>
    ): BiliBaseResponse<PlayUrlData>

    /**
     * Wbi 签名获取播放流（fnval=1 返回音视频合流 MP4，兼容性最佳）
     */
    @GET("x/player/wbi/playurl")
    suspend fun getWbiPlayUrl(
        @QueryMap(encoded = false) params: Map<String, String>
    ): BiliBaseResponse<PlayUrlData>

    /**
     * HTML5 回退播放流接口（无 Cookie 时亦可获取可用直链）
     */
    @GET("x/player/playurl")
    suspend fun getLegacyPlayUrl(
        @Query("bvid") bvid: String,
        @Query("cid") cid: Long,
        @Query("qn") qn: Int = 80,
        @Query("fnval") fnval: Int = 1,
        @Query("platform") platform: String = "html5",
        @Query("type") type: String = "mp4",
        @Query("high_quality") highQuality: Int = 1
    ): BiliBaseResponse<PlayUrlData>
}

object ApiClient {
    val sharedJson: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    /**
     * 共享基础 OkHttpClient（仅承载共享 Dispatcher 线程池与 ConnectionPool），
     * 其他客户端可通过 `.newBuilder()` 派生自定义超时/拦截器，避免创建多个独立线程池。
     */
    val baseOkHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun createBilibiliApi(
        sessionStore: BiliSessionStore,
        enableHttpLogging: Boolean = false
    ): BilibiliApi {
        val okHttpClient = baseOkHttpClient.newBuilder()
            .addInterceptor(
                RateLimitInterceptor(
                    sessionStore = sessionStore,
                    loggedInIntervalMs = 165L,
                    guestIntervalMs = 260L
                )
            )
            .apply {
                if (enableHttpLogging) {
                    addInterceptor(HttpLoggingInterceptor().apply {
                        level = HttpLoggingInterceptor.Level.BASIC
                    })
                }
            }
            .build()

        return Retrofit.Builder()
            .baseUrl("https://api.bilibili.com/")
            .client(okHttpClient)
            .addConverterFactory(sharedJson.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(BilibiliApi::class.java)
    }
}
