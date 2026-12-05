package com.mymovie.app.data.remote

import com.mymovie.app.data.JellyfinItem
import com.mymovie.app.data.JellyfinItemsResponse
import com.mymovie.app.data.JellyfinUser
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

/** Jellyfin API calls authenticated with a personal Jellyfin API key. */
interface JellyfinApi {
    @GET("Users/Me")
    suspend fun currentUser(@Header("X-Emby-Token") token: String): JellyfinUser

    @GET("Items")
    suspend fun searchItems(
        @Header("X-Emby-Token") token: String,
        @Query("SearchTerm") term: String,
        @Query("Recursive") recursive: Boolean = true,
        @Query("IncludeItemTypes") includeItemTypes: String = "Movie,Episode",
        @Query("Fields") fields: String = "Overview,ProductionYear,RunTimeTicks,ImageTags",
        @Query("Limit") limit: Int = 50
    ): JellyfinItemsResponse

    @GET("Items")
    suspend fun listItems(
        @Header("X-Emby-Token") token: String,
        @Query("Recursive") recursive: Boolean = true,
        @Query("IncludeItemTypes") includeItemTypes: String = "Movie,Episode",
        @Query("Fields") fields: String = "Overview,ProductionYear,RunTimeTicks,ImageTags",
        @Query("Limit") limit: Int = 50,
        @Query("SortBy") sortBy: String = "SortName",
        @Query("SortOrder") sortOrder: String = "Ascending"
    ): JellyfinItemsResponse
}
